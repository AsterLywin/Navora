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


/** Device/volume/shake receivers, idle auto-close and sleep-timer setting glue. Extracted from PlaybackService; behavior unchanged. */
internal fun PlaybackService.createDeviceReceiver(): BroadcastReceiver = object : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val settings = ControlBus.settings.value.sanitized()
        when (intent.action) {
            AudioManager.ACTION_HEADSET_PLUG -> {
                val plugged = intent.getIntExtra("state", 0) == 1
                if (plugged) {
                    if (settings.resumeOnHeadsetConnect) play()
                } else {
                    wasPlayingBeforeDisconnect = isPlayerInitialized() && player.isPlaying
                    // Disconnect ends any pending unmute-resume.
                    wasPlayingBeforeMute = false
                    if (settings.pauseOnHeadsetDisconnect && wasPlayingBeforeDisconnect) {
                        pause()
                    }
                }
            }
            BluetoothDevice.ACTION_ACL_CONNECTED -> {
                if (settings.resumeOnBluetoothConnect) play()
            }
            BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                wasPlayingBeforeDisconnect = isPlayerInitialized() && player.isPlaying
                wasPlayingBeforeMute = false
                if (settings.pauseOnBluetoothDisconnect && wasPlayingBeforeDisconnect) {
                    pause()
                }
            }
            Intent.ACTION_SCREEN_OFF -> {
                // Crossfade restraint clock (item 5).
                screenOffSinceMs =
                    android.os.SystemClock.elapsedRealtime()
            }
            Intent.ACTION_SCREEN_ON -> {
                screenOffSinceMs = 0L
            }
            PowerManager.ACTION_POWER_SAVE_MODE_CHANGED -> {
                powerSaveMode = (context.getSystemService(
                    Context.POWER_SERVICE,
                ) as? PowerManager)?.isPowerSaveMode == true
            }
            AudioManager.ACTION_AUDIO_BECOMING_NOISY -> {
                // Handled by ExoPlayer itself: handleAudioBecomingNoisy
                // is wired to the user's pause-on-disconnect setting, so
                // there is no pause-then-counter-play race here.
                Unit
            }
        }
    }
}

/**
 * W5 pause-on-mute / play-on-unmute: watch the music stream volume and
 * act only on transitions to/from 0. Was-playing is remembered at mute
 * time so the two toggles work independently.
 */
internal fun PlaybackService.createVolumeObserver(): ContentObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
    override fun onChange(selfChange: Boolean) {
        if (!isPlayerInitialized()) return
        val audioManager = getSystemService(AudioManager::class.java) ?: return
        val volume = runCatching {
            audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        }.getOrNull() ?: return
        val previous = lastMusicVolume
        if (volume == previous) return
        lastMusicVolume = volume
        if (previous < 0) return
        val settings = ControlBus.settings.value.sanitized()
        when {
            previous > 0 && volume == 0 -> {
                wasPlayingBeforeMute = player.isPlaying
                if (settings.pauseOnMute && player.isPlaying) {
                    muteActionInProgress = true
                    try {
                        pause()
                    } finally {
                        muteActionInProgress = false
                    }
                }
            }
            previous == 0 && volume > 0 -> {
                val resume = settings.playOnUnmute && wasPlayingBeforeMute
                wasPlayingBeforeMute = false
                if (resume) {
                    muteActionInProgress = true
                    try {
                        play()
                    } finally {
                        muteActionInProgress = false
                    }
                }
            }
        }
    }
}

internal fun PlaybackService.registerVolumeObserver() {
    runCatching {
        lastMusicVolume = getSystemService(AudioManager::class.java)
            ?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: -1
        contentResolver.registerContentObserver(
            Settings.System.CONTENT_URI,
            true,
            volumeObserver,
        )
    }.onFailure { Log.e(PlaybackService.TAG, "Volume observer registration failed", it) }
}

/**
 * W5 idle auto-close, reworked (audit item 13): after the
 * configured idle minutes the APP closes — Activity finished if
 * present, service stopped, notification gone — not just the
 * service. Idle includes a stuck stream: playWhenReady with no
 * position progress for the whole window. The ticker evaluates
 * this continuously ([checkIdleAutoClose]); this function only
 * re-evaluates immediately on state/setting changes.
 */
