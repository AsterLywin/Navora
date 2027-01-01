@file:OptIn(UnstableApi::class)

package io.github.asterlywin.navora.player.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioManager
import android.net.Uri
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.PowerManager
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Rating
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.extractor.metadata.icy.IcyInfo
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionCommands
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import io.github.asterlywin.navora.core.database.LibraryRepository
import io.github.asterlywin.navora.core.domain.PlaybackStatsPolicy
import io.github.asterlywin.navora.core.database.NavoraDatabase
import io.github.asterlywin.navora.core.dspmath.CrossfadeRules
import io.github.asterlywin.navora.core.dspmath.DspSettings
import io.github.asterlywin.navora.core.dspmath.ReplayGainMath
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.settingsschema.AppearanceLogic
import io.github.asterlywin.navora.core.settingsschema.ButtonAction
import io.github.asterlywin.navora.core.settingsschema.NotificationButton
import io.github.asterlywin.navora.player.api.AbRepeatState
import io.github.asterlywin.navora.player.api.AutoCloseLogic
import io.github.asterlywin.navora.player.api.nextAbRepeat
import io.github.asterlywin.navora.player.api.BitPerfectState
import io.github.asterlywin.navora.player.api.ControlBus
import io.github.asterlywin.navora.player.api.ControlCommand
import io.github.asterlywin.navora.player.api.CrossfadeChoice
import io.github.asterlywin.navora.player.api.DspBus
import io.github.asterlywin.navora.player.api.HeadsetKeyLogic
import io.github.asterlywin.navora.player.api.HeadsetPressLogic
import io.github.asterlywin.navora.player.api.PauseBetweenLogic
import io.github.asterlywin.navora.player.api.PreviousLogic
import io.github.asterlywin.navora.player.api.ShakeDetector
import io.github.asterlywin.navora.player.api.ShakeGuard
import io.github.asterlywin.navora.player.api.StartActionLogic
import io.github.asterlywin.navora.player.api.headsetPressWindowMs
import io.github.asterlywin.navora.player.api.PlayPauseFade
import io.github.asterlywin.navora.player.api.PlaybackBus
import io.github.asterlywin.navora.player.api.PlaybackErrorPolicy
import io.github.asterlywin.navora.player.api.PlaybackState
import io.github.asterlywin.navora.player.api.QueueManager
import io.github.asterlywin.navora.player.api.rewriteRestorePlan
import io.github.asterlywin.navora.player.api.StreamBus
import io.github.asterlywin.navora.player.api.TickerPolicy
import io.github.asterlywin.navora.sources.network.CredentialStore
import io.github.asterlywin.navora.sources.network.HlsStream
import io.github.asterlywin.navora.sources.network.NetworkDataSource
import io.github.asterlywin.navora.sources.network.NetworkSourceStore
import io.github.asterlywin.navora.sources.network.ProxyStore
import io.github.asterlywin.navora.sources.network.StreamDataSourceFactory
import io.github.asterlywin.navora.sources.network.ReconnectPolicy
import io.github.asterlywin.navora.player.api.RepeatMode
import io.github.asterlywin.navora.player.api.SleepEvent
import io.github.asterlywin.navora.player.api.SleepTimerLogic
import io.github.asterlywin.navora.player.api.SleepTimerPlan
import io.github.asterlywin.navora.player.api.SleepTimerState
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull


/** Next/previous/seek/shuffle/repeat/sleep/A-B, favorites, ratings, bookmarks and commands. Extracted from PlaybackService; behavior unchanged. */
internal fun PlaybackService.next() {
    markRewriteUserMoved()
    if (queueManager.isEmpty) {
        // Cold start (widget): restore, then advance and play — unless
        // the restored queue is suspended/sleep-stopped (W7), in which
        // case "next" must not consume it.
        restoreQueue {
            if (!queueManager.suspended &&
                sleepState?.stopAtCurrentTrackEnd != true
            ) {
                nextInternal()
                play()
            }
        }
        return
    }
    // Suspended queue / sleep-stop: "next" must not consume the queue.
    if (queueManager.suspended || sleepState?.stopAtCurrentTrackEnd == true) return
    nextInternal()
}

/**
 * Manual-skip crossfade attempt (audit item 12): only while
 * actually playing an untrimmed queue, with the manual length
 * rule-checked against both tracks. False = cut instantly.
 */
internal fun PlaybackService.tryManualCrossfadeTo(targetIndex: Int): Boolean {
    if (playerTrimmed || !player.isPlaying) return false
    val control = ControlBus.settings.value.sanitized()
    val current = queueManager.current ?: return false
    val target = queueManager.queue.getOrNull(targetIndex) ?: return false
    val lengthMs = CrossfadeChoice.manualFadeMs(
        manualEnabled = control.manualCrossfadeEnabled,
        manualMs = control.manualCrossfadeMs,
        currentDurationMs = current.durationMs,
        nextDurationMs = target.durationMs,
    )
    if (lengthMs <= 0L) return false
    return crossfader?.tryManualSkip(targetIndex, lengthMs) == true
}

