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


/** Queue loading, restore, item stats, auto-bookmark, persistence and DSP application. Extracted from PlaybackService; behavior unchanged. */
internal fun PlaybackService.loadQueueIntoPlayer(
    startIndex: Int,
    startPositionMs: Long,
    playWhenReady: Boolean,
    // Restore of the just-loaded persisted queue: the database
    // already holds exactly this queue, so the full delete+insert
    // rewrite is skipped (see restoreQueue for the heal flag).
    skipPersist: Boolean = false,
) {
    queueGeneration++
    pausedAtMs = 0L
    // A freshly loaded queue gets its notification back even if a
    // previous STOP suppressed the idle one.
    setIdleNotificationSuppressed(false)
    // Fade decision for the new queue, captured before the load:
    // a load is a new command, so any ramp in flight is cancelled.
    val wasPlayWhenReady = isPlayerInitialized() && player.playWhenReady
    val wasFadingOut = pendingFadeEndAction != null
    val fadeMs = playPauseFadeMs()
    cancelFadeRamp(restoreGain = null)
    pendingFadeIn = false
    playerTrimmed = wantsTrim()
    if (playerTrimmed) {
        val current = queueManager.queue.getOrNull(startIndex)
            ?: queueManager.current
        if (current != null) {
            player.setMediaItem(
                current.toMediaItem(this), startPositionMs.coerceAtLeast(0L),
            )
        } else {
            player.clearMediaItems()
        }
    } else {
        player.setMediaItems(
            queueManager.queue.map { it.toMediaItem(this) },
            startIndex.coerceIn(0, maxOf(0, queueManager.queue.lastIndex)),
            startPositionMs.coerceAtLeast(0L),
        )
    }
    player.repeatMode = playerRepeatMode()
    player.prepare()
    player.playWhenReady = playWhenReady
    when {
        // Paused load or fade off: full gain, the next play()
        // decides about fading in. Never leave gain 0 behind.
        !playWhenReady || fadeMs <= 0 -> {
            fadeGain = 1f
            applyFadeGain()
        }
        // Explicit new queue mid fade-out: the pause/stop intent
        // is cancelled, ramp back up from the current gain.
        wasFadingOut -> startFadeRamp(
            targetGain = 1f, fullDurationMs = fadeMs, endAction = null,
        )
        // Starting from paused/stopped (tap a track, resume on
        // start): fade in once audio is playing.
        !wasPlayWhenReady -> {
            fadeGain = 0f
            applyFadeGain()
            pendingFadeIn = true
            if (player.isPlaying) startPendingFadeIn()
        }
        // Track switch while already playing (shuffle reload,
        // trim refresh): full gain at once, no fade.
        else -> {
            fadeGain = 1f
            applyFadeGain()
        }
    }
    updateWakeMode()
    applyReplayGain()
    publishState()
    if (!skipPersist) persistQueue()
    ensureArtworkCached(
        queueManager.queue.getOrNull(startIndex) ?: queueManager.current,
    )
    // A loaded queue always has its notification, playing or
    // paused: opening the app restores paused and the shade
    // shows the media notification (the reference player behaviour), it does
    // not wait for the first play press.
    runCatching { triggerNotificationUpdate() }
        .onFailure { Log.e(PlaybackService.TAG, "Notification update failed", it) }
    if (playWhenReady) maybeArmSleepTimerFromSettings()
}

/**
 * Network streams need WAKE_MODE_NETWORK or Wi-Fi sleeps mid-radio;
 * local files stay on WAKE_MODE_LOCAL. Updated on every transition.
 */
internal fun PlaybackService.updateWakeMode() {
    if (!isPlayerInitialized()) return
    val track = queueManager.queue
        .getOrNull(player.currentMediaItemIndex) ?: queueManager.current
    val network = track != null && isNetworkTrack(track)
    player.setWakeMode(
        if (network) C.WAKE_MODE_NETWORK else C.WAKE_MODE_LOCAL,
    )
}

internal fun PlaybackService.isNetworkTrack(track: Track): Boolean =
    track.source == io.github.asterlywin.navora.core.model.TrackSource.RADIO ||
        track.source == io.github.asterlywin.navora.core.model.TrackSource.NETWORK ||
        track.uri.startsWith("http://") ||
        track.uri.startsWith("https://") ||
        track.uri.startsWith("navora-net://")

/**
 * The sleep-timer setting arms once per service start, when playback
 * first actually starts after a restore (not on every play press).
 */
