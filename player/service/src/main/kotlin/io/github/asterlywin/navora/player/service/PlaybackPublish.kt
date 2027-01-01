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


/** State publishing, surface notification and error-skip policy. Extracted from PlaybackService; behavior unchanged. */
internal fun PlaybackService.publishState(error: String? = _state.value.errorMessage) {
    if (!isPlayerInitialized()) return
    // Keep QueueManager's index in sync with the player's.
    val playerIndex = player.currentMediaItemIndex
    // While trimmed the player index is always 0; the queue index is
    // QueueManager's alone and must not be overwritten from the player.
    if (!playerTrimmed && rewriteGuard == null &&
        playerIndex in queueManager.queue.indices &&
        playerIndex != queueManager.currentIndex
    ) {
        queueManager.seekToIndex(playerIndex)
    }
    // Sample timestamp first, then the position it belongs to:
    // the UI anchors interpolation at this instant.
    val sampledAtUptimeMs = android.os.SystemClock.uptimeMillis()
    val sampledPositionMs = player.currentPosition.coerceAtLeast(0L)
    val newState = PlaybackState(
        queue = queueManager.queue,
        currentIndex = queueManager.currentIndex,
        isPlaying = player.isPlaying,
        playWhenReady = player.playWhenReady,
        isBuffering = player.playbackState == Player.STATE_BUFFERING,
        positionMs = sampledPositionMs,
        positionSampledAtUptimeMs = sampledAtUptimeMs,
        durationMs = player.duration.takeIf { it > 0 }
            ?: queueManager.current?.durationMs ?: 0L,
        shuffle = queueManager.shuffle,
        repeat = queueManager.repeat,
        smartShuffle = queueManager.smartShuffle,
        sleepTimerEndsAtMs = sleepState?.endsAtMs,
        sleepTimer = sleepState,
        queueSuspended = queueManager.suspended,
        abRepeatStartMs = abRepeatStartMs,
        abRepeatEndMs = abRepeatEndMs,
        errorMessage = error,
        streamTitle = streamTitle,
        reconnecting = reconnecting,
        restorePending = !restoreSettled && queueManager.queue.isEmpty(),
    )
    _state.value = newState
    PlaybackBus.state.value = newState
    notifySurfaces(newState)
}

/**
 * Widget/Tile sync: broadcast only when what they show changed, never
 * on the position ticker. Position/duration ride along as a snapshot
 * at broadcast time; they are not part of the change signature.
 */
internal fun PlaybackService.notifySurfaces(state: PlaybackState, force: Boolean = false) {
    val track = state.currentTrack
    notifySurfaces(
        title = track?.title.orEmpty(),
        artist = track?.artistDisplay.orEmpty(),
        album = track?.album.orEmpty(),
        artworkUri = track?.artworkUri,
        playing = state.isPlaying,
        hasTrack = track != null,
        streamTitle = state.streamTitle,
        shuffle = state.shuffle,
        repeat = state.repeat,
        favorite = favoriteOf(track),
        positionMs = state.positionMs,
        durationMs = state.durationMs,
        queueIndex = state.currentIndex,
        queueCount = state.queue.size,
        // Cached by queue-list identity: publishState runs 2x/s
        // while playing and the fold is O(queue size).
        queueHash = queueHashCache.hash(state.queue),
        force = force,
    )
}