internal fun PlaybackService.nextInternal() {
    pauseBetweenJob?.cancel()
    val recover = needsPrepare() ||
        player.playbackState == Player.STATE_ENDED
    // Pause-between-tracks trim: the player holds one track, so
    // next is an explicit pick of the following queue index.
    if (playerTrimmed && !queueManager.suspended &&
        sleepState?.stopAtCurrentTrackEnd != true
    ) {
        val target = PauseBetweenLogic.nextIndexAfterEnd(
            currentIndex = queueManager.currentIndex,
            queueSize = queueManager.queue.size,
            repeat = if (queueManager.repeat == RepeatMode.ONE) {
                RepeatMode.ALL
            } else {
                queueManager.repeat
            },
        )
        if (target != null && target != queueManager.currentIndex) {
            seekToIndex(target)
        } else if (recover) {
            interruptFadeForSeek()
            player.seekTo(0L)
            player.prepare()
        }
        return
    }
    if (!recover && player.hasNextMediaItem() &&
        tryManualCrossfadeTo(player.nextMediaItemIndex)
    ) {
        return
    }
    when {
        player.hasNextMediaItem() -> player.seekToNextMediaItem()
        queueManager.repeat == RepeatMode.ALL &&
            queueManager.queue.isNotEmpty() -> {
            player.seekTo(0, 0L)
            player.play()
        }
        recover && queueManager.queue.isNotEmpty() -> {
            // Same-item seek: no transition fires to cancel a fade.
            interruptFadeForSeek()
            player.seekTo(queueManager.currentIndex.coerceAtLeast(0), 0L)
        }
        else -> return
    }
    if (recover) player.prepare()
}

internal fun PlaybackService.previous() {
    markRewriteUserMoved()
    if (queueManager.isEmpty) {
        restoreQueue {
            previousInternal()
            play()
        }
        return
    }
    previousInternal()
}

internal fun PlaybackService.previousInternal() {
    pauseBetweenJob?.cancel()
    val recover = needsPrepare() ||
        player.playbackState == Player.STATE_ENDED
    // Classic behaviour: restart the track unless we are near
    // its start; the threshold is a setting now (audit item 12).
    val thresholdSeconds = ControlBus.settings.value.sanitized()
        .previousRestartThresholdSeconds
    when {
        PreviousLogic.shouldRestart(player.currentPosition, thresholdSeconds) &&
            !recover -> {
            interruptFadeForSeek()
            player.seekTo(0L)
        }
        playerTrimmed -> {
            // Explicit pick of the previous track; suspension stays on.
            val target = queueManager.currentIndex - 1
            if (target >= 0) {
                seekToIndex(target)
            } else {
                interruptFadeForSeek()
                player.seekTo(0L)
            }
        }
        player.hasPreviousMediaItem() -> {
            if (recover || !tryManualCrossfadeTo(player.previousMediaItemIndex)) {
                player.seekToPreviousMediaItem()
            }
        }
        else -> {
            interruptFadeForSeek()
            player.seekTo(queueManager.currentIndex.coerceAtLeast(0), 0L)
        }
    }
    if (recover) player.prepare()
}

/**
 * The previous track itself (button PREVIOUS), never a restart.
 * While paused it stays paused, like [next]; the trimmed explicit
 * pick plays, matching [previousInternal]'s trimmed branch.
 */
internal fun PlaybackService.previousTrack() {
    markRewriteUserMoved()
    if (queueManager.isEmpty) {
        restoreQueue {
            previousTrackInternal()
            play()
        }
        return
    }
    previousTrackInternal()
}

internal fun PlaybackService.previousTrackInternal() {
    pauseBetweenJob?.cancel()
    val recover = needsPrepare() ||
        player.playbackState == Player.STATE_ENDED
    when {
        playerTrimmed -> {
            val target = queueManager.currentIndex - 1
            if (target >= 0) {
                seekToIndex(target)
            } else {
                interruptFadeForSeek()
                player.seekTo(0L)
            }
        }
        player.hasPreviousMediaItem() -> {
            if (recover || !tryManualCrossfadeTo(player.previousMediaItemIndex)) {
                player.seekToPreviousMediaItem()
            }
        }
        else -> {
            interruptFadeForSeek()
            player.seekTo(queueManager.currentIndex.coerceAtLeast(0), 0L)
        }
    }
    if (recover) player.prepare()
}