internal fun PlaybackService.maybeArmSleepTimerFromSettings() {
    if (sleepTimerFromSettingsArmed) return
    // Gate on settings-loaded + first playback, not on a persisted
    // queue having been restored: with no persisted queue the old
    // gate never opened and the setting silently never armed.
    // Before the load lands ControlBus holds defaults (minutes 0),
    // so wait; the loaded collector re-checks on arrival.
    if (!PersistedSettings.loaded.value) return
    // A plan the user set manually wins over the setting.
    if (sleepState != null) return
    val minutes = ControlBus.settings.value.sanitized().sleepTimerMinutes
    if (minutes <= 0) return
    if (queueManager.queue.isEmpty()) return
    if (isPlayerInitialized() && !player.playWhenReady) return
    sleepTimerFromSettingsArmed = true
    setSleepTimer(minutes)
    sleepTimerFromSettings = true
}

/**
 * Serialized restore: at most one restore job; commands arriving
 * during it are arbitrated by [restoreGate] — [after] playback
 * actions (next/previous) queue in arrival order and a pause/stop
 * cancels them plus the start-action autoplay, state commands
 * defer onto the restored queue, and clear/fresh-queue supersedes
 * the whole restore. With no [after] (service start) the
 * start-action setting decides playWhenReady.
 */
internal fun PlaybackService.restoreQueue(after: (() -> Unit)? = null) {
    if (queueManager.queue.isNotEmpty()) {
        restoreSettled = true
        after?.invoke()
        return
    }
    if (restoreGate.isActive) {
        if (after != null) restoreGate.defer(playback = true, after)
        return
    }
    if (restoreGate.isRestoring) {
        // Superseded job still running (clear/fresh queue won and
        // the queue emptied again): retry once it finishes, with
        // the play intent preserved across the handover.
        val intent = restoreGate.playIntent
        restoreGate.deferSettled {
            if (intent) restoreGate.requestPlay()
            restoreQueue(after)
        }
        return
    }
    val generation = restoreGate.begin()
    if (after != null) restoreGate.defer(playback = true, after)
    restoreJob = scope.launch {
        try {
            // Cold decisions (start action, smart shuffle) wait
            // for persisted settings, bounded: deciding from
            // defaults is exactly the cold-start bug (item 1).
            val loadedSettings = PersistedSettings.awaitLoaded(applicationContext)
            // A clear issued before/during this restore lands
            // before the read, never after it.
            pendingClearJob?.join()
            val persisted = runCatching { repository.loadQueue() }
                .onFailure { Log.e(PlaybackService.TAG, "Restoring persisted queue failed", it) }
                .getOrNull()
            if (persisted != null && persisted.tracks.isNotEmpty() &&
                queueManager.queue.isEmpty() &&
                restoreGate.isCurrent(generation)
            ) {
                queueManager.restore(
                    tracks = persisted.tracks,
                    originalTracks = persisted.originalTracks,
                    currentIndex = persisted.currentIndex,
                    shuffle = persisted.shuffle,
                    repeat = runCatching { RepeatMode.valueOf(persisted.repeat) }
                        .getOrDefault(RepeatMode.OFF),
                    suspended = persisted.suspended,
                )
                val restoredOrder = queueManager.queue
                // The setting is the preference; the persisted
                // queue value is only the fallback when the load
                // timed out.
                queueManager.applySmartShufflePreference(
                    loadedSettings?.smartShuffle ?: persisted.smartShuffle,
                )
                val control = ControlBus.settings.value.sanitized()
                // An explicit command (play intent / after / pause)
                // always wins; the start action only decides a
                // plain cold start with no command.
                val decision = if (after == null &&
                    !restoreGate.playIntent &&
                    !restoreGate.autoplaySuppressed
                ) {
                    StartActionLogic.decide(control.startAction)
                } else {
                    null
                }
                if (decision?.enableShuffle == true && !queueManager.shuffle) {
                    queueManager.setShuffle(true)
                }
                val wantPlay = !restoreGate.autoplaySuppressed &&
                    (restoreGate.playIntent || decision?.play == true)
                val startPositionMs = if (decision?.restartTrack == true) {
                    0L
                } else {
                    persisted.positionMs
                }
                // The database already holds exactly this queue:
                // skip the full delete+insert rewrite every cold
                // start used to pay. Only when identity and meta
                // are unchanged — a shuffle/smart-spread, restart
                // position or smart-shuffle flip still persists
                // fully. The heal flag makes the first later meta
                // write a full save, so stale items from deleted
                // tracks cannot drift the meta index.
                val skipPersist = queueManager.queue === restoredOrder &&
                    startPositionMs == persisted.positionMs &&
                    queueManager.smartShuffle == persisted.smartShuffle
                if (skipPersist) queuePersistHealPending = true
                loadQueueIntoPlayer(
                    startIndex = queueManager.currentIndex
                        .coerceAtLeast(0),
                    startPositionMs = startPositionMs,
                    playWhenReady = wantPlay,
                    skipPersist = skipPersist,
                )
                if (restoreGate.stopRequested) {
                    // Stop pressed during the restore: land stopped
                    // with the idle notification dismissed, exactly
                    // like stopPlayback on a live queue.
                    player.stop()
                    setIdleNotificationSuppressed(true)
                    publishState()
                }
            }
        } finally {
            restoreSettled = true
            // Publish even when nothing was restored: the UI is
            // holding a loading state on restorePending and must
            // settle into the genuine empty state, not spin forever.
            publishState()
            val finish = restoreGate.finish(generation)
            if (isActive && finish != null) {
                // Arrival order; settled handover callbacks run
                // even when superseded. Skipped when the service
                // is being destroyed (job cancelled).
                finish.actions.forEach { action ->
                    runCatching { action() }
                        .onFailure { Log.e(PlaybackService.TAG, "Post-restore action failed", it) }
                }
                finish.settled.forEach { callback ->
                    runCatching { callback() }
                        .onFailure { Log.e(PlaybackService.TAG, "Restore settled callback failed", it) }
                }
            }
        }
    }
}