internal fun PlaybackService.refreshIdleCloseTimer() {
    checkIdleAutoClose(System.currentTimeMillis())
}

internal fun PlaybackService.checkIdleAutoClose(nowMs: Long) {
    if (!isPlayerInitialized()) return
    val minutes = ControlBus.settings.value.sanitized().autoCloseIdleMinutes
    if (minutes <= 0) {
        idleSinceMs = 0L
        return
    }
    val windowMs = minutes * 60_000L
    val idle = AutoCloseLogic.isIdle(
        isPlaying = player.isPlaying,
        playWhenReady = player.playWhenReady,
        playbackEnded = player.playbackState == Player.STATE_ENDED,
        msSincePositionProgress =
            if (lastPositionProgressAtMs > 0L) {
                nowMs - lastPositionProgressAtMs
            } else {
                0L
            },
        idleWindowMs = windowMs,
    )
    if (!idle) {
        idleSinceMs = 0L
        return
    }
    if (idleSinceMs == 0L) {
        // A stuck stream has already been idle since its last
        // progress; do not make it wait a second full window.
        idleSinceMs = if (player.playWhenReady &&
            player.playbackState != Player.STATE_ENDED &&
            lastPositionProgressAtMs > 0L
        ) {
            lastPositionProgressAtMs
        } else {
            nowMs
        }
    }
    if (nowMs - idleSinceMs >= windowMs) closeAppForIdle()
}

/** Close the whole app for idle auto-close; queue stays persisted. */
internal fun PlaybackService.closeAppForIdle() {
    idleSinceMs = 0L
    flushItemStats(completed = false)
    saveAutoBookmark(force = true)
    persistQueueBlocking()
    broadcastFinalSurfaceState()
    // Finish the Activity first (if one exists) so "close"
    // means the app, then stop ourselves and drop the
    // notification. The next widget/headset/Auto command or
    // app open starts everything again and restores the queue.
    runCatching { AppFinisher.finishActivity?.invoke() }
        .onFailure { Log.e(PlaybackService.TAG, "Finishing activity for auto-close failed", it) }
    runCatching { stopForeground(android.app.Service.STOP_FOREGROUND_REMOVE) }
        .onFailure { Log.e(PlaybackService.TAG, "stopForeground failed", it) }
    stopSelf()
}

/** Tell Android Auto controllers the browse tree changed. */
internal fun PlaybackService.notifyAutoTreeChanged(visibility: AutoBrowse.Visibility) {
    val session = mediaSession ?: return
    val rootCount = (if (visibility.showLibrary) 4 else 0) +
        (if (visibility.showFavorites) 1 else 0) +
        (if (visibility.showFolders) 1 else 0)
    runCatching {
        session.notifyChildrenChanged(AutoBrowse.ROOT_ID, rootCount, null)
        // Subcategory counts are library-sized; MAX_VALUE tells
        // the controller to re-query rather than trust a count.
        listOf(
            AutoBrowse.SONGS_ID, AutoBrowse.ALBUMS_ID,
            AutoBrowse.ARTISTS_ID, AutoBrowse.PLAYLISTS_ID,
            AutoBrowse.FAVORITES_ID, AutoBrowse.FOLDERS_ID,
        ).forEach { parentId ->
            session.notifyChildrenChanged(parentId, Int.MAX_VALUE, null)
        }
    }.onFailure { Log.e(PlaybackService.TAG, "notifyChildrenChanged failed", it) }
}

/**
 * Sleep-timer setting changed while the service lives: apply it
 * now instead of at the next service start. Turning it on while
 * playing arms from now; while paused it arms at the next play
 * (the existing first-play path). Turning it off cancels only a
 * timer the setting itself armed — a plan the user set in the
 * sleep dialog is theirs and stays.
 */
