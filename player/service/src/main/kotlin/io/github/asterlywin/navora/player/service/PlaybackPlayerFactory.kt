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


/** Player construction, DSP renderers, crossfader creation and audio-offload mode reconciliation. Extracted from PlaybackService; behavior unchanged. */
internal fun PlaybackService.mediaSourceFactory(): MediaSource.Factory {
    val credentials = CredentialStore(this)
    val store = NetworkSourceStore(this, credentials)
    val proxyStore = ProxyStore(this, credentials)
    val timeoutMs = {
        StreamBus.settings.value.sanitized().networkTimeoutSeconds * 1000
    }
    val userAgent = { StreamBus.settings.value.sanitized().userAgent }
    val proxy = { proxyStore.current() to proxyStore.password() }
    val networkFactory = NetworkDataSource.Factory(store, timeoutMs, userAgent, proxy)
    return NavoraMediaSourceFactory(
        this,
        StreamDataSourceFactory(this, networkFactory, userAgent, proxy, timeoutMs),
    )
}

internal fun PlaybackService.loadControl(
    helper: Boolean = false,
): androidx.media3.exoplayer.LoadControl {
    if (helper) {
        // The crossfade helper only ever carries the outgoing track's
        // last seconds (fade <= 12 s + prepare-ahead): buffering the
        // full stream target again doubles IO/memory during every fade.
        return DefaultLoadControl.Builder()
            .setBufferDurationsMs(15_000, 20_000, 1_000, 2_500)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()
    }
    // Live: the stream-buffer setting applies to the running
    // player through this delegating load control, no restart.
    liveLoadControl.updateBufferSeconds(
        StreamBus.settings.value.sanitized().bufferSeconds,
    )
    return liveLoadControl
}

/** Renderers whose audio sink carries [chain]'s single DSP processor. */
internal fun PlaybackService.dspRenderersFactory(chain: DspChain) =
    object : DefaultRenderersFactory(this) {
        override fun buildAudioSink(
            context: android.content.Context,
            enableFloatOutput: Boolean,
            enableAudioTrackPlaybackParams: Boolean,
        ): AudioSink {
            return DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(enableFloatOutput)
                .setAudioProcessors(
                    arrayOf(chain.processor),
                )
                .build()
        }
    }

/**
 * Build the main player in one of its two modes. Offload mode has
 * NO audio processors (plain renderers factory) and offload
 * preferences ENABLED — not REQUIRED, so a format the audio DSP
 * cannot take is simply decoded in this same player instead of
 * failing. Gapless support is required, so an album join never
 * gains a gap for the sake of offload; speed-change support is
 * not, because eligibility already guarantees speed 1 (changing
 * speed rebuilds with the DSP chain). DSP mode is the player as
 * before, with offload explicitly disabled. Everything else —
 * media source factory, the shared live load control (buffer
 * setting), audio attributes/focus, becoming-noisy, wake mode —
 * is identical in both modes.
 */
internal fun PlaybackService.buildPlayer(offload: Boolean): ExoPlayer {
    val renderersFactory = if (offload) {
        DefaultRenderersFactory(this)
    } else {
        dspRenderersFactory(mainChain)
    }
    val built = ExoPlayer.Builder(this, renderersFactory)
        .setMediaSourceFactory(mediaSourceFactory())
        .setLoadControl(loadControl())
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build(),
            /* handleAudioFocus = */ true,
        )
        // Becoming-noisy follows the user's pause-on-disconnect choice
        // directly (updated live below) instead of pausing then racing
        // to counter-play in the broadcast receiver.
        .setHandleAudioBecomingNoisy(
            ControlBus.settings.value.sanitized().pauseOnHeadsetDisconnect,
        )
        .setWakeMode(C.WAKE_MODE_LOCAL)
        .build()
    built.trackSelectionParameters = built.trackSelectionParameters
        .buildUpon()
        .setAudioOffloadPreferences(
            TrackSelectionParameters.AudioOffloadPreferences.Builder()
                .setAudioOffloadMode(
                    if (offload) {
                        TrackSelectionParameters.AudioOffloadPreferences
                            .AUDIO_OFFLOAD_MODE_ENABLED
                    } else {
                        TrackSelectionParameters.AudioOffloadPreferences
                            .AUDIO_OFFLOAD_MODE_DISABLED
                    },
                )
                .setIsGaplessSupportRequired(offload)
                .setIsSpeedChangeSupportRequired(false)
                .build(),
        )
        .build()
    return built
}

/**
 * The forwarding player the session sees for [delegate]: external
 * surfaces (notification, Bluetooth, Android Auto, lock screen)
 * go through the same play/pause/stop/next/previous paths as the
 * UI instead of calling the raw player, so the play/pause fade,
 * restore-if-empty, manual crossfade, pause-between-tracks and
 * stop-notification behaviour apply there too. Everything else
 * delegates untouched. A fresh wrapper per player build; the
 * session is re-pointed at it on a mode swap.
 */