internal fun PlaybackService.seekTo(positionMs: Long) {
    markRewriteUserMoved()
    if (deferUntilRestored {
            if (queueManager.queue.isNotEmpty()) seekTo(positionMs)
        }
    ) return
    interruptFadeForSeek()
    val recover = needsPrepare()
    player.seekTo(positionMs.coerceAtLeast(0L))
    if (recover) player.prepare()
    publishState()
    notifySurfaces(PlaybackBus.state.value, force = true)
    // Meta row only: a seek must not rewrite the whole persisted queue.
    persistQueueMeta()
}

internal fun PlaybackService.seekToIndex(index: Int) {
    markRewriteUserMoved()
    if (deferUntilRestored(playback = true) { seekToIndex(index) }) return
    if (index !in queueManager.queue.indices) return
    consecutiveErrorSkips = 0
    if (playerTrimmed) {
        // Explicit pick while suspended/sleep-stopped: play that track,
        // still trimmed so the queue is not consumed afterwards.
        queueManager.seekToIndex(index)
        loadQueueIntoPlayer(index, 0L, playWhenReady = true)
    } else {
        val recover = needsPrepare()
        player.seekTo(index, 0L)
        if (recover) player.prepare()
        // Through play() so picking a track from a faded pause
        // fades in instead of starting stuck silent at gain 0.
        play()
        maybeArmSleepTimerFromSettings()
    }
}

/** W7: suspend/resume the queue (audit §3-8). Persisted with the queue. */
internal fun PlaybackService.setQueueSuspended(suspended: Boolean) {
    if (deferUntilRestored { setQueueSuspended(suspended) }) return
    if (queueManager.suspended == suspended) return
    queueManager.setSuspended(suspended)
    if (suspended) crossfader?.stop()
    refreshPlayerTrim()
    publishState()
    persistQueue()
}

internal fun PlaybackService.setShuffle(enabled: Boolean) {
    if (deferUntilRestored { setShuffle(enabled) }) return
    if (enabled == queueManager.shuffle) return
    val position = player.currentPosition
    // playWhenReady: reshuffling while buffering must not pause playback.
    val wasPlaying = player.playWhenReady
    queueManager.setShuffle(enabled)
    loadQueueIntoPlayer(queueManager.currentIndex, position, playWhenReady = wasPlaying)
    // Explicit: player events may not republish (empty/single
    // queue, early-return reload), and the shuffle icon must
    // flip immediately either way.
    publishState()
    persistQueueMeta()
}

internal fun PlaybackService.setSmartShuffle(enabled: Boolean) {
    if (deferUntilRestored { setSmartShuffle(enabled) }) return
    // Smart-on with shuffle off must still act (it enables
    // shuffle); only a true no-op returns early.
    if (enabled == queueManager.smartShuffle &&
        (!enabled || queueManager.shuffle)
    ) {
        return
    }
    val position = player.currentPosition
    val wasPlaying = player.playWhenReady
    queueManager.setSmartShuffle(enabled)
    // Re-spreading changed the tail order: mirror it into the player.
    if (queueManager.shuffle && queueManager.queue.isNotEmpty()) {
        loadQueueIntoPlayer(queueManager.currentIndex, position, playWhenReady = wasPlaying)
        publishState()
        persistQueueMeta()
    } else {
        publishState()
        persistQueueMeta()
    }
}

internal fun PlaybackService.setRepeat(mode: RepeatMode) {
    if (deferUntilRestored { setRepeat(mode) }) return
    queueManager.repeat = mode
    refreshPlayerTrim()
    publishState()
    persistQueueMeta()
    // The notification repeat icon is state-aware; setShuffle
    // reloads the queue (player events rebuild it), repeat does
    // not touch the player playlist the same way.
    runCatching { triggerNotificationUpdate() }
        .onFailure { Log.e(PlaybackService.TAG, "Notification update failed", it) }
}

internal fun PlaybackService.setSleepTimer(minutes: Int) {
    val safeMinutes = minutes.coerceIn(0, 24 * 60)
    setSleepTimerPlan(
        if (safeMinutes > 0) {
            SleepTimerPlan(SleepEvent.ELAPSED, minutes = safeMinutes)
        } else {
            null
        },
    )
}

/**
 * W7 sleep timer (audit §4-4): elapsed, clock time, end of track N, end
 * of queue, with optional wait-for-track-finish. Track events trim the
 * player playlist at the last allowed track so playback stops there
 * even with repeat-all/one on (the timer wins over repeat).
 */