internal fun PlaybackService.resetItemStats() {
    listenedMsForItem = 0L
    flushedMsForItem = 0L
    playCountedForItem = false
    lastTickAtMs = System.currentTimeMillis()
}

/**
 * Settle the current item's statistics: count the play once when the
 * threshold is met, otherwise just add the listened time. All database
 * work is guarded — statistics must never crash playback.
 */
internal fun PlaybackService.flushItemStats(completed: Boolean) {
    val track = queueManager.current ?: return
    val delta = listenedMsForItem - flushedMsForItem
    if (delta <= 0) return
    // The queue still points at the item that just ended; the player's
    // duration may already belong to the next item.
    val duration = track.durationMs
    val countPlay = !playCountedForItem &&
        PlaybackStatsPolicy.countsAsPlay(
            listenedMsForItem,
            duration,
            completed,
            // The user's play-count threshold (batch D), via the
            // persisted-settings mirror so cold starts honour it;
            // the policy default until the load lands.
            thresholdSeconds = PersistedSettings.settings.value
                ?.playCountThresholdSeconds
                ?: PlaybackStatsPolicy.DEFAULT_THRESHOLD_SECONDS,
        )
    if (countPlay) playCountedForItem = true
    flushedMsForItem = listenedMsForItem
    val listened = delta
    scope.launch {
        runCatching {
            if (countPlay) {
                repository.recordPlay(track.id, listened)
            } else {
                repository.addListened(track.id, listened)
            }
        }.onFailure { Log.e(PlaybackService.TAG, "Play statistics failed", it) }
    }
}

/**
 * Automatic resume point for the current track (audiobooks).
 * Periodic saves ([force] false) skip the delete+insert until the
 * position moved [TickerPolicy.AUTO_BOOKMARK_MIN_MOVE_MS] since
 * the last written bookmark; pause/close saves force, so the
 * resume point is exact where it matters. Clearing a finished
 * track's bookmark is never gated.
 */
internal fun PlaybackService.saveAutoBookmark(force: Boolean = false) {
    val work = autoBookmarkWork(force) ?: return
    scope.launch {
        runCatching { work() }
            .onFailure {
                Log.e(PlaybackService.TAG, "Auto bookmark failed", it)
                // Let the next periodic save retry instead of
                // treating the failed write as saved.
                if (lastAutoBookmarkTrackId != null) {
                    lastAutoBookmarkTrackId = null
                }
            }
    }
}

/**
 * [saveAutoBookmark] for onDestroy, where the service scope is
 * about to be cancelled and an async save would never run:
 * bounded runBlocking, same budget as [persistQueueBlocking].
 */
internal fun PlaybackService.saveAutoBookmarkBlocking() {
    val work = autoBookmarkWork(force = true) ?: return
    runCatching {
        runBlocking {
            withTimeoutOrNull(PlaybackService.PERSIST_BLOCKING_TIMEOUT_MS) { work() }
        }
    }.onFailure { Log.e(PlaybackService.TAG, "Blocking auto bookmark failed", it) }
}

