@file:OptIn(UnstableApi::class)

package io.github.asterlywin.navora.player.service

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import io.github.asterlywin.navora.core.dspmath.CrossfadeRules
import io.github.asterlywin.navora.core.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Rule-based crossfade, adapted from Podium's Crossfader (GHOSTxASR/
 * podium-music-player, GPL-3.0; credited in NOTICE), without its
 * copy-carrying feature. The queue, session and notification stay with the
 * main player; a second, silent player only carries the outgoing song's
 * last seconds:
 *
 * 1. A few seconds before the overlap, the helper starts the same song,
 *    silent, and is brought level with the main player by playing slightly
 *    slower or faster (silent, so the pitch change is never heard).
 * 2. At the overlap the same audio swaps to the helper; the main player
 *    moves to the next song silent, queue and session moving with it.
 * 3. Helper fades out, main fades in, equal-power; then the helper
 *    is released outright (item 5) and recreated by the next fade's
 *    prepare-ahead, instead of sitting allocated between fades.
 *
 * Restraint (item 5): while [restrained] — Power Save mode or a long
 * screen-off stretch, decided by the service — no fade starts and a
 * levelling helper stands down; joins are plain gapless follows. A
 * fade already under way finishes: cutting it mid-swap would jump.
 *
 * Rules (core:dsp-math): never into a gapless album continuation, never on
 * short tracks, at most 12 s. Pause/skip/seek ends it at once. When it
 * cannot be done cleanly the songs simply follow each other (gapless).
 * Main thread only, like the players.
 *
 * Volumes compose with the play/pause fade: this class owns the
 * crossfade gains ([mainGain]/[helperGain]) and always writes
 * gain x [externalGain] to the players, so a pause fade during a
 * crossfade fades both songs and ending the crossfade restores
 * exactly the fade gain, never a hard 1f.
 */