internal fun PlaybackService.applySleepTimerSetting(minutes: Int) {
    if (minutes > 0) {
        sleepTimerFromSettingsArmed = false
        if (isPlayerInitialized() &&
            (player.isPlaying || player.playWhenReady) &&
            queueManager.queue.isNotEmpty()
        ) {
            sleepTimerFromSettingsArmed = true
            sleepTimerFromSettings = true
            setSleepTimer(minutes)
            // setSleepTimerPlan marks the timer as manual; the
            // setting armed this one, so restore the flag.
            sleepTimerFromSettings = true
        }
    } else {
        sleepTimerFromSettingsArmed = false
        if (sleepTimerFromSettings) {
            sleepTimerFromSettings = false
            setSleepTimerPlan(null)
        }
    }
}

// Service-level shake ------------------------------------------------

internal fun PlaybackService.createShakeListener(): SensorEventListener = object : SensorEventListener {
    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_PROXIMITY -> {
                proximityNear = ShakeGuard.isProximityNear(
                    event.values.firstOrNull() ?: -1f,
                    event.sensor.maximumRange,
                )
            }
            Sensor.TYPE_ACCELEROMETER -> {
                val control = ControlBus.settings.value.sanitized()
                if (!ShakeGuard.shouldFire(
                        shakeEnabled = control.shakeEnabled,
                        isPlaying = isPlayerInitialized() && player.isPlaying,
                        queueSize = queueManager.queue.size,
                        proximityNear = proximityNear,
                    )
                ) {
                    return
                }
                val detector = shakeDetector ?: return
                if (detector.feed(
                        event.values[0], event.values[1], event.values[2],
                        event.timestamp / 1_000_000L,
                    )
                ) {
                    next()
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}

/**
 * Register the accelerometer (+ proximity pocket guard) only
 * while shake is enabled, music is playing and the queue is
 * non-empty; unregister on pause/empty/disable/destroy. Running
 * it in the service means shake works with the screen off and
 * no Activity — the old Activity-composition registration died
 * with the Activity and listened through every pause.
 */
internal fun PlaybackService.refreshShakeRegistration() {
    val control = ControlBus.settings.value.sanitized()
    val want = ShakeGuard.shouldRegister(
        shakeEnabled = control.shakeEnabled,
        isPlaying = isPlayerInitialized() && player.isPlaying,
        queueSize = queueManager.queue.size,
    )
    if (control.shakeSensitivity != shakeSensitivityApplied) {
        shakeSensitivityApplied = control.shakeSensitivity
        shakeDetector = ShakeDetector(control.shakeSensitivity)
    }
    if (want == shakeRegistered) return
    val sensorManager =
        getSystemService(Context.SENSOR_SERVICE) as? SensorManager ?: return
    if (want) {
        val accelerometer =
            sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (accelerometer == null) return
        sensorManager.registerListener(
            shakeListener, accelerometer, SensorManager.SENSOR_DELAY_GAME,
        )
        sensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY)?.let { proximity ->
            sensorManager.registerListener(
                shakeListener, proximity, SensorManager.SENSOR_DELAY_NORMAL,
            )
        }
        shakeRegistered = true
    } else {
        sensorManager.unregisterListener(shakeListener)
        shakeRegistered = false
        proximityNear = false
    }
}

/** W5 jump-back: after a >5 minute pause, rewind 10s on resume. */
internal fun PlaybackService.applyJumpBackIfNeeded() {
    val pausedAt = pausedAtMs
    pausedAtMs = 0L
    if (pausedAt <= 0L || !isPlayerInitialized()) return
    if (!ControlBus.settings.value.sanitized().jumpBackAfterLongPause) return
    if (System.currentTimeMillis() - pausedAt <= PlaybackService.LONG_PAUSE_MS) return
    if (queueManager.isEmpty || player.currentPosition <= 0L) return
    player.seekTo((player.currentPosition - PlaybackService.JUMP_BACK_MS).coerceAtLeast(0L))
}

internal fun PlaybackService.registerDeviceReceiver() {
    runCatching {
        val filter = IntentFilter().apply {
            addAction(AudioManager.ACTION_HEADSET_PLUG)
            addAction(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            // Crossfade restraint (item 5). Screen on/off and
            // Power Save changes are dynamic-registration only.
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        }
        registerReceiver(deviceReceiver, filter)
    }.onFailure { Log.e(PlaybackService.TAG, "Device receiver registration failed", it) }
}

