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


/** Queue operations, play/pause fade and transport entry points. Extracted from PlaybackService; behavior unchanged. */
internal fun PlaybackService.playQueue(
    tracks: List<Track>,
    startIndex: Int,
    startPositionMs: Long,
    shuffle: Boolean = false,
) {
    flushItemStats(completed = false)
    resetItemStats()
    consecutiveErrorSkips = 0
    // A fresh queue supersedes any in-flight restore: its load and
    // deferred actions must not yank this queue when they land.
    restoreGate.supersede()
    restoreSettled = true
    // Original order is preserved inside QueueManager even when the
    // queue starts shuffled, so unshuffling restores it.
    queueManager.setQueue(tracks, startIndex, shuffle)
    queueManager.repeat = _state.value.repeat
    loadQueueIntoPlayer(
        startIndex = queueManager.currentIndex.coerceAtLeast(0),
        startPositionMs = startPositionMs,
        playWhenReady = true,
    )
}

internal fun PlaybackService.playNext(track: Track) {
    val wasEmpty = queueManager.isEmpty
    if (wasEmpty) restoreGate.supersede()
    queueManager.playNext(track)
    if (wasEmpty) {
        loadQueueIntoPlayer(0, 0L, playWhenReady = true)
    } else {
        if (!playerTrimmed) player.addMediaItem(
            (queueManager.currentIndex + 1).coerceIn(0, player.mediaItemCount),
            track.toMediaItem(this),
        )
        publishState()
        persistQueue()
    }
}

internal fun PlaybackService.addToQueue(track: Track) {
    val wasEmpty = queueManager.isEmpty
    if (wasEmpty) restoreGate.supersede()
    queueManager.addToQueue(track)
    if (wasEmpty) {
        loadQueueIntoPlayer(0, 0L, playWhenReady = false)
    } else {
        if (!playerTrimmed) player.addMediaItem(track.toMediaItem(this))
        publishState()
        persistQueue()
    }
}

internal fun PlaybackService.addToQueueBeginning(tracks: List<Track>) {
    if (tracks.isEmpty()) return
    val wasEmpty = queueManager.isEmpty
    if (wasEmpty) restoreGate.supersede()
    markRewriteUserMoved()
    queueManager.addToQueueBeginning(tracks)
    if (wasEmpty) {
        loadQueueIntoPlayer(0, 0L, playWhenReady = false)
    } else {
        if (!playerTrimmed) player.addMediaItems(0, tracks.map { it.toMediaItem(this) })
        publishState()
        persistQueue()
    }
}

internal fun PlaybackService.addAllToQueue(tracks: List<Track>) {
    if (tracks.isEmpty()) return
    val wasEmpty = queueManager.isEmpty
    if (wasEmpty) restoreGate.supersede()
    queueManager.addAllToQueue(tracks)
    if (wasEmpty) {
        loadQueueIntoPlayer(0, 0L, playWhenReady = false)
    } else {
        if (!playerTrimmed) player.addMediaItems(tracks.map { it.toMediaItem(this) })
        publishState()
        persistQueue()
    }
}

internal fun PlaybackService.playNextAll(tracks: List<Track>) {
    if (tracks.isEmpty()) return
    val wasEmpty = queueManager.isEmpty
    if (wasEmpty) restoreGate.supersede()
    queueManager.playNextAll(tracks)
    if (wasEmpty) {
        loadQueueIntoPlayer(0, 0L, playWhenReady = true)
    } else {
        if (!playerTrimmed) player.addMediaItems(
            (queueManager.currentIndex + 1).coerceIn(0, player.mediaItemCount),
            tracks.map { it.toMediaItem(this) },
        )
        publishState()
        persistQueue()
    }
}