internal fun PlaybackService.setSleepTimerPlan(plan: SleepTimerPlan?) {
    // Cold: arm against the restored queue size/index, not empty.
    if (deferUntilRestored { setSleepTimerPlan(plan) }) return
    // A plan set through here is the user's manual choice; the
    // setting-armed path re-marks its own timer afterwards.
    sleepTimerFromSettings = false
    sleepJob?.cancel()
    sleepJob = null
    sleepState = plan?.let {
        SleepTimerLogic.arm(
            plan = it,
            nowMs = System.currentTimeMillis(),
            zone = ZoneId.systemDefault(),
            queueSize = queueManager.queue.size,
            currentIndex = queueManager.currentIndex,
        )
    }
    val endsAt = sleepState?.endsAtMs
    if (endsAt != null) {
        val waitMs = (endsAt - System.currentTimeMillis()).coerceAtLeast(1_000L)
        sleepJob = scope.launch {
            delay(waitMs)
            onSleepTimeFired()
        }
    }
    if (sleepState?.stopAtCurrentTrackEnd == true) crossfader?.stop()
    refreshPlayerTrim()
    publishState()
}

internal fun PlaybackService.onSleepTimeFired() {
    val state = sleepState ?: return
    val next = SleepTimerLogic.onTimeFired(state, player.isPlaying)
    sleepState = next
    sleepJob = null
    if (next == null) {
        pause()
    } else {
        // Waiting for the track to finish: trim so it cannot advance.
        crossfader?.stop()
        refreshPlayerTrim()
    }
    publishState()
}

/** A-B part repeat cycle: set A -> set B -> clear (audit W3). */
internal fun PlaybackService.cycleAbRepeat() {
    if (deferUntilRestored { cycleAbRepeat() }) return
    val next = nextAbRepeat(
        current = AbRepeatState(abRepeatStartMs, abRepeatEndMs),
        positionMs = player.currentPosition,
        durationMs = player.duration.takeIf { it > 0 }
            ?: queueManager.current?.durationMs ?: 0L,
    )
    abRepeatStartMs = next.startMs
    abRepeatEndMs = next.endMs
    publishState()
}

internal fun PlaybackService.stopPlayback() {
    // A stop cancels a pending unmute-resume: raising the volume
    // later must not resurrect stopped playback (audit item 13).
    wasPlayingBeforeMute = false
    pauseBetweenJob?.cancel()
    reconnectJob?.cancel()
    reconnecting = false
    // A stop during restore cancels the play intent and autoplay
    // like pause, and the queue lands stopped (see restoreQueue).
    restoreGate.suppressAutoplay(stop = true)
    val fadeMs = playPauseFadeMs()
    if (fadeMs > 0 && player.isPlaying &&
        !(pendingFadeEndAction == FadeEndAction.STOP &&
            fadeJob?.isActive == true)
    ) {
        // Ramp to silence first; completeFadeEndAction stops and
        // suppresses the idle notification when the ramp lands.
        pendingFadeIn = false
        startFadeRamp(
            targetGain = 0f,
            fullDurationMs = fadeMs,
            endAction = FadeEndAction.STOP,
        )
    } else if (pendingFadeEndAction != FadeEndAction.STOP) {
        cancelFadeRamp(restoreGain = 1f)
        pendingFadeIn = false
        player.stop()
        // STOP must dismiss the notification: with the idle mode at
        // ALWAYS Media3 would repost it for the stopped (STATE_IDLE,
        // queue kept) player. NEVER only affects the idle state — a
        // later pause still shows — and play()/loadQueueIntoPlayer
        // restore ALWAYS.
        setIdleNotificationSuppressed(true)
        publishState()
    }
    persistQueueMeta()
}

// Phase 5 extended control commands --------------------------------------

internal fun PlaybackService.seekForward() {
    if (deferUntilRestored { seekForward() }) return
    val step = ControlBus.settings.value.sanitized().seekStepSeconds * 1_000L
    val duration = player.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
    seekTo((player.currentPosition + step).coerceAtMost(duration))
}

internal fun PlaybackService.seekBackward() {
    if (deferUntilRestored { seekBackward() }) return
    val step = ControlBus.settings.value.sanitized().seekStepSeconds * 1_000L
    seekTo((player.currentPosition - step).coerceAtLeast(0L))
}

internal fun PlaybackService.toggleShuffle() {
    if (deferUntilRestored { toggleShuffle() }) return
    setShuffle(!queueManager.shuffle)
}

internal fun PlaybackService.cycleRepeat() {
    if (deferUntilRestored { cycleRepeat() }) return
    setRepeat(
        when (queueManager.repeat) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        },
    )
}

/** First track of the next different album in the queue. */
internal fun PlaybackService.nextAlbum() {
    if (deferUntilRestored(playback = true) { nextAlbum() }) return
    if (queueManager.suspended) return
    val queue = queueManager.queue
    val current = queueManager.current ?: return
    val index = (queueManager.currentIndex + 1 until queue.size)
        .firstOrNull { queue[it].album != current.album || queue[it].albumArtist != current.albumArtist }
        ?: return
    seekToIndex(index)
}