/**
 * Decide the auto-bookmark write for the current position, or
 * null when there is nothing worth writing. The decision (and
 * the last-written bookkeeping) happens synchronously on the
 * caller thread; only the database write is deferred.
 */
internal fun PlaybackService.autoBookmarkWork(
    force: Boolean,
): (suspend () -> Unit)? {
    if (!autoBookmarkEnabled || !isPlayerInitialized()) return null
    val track = queueManager.current ?: return null
    val position = player.currentPosition.coerceAtLeast(0L)
    val duration = player.duration.takeIf { it > 0 } ?: track.durationMs
    val thresholdMs =
        ControlBus.settings.value.sanitized().autoBookmarkThresholdSeconds * 1_000L
    // W5: only tracks longer than the threshold get a bookmark
    // (threshold 0 keeps the old every-track behaviour).
    val longEnough = thresholdMs == 0L || duration > thresholdMs
    return when {
        longEnough &&
            PlaybackStatsPolicy.shouldKeepAutoBookmark(position, duration) -> {
            if (!TickerPolicy.shouldSaveAutoBookmark(
                    lastTrackId = lastAutoBookmarkTrackId,
                    lastPositionMs = lastAutoBookmarkPositionMs,
                    trackId = track.id,
                    positionMs = position,
                    force = force,
                )
            ) {
                null
            } else {
                lastAutoBookmarkTrackId = track.id
                lastAutoBookmarkPositionMs = position
                suspend { repository.saveAutoBookmark(track.id, position) }
            }
        }
        duration > 0 && position >= duration - 10_000L -> {
            if (lastAutoBookmarkTrackId == track.id) {
                lastAutoBookmarkTrackId = null
            }
            suspend { repository.clearAutoBookmark(track.id) }
        }
        else -> null
    }
}

/**
 * Full queue persist (structural change): rewrites queue items + meta.
 * Serial and conflated — a newer persist cancels the queued previous
 * one, so bursts never write stale snapshots out of order. Never clears
 * the persisted queue just because the in-memory manager is momentarily
 * empty while the player still holds items (session-set queues sync
 * through [syncQueueFromMediaItems] first; this is the safety net).
 */
/**
 * Serial conflated persist: a full save supersedes anything queued; a
 * meta save conflates with a queued meta save but must never cancel a
 * queued full save (the items would never land) — it chains after it.
 */
internal fun PlaybackService.launchPersist(isFull: Boolean, block: suspend () -> Unit) {
    val previous = persistJob
    val cancelPrevious = isFull || !persistJobIsFull
    if (cancelPrevious) previous?.cancel()
    persistJobIsFull = isFull
    persistJob = scope.launch {
        if (!cancelPrevious) previous?.join()
        block()
    }
}

internal fun PlaybackService.persistQueue(positionOverrideMs: Long? = null) {
    if (!isPlayerInitialized()) return
    // A full save rewrites items+meta together: healed by construction.
    queuePersistHealPending = false
    if (queueManager.isEmpty && player.mediaItemCount > 0) {
        Log.w(PlaybackService.TAG, "Skipping persist: empty manager, player has items")
        return
    }
    val tracks = queueManager.queue
    val original = queueManager.originalQueue
    val index = queueManager.currentIndex
    val position = (positionOverrideMs ?: player.currentPosition)
        .coerceAtLeast(0L)
    val shuffle = queueManager.shuffle
    val repeat = queueManager.repeat.name
    val smartShuffle = queueManager.smartShuffle
    val suspended = queueManager.suspended
    launchPersist(isFull = true) {
        pendingClearJob?.join()
        runCatching {
            repository.saveQueue(
                tracks, original, index, position, shuffle, repeat,
                smartShuffle, suspended,
            )
        }.onFailure { Log.e(PlaybackService.TAG, "Persisting queue failed", it) }
    }
}

/**
 * Meta-only persist (ticker/seek/pause): one row update. Falls back to
 * a full save when no queue row exists yet.
 */
internal fun PlaybackService.persistQueueMeta() {
    if (!isPlayerInitialized() || queueManager.isEmpty) return
    if (queuePersistHealPending) {
        // First meta write after a restore that skipped its full
        // rewrite: heal once with a full save, so the meta index
        // can never drift against stale persisted items (deleted
        // tracks) on the next restore.
        persistQueue()
        return
    }
    val index = queueManager.currentIndex
    val position = player.currentPosition.coerceAtLeast(0L)
    val shuffle = queueManager.shuffle
    val repeat = queueManager.repeat.name
    val smartShuffle = queueManager.smartShuffle
    launchPersist(isFull = false) {
        val updated = runCatching {
            repository.updateQueueMeta(
                index, position, shuffle, repeat, smartShuffle,
            )
        }.onFailure { Log.e(PlaybackService.TAG, "Persisting queue meta failed", it) }
            .getOrDefault(false)
        if (!updated) persistQueue()
    }
}