internal fun PlaybackService.removeFromQueue(index: Int) {
    if (index !in queueManager.queue.indices) return
    if (index <= queueManager.currentIndex) markRewriteUserMoved()
    val removingCurrent = index == queueManager.currentIndex
    val wasPlaying = player.playWhenReady
    queueManager.removeAt(index)
    if (queueManager.isEmpty) {
        cancelFadeRamp(restoreGain = 1f)
        pendingFadeIn = false
        player.stop()
        player.clearMediaItems()
        playerTrimmed = false
    } else if (playerTrimmed) {
        // The player only holds the current track; reload it if it changed.
        if (removingCurrent) {
            loadQueueIntoPlayer(queueManager.currentIndex, 0L, wasPlaying)
            return
        }
    } else {
        if (index in 0 until player.mediaItemCount) player.removeMediaItem(index)
        if (removingCurrent) {
            player.seekTo(queueManager.currentIndex, 0L)
        }
    }
    publishState()
    persistQueue()
}

internal fun PlaybackService.moveInQueue(fromIndex: Int, toIndex: Int) {
    // A stale UI index must not reach the player: Media3 throws on
    // out-of-range moves.
    if (fromIndex !in queueManager.queue.indices ||
        toIndex !in queueManager.queue.indices
    ) return
    if (!playerTrimmed &&
        (fromIndex !in 0 until player.mediaItemCount ||
            toIndex !in 0 until player.mediaItemCount)
    ) return
    markRewriteUserMoved()
    queueManager.move(fromIndex, toIndex)
    if (!playerTrimmed) player.moveMediaItem(fromIndex, toIndex)
    publishState()
    persistQueue()
}

internal fun PlaybackService.clearQueue() {
    // Clearing during a restore must not be resurrected by it.
    restoreGate.supersede()
    restoreSettled = true
    queueGeneration++
    queuePersistHealPending = false
    wasPlayingBeforeMute = false
    pauseBetweenJob?.cancel()
    persistJob?.cancel()
    queueManager.clear()
    // No queue: a track-event sleep timer has nothing to wait for.
    if (sleepState?.plan?.event == SleepEvent.END_OF_TRACKS ||
        sleepState?.plan?.event == SleepEvent.END_OF_QUEUE
    ) {
        sleepJob?.cancel()
        sleepJob = null
        sleepState = null
    }
    playerTrimmed = false
    cancelFadeRamp(restoreGain = 1f)
    pendingFadeIn = false
    player.stop()
    player.clearMediaItems()
    // Empty timeline: Media3 removes the notification on update.
    // Trigger explicitly so a cleared queue never leaves one behind
    // even if the timeline event is coalesced.
    runCatching { triggerNotificationUpdate() }
        .onFailure { Log.e(PlaybackService.TAG, "Notification update failed", it) }
    publishState()
    pendingClearJob = scope.launch {
        runCatching { repository.clearQueue() }
            .onFailure { Log.e(PlaybackService.TAG, "Clearing persisted queue failed", it) }
    }
}

/** Explicit user move during a file rewrite: finish must not restore. */
internal fun PlaybackService.markRewriteUserMoved() {
    rewriteGuard?.userMoved = true
}

/**
 * Cold command against a still-empty queue: while a restore is in
 * flight, [action] is queued to run on the restored queue (arrival
 * order) instead of acting on the empty manager and being lost.
 * True = deferred, caller returns. Playback actions (next/previous)
 * pass [playback] so a later pause/stop can still cancel them.
 */
internal fun PlaybackService.deferUntilRestored(
    playback: Boolean = false,
    action: () -> Unit,
): Boolean = queueManager.isEmpty && restoreGate.defer(playback, action)

/**
 * True when the player needs prepare() before it can play again: after
 * stop() (STATE_IDLE) or after an error. Plain player.play() there is a
 * silent no-op, which is how "play does nothing after stop/error" felt.
 */
internal fun PlaybackService.needsPrepare(): Boolean =
    player.playbackState == Player.STATE_IDLE || player.playerError != null