internal class Crossfader(
    private val main: ExoPlayer,
    private val newHelper: () -> ExoPlayer,
    private val trackAt: (Int) -> Track?,
    private val scope: CoroutineScope,
    /** User speed/pitch, so the helper sounds identical after the swap. */
    private val userParameters: () -> PlaybackParameters,
    /** Sync the helper's DSP chain just before it starts levelling. */
    private val onHelperStart: () -> Unit = {},
    /** Play/pause fade multiplier composed into both players' volume. */
    private val externalGain: () -> Float = { 1f },
    /**
     * A manual skip whose helper never levelled in time: the service
     * performs the plain seek to this index instead, so the skip is
     * delayed at most [MANUAL_LEVEL_TIMEOUT_MS], never lost.
     */
    private val onManualSkipAborted: (Int) -> Unit = {},
    /** Power Save / long screen-off: crossfade stands down (item 5). */
    private val restrained: () -> Boolean = { false },
) {
    /** Automatic track-end fade length; 0 = gapless. */
    var fadeMs: Long = 0L
        set(value) {
            field = value.coerceIn(0L, CrossfadeRules.MAX_CROSSFADE_MS)
            if (field <= 0L && manualFadeMs <= 0L) stop() else watch()
        }

    /** Manual-skip fade length; 0 = skips cut instantly. */
    var manualFadeMs: Long = 0L
        set(value) {
            field = value.coerceIn(0L, CrossfadeRules.MAX_CROSSFADE_MS)
            if (field <= 0L && fadeMs <= 0L) stop() else watch()
        }

    private var helper: ExoPlayer? = null
    private var watcher: Job? = null
    private var phase = Phase.IDLE
    private var movingOn = false
    private var levellingIndex = C.INDEX_UNSET
    private var fadeStartedAt = 0L
    private var fadeLengthMs = 0L
    private var nextStartedAt = 0L
    // Manual skip in flight: helper is levelling on the current track
    // while the main player keeps playing it at full gain; once level,
    // the swap seeks the main player to [manualTargetIndex].
    private var manualTargetIndex = C.INDEX_UNSET
    private var manualFadeLengthMs = 0L
    private var levellingStartedAt = 0L

    private enum class Phase { IDLE, LEVELLING, LEVEL, FADING }

    /** The helper player while one exists (the service keeps its DSP in step). */
    val helperPlayer: ExoPlayer? get() = helper

    val isFading: Boolean get() = phase == Phase.FADING

    /** Crossfade gain of the main player (1 outside a fade). */
    var mainGain: Float = 1f
        private set

    /** Crossfade gain of the helper player (0 outside a fade). */
    var helperGain: Float = 0f
        private set

    /**
     * Re-apply both players' volume from the stored crossfade gains
     * and the current external (play/pause fade) gain. The service
     * calls this on every fade tick; crossfade ticks call it too.
     */
    fun refreshVolumes() {
        val external = externalGain().coerceIn(0f, 1f)
        main.volume = (mainGain * external).coerceIn(0f, 1f)
        helper?.volume = (helperGain * external).coerceIn(0f, 1f)
    }

    private fun setMainGain(gain: Float) {
        mainGain = gain.coerceIn(0f, 1f)
        refreshVolumes()
    }

    private fun setHelperGain(gain: Float) {
        helperGain = gain.coerceIn(0f, 1f)
        refreshVolumes()
    }

    init {
        main.addListener(object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (!playWhenReady) stop() else watch()
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) {
                if (!movingOn && reason == Player.DISCONTINUITY_REASON_SEEK) stop()
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                stop()
            }
        })
    }

    private fun watch() {
        if ((fadeMs <= 0L && manualFadeMs <= 0L) || watcher?.isActive == true) return
        watcher = scope.launch {
            while (isActive && (fadeMs > 0L || manualFadeMs > 0L)) {
                delay(tick())
            }
        }
    }

    /**
     * Start a manual-skip crossfade to [targetIndex] with length
     * [lengthMs] (already rule-checked by the caller). Returns false
     * when it cannot be done cleanly — not playing, already fading,
     * no such target — and the caller cuts instantly instead. The
     * current track keeps playing while the helper levels; the skip
     * lands when the swap happens, or via [onManualSkipAborted] if
     * levelling times out.
     */
    fun tryManualSkip(targetIndex: Int, lengthMs: Long): Boolean {
        // Restrained (Power Save / long screen-off): the caller cuts
        // instantly, exactly as if manual crossfade were off.
        if (restrained()) return false
        if (lengthMs < MIN_FADE_MS || phase != Phase.IDLE) return false
        if (!main.isPlaying || !main.playWhenReady) return false
        if (targetIndex == C.INDEX_UNSET ||
            targetIndex == main.currentMediaItemIndex ||
            targetIndex !in 0 until main.mediaItemCount
        ) {
            return false
        }
        manualTargetIndex = targetIndex
        manualFadeLengthMs = lengthMs.coerceAtMost(CrossfadeRules.MAX_CROSSFADE_MS)
        startLevelling()
        if (phase == Phase.IDLE) {
            // startLevelling could not begin (no current item).
            manualTargetIndex = C.INDEX_UNSET
            return false
        }
        watch()
        return true
    }

    /** Abort a manual skip that never levelled; plain-seek instead. */
    private fun abortManualSkip() {
        val target = manualTargetIndex
        manualTargetIndex = C.INDEX_UNSET
        stop()
        if (target != C.INDEX_UNSET) onManualSkipAborted(target)
    }

    /** One watcher step; returns how long to sleep before the next. */
    private fun tick(): Long {
        // Paused/idle: nothing can start, so poll rarely instead of 4x/s
        // for the whole paused session. Play resumption re-arms via the
        // playWhenReady listener, and 1 s granularity cannot miss a fade
        // window that is fadeMs + PREPARE_AHEAD wide.
        if (!main.playWhenReady) return IDLE_POLL_MS
        when (phase) {
            Phase.IDLE -> {
                if (fadeMs <= 0L) return IDLE_POLL_MS
                // Restrained: gapless join, helper never created.
                // The 1 s idle poll notices restraint lifting (Power
                // Save off, screen on) well inside the prepare-ahead
                // window, so the next fade still prepares in time.
                if (restrained()) return IDLE_POLL_MS
                val remaining = remainingMs() ?: return IDLE_POLL_MS
                if (remaining > fadeMs + PREPARE_AHEAD_MS + IDLE_POLL_MS) {
                    return IDLE_POLL_MS
                }
                if (remaining > fadeMs + PREPARE_AHEAD_MS || remaining < MIN_FADE_MS) {
                    return ACTIVE_POLL_MS
                }
                if (!applies()) return ACTIVE_POLL_MS
                startLevelling()
            }
            Phase.LEVELLING, Phase.LEVEL -> {
                // Restraint began while levelling (Power Save turned
                // on, screen off past the long stretch): stand down
                // before the swap. A manual skip is handed back for
                // a plain seek so it is never lost.
                if (restrained()) {
                    if (manualTargetIndex != C.INDEX_UNSET) {
                        abortManualSkip()
                    } else {
                        stop()
                    }
                    return IDLE_POLL_MS
                }
                val h = helper ?: run { stop(); return ACTIVE_POLL_MS }
                val manual = manualTargetIndex != C.INDEX_UNSET
                if (h.playerError != null) {
                    if (manual) abortManualSkip() else stop()
                    return ACTIVE_POLL_MS
                }
                val remaining = remainingMs() ?: run {
                    if (manual) abortManualSkip() else stop()
                    return ACTIVE_POLL_MS
                }
                if (main.currentMediaItemIndex != levellingIndex) {
                    // The track ended (or was seeked) under us: the
                    // manual skip is moot, never seek again on top.
                    manualTargetIndex = C.INDEX_UNSET
                    stop()
                    return ACTIVE_POLL_MS
                }
                if (manual && phase != Phase.LEVEL &&
                    SystemClock.elapsedRealtime() - levellingStartedAt >
                    MANUAL_LEVEL_TIMEOUT_MS
                ) {
                    abortManualSkip()
                    return ACTIVE_POLL_MS
                }
                if (h.isPlaying) {
                    val drift = h.currentPosition - main.currentPosition
                    val user = userParameters()
                    if (kotlin.math.abs(drift) <= CrossfadeRules.IN_STEP_MS) {
                        if (h.playbackParameters != user) h.playbackParameters = user
                        phase = Phase.LEVEL
                    } else {
                        h.playbackParameters = PlaybackParameters(
                            user.speed * CrossfadeRules.catchUpSpeed(drift),
                            user.pitch,
                        )
                        phase = Phase.LEVELLING
                    }
                }
                when {
                    // Manual: swap as soon as the helper is level,
                    // however much of the track remains.
                    manual && phase == Phase.LEVEL ->
                        beginFade(manualFadeLengthMs, manualTargetIndex)
                    phase == Phase.LEVEL && remaining <= fadeMs ->
                        beginFade(remaining, C.INDEX_UNSET)
                    // A manual skip near the track end still gets its
                    // chance until the levelling timeout; the natural
                    // advance above cancels it if the track ends first.
                    !manual && remaining < MIN_FADE_MS -> stop()
                }
            }
            Phase.FADING -> {
                val h = helper ?: run { stop(); return ACTIVE_POLL_MS }
                val now = SystemClock.elapsedRealtime()
                val p = ((now - fadeStartedAt).toFloat() / fadeLengthMs).coerceIn(0f, 1f)
                setHelperGain(
                    if (h.playbackState == Player.STATE_ENDED) {
                        0f
                    } else {
                        CrossfadeRules.equalPowerGains(p).first
                    },
                )
                if (nextStartedAt == 0L && main.isPlaying) nextStartedAt = now
                val q = if (nextStartedAt == 0L) {
                    0f
                } else {
                    ((now - nextStartedAt).toFloat() / fadeLengthMs).coerceIn(0f, 1f)
                }
                setMainGain(CrossfadeRules.equalPowerGains(q).second)
                if (q >= 1f || (nextStartedAt == 0L && now - fadeStartedAt > fadeLengthMs * 2)) {
                    finish()
                }
            }
        }
        return if (phase == Phase.IDLE || phase == Phase.LEVEL) {
            ACTIVE_POLL_MS
        } else {
            FADE_POLL_MS
        }
    }

    private fun remainingMs(): Long? {
        val duration = main.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: return null
        // At speed != 1 the wall-clock remainder shrinks/grows with it.
        val speed = main.playbackParameters.speed.takeIf { it > 0f } ?: 1f
        return ((duration - main.currentPosition) / speed).toLong()
    }

    private fun applies(): Boolean {
        if (main.repeatMode == Player.REPEAT_MODE_ONE) return false
        val index = main.currentMediaItemIndex
        val next = main.nextMediaItemIndex
        if (index == C.INDEX_UNSET || next == C.INDEX_UNSET || next == index) return false
        val current = trackAt(index) ?: return false
        val following = trackAt(next) ?: return false
        val gapless = CrossfadeRules.isGaplessContinuation(
            currentAlbum = current.album,
            currentArtist = current.albumArtist,
            currentTrackNumber = current.trackNumber,
            nextAlbum = following.album,
            nextArtist = following.albumArtist,
            nextTrackNumber = following.trackNumber,
        )
        return CrossfadeRules.fadeDurationMs(
            requestedMs = fadeMs,
            currentDurationMs = current.durationMs,
            nextDurationMs = following.durationMs,
            sameAlbumGapless = gapless,
            userSkipped = false,
        ) > 0L
    }

    private fun startLevelling() {
        val item = main.currentMediaItem ?: return
        val h = helper ?: newHelper().also { helper = it }
        onHelperStart()
        levellingIndex = main.currentMediaItemIndex
        levellingStartedAt = SystemClock.elapsedRealtime()
        setHelperGain(0f)
        h.playbackParameters = userParameters()
        h.setMediaItem(item, main.currentPosition + LEAD_MS)
        h.prepare()
        h.playWhenReady = true
        phase = Phase.LEVELLING
    }

    /**
     * Swap the levelled audio to the helper and move the main player
     * on: to the next item for an automatic fade ([targetIndex]
     * unset), or to the manual skip's target.
     */
    private fun beginFade(lengthMs: Long, targetIndex: Int) {
        helper ?: run { stop(); return }
        manualTargetIndex = C.INDEX_UNSET
        // The same audio, level in both players: swap it to the helper.
        // Gains compose with the play/pause fade via refreshVolumes().
        setHelperGain(1f)
        setMainGain(0f)
        fadeLengthMs = lengthMs.coerceAtLeast(MIN_FADE_MS)
        fadeStartedAt = SystemClock.elapsedRealtime()
        nextStartedAt = 0L
        phase = Phase.FADING
        movingOn = true
        try {
            if (targetIndex == C.INDEX_UNSET) {
                main.seekToNextMediaItem()
            } else {
                main.seekTo(targetIndex, 0L)
            }
        } finally {
            movingOn = false
        }
    }

    private fun finish() {
        setHelperGain(0f)
        phase = Phase.IDLE
        // Back to the external (fade) gain alone, exactly.
        setMainGain(1f)
        releaseHelper()
    }

    /**
     * Release the helper player outright (item 5): between fades it
     * held a decoder, an audio track and buffers for nothing. The
     * next fade recreates it in startLevelling, still a full
     * prepare-ahead window before the overlap, and onHelperStart
     * re-syncs its DSP chain and ReplayGain on that fresh player.
     */
    private fun releaseHelper() {
        val h = helper ?: return
        helper = null
        h.playWhenReady = false
        h.stop()
        h.clearMediaItems()
        h.release()
    }

    /** End anything under way: helper released, main at the fade gain. */
    fun stop() {
        manualTargetIndex = C.INDEX_UNSET
        if (phase != Phase.IDLE) {
            finish()
        } else {
            // Idle but a helper somehow exists (defensive: finish
            // already releases): never leave it allocated.
            releaseHelper()
        }
        setMainGain(1f)
    }

    fun release() {
        stop()
        watcher?.cancel()
        watcher = null
    }

    private companion object {
        const val PREPARE_AHEAD_MS = 4_000L
        const val IDLE_POLL_MS = 1_000L
        const val ACTIVE_POLL_MS = 250L
        const val FADE_POLL_MS = 50L
        const val MIN_FADE_MS = 500L
        const val LEAD_MS = 250L
        /** A manual skip waits at most this long for the helper. */
        const val MANUAL_LEVEL_TIMEOUT_MS = 1_500L
    }
}