/** First track of the previous different album in the queue. */
internal fun PlaybackService.previousAlbum() {
    if (deferUntilRestored(playback = true) { previousAlbum() }) return
    val queue = queueManager.queue
    val current = queueManager.current ?: return
    var index = queueManager.currentIndex - 1
    // Skip the rest of the current album backwards.
    while (index >= 0 && queue[index].album == current.album &&
        queue[index].albumArtist == current.albumArtist
    ) {
        index--
    }
    if (index < 0) return
    val album = queue[index].album
    val artist = queue[index].albumArtist
    while (index > 0 && queue[index - 1].album == album &&
        queue[index - 1].albumArtist == artist
    ) {
        index--
    }
    seekToIndex(index)
}

/** Favorite state of [track], honouring remote-surface toggles. */
internal fun PlaybackService.favoriteOf(track: Track?): Boolean =
    track?.let { favoriteOverrides[it.id] ?: it.isFavorite } ?: false

internal fun PlaybackService.currentFavorite(): Boolean = favoriteOf(queueManager.current)

internal fun PlaybackService.toggleFavoriteCurrent() {
    if (deferUntilRestored { toggleFavoriteCurrent() }) return
    val track = queueManager.current ?: return
    scope.launch {
        runCatching {
            val fresh = repository.trackById(track.id) ?: track
            val newFavorite = !fresh.isFavorite
            repository.setFavorite(track.id, newFavorite)
            favoriteOverrides[track.id] = newFavorite
            queueManager.updateFavorite(track.id, newFavorite)
            // Flip the notification heart and tell widget surfaces.
            publishState()
            runCatching { triggerNotificationUpdate() }
                .onFailure { Log.e(PlaybackService.TAG, "Notification update failed", it) }
        }.onFailure { Log.e(PlaybackService.TAG, "Favorite toggle failed", it) }
    }
}

/**
 * Refresh queued copies after a rating was persisted elsewhere (UI
 * picker/menu), and point the live media item's user rating at the new
 * value so session controllers see it too.
 */
/**
 * Analyzed ReplayGain landed for [trackId] (already persisted by
 * the app observer): refresh queued copies and, when it is the
 * playing track, apply the gain now instead of at the next queue
 * load. Tag gains are never overwritten (QueueManager guards).
 */
internal fun PlaybackService.applyAnalyzedReplayGain(trackId: Long, gainDb: Float, peak: Float) {
    if (!gainDb.isFinite() || !peak.isFinite()) return
    queueManager.updateReplayGain(
        trackId,
        gainDb.coerceIn(-24f, 15f),
        peak.coerceIn(0f, 4f),
    )
    if (queueManager.current?.id == trackId) applyReplayGain()
    publishState()
}

internal fun PlaybackService.applyRatingToQueue(trackId: Long, rating: Int) {
    queueManager.updateRating(trackId, rating)
    if (queueManager.current?.id == trackId) {
        updateCurrentUserRating(rating)
    }
    publishState()
}

/**
 * Favorite persisted elsewhere (now-playing heart / library /
 * gesture): refresh the override, every queued copy (so the
 * published state's currentTrack — heart, overflow menu, widget —
 * flips immediately) and the notification heart.
 */
internal fun PlaybackService.applyFavoriteToQueue(trackId: Long, favorite: Boolean) {
    favoriteOverrides[trackId] = favorite
    queueManager.updateFavorite(trackId, favorite)
    publishState()
    runCatching { triggerNotificationUpdate() }
        .onFailure { Log.e(PlaybackService.TAG, "Notification update failed", it) }
}

/**
 * Tag edit persisted elsewhere (FileInfo): refresh every queued
 * copy and the live media items' metadata in place. Metadata-only
 * replaceMediaItem (same pattern as rating/artwork updates) —
 * playback position, queue index and play/pause are untouched.
 * publishState then carries the new values to now-playing, mini,
 * queue rows and the widget signature; the notification is
 * re-triggered for the session metadata.
 */
internal fun PlaybackService.applyMetadataToQueue(updated: Track) {
    queueManager.updateMetadata(updated)
    if (isPlayerInitialized()) {
        runCatching {
            for (index in 0 until player.mediaItemCount) {
                val item = player.getMediaItemAt(index)
                if (item.mediaId != updated.id.toString()) continue
                player.replaceMediaItem(
                    index,
                    item.buildUpon()
                        .setMediaMetadata(
                            item.mediaMetadata.buildUpon()
                                .setTitle(updated.title)
                                .setArtist(updated.artistDisplay)
                                .setAlbumTitle(updated.album)
                                .setAlbumArtist(updated.albumArtist)
                                .setArtworkUri(
                                    cachedArtworkFile(updated.uri)
                                        ?.let { Uri.fromFile(it) }
                                        ?: updated.artworkUri
                                            ?.let { Uri.parse(it) },
                                )
                                .build(),
                        )
                        .build(),
                )
            }
        }.onFailure {
            Log.e(PlaybackService.TAG, "Metadata media item update failed", it)
        }
    }
    publishState()
    runCatching { triggerNotificationUpdate() }
        .onFailure { Log.e(PlaybackService.TAG, "Notification update failed", it) }
    persistQueueMeta()
}