internal fun PlaybackService.play() {
    // Undo a previous STOP's idle-notification suppression.
    setIdleNotificationSuppressed(false)
    if (queueManager.isEmpty) {
        // Widget/Tile/Auto resume after process death: restore the
        // persisted queue first, then play it. During an in-flight
        // restore this only records intent (applied when it lands,
        // and it wins over an earlier pause/stop suppression).
        restoreGate.requestPlay()
        restoreQueue()
    } else {
        applyJumpBackIfNeeded()
        val wasEnded = player.playbackState == Player.STATE_ENDED
        if (wasEnded) {
            // Replay the finished item from its start.
            player.seekTo(queueManager.currentIndex.coerceAtLeast(0), 0L)
        }
        if (needsPrepare()) player.prepare()
        val fadeMs = playPauseFadeMs()
        when {
            fadeMs <= 0 -> {
                // Instant: never leave a faded gain behind.
                cancelFadeRamp(restoreGain = 1f)
                pendingFadeIn = false
                player.play()
            }
            // Already fading in (or waiting to): keep that ramp.
            pendingFadeIn ||
                (fadeJob?.isActive == true && fadeTargetGain == 1f) ->
                player.play()
            // Fading out to pause/stop: cancel that intent and ramp
            // back up from the current gain instead of cutting in.
            pendingFadeEndAction != null -> {
                startFadeRamp(targetGain = 1f, fullDurationMs = fadeMs, endAction = null)
                player.play()
            }
            // Fresh start from paused/stopped/ended: begin silent,
            // ramp up once audio is actually playing (not while
            // buffering, or a slow stream would spend the fade in
            // silence). ENDED keeps playWhenReady true, hence wasEnded.
            !player.playWhenReady || wasEnded -> {
                fadeGain = 0f
                applyFadeGain()
                pendingFadeIn = true
                player.play()
                if (player.isPlaying) startPendingFadeIn()
            }
            fadeGain < 1f -> {
                pendingFadeIn = true
                player.play()
                if (player.isPlaying) startPendingFadeIn()
            }
            else -> player.play()
        }
        maybeArmSleepTimerFromSettings()
    }
    if (!muteActionInProgress) wasPlayingBeforeMute = false
}

internal fun PlaybackService.pause() {
    pauseBetweenJob?.cancel()
    reconnectJob?.cancel()
    reconnecting = false
    // A pause during restore cancels the play intent, queued
    // playback actions and the start-action autoplay; deferred
    // state commands (shuffle etc.) still apply when it lands.
    restoreGate.suppressAutoplay(stop = false)
    val fadeMs = playPauseFadeMs()
    when {
        // Already fading out to pause: let that ramp finish.
        pendingFadeEndAction == FadeEndAction.PAUSE &&
            fadeJob?.isActive == true -> Unit
        // Audible right now: ramp to silence first, then pause.
        // Buffering/paused/ended has nothing to fade, so it stays
        // instant (a disconnect pause must never blast the speaker
        // while a ramp runs; becoming-noisy also bypasses this).
        fadeMs > 0 && player.isPlaying -> {
            pendingFadeIn = false
            startFadeRamp(
                targetGain = 0f,
                fullDurationMs = fadeMs,
                endAction = FadeEndAction.PAUSE,
            )
        }
        else -> {
            cancelFadeRamp(restoreGain = 1f)
            pendingFadeIn = false
            player.pause()
        }
    }
    persistQueueMeta()
    // A manual pause while muted cancels a pending unmute-resume.
    if (!muteActionInProgress) wasPlayingBeforeMute = false
}

internal fun PlaybackService.togglePlayPause() {
    // playWhenReady, not isPlaying: toggling while buffering must pause,
    // not "play" again. Mid fade-out the player still reports
    // playWhenReady, but the user's intent is already "pausing", so
    // a toggle there means play (cancel the ramp back up).
    when {
        queueManager.isEmpty && restoreGate.isActive ->
            if (restoreGate.playIntent) {
                restoreGate.suppressAutoplay(stop = false)
            } else {
                restoreGate.requestPlay()
            }
        queueManager.isEmpty -> play()
        pendingFadeEndAction != null -> play()
        player.playWhenReady -> pause()
        else -> play()
    }
}

// Play/pause fade internals -------------------------------------------

internal fun PlaybackService.playPauseFadeMs(): Int =
    ControlBus.settings.value.sanitized().playPauseFadeMs

/** Write fadeGain x crossfadeGain to the player(s), exactly. */
internal fun PlaybackService.applyFadeGain() {
    if (!isPlayerInitialized()) return
    val cf = crossfader
    if (cf != null) {
        cf.refreshVolumes()
    } else {
        player.volume = PlayPauseFade.composeGain(fadeGain, 1f)
    }
}

