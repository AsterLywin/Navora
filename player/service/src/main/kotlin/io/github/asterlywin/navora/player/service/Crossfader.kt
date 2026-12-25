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
 * 3. Helper fades out, main fades in, equal-power; then the helper stops.
 *
 * Rules (core:dsp-math): never into a gapless album continuation, never on
 * short tracks, at most 12 s. Pause/skip/seek ends it at once. When it
 * cannot be done cleanly the songs simply follow each other (gapless).
 * Main thread only, like the players.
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
) {
    var fadeMs: Long = 0L
        set(value) {
            field = value.coerceIn(0L, CrossfadeRules.MAX_CROSSFADE_MS)
            if (field <= 0L) stop() else watch()
        }

    private var helper: ExoPlayer? = null
    private var watcher: Job? = null
    private var phase = Phase.IDLE
    private var movingOn = false
    private var levellingIndex = C.INDEX_UNSET
    private var fadeStartedAt = 0L
    private var fadeLengthMs = 0L
    private var nextStartedAt = 0L

    private enum class Phase { IDLE, LEVELLING, LEVEL, FADING }

    /** The helper player while one exists (the service keeps its DSP in step). */
    val helperPlayer: ExoPlayer? get() = helper

    val isFading: Boolean get() = phase == Phase.FADING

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
        if (fadeMs <= 0L || watcher?.isActive == true) return
        watcher = scope.launch {
            while (isActive && fadeMs > 0L) {
                delay(tick())
            }
        }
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
                val h = helper ?: run { stop(); return ACTIVE_POLL_MS }
                if (h.playerError != null) { stop(); return ACTIVE_POLL_MS }
                val remaining = remainingMs() ?: run { stop(); return ACTIVE_POLL_MS }
                if (main.currentMediaItemIndex != levellingIndex) { stop(); return ACTIVE_POLL_MS }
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
                    phase == Phase.LEVEL && remaining <= fadeMs -> beginFade(remaining)
                    remaining < MIN_FADE_MS -> stop()
                }
            }
            Phase.FADING -> {
                val h = helper ?: run { stop(); return ACTIVE_POLL_MS }
                val now = SystemClock.elapsedRealtime()
                val p = ((now - fadeStartedAt).toFloat() / fadeLengthMs).coerceIn(0f, 1f)
                h.volume = if (h.playbackState == Player.STATE_ENDED) {
                    0f
                } else {
                    CrossfadeRules.equalPowerGains(p).first
                }
                if (nextStartedAt == 0L && main.isPlaying) nextStartedAt = now
                val q = if (nextStartedAt == 0L) {
                    0f
                } else {
                    ((now - nextStartedAt).toFloat() / fadeLengthMs).coerceIn(0f, 1f)
                }
                main.volume = CrossfadeRules.equalPowerGains(q).second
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
        h.volume = 0f
        h.playbackParameters = userParameters()
        h.setMediaItem(item, main.currentPosition + LEAD_MS)
        h.prepare()
        h.playWhenReady = true
        phase = Phase.LEVELLING
    }

    private fun beginFade(remaining: Long) {
        val h = helper ?: run { stop(); return }
        // The same audio, level in both players: swap it to the helper.
        h.volume = 1f
        main.volume = 0f
        fadeLengthMs = remaining.coerceAtLeast(MIN_FADE_MS)
        fadeStartedAt = SystemClock.elapsedRealtime()
        nextStartedAt = 0L
        phase = Phase.FADING
        movingOn = true
        try {
            main.seekToNextMediaItem()
        } finally {
            movingOn = false
        }
    }

    private fun finish() {
        helper?.let {
            it.playWhenReady = false
            it.stop()
            it.clearMediaItems()
            it.volume = 0f
        }
        phase = Phase.IDLE
        main.volume = 1f
    }

    /** End anything under way: helper silent, main at full volume. */
    fun stop() {
        if (phase != Phase.IDLE) finish()
        main.volume = 1f
    }

    fun release() {
        stop()
        watcher?.cancel()
        watcher = null
        helper?.release()
        helper = null
    }

    private companion object {
        const val PREPARE_AHEAD_MS = 4_000L
        const val IDLE_POLL_MS = 1_000L
        const val ACTIVE_POLL_MS = 250L
        const val FADE_POLL_MS = 50L
        const val MIN_FADE_MS = 500L
        const val LEAD_MS = 250L
    }
}