/**
 * Synchronous-ish persist for onDestroy/idle-close, where the service
 * scope is about to die: bounded runBlocking on the caller thread.
 * Room work itself runs on its own executor; the timeout keeps a stuck
 * database from hanging teardown.
 */
internal fun PlaybackService.persistQueueBlocking() {
    if (!isPlayerInitialized() || queueManager.isEmpty) return
    queuePersistHealPending = false
    persistJob?.cancel()
    val tracks = queueManager.queue
    val original = queueManager.originalQueue
    val index = queueManager.currentIndex
    val position = player.currentPosition.coerceAtLeast(0L)
    val shuffle = queueManager.shuffle
    val repeat = queueManager.repeat.name
    val smartShuffle = queueManager.smartShuffle
    val suspended = queueManager.suspended
    runCatching {
        runBlocking {
            withTimeoutOrNull(PlaybackService.PERSIST_BLOCKING_TIMEOUT_MS) {
                repository.saveQueue(
                    tracks, original, index, position, shuffle, repeat,
                    smartShuffle, suspended,
                )
            }
        }
    }.onFailure { Log.e(PlaybackService.TAG, "Blocking queue persist failed", it) }
}

/** Applies the whole DSP state live: chains, speed/pitch, crossfade, bit-perfect. */
internal fun PlaybackService.applyDsp(raw: DspSettings) {
    val settings = raw.sanitized()
    val previousBitPerfect = bitPerfectState
    bitPerfectState = outputMonitor.applyBitPerfect(settings.bitPerfect)
    val bypassed = bitPerfectState == BitPerfectState.ACTIVE
    mainChain.apply(settings, bypassed)
    // The helper chain is rebuilt only while it is actually audible
    // (levelling/fading); otherwise onHelperStart syncs it once per
    // crossfade instead of doubling every slider tick's coefficient math.
    if (crossfader?.helperPlayer?.isPlaying == true) {
        helperChain.apply(settings, bypassed)
    }
    if (isPlayerInitialized()) {
        player.playbackParameters = if (bypassed) {
            PlaybackParameters.DEFAULT
        } else {
            PlaybackParameters(settings.speed, settings.pitchRatio)
        }
        // Bit-perfect has room for one stream: crossfade stands down.
        crossfader?.fadeMs = if (bypassed) 0L else settings.crossfadeMs
        val control = ControlBus.settings.value.sanitized()
        crossfader?.manualFadeMs = if (bypassed || !control.manualCrossfadeEnabled) {
            0L
        } else {
            control.manualCrossfadeMs
        }
        // Offload vs DSP-chain player: rebuild when this settings
        // change flipped eligibility (the parameters above ride
        // across the swap; chains are already synced for DSP mode).
        reconcilePlayerMode(settings)
        publishOutput(force = bitPerfectState != previousBitPerfect)
    }
    applyReplayGain()
}

private var lastOutputAtMs: Long = 0L

internal fun PlaybackService.publishOutput(force: Boolean = false) {
    if (!isPlayerInitialized()) return
    val now = android.os.SystemClock.elapsedRealtime()
    // report() queries AudioManager devices; slider ticks and the
    // ticker must not turn that into main-thread binder churn.
    if (!force && now - lastOutputAtMs < 1_000L) return
    lastOutputAtMs = now
    DspBus.output.value = outputMonitor.report(player, bitPerfectState)
}

internal fun PlaybackService.applyReplayGain() {
    val track = queueManager.current
    val linear = if (track == null) {
        1f
    } else {
        val dsp = DspBus.settings.value
        ReplayGainMath.linearGain(
            mode = dsp.replayGainMode,
            trackGainDb = track.replayGainTrackDb,
            albumGainDb = track.replayGainAlbumDb,
            trackPeak = track.replayGainTrackPeak,
            albumPeak = track.replayGainAlbumPeak,
            preampDb = dsp.replayGainPreampDb,
            preventClipping = dsp.replayGainPreventClipping,
        )
    }
    mainChain.setGain(linear)
    helperChain.setGain(linear)
}