internal fun PlaybackService.sessionPlayerFor(delegate: ExoPlayer): ForwardingPlayer {
    val service = this
    return object : ForwardingPlayer(delegate) {
        override fun play() {
            service.play()
        }

        override fun pause() {
            service.pause()
        }

        override fun stop() {
            stopPlayback()
        }

        override fun setPlayWhenReady(playWhenReady: Boolean) {
            if (playWhenReady) {
                service.play()
            } else {
                service.pause()
            }
        }

        override fun seekTo(positionMs: Long) {
            interruptFadeForSeek()
            super.seekTo(positionMs)
        }

        override fun seekTo(mediaItemIndex: Int, positionMs: Long) {
            // A same-item seek fires no transition to cancel a fade;
            // a different item is handled by the transition listener.
            if (mediaItemIndex == delegate.currentMediaItemIndex) {
                interruptFadeForSeek()
            }
            super.seekTo(mediaItemIndex, positionMs)
        }

        // Next/previous from notification/Auto/Bluetooth go
        // through the service paths too: manual crossfade,
        // pause-between-tracks (trimmed player has no next item
        // of its own) and the suspended-queue guard all apply.
        override fun seekToNext() {
            service.next()
        }

        override fun seekToNextMediaItem() {
            service.next()
        }

        override fun seekToPrevious() {
            service.previous()
        }

        override fun seekToPreviousMediaItem() {
            service.previous()
        }
    }
}

/**
 * Crossfade's silent second player bound to the current main
 * [player]: same DSP, no audio focus. Recreated on every mode
 * swap (it holds the main player), with the fade lengths restored
 * from the current settings. It only ever runs while a crossfade
 * is enabled, which already keeps the main player in DSP mode.
 */
internal fun PlaybackService.createCrossfader(): Crossfader {
    val created = Crossfader(
        main = player,
        newHelper = {
            ExoPlayer.Builder(this, dspRenderersFactory(helperChain))
                .setMediaSourceFactory(mediaSourceFactory())
                .setLoadControl(loadControl(helper = true))
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                        .build(),
                    /* handleAudioFocus = */ false,
                )
                .setWakeMode(C.WAKE_MODE_LOCAL)
                .build()
                .also { applyDsp(DspBus.settings.value) }
        },
        trackAt = { index -> queueManager.queue.getOrNull(index) },
        scope = scope,
        userParameters = {
            val dsp = DspBus.settings.value
            if (bitPerfectState == BitPerfectState.ACTIVE) {
                PlaybackParameters.DEFAULT
            } else {
                PlaybackParameters(dsp.speed, dsp.pitchRatio)
            }
        },
        onHelperStart = {
            // Helper chain is synced here, not on every DSP tick.
            helperChain.apply(
                DspBus.settings.value.sanitized(),
                bitPerfectState == BitPerfectState.ACTIVE,
            )
            applyReplayGain()
        },
        // Play/pause fade composes with the crossfade gains.
        externalGain = { fadeGain },
        // Power Save / long screen-off: gapless joins (item 5).
        restrained = { crossfadeRestrained() },
        // Manual skip whose helper never levelled: plain seek.
        onManualSkipAborted = { target ->
            if (target in queueManager.queue.indices) {
                player.seekTo(target, 0L)
                if (needsPrepare()) player.prepare()
                publishState()
            }
        },
    )
    // Bit-perfect has room for one stream: crossfade stands down.
    val bypassed = bitPerfectState == BitPerfectState.ACTIVE
    val control = ControlBus.settings.value.sanitized()
    created.manualFadeMs =
        if (bypassed || !control.manualCrossfadeEnabled) {
            0L
        } else {
            control.manualCrossfadeMs
        }
    created.fadeMs =
        if (bypassed) 0L else DspBus.settings.value.sanitized().crossfadeMs
    return created
}

/** Offload eligibility for [dsp] under the current control settings. */
internal fun PlaybackService.offloadEligible(dsp: DspSettings): Boolean {
    val control = ControlBus.settings.value.sanitized()
    return AudioOffloadPolicy.isEligible(
        dsp = dsp,
        manualCrossfadeEnabled = control.manualCrossfadeEnabled,
        manualCrossfadeMs = control.manualCrossfadeMs,
        fallbackLatched = offloadFallbackLatched,
    )
}

/**
 * Rebuild the player when the settings now demand the other mode
 * (DSP chain vs offload). Called from applyDsp and from the
 * control-settings collector (manual crossfade lives there).
 * A settings change that makes offload ineligible also clears
 * the fallback latch, so returning to flat DSP retries offload
 * once instead of staying latched for the service's life.
 */
