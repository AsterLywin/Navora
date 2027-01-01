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


/** Own foreground notification and command pending intents. Extracted from PlaybackService; behavior unchanged. */
internal fun PlaybackService.nowPlayingContentIntent(): PendingIntent? =
    packageManager.getLaunchIntentForPackage(packageName)?.let { intent ->
        intent.putExtra(PlaybackService.EXTRA_SHORTCUT_KEY, PlaybackService.SHORTCUT_NOW_PLAYING_VALUE)
        PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

/** Service PendingIntent running one [ControlCommand] via [PlaybackService.ACTION_COMMAND]. */
internal fun PlaybackService.commandPendingIntent(command: ControlCommand): PendingIntent {
    val intent = Intent(this, PlaybackService::class.java)
        .setAction(PlaybackService.ACTION_COMMAND)
        .putExtra(PlaybackService.EXTRA_COMMAND, command.name)
    return PendingIntent.getService(
        this,
        // Distinct request code per command, or the extras would
        // collapse into whichever PendingIntent was created first.
        command.ordinal,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

internal fun PlaybackService.postOwnForegroundNotification() {
    runCatching {
        val manager = getSystemService(NotificationManager::class.java)
        manager?.createNotificationChannel(
            NotificationChannel(
                PlaybackService.COMMAND_CHANNEL_ID,
                getString(R.string.notification_channel_playback),
                NotificationManager.IMPORTANCE_LOW,
            ),
        )
        val track = queueManager.current
        val notification = buildOwnMediaNotification(
            context = this,
            channelId = PlaybackService.COMMAND_CHANNEL_ID,
            title = notificationContentTitle(
                track?.title,
                getString(R.string.auto_app_name),
            ),
            text = notificationContentText(track?.artistDisplay, track?.album),
            largeIcon = track?.let { decodeNotificationArtwork(it) },
            isPlaying = isPlayerInitialized() && player.playWhenReady,
            sessionToken = mediaSession?.platformToken,
            contentIntent = nowPlayingContentIntent(),
            // Swipe-dismiss while paused = STOP (see buildOwnMediaNotification).
            deleteIntent = commandPendingIntent(ControlCommand.STOP),
            previousIntent = commandPendingIntent(ControlCommand.PREVIOUS),
            toggleIntent = commandPendingIntent(ControlCommand.TOGGLE),
            nextIntent = commandPendingIntent(ControlCommand.NEXT),
        )
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(
                PlaybackService.COMMAND_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
            )
        } else {
            startForeground(PlaybackService.COMMAND_NOTIFICATION_ID, notification)
        }
        ownForegroundNotification = true
    }.onFailure { Log.e(PlaybackService.TAG, "Posting command foreground notification failed", it) }
}

/**
 * Large icon for our own notification: the full-resolution cached
 * cover when present, else the track's artwork URI (MediaStore
 * thumbnail), decoded downsampled to <=512px. Bounded synchronous
 * decode: this runs on the widget-command path, which must call
 * startForeground promptly, and 512px is a few ms from a local file.
 */
internal fun PlaybackService.decodeNotificationArtwork(track: Track): android.graphics.Bitmap? {
    cachedArtworkFile(track.uri)?.let { file ->
        val fileKey = file.absolutePath + "|" + file.length() +
            "|" + file.lastModified()
        if (!ArtworkCache.isDecodeKnownFailed(fileKey)) {
            val decoded = ArtworkCache.decodeDownsampled(
                file, PlaybackService.NOTIFICATION_ARTWORK_MAX_PX,
            )
            if (decoded != null) return decoded
            if (ArtworkCache.markDecodeFailed(fileKey)) {
                Log.w(
                    PlaybackService.TAG,
                    "Cached cover undecodable; placeholder from now on",
                )
            }
        }
    }
    val artworkUri = track.artworkUri ?: return null
    // Corrupt artwork URI: decode once, then placeholder forever
    // (until an explicit artwork reload), never per repaint.
    if (ArtworkCache.isDecodeKnownFailed(artworkUri)) return null
    val uri = runCatching { Uri.parse(artworkUri) }.getOrNull() ?: return null
    val decoded = ArtworkCache.decodeDownsampled(
        this, uri, PlaybackService.NOTIFICATION_ARTWORK_MAX_PX,
    )
    if (decoded == null && ArtworkCache.markDecodeFailed(artworkUri)) {
        Log.w(
            PlaybackService.TAG,
            "Artwork URI undecodable; placeholder from now on",
        )
    }
    return decoded
}

/**
 * After a widget command: playing means Media3 owns the foreground
 * notification now (prompt it to replace ours); not playing means drop
 * ours and let Media3 repost its paused notification if it wants one.
 */
internal fun PlaybackService.settleOwnForegroundNotification() {
    if (!ownForegroundNotification) return
    ownForegroundNotification = false
    val engaged = isPlayerInitialized() &&
        (player.isPlaying || player.playWhenReady) &&
        player.playbackState != Player.STATE_ENDED &&
        player.playbackState != Player.STATE_IDLE
    if (engaged) {
        runCatching { triggerNotificationUpdate() }
            .onFailure { Log.e(PlaybackService.TAG, "Notification handover failed", it) }
    } else {
        runCatching { stopForeground(android.app.Service.STOP_FOREGROUND_REMOVE) }
            .onFailure { Log.e(PlaybackService.TAG, "stopForeground failed", it) }
        runCatching { triggerNotificationUpdate() }
            .onFailure { Log.e(PlaybackService.TAG, "Notification update failed", it) }
    }
}