/** See PlaybackController.onTrackFileRewriteStarted. */
internal fun PlaybackService.onTrackFileRewriteStarted(trackId: Long) {
    if (queueManager.current?.id != trackId) return
    if (!isPlayerInitialized()) return
    // One rewrite guard at a time: a second concurrent rewrite is
    // rejected (its finish is ignored by track id) instead of
    // overwriting the first capture and restoring over it.
    if (rewriteGuard != null) {
        Log.w(PlaybackService.TAG, "Rewrite already in flight; ignoring second start")
        return
    }
    rewriteGuard = RewriteGuard(
        trackId = trackId,
        capturedQueueIndex = queueManager.currentIndex,
        capturedPositionMs = player.currentPosition.coerceAtLeast(0L),
        wasPlaying = player.playWhenReady,
        startedAtElapsedMs = android.os.SystemClock.elapsedRealtime(),
        queueGeneration = queueGeneration,
    )
}

/**
 * Rewrite attempt ended. When bytes were rewritten (tag size may
 * have shifted every audio offset) or the player errored on the
 * truncated file, reopen the same item at the live/captured
 * position with the captured play/pause intent — the reference player edits the
 * playing file without stopping; this is the closest Android
 * equivalent (a brief rebuffer, no skip, no position loss). When
 * nothing was written and nothing errored, playback is untouched.
 */
internal fun PlaybackService.onTrackFileRewriteFinished(trackId: Long, fileRewritten: Boolean) {
    val guard = rewriteGuard ?: return
    if (guard.trackId != trackId) return
    // The user moved on during the edit (skip/seek/pick, a fresh
    // queue, or the track ended naturally): restoring the captured
    // track/position would yank playback back over their choice.
    // NOTE: a transient player-index reset is neither of these —
    // no explicit move and no queue reload happened — so that
    // case still restores from the capture below.
    if (guard.userMoved || guard.queueGeneration != queueGeneration) {
        rewriteGuard = null
        publishState()
        return
    }
    // The guard stays set through the restore so publishState
    // cannot sync the queue to a transient player index.
    if (!fileRewritten && !guard.errored) {
        rewriteGuard = null
        return
    }
    if (!isPlayerInitialized()) {
        rewriteGuard = null
        return
    }
    val plan = rewriteRestorePlan(
        capturedQueueIndex = guard.capturedQueueIndex,
        queueSize = queueManager.queue.size,
        playerTrimmed = playerTrimmed,
        capturedPositionMs = guard.capturedPositionMs,
        elapsedMs = android.os.SystemClock.elapsedRealtime() -
            guard.startedAtElapsedMs,
        wasPlaying = guard.wasPlaying,
        errored = guard.errored,
        livePositionMs = player.currentPosition.coerceAtLeast(0L),
        durationMs = player.duration.coerceAtLeast(0L),
    )
    runCatching {
        interruptFadeForSeek()
        // Replace ONLY the current item in place (same timeline
        // index, queue untouched). A fresh cache key forces a new
        // media source over the rewritten bytes; replacing with an
        // equal item could keep the extractor's stale offset map.
        // Media3 cannot keep decoding the old byte offsets after
        // the tag size shifted them, so this reopen (a brief
        // rebuffer at the same position) is the floor — but it must
        // never change track or restart the song.
        val item = player.currentMediaItem
        if (item != null &&
            plan.playerIndex in 0 until player.mediaItemCount
        ) {
            player.replaceMediaItem(
                plan.playerIndex,
                item.buildUpon()
                    .setCustomCacheKey(
                        "navora-rewrite-" + System.nanoTime(),
                    )
                    .build(),
            )
        }
        // Restore the queue index from the capture, not from
        // whatever the player transiently reported mid-rewrite.
        if (queueManager.currentIndex != plan.queueIndex) {
            queueManager.seekToIndex(plan.queueIndex)
        }
        player.seekTo(plan.playerIndex, plan.positionMs)
        if (needsPrepare() || guard.errored) player.prepare()
        player.playWhenReady = plan.playWhenReady
        if (plan.playWhenReady) player.play() else player.pause()
    }.onFailure { Log.e(PlaybackService.TAG, "Rewrite playback restore failed", it) }
    rewriteGuard = null
    publishState()
    persistQueueMeta()
}

internal fun PlaybackService.updateCurrentUserRating(rating: Int) {
    runCatching {
        val index = player.currentMediaItemIndex
        val item = player.currentMediaItem
        if (item != null && index in 0 until player.mediaItemCount) {
            player.replaceMediaItem(
                index,
                item.buildUpon()
                    .setMediaMetadata(
                        item.mediaMetadata.buildUpon()
                            .setUserRating(userRatingOf(rating))
                            .build(),
                    )
                    .build(),
            )
        }
    }.onFailure { Log.e(PlaybackService.TAG, "User rating metadata update failed", it) }
}