internal fun PlaybackService.reconcilePlayerMode(dsp: DspSettings) {
    if (!isPlayerInitialized()) return
    val control = ControlBus.settings.value.sanitized()
    val eligibleIgnoringLatch = AudioOffloadPolicy.isEligible(
        dsp = dsp,
        manualCrossfadeEnabled = control.manualCrossfadeEnabled,
        manualCrossfadeMs = control.manualCrossfadeMs,
        fallbackLatched = false,
    )
    if (!eligibleIgnoringLatch) offloadFallbackLatched = false
    val desiredOffload = eligibleIgnoringLatch && !offloadFallbackLatched
    if (desiredOffload != playerOffloadMode) {
        swapPlayer(offload = desiredOffload)
    }
}

/**
 * Replace [player] with a fresh build in the other mode,
 * preserving the exact playlist as loaded (full queue or the
 * trimmed single track), index, position, playWhenReady,
 * repeat/shuffle, playback parameters and volume. The session
 * is re-pointed at a forwarding wrapper for the new player, so
 * notification/controllers keep working; the crossfader is
 * recreated against the new main player. QueueManager, sleep
 * timer, A-B repeat, fade state and stats all live outside the
 * player and are untouched. The audible cost is one rebuffer at
 * the same position while the new player prepares.
 *
 * Ordering matters: listeners come off the old player before
 * anything mutates it, the new player is configured and prepared
 * before it gets listeners (its playlist-change events must not
 * run against the old player field), and the old player is
 * released only after the session points at the new one.
 * [forcePrepare] is the offload-failure fallback: the old player
 * sits in STATE_IDLE with an error, and playback must resume
 * instead of landing stopped.
 */
internal fun PlaybackService.swapPlayer(offload: Boolean, forcePrepare: Boolean = false) {
    val old = player
    val items = (0 until old.mediaItemCount).map { old.getMediaItemAt(it) }
    val index = old.currentMediaItemIndex
    val positionMs = old.currentPosition.coerceAtLeast(0L)
    val playWhenReady = old.playWhenReady
    val wasIdle = old.playbackState == Player.STATE_IDLE
    val repeatMode = old.repeatMode
    val shuffleModeEnabled = old.shuffleModeEnabled
    val parameters = old.playbackParameters
    old.removeListener(playerListener)
    old.removeAudioOffloadListener(offloadListener)
    // Ends any fade and normalizes the main volume to the fade
    // gain alone, which is what the new player must start at.
    // (A swap cannot land mid-crossfade: crossfade on already
    // forces DSP mode, and turning it off stops the fade first.)
    crossfader?.release()
    crossfader = null
    val volume = old.volume

    val newPlayer = buildPlayer(offload = offload)
    newPlayer.volume = volume
    newPlayer.playbackParameters = parameters
    newPlayer.repeatMode = repeatMode
    newPlayer.shuffleModeEnabled = shuffleModeEnabled
    if (items.isNotEmpty()) {
        newPlayer.setMediaItems(
            items,
            index.coerceIn(0, items.lastIndex),
            positionMs,
        )
    }
    // A stopped (STATE_IDLE) player stays stopped across the
    // swap: no prepare, so the idle notification behaviour and
    // needsPrepare() on the next play() are unchanged.
    val shouldPrepare = items.isNotEmpty() && (!wasIdle || forcePrepare)
    if (shouldPrepare) newPlayer.prepare()

    player = newPlayer
    playerOffloadMode = offload
    mediaSession?.setPlayer(sessionPlayerFor(newPlayer))
    old.release()

    crossfader = createCrossfader()
    newPlayer.addListener(playerListener)
    newPlayer.addAudioOffloadListener(offloadListener)
    // MusicFX target follows the new player's session id; the
    // listener keeps it current from here.
    DspBus.audioSessionId.value = newPlayer.audioSessionId
    updateWakeMode()
    if (shouldPrepare) newPlayer.playWhenReady = playWhenReady
    applyFadeGain()
    if (pendingFadeIn && newPlayer.isPlaying) startPendingFadeIn()
    refreshShakeRegistration()
    publishState()
    runCatching { triggerNotificationUpdate() }
        .onFailure { Log.e(PlaybackService.TAG, "Notification update failed", it) }
    Log.i(
        PlaybackService.TAG,
        "Player rebuilt in ${if (offload) "offload" else "DSP"} mode " +
            "(items=${items.size}, index=$index, positionMs=$positionMs, " +
            "playWhenReady=$playWhenReady)",
    )
}

/** Offload engagement is device/format dependent; log it, nothing more. */
internal fun PlaybackService.createOffloadListener(): ExoPlayer.AudioOffloadListener = object : ExoPlayer.AudioOffloadListener {
    override fun onOffloadedPlayback(offloadedPlayback: Boolean) {
        Log.i(PlaybackService.TAG, "Offloaded playback: $offloadedPlayback")
    }

    override fun onSleepingForOffloadChanged(sleepingForOffload: Boolean) {
        Log.i(PlaybackService.TAG, "Sleeping for offload: $sleepingForOffload")
    }
}