/**
 * Ramp [fadeGain] to [targetGain]; [fullDurationMs] is the setting
 * for a full 0..1 ramp and the actual duration scales with the
 * distance (reversing a half fade takes half the time). On
 * completion [endAction] (pause/stop) is applied. A zero duration
 * completes synchronously: 0 ms in settings means instant.
 */
internal fun PlaybackService.startFadeRamp(
    targetGain: Float,
    fullDurationMs: Int,
    endAction: FadeEndAction?,
) {
    fadeJob?.cancel()
    fadeJob = null
    pendingFadeEndAction = endAction
    fadeTargetGain = targetGain.coerceIn(0f, 1f)
    val startGain = fadeGain
    val durationMs = PlayPauseFade.rampDurationMs(
        startGain, fadeTargetGain, fullDurationMs,
    )
    if (durationMs <= 0L) {
        fadeGain = fadeTargetGain
        applyFadeGain()
        completeFadeEndAction()
        return
    }
    fadeJob = scope.launch {
        val startedAt = android.os.SystemClock.elapsedRealtime()
        while (isActive) {
            val elapsed = android.os.SystemClock.elapsedRealtime() - startedAt
            fadeGain = PlayPauseFade.gainAt(
                startGain, fadeTargetGain, elapsed, durationMs,
            )
            applyFadeGain()
            if (elapsed >= durationMs) break
            delay(minOf(PlaybackService.FADE_TICK_MS, durationMs - elapsed))
        }
        if (isActive) {
            // Exact endpoint, never a 0.999f leftover.
            fadeGain = fadeTargetGain
            applyFadeGain()
            fadeJob = null
            completeFadeEndAction()
        }
    }
}

/** Apply the pause/stop a finished fade-out was heading for. */
internal fun PlaybackService.completeFadeEndAction() {
    val action = pendingFadeEndAction ?: return
    pendingFadeEndAction = null
    applyingFadeEndAction = true
    try {
        when (action) {
            FadeEndAction.PAUSE -> player.pause()
            FadeEndAction.STOP -> {
                player.stop()
                setIdleNotificationSuppressed(true)
                publishState()
            }
        }
    } finally {
        applyingFadeEndAction = false
    }
    if (action == FadeEndAction.STOP) {
        // Stopped is silent anyway; restore full gain so a later
        // external (session) play can never start stuck silent.
        // A faded pause keeps gain 0 so the next play fades in.
        fadeGain = 1f
        applyFadeGain()
    }
}

/** Cancel any ramp; optionally restore an exact gain. */
internal fun PlaybackService.cancelFadeRamp(restoreGain: Float?) {
    fadeJob?.cancel()
    fadeJob = null
    pendingFadeEndAction = null
    if (restoreGain != null) {
        fadeGain = restoreGain.coerceIn(0f, 1f)
        applyFadeGain()
    }
}

/** Start the fade-in once audio is actually playing. */
internal fun PlaybackService.startPendingFadeIn() {
    if (!pendingFadeIn) return
    pendingFadeIn = false
    val fadeMs = playPauseFadeMs()
    if (fadeMs <= 0) {
        fadeGain = 1f
        applyFadeGain()
    } else {
        startFadeRamp(targetGain = 1f, fullDurationMs = fadeMs, endAction = null)
    }
}

/**
 * A seek/restart command interrupts a fade: fading out means the
 * user wants to hear the new position (cancel the pause/stop and
 * ramp back up); fading in jumps straight to full gain.
 */
internal fun PlaybackService.interruptFadeForSeek() {
    when {
        pendingFadeEndAction != null -> startFadeRamp(
            targetGain = 1f,
            fullDurationMs = playPauseFadeMs(),
            endAction = null,
        )
        pendingFadeIn -> {
            pendingFadeIn = false
            fadeGain = 1f
            applyFadeGain()
        }
        fadeJob?.isActive == true && fadeTargetGain == 1f ->
            cancelFadeRamp(restoreGain = 1f)
    }
}