/**
 * Media-session rating (docs/RATING-fa.md): star/percentage ratings go
 * to the database rating, heart toggles favorites exactly as the reference player's
 * session handler does. [mediaId] null means the current track.
 */
internal fun PlaybackService.handleSessionRating(
    mediaId: String?,
    rating: Rating,
): ListenableFuture<SessionResult> {
    val action = sessionRatingAction(rating)
    if (action is SessionRatingAction.Unsupported) {
        return Futures.immediateFuture(
            SessionResult(SessionError.ERROR_NOT_SUPPORTED),
        )
    }
    val trackId = mediaId?.let { trackIdFromMediaId(it) }
        ?: queueManager.current?.id
        ?: return Futures.immediateFuture(
            SessionResult(SessionError.ERROR_BAD_VALUE),
        )
    return future {
        when (action) {
            is SessionRatingAction.SetStars -> {
                repository.setRating(trackId, action.stars)
                applyRatingToQueue(trackId, action.stars)
            }
            is SessionRatingAction.SetFavorite -> {
                repository.setFavorite(trackId, action.favorite)
                favoriteOverrides[trackId] = action.favorite
                publishState()
                runCatching { triggerNotificationUpdate() }
                    .onFailure {
                        Log.e(PlaybackService.TAG, "Notification update failed", it)
                    }
            }
            SessionRatingAction.Unsupported -> Unit
        }
        SessionResult(SessionResult.RESULT_SUCCESS)
    }
}

/**
 * Bookmark the current track at the current position, from a
 * remote surface (custom session command / Auto button / widget
 * command). Same repository call the gesture bookmark uses.
 */
internal fun PlaybackService.addBookmarkCurrent() {
    if (deferUntilRestored { addBookmarkCurrent() }) return
    val track = queueManager.current ?: return
    val position = if (isPlayerInitialized()) {
        player.currentPosition.coerceAtLeast(0L)
    } else {
        0L
    }
    scope.launch {
        runCatching { repository.addBookmark(track.id, position) }
            .onFailure { Log.e(PlaybackService.TAG, "Remote bookmark failed", it) }
    }
}

internal fun PlaybackService.stopAndClear() {
    flushItemStats(completed = false)
    saveAutoBookmark(force = true)
    clearQueue()
    publishState()
}

/**
 * Execute a selectable button action (headset presses; the volume
 * double-press in the activity mirrors this through the controller).
 * Every action goes through the same paths as the UI/remote
 * commands, so fade, seek step and favorite persistence all apply.
 * PREVIOUS is the previous track itself, not restart-if-deep.
 */
internal fun PlaybackService.executeButtonAction(action: ButtonAction) {
    runCatching {
        when (action) {
            ButtonAction.NONE -> Unit
            ButtonAction.PLAY_PAUSE -> togglePlayPause()
            ButtonAction.NEXT -> next()
            ButtonAction.PREVIOUS -> previousTrack()
            ButtonAction.SEEK_FORWARD -> seekForward()
            ButtonAction.SEEK_BACK -> seekBackward()
            ButtonAction.STOP -> stopPlayback()
            ButtonAction.FAVORITE -> toggleFavoriteCurrent()
        }
    }.onFailure { Log.e(PlaybackService.TAG, "Button action $action failed", it) }
}

/**
 * Single entry point for every remote surface's command. [onSettled]
 * runs once the command has actually been applied — after the restore
 * when the queue had to be restored first (widget FGS handover).
 */
internal fun PlaybackService.runCommand(command: ControlCommand, onSettled: (() -> Unit)? = null) {
    runCatching {
        when (command) {
            ControlCommand.PLAY -> play()
            ControlCommand.PAUSE -> pause()
            ControlCommand.TOGGLE -> togglePlayPause()
            ControlCommand.NEXT -> next()
            ControlCommand.PREVIOUS -> previous()
            ControlCommand.STOP -> stopPlayback()
            ControlCommand.STOP_AND_CLEAR -> stopAndClear()
            ControlCommand.SEEK_FORWARD -> seekForward()
            ControlCommand.SEEK_BACKWARD -> seekBackward()
            ControlCommand.TOGGLE_SHUFFLE -> toggleShuffle()
            ControlCommand.CYCLE_REPEAT -> cycleRepeat()
            ControlCommand.NEXT_ALBUM -> nextAlbum()
            ControlCommand.PREVIOUS_ALBUM -> previousAlbum()
            ControlCommand.TOGGLE_FAVORITE -> toggleFavoriteCurrent()
            ControlCommand.ADD_BOOKMARK -> addBookmarkCurrent()
        }
    }.onFailure { Log.e(PlaybackService.TAG, "Control command $command failed", it) }
    if (onSettled != null) {
        // Commands deferred behind a restore (play/next, and now
        // shuffle/repeat/favorite/seek too) settle when it lands,
        // so the widget foreground handover sees the applied
        // state. Pause/stop/clear apply immediately and settle
        // now; the restore landing re-applies their suppression.
        val settleNow = command == ControlCommand.PAUSE ||
            command == ControlCommand.STOP ||
            command == ControlCommand.STOP_AND_CLEAR ||
            !restoreGate.deferSettled(onSettled)
        if (settleNow) onSettled()
    }
}