internal fun PlaybackService.notifySurfaces(
    title: String,
    artist: String,
    album: String,
    artworkUri: String?,
    playing: Boolean,
    hasTrack: Boolean,
    streamTitle: String?,
    shuffle: Boolean,
    repeat: RepeatMode,
    favorite: Boolean,
    positionMs: Long,
    durationMs: Long,
    queueIndex: Int,
    queueCount: Int,
    queueHash: Long = 0L,
    force: Boolean = false,
) {
    // A live stream title replaces the station name on surfaces.
    val shownTitle = streamTitle?.takeIf { it.isNotBlank() } ?: title
    val signature = PlaybackService.surfaceSignature(
        shownTitle = shownTitle,
        playing = playing,
        artist = artist,
        album = album,
        artworkUri = artworkUri,
        hasTrack = hasTrack,
        shuffle = shuffle,
        repeat = repeat,
        favorite = favorite,
        queueIndex = queueIndex,
        queueCount = queueCount,
        durationMs = durationMs,
        queueHash = queueHash,
    )
    // force: seek-end and other position jumps must reach the
    // widget now, not on the 15s progress ticker.
    if (!force && signature == lastWidgetSignature) return
    lastWidgetSignature = signature
    runCatching {
        sendBroadcast(
            Intent(PlaybackService.ACTION_SURFACE_UPDATE).setPackage(packageName).apply {
                putExtra(PlaybackService.EXTRA_TITLE, shownTitle)
                putExtra(PlaybackService.EXTRA_ARTIST, artist)
                putExtra(PlaybackService.EXTRA_ALBUM, album)
                putExtra(PlaybackService.EXTRA_ARTWORK, artworkUri)
                putExtra(PlaybackService.EXTRA_PLAYING, playing)
                putExtra(PlaybackService.EXTRA_HAS_TRACK, hasTrack)
                putExtra(PlaybackService.EXTRA_STREAM_TITLE, streamTitle)
                putExtra(PlaybackService.EXTRA_SHUFFLE, shuffle)
                putExtra(PlaybackService.EXTRA_REPEAT, repeat.name)
                putExtra(PlaybackService.EXTRA_FAVORITE, favorite)
                putExtra(PlaybackService.EXTRA_POSITION_MS, positionMs)
                putExtra(PlaybackService.EXTRA_DURATION_MS, durationMs)
                putExtra(PlaybackService.EXTRA_QUEUE_INDEX, queueIndex)
                putExtra(PlaybackService.EXTRA_QUEUE_COUNT, queueCount)
            },
        )
    }.onFailure { Log.e(PlaybackService.TAG, "Surface update broadcast failed", it) }
}

/** Final playing=false surface update before the service goes away. */
internal fun PlaybackService.broadcastFinalSurfaceState() {
    val track = queueManager.current
    lastWidgetSignature = ""
    notifySurfaces(
        title = track?.title.orEmpty(),
        artist = track?.artistDisplay.orEmpty(),
        album = track?.album.orEmpty(),
        artworkUri = track?.artworkUri,
        playing = false,
        hasTrack = track != null,
        streamTitle = null,
        shuffle = queueManager.shuffle,
        repeat = queueManager.repeat,
        favorite = favoriteOf(track),
        positionMs = if (isPlayerInitialized()) {
            player.currentPosition.coerceAtLeast(0L)
        } else {
            0L
        },
        durationMs = track?.durationMs ?: 0L,
        queueIndex = queueManager.currentIndex,
        queueCount = queueManager.queue.size,
    )
}

/**
 * Skip past a track that failed to play. Returns true when a skip was
 * issued (error not published); the counter resets on STATE_READY.
 */
internal fun PlaybackService.tryAutoSkipAfterError(): Boolean {
    val queue = queueManager.queue
    if (queue.isEmpty()) return false
    val current = player.currentMediaItemIndex
        .takeIf { it in queue.indices } ?: queueManager.currentIndex
    val nextIndex = when {
        current in 0 until queue.lastIndex -> current + 1
        queueManager.repeat == RepeatMode.ALL && queue.size > 1 -> 0
        else -> return false
    }
    if (!PlaybackErrorPolicy.shouldAutoSkip(
            consecutiveSkips = consecutiveErrorSkips,
            queueSize = queue.size,
            hasNext = nextIndex != current,
        )
    ) {
        return false
    }
    consecutiveErrorSkips++
    val wantPlay = player.playWhenReady
    // An automatic skip is not a user track pick: a fade-out to
    // pause/stop in flight keeps its intent on the skipped-to track
    // (the transition handler would otherwise ramp back up).
    val fadeEndAction = pendingFadeEndAction
    Log.w(
        PlaybackService.TAG,
        "Skipping unplayable track at $current " +
            "(skip $consecutiveErrorSkips)",
    )
    player.seekTo(nextIndex, 0L)
    player.prepare()
    player.playWhenReady = wantPlay
    if (fadeEndAction != null && wantPlay) {
        startFadeRamp(
            targetGain = 0f,
            fullDurationMs = playPauseFadeMs(),
            endAction = fadeEndAction,
        )
    }
    publishState(error = null)
    return true
}