// Internals -----------------------------------------------------------------

/**
 * True when the player must hold only the current track (see
 * [playerTrimmed]): suspended queue, sleep-stop, or
 * pause-between-tracks — the silence between tracks is inserted
 * by holding the advance in the service, so the player must not
 * auto-advance on its own. While pause-between is on, gapless
 * joins and automatic crossfade do not apply (no next item is
 * loaded); that is the honest trade for the silence.
 */
internal fun PlaybackService.wantsTrim(): Boolean =
    queueManager.queue.isNotEmpty() &&
        (queueManager.suspended ||
            sleepState?.stopAtCurrentTrackEnd == true ||
            ControlBus.settings.value.sanitized().pauseBetweenTracksMs > 0)

internal fun PlaybackService.playerRepeatMode(): Int = when {
    // Sleep-stop wins over every repeat mode; a trimmed repeat-all would
    // loop the single held track instead of stopping at its end.
    sleepState?.stopAtCurrentTrackEnd == true -> Player.REPEAT_MODE_OFF
    // Pause-between-tracks: the service replays/advances after
    // the silence, including repeat-one; the player itself must
    // reach ENDED instead of looping the held track instantly.
    ControlBus.settings.value.sanitized().pauseBetweenTracksMs > 0 ->
        Player.REPEAT_MODE_OFF
    playerTrimmed && queueManager.repeat == RepeatMode.ALL ->
        Player.REPEAT_MODE_OFF
    else -> when (queueManager.repeat) {
        RepeatMode.OFF -> Player.REPEAT_MODE_OFF
        RepeatMode.ALL -> Player.REPEAT_MODE_ALL
        RepeatMode.ONE -> Player.REPEAT_MODE_ONE
    }
}

/**
 * Reconcile the player playlist with [wantsTrim]: reload trimmed (only
 * the current track) or full (whole queue) when the trim state flips,
 * preserving position and play state. No-op reload otherwise.
 */
internal fun PlaybackService.refreshPlayerTrim() {
    if (!isPlayerInitialized()) return
    val want = wantsTrim()
    if (want == playerTrimmed) {
        player.repeatMode = playerRepeatMode()
        return
    }
    val position = if (player.playbackState == Player.STATE_ENDED) {
        0L
    } else {
        player.currentPosition.coerceAtLeast(0L)
    }
    loadQueueIntoPlayer(
        startIndex = queueManager.currentIndex.coerceAtLeast(0),
        startPositionMs = position,
        playWhenReady = player.playWhenReady &&
            player.playbackState != Player.STATE_ENDED,
    )
}

/**
 * Pause-between-tracks advance: the trimmed player reached
 * ENDED; after the configured silence, load the next track (or
 * replay/wrap per repeat) and play. Any pause/stop/skip cancels
 * the pending advance. Sleep track-counting is applied here
 * because the trimmed load fires no AUTO transition.
 */
internal fun PlaybackService.maybeAdvanceAfterPauseBetween() {
    val pauseMs = ControlBus.settings.value.sanitized().pauseBetweenTracksMs
    if (pauseMs <= 0 || !playerTrimmed) return
    if (!player.playWhenReady || queueManager.suspended) return
    if (sleepState?.stopAtCurrentTrackEnd == true) return
    val target = PauseBetweenLogic.nextIndexAfterEnd(
        currentIndex = queueManager.currentIndex,
        queueSize = queueManager.queue.size,
        repeat = queueManager.repeat,
    ) ?: return
    pauseBetweenJob?.cancel()
    pauseBetweenJob = scope.launch {
        delay(pauseMs.toLong())
        if (!isPlayerInitialized() || !player.playWhenReady) return@launch
        if (queueManager.suspended ||
            sleepState?.stopAtCurrentTrackEnd == true
        ) {
            return@launch
        }
        // A natural advance consumes one sleep-timer track.
        val sleep = sleepState
        if (sleep != null) {
            sleepState = SleepTimerLogic.onTrackAdvanced(
                sleep,
                queueSize = queueManager.queue.size,
                currentIndex = target,
            )
        }
        queueManager.seekToIndex(target)
        loadQueueIntoPlayer(target, 0L, playWhenReady = true)
    }
}

