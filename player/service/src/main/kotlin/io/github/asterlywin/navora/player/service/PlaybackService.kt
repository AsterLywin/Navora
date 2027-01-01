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

/**
 * Background playback: Media3 ExoPlayer + MediaSession (notification, headset and
 * Bluetooth controls come from the session), the DSP chain (EQ + ReplayGain gain),
 * the persistent queue, and the sleep timer. Gapless is ExoPlayer's playlist default.
 */
class PlaybackService : MediaLibraryService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var repository: LibraryRepository
    private lateinit var player: ExoPlayer
    private var mediaSession: MediaLibrarySession? = null
    private var lastSearchQuery: String = ""
    private var lastWidgetSignature: String = ""
    private var headsetPressCount: Int = 0
    private var headsetPressJob: Job? = null
    private var wasPlayingBeforeDisconnect: Boolean = false
    // W5: long-pause jump-back, mute pause/resume, idle auto-close.
    private var pausedAtMs: Long = 0L
    private var lastMusicVolume: Int = -1
    private var wasPlayingBeforeMute: Boolean = false
    private var muteActionInProgress: Boolean = false
    private var lastAutoCloseIdleMinutes: Int = -1
    // Auto-close idle tracking (audit item 13): when the current idle
    // stretch began, and when the position last actually progressed
    // (a stuck stream with playWhenReady=true is idle, not playing).
    private var idleSinceMs: Long = 0L
    private var lastPositionProgressAtMs: Long = 0L
    private var lastProgressPositionMs: Long = -1L
    private var lastProgressIndex: Int = -1
    /** True while the armed sleep timer came from the setting. */
    private var sleepTimerFromSettings: Boolean = false
    private var lastSleepSettingMinutes: Int = -1
    /** Between-track silence in flight (pause-between-tracks). */
    private var pauseBetweenJob: Job? = null
    /** Last Auto visibility triple, for notifyChildrenChanged. */
    private var lastAutoVisibility: AutoBrowse.Visibility? = null
    // Service-level shake (audit item 13): registered only while
    // playing a non-empty queue; proximity covers the pocket case.
    private var shakeDetector: ShakeDetector? = null
    private var shakeSensitivityApplied: Int = -1
    private var shakeRegistered: Boolean = false
    private var proximityNear: Boolean = false
    private val liveLoadControl = LiveLoadControl(
        StreamBus.settings.value.sanitized().bufferSeconds,
    )

    // One DSP chain per player: crossfade's helper must sound identical.
    // Item 5: the chain is a single processor (EQ + gain + dynamics in
    // one pass over the samples), not three processors converting the
    // buffer back and forth. It only ever sits in the non-offload
    // player; offload mode builds with no processors at all (item 1).
    private class DspChain(
        onLevel: (io.github.asterlywin.navora.core.dspmath.LevelReading) -> Unit,
        hasMeterSubscribers: () -> Boolean = { false },
    ) {
        val processor = DspChainProcessor(onLevel, hasMeterSubscribers)

        fun apply(settings: DspSettings, bypassed: Boolean) {
            processor.apply(settings, bypassed)
        }

        fun setGain(gain: Float) {
            processor.setGain(gain)
        }

        fun onTrackChanged(seedPeak: Float?) {
            processor.onTrackChanged(seedPeak)
        }
    }

    private val mainChain = DspChain(
        onLevel = { reading -> DspBus.level.value = reading },
        // Meter publishes only while the DSP page actually collects it.
        hasMeterSubscribers = { DspBus.level.subscriptionCount.value > 0 },
    )
    private val helperChain = DspChain(onLevel = { /* meter follows main */ })
    private var crossfader: Crossfader? = null

    // Crossfade restraint (playback-stability item 5): Power Save
    // mode and the current screen-off stretch, tracked by the device
    // receiver below. While restrained the crossfader starts no
    // fade and joins are gapless; see CrossfadeRules.restrained.
    private var powerSaveMode: Boolean = false
    private var screenOffSinceMs: Long = 0L

    private fun crossfadeRestrained(): Boolean = CrossfadeRules.restrained(
        powerSaveMode = powerSaveMode,
        screenOffForMs = if (screenOffSinceMs > 0L) {
            android.os.SystemClock.elapsedRealtime() - screenOffSinceMs
        } else {
            0L
        },
    )

    // Hardware audio offload (playback-stability item 1): while every
    // DSP stage is off/flat the player is built WITHOUT the processor
    // chain and with offload preferences enabled, so the compressed
    // stream can go straight to the audio DSP. Enabling any effect,
    // speed/pitch or crossfade rebuilds the player with the chain
    // (see reconcilePlayerMode/swapPlayer). [playerOffloadMode] is
    // the mode the current [player] was built in;
    // [offloadFallbackLatched] stops retrying offload after a
    // scheduling failure until the DSP settings change away and back.
    private var playerOffloadMode: Boolean = false
    private var offloadFallbackLatched: Boolean = false

    // Play/pause fade: one multiplier composed with the crossfade gain
    // (player volume = fadeGain x crossfadeGain; the DSP gain stage is
    // separate and untouched). A fade-out keeps playing until the ramp
    // reaches silence, then [pendingFadeEndAction] actually pauses or
    // stops; a fade-in starts silent and ramps once audio is playing.
    private var fadeGain: Float = 1f
    private var fadeJob: Job? = null
    private var fadeTargetGain: Float = 1f
    private var pendingFadeEndAction: FadeEndAction? = null
    private var pendingFadeIn: Boolean = false
    /** True while the fade completion itself pauses/stops the player,
     *  so the playWhenReady listener does not treat it as external. */
    private var applyingFadeEndAction: Boolean = false

    private enum class FadeEndAction { PAUSE, STOP }
    private lateinit var outputMonitor: OutputMonitor
    private var bitPerfectState: BitPerfectState = BitPerfectState.OFF
    val queueManager = QueueManager()

    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state

    private var sleepJob: Job? = null
    // Phase 6 stream state: live ICY title + bounded reconnect.
    private var streamTitle: String? = null
    private var reconnecting: Boolean = false
    private var reconnectAttempt: Int = 0
    private var reconnectJob: Job? = null
    /** W7 sleep timer (audit §4-4): full event state, not just a deadline. */
    private var sleepState: SleepTimerState? = null
    /**
     * W7: the player playlist is trimmed to the current track only while the
     * queue is suspended or the sleep timer stops at this track's end, so
     * Media3 cannot auto-advance/consume the queue. QueueManager keeps the
     * full queue; untrimming reloads it at the current index/position.
     */
    private var playerTrimmed: Boolean = false
    private var abRepeatStartMs: Long? = null
    private var abRepeatEndMs: Long? = null

    // Restore serialization: one restore job at a time; commands arriving
    // during it are arbitrated by the gate (deferred state commands,
    // pause/stop suppressing autoplay, clear/fresh queue superseding)
    // instead of racing a second restore or being lost/overridden.
    private var restoreJob: Job? = null
    private val restoreGate = RestoreGate()
    /** Surface-signature queue hash, cached by queue-list identity. */
    private val queueHashCache = QueueHashCache()
    /**
     * Bumped whenever the player queue is (re)loaded or cleared; the
     * rewrite guard captures it so a fresh queue during a file rewrite
     * is never yanked back to the rewritten track.
     */
    private var queueGeneration: Int = 0
    /**
     * A restore skipped the full queue rewrite (identity unchanged);
     * the first later meta persist must do one full save instead, so
     * persisted items left behind by deleted tracks are healed before
     * a meta index can drift against them (see restoreQueue).
     */
    private var queuePersistHealPending: Boolean = false
    /**
     * In-flight persisted-queue clear. Restores and full saves join it
     * first, so a clear issued during a restore cannot be undone by
     * the restore reading (or a save landing before) the delete.
     */
    private var pendingClearJob: Job? = null
    /** Sleep-timer-from-settings arms once, at first playback after restore. */
    private var sleepTimerFromSettingsArmed: Boolean = false
    /** Consecutive local-error auto-skips since the last STATE_READY. */
    private var consecutiveErrorSkips: Int = 0

    /**
     * In-place rewrite guard for the current track's file (tag/lyrics
     * edit while playing): captured position/intent at rewrite start,
     * and whether the player errored on the truncated file meanwhile
     * (that error must not auto-skip; finish reopens the same track).
     */
    private data class RewriteGuard(
        val trackId: Long,
        /** Queue index at rewrite start — the restore target. Never
         *  re-read at finish: the player can transiently report 0
         *  during the rewrite and that reset the queue to track 1. */
        val capturedQueueIndex: Int,
        val capturedPositionMs: Long,
        val wasPlaying: Boolean,
        val startedAtElapsedMs: Long,
        /** [queueGeneration] at rewrite start. */
        val queueGeneration: Int,
        var errored: Boolean = false,
        /**
         * The user explicitly moved (skip/seek/pick) or the track
         * ended naturally during the rewrite: the finish handler must
         * not restore over their new position/track.
         */
        var userMoved: Boolean = false,
    )
    private var rewriteGuard: RewriteGuard? = null
    /** Serial conflated persist (see launchPersist). */
    private var persistJob: Job? = null
    private var persistJobIsFull: Boolean = false
    /** True while our own media-style FGS notification (widget command) is up. */
    private var ownForegroundNotification: Boolean = false

    /**
     * Favorite state toggled from a remote surface (notification heart),
     * by track id. The queue's [Track] copies are immutable snapshots and
     * QueueManager has no replace-track API, so without this the heart
     * would keep showing the state from when the queue was loaded.
     */
    private val favoriteOverrides = mutableMapOf<Long, Boolean>()

    /** Cached-cover index (see [cachedArtworkFile]), keyed by dir mtime. */
    private var artworkIndex: Map<String, java.io.File> = emptyMap()
    private var artworkIndexDirModified: Long = -1L

    /** Track URIs whose embedded artwork extraction was already attempted. */
    private val artworkExtractionAttempted = mutableSetOf<String>()
    private var artworkExtractionJob: Job? = null

    /** True after an explicit STOP hid the idle notification (see stopPlayback). */
    private var idleNotificationSuppressed: Boolean = false

    private fun setIdleNotificationSuppressed(suppressed: Boolean) {
        if (idleNotificationSuppressed == suppressed) return
        idleNotificationSuppressed = suppressed
        runCatching {
            setShowNotificationForIdlePlayer(
                if (suppressed) {
                    SHOW_NOTIFICATION_FOR_IDLE_PLAYER_NEVER
                } else {
                    SHOW_NOTIFICATION_FOR_IDLE_PLAYER_ALWAYS
                },
            )
        }.onFailure { Log.e(TAG, "Idle notification mode change failed", it) }
    }

    // Phase 2 statistics: listened time accumulates per media item while
    // actually playing; a play is counted once per item instance.
    private var listenedMsForItem: Long = 0L
    private var flushedMsForItem: Long = 0L
    private var lastTickAtMs: Long = 0L
    private var playCountedForItem: Boolean = false
    /** Set from settings by the app; automatic resume bookmarks on/off. */
    var autoBookmarkEnabled: Boolean = true

    /**
     * Last auto-bookmark actually written (track + position), so the
     * periodic save can skip its delete+insert until the position
     * moved [TickerPolicy.AUTO_BOOKMARK_MIN_MOVE_MS] (see
     * [saveAutoBookmark]). Null track = nothing written this session.
     */
    private var lastAutoBookmarkTrackId: Long? = null
    private var lastAutoBookmarkPositionMs: Long = 0L

    /**
     * Data source chain: http/https streams (radio, stream URLs) through
     * OkHttp with the user's User-Agent + proxy, navora-net:// locators
     * resolved (with Keystore credentials) by the network module, and
     * local/content via Media3 defaults. UA/proxy/timeout are read at
     * every stream open, so setting changes apply to the next stream or
     * reconnect without restarting the service. HLS items (.m3u8 /
     * HLS MIME type) route to HlsMediaSource over the same data-source
     * factory, so playlists and segments get the same UA/proxy.
     */
    private fun mediaSourceFactory(): MediaSource.Factory {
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

    private fun loadControl(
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
    private fun dspRenderersFactory(chain: DspChain) =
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
    private fun buildPlayer(offload: Boolean): ExoPlayer {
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
    private fun sessionPlayerFor(delegate: ExoPlayer): ForwardingPlayer =
        object : ForwardingPlayer(delegate) {
            override fun play() {
                this@PlaybackService.play()
            }

            override fun pause() {
                this@PlaybackService.pause()
            }

            override fun stop() {
                stopPlayback()
            }

            override fun setPlayWhenReady(playWhenReady: Boolean) {
                if (playWhenReady) {
                    this@PlaybackService.play()
                } else {
                    this@PlaybackService.pause()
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
                this@PlaybackService.next()
            }

            override fun seekToNextMediaItem() {
                this@PlaybackService.next()
            }

            override fun seekToPrevious() {
                this@PlaybackService.previous()
            }

            override fun seekToPreviousMediaItem() {
                this@PlaybackService.previous()
            }
        }

    /**
     * Crossfade's silent second player bound to the current main
     * [player]: same DSP, no audio focus. Recreated on every mode
     * swap (it holds the main player), with the fade lengths restored
     * from the current settings. It only ever runs while a crossfade
     * is enabled, which already keeps the main player in DSP mode.
     */
    private fun createCrossfader(): Crossfader {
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
    private fun offloadEligible(dsp: DspSettings): Boolean {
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
    private fun reconcilePlayerMode(dsp: DspSettings) {
        if (!::player.isInitialized) return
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
    private fun swapPlayer(offload: Boolean, forcePrepare: Boolean = false) {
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
            .onFailure { Log.e(TAG, "Notification update failed", it) }
        Log.i(
            TAG,
            "Player rebuilt in ${if (offload) "offload" else "DSP"} mode " +
                "(items=${items.size}, index=$index, positionMs=$positionMs, " +
                "playWhenReady=$playWhenReady)",
        )
    }

    /** Offload engagement is device/format dependent; log it, nothing more. */
    private val offloadListener = object : ExoPlayer.AudioOffloadListener {
        override fun onOffloadedPlayback(offloadedPlayback: Boolean) {
            Log.i(TAG, "Offloaded playback: $offloadedPlayback")
        }

        override fun onSleepingForOffloadChanged(sleepingForOffload: Boolean) {
            Log.i(TAG, "Sleeping for offload: $sleepingForOffload")
        }
    }

    override fun onCreate() {
        super.onCreate()
        // Cold start (audit item 1): load persisted settings ourselves
        // before anything decides from them. A widget/headset/Auto
        // start in a fresh process must not run on defaults until an
        // Activity opens; the collectors below apply the loaded
        // values live, and restore/browse/headset paths await the
        // loaded gate before deciding.
        PersistedSettings.ensureLoaded(applicationContext)
        repository = LibraryRepository(NavoraDatabase.get(this))
        // Excluded folders apply to this repository too (Auto browse,
        // smart playlists): it is a separate instance from the app's,
        // and without this wiring a cold service leaked excluded
        // tracks into Auto/search. Reads the persisted-settings
        // mirror, so it is live once the cold load lands and follows
        // every later settings edit.
        repository.excludedFoldersProvider = {
            PersistedSettings.settings.value?.excludedFolders ?: emptySet()
        }
        outputMonitor = OutputMonitor(this)
        // Crossfade restraint starting state (item 5); the device
        // receiver keeps both values current from here. A service
        // started screen-off (headset/widget) counts the stretch
        // from now, so restraint lands after the long threshold,
        // not immediately.
        runCatching {
            val power = getSystemService(Context.POWER_SERVICE) as? PowerManager
            powerSaveMode = power?.isPowerSaveMode == true
            if (power?.isInteractive == false) {
                screenOffSinceMs = android.os.SystemClock.elapsedRealtime()
            }
        }.onFailure { Log.e(TAG, "Power state read failed", it) }

        // Built in whichever mode the current settings dictate
        // (defaults on a cold start = offload); the collectors below
        // reconcile the mode when the persisted settings land.
        playerOffloadMode = offloadEligible(DspBus.settings.value)
        player = buildPlayer(offload = playerOffloadMode)

        player.addListener(playerListener)
        player.addAudioOffloadListener(offloadListener)
        // MusicFX target: the real session id, kept current by the
        // listener's onAudioSessionIdChanged below.
        DspBus.audioSessionId.value = player.audioSessionId

        // The session gets a forwarding player so external surfaces
        // (notification, Bluetooth, Android Auto, lock screen) go
        // through the same play/pause/stop paths as the UI instead of
        // calling the raw player: that is what makes the play/pause
        // fade, restore-if-empty and stop-notification behaviour apply
        // there too. Everything else delegates untouched.
        val sessionPlayer = sessionPlayerFor(player)

        mediaSession = MediaLibrarySession.Builder(this, sessionPlayer, libraryCallback)
            .apply { nowPlayingContentIntent()?.let { setSessionActivity(it) } }
            .build()
        // Bookmark from remote surfaces (audit item 12): a custom
        // session command (advertised in onConnect like every
        // ControlCommand) plus a custom-layout button so Android
        // Auto / wearables can actually reach it.
        runCatching {
            mediaSession?.setCustomLayout(
                listOf(
                    CommandButton.Builder(CommandButton.ICON_BOOKMARK_UNFILLED)
                        .setSessionCommand(
                            SessionCommand(
                                COMMAND_PREFIX + ControlCommand.ADD_BOOKMARK.name,
                                Bundle.EMPTY,
                            ),
                        )
                        .setDisplayName(getString(R.string.notification_bookmark_add))
                        .build(),
                ),
            )
        }.onFailure { Log.e(TAG, "Setting custom layout failed", it) }

        // Full media notification (cover, controls, favorite/stop) instead
        // of Media3's default provider: same ID/channel as our own
        // foreground notification so the two replace each other in place.
        setMediaNotificationProvider(
            NavoraMediaNotificationProvider(
                context = this,
                notificationId = COMMAND_NOTIFICATION_ID,
                channelId = COMMAND_CHANNEL_ID,
                isCurrentFavorite = { currentFavorite() },
                // Batch E button set via the persisted-settings
                // mirror (cold starts included); shuffle/repeat
                // icons reflect the live queue state.
                notificationButtons = {
                    PersistedSettings.settings.value?.notificationButtons
                        ?: AppearanceLogic.DEFAULT_NOTIFICATION_BUTTONS
                },
                isShuffleOn = { queueManager.shuffle },
                repeatMode = { queueManager.repeat },
            ),
        )
        // Paused-with-queue (and idle-after-error) keeps its notification.
        // An empty queue cannot leave a zombie: Media3's
        // shouldShowNotification returns false for an empty timeline and
        // removes the notification (verified in media3-session 1.11.1).
        // An explicit STOP switches this to NEVER until the next play
        // (see stopPlayback), so the stop button actually dismisses it.
        setShowNotificationForIdlePlayer(SHOW_NOTIFICATION_FOR_IDLE_PLAYER_ALWAYS)
        // Register the session with MediaSessionService: without
        // addSession its MediaNotificationManager never sees the
        // session, so playback ran with no notification and no
        // foreground promotion at all (Aster, 0.5.0: music playing,
        // shade empty). triggerNotificationUpdate() iterates the
        // registered sessions, so it was a no-op too.
        mediaSession?.let { addSession(it) }

        crossfader = createCrossfader()

        // Live DSP settings from the UI, coalesced: a slider drag emits per
        // frame and each apply rebuilds EQ coefficients (measured ~0.2-0.35
        // ms of curve math per chain on a fast JVM, several x that on the
        // target phone) plus output-device queries, all on Main. Apply at
        // most every DSP_COALESCE_MS, always trailing with the latest value
        // so the final position is never lost.
        scope.launch {
            var lastAppliedAt = 0L
            var pending: DspSettings? = null
            var trailing: Job? = null
            DspBus.settings.collect { settings ->
                if (settings == pending) return@collect
                pending = settings
                val now = android.os.SystemClock.elapsedRealtime()
                val wait = DSP_COALESCE_MS - (now - lastAppliedAt)
                if (wait <= 0L) {
                    trailing?.cancel()
                    trailing = null
                    lastAppliedAt = now
                    applyDsp(settings)
                } else if (trailing?.isActive != true) {
                    trailing = launch {
                        delay(wait)
                        lastAppliedAt = android.os.SystemClock.elapsedRealtime()
                        pending?.let { applyDsp(it) }
                    }
                }
            }
        }

        // Position ticker for the UI + periodic queue persistence. While
        // paused/empty it must not publish a fresh state 2x/s forever
        // (allocation + StateFlow emission + widget signature string on
        // Main, waking every collector): it polls slowly and publishes
        // only when something visible actually changed. While playing
        // with no foreground UI subscriber the position publish drops
        // to [TickerPolicy.BACKGROUND_PUBLISH_MS] — the notification is
        // Media3's own (it reads the player, not this state) and the
        // widget interpolates from the sampled position, so neither
        // goes stale; only collectors nobody sees stop waking 2x/s.
        // The loop itself stays at 500ms: A-B repeat, listened-time
        // accounting and stuck-stream detection need it. Explicit
        // actions (seek/pause/transition) still publish immediately.
        scope.launch {
            var ticks = 0
            var lastIdleKey: String? = null
            var lastTickerPublishAtMs = 0L
            var lastPeriodicPersistAtMs =
                android.os.SystemClock.elapsedRealtime()
            var wasPlaying = false
            while (true) {
                val active = ::player.isInitialized &&
                    (player.isPlaying || player.playWhenReady)
                delay(if (active) TickerPolicy.UI_PUBLISH_MS else 2_000L)
                if (::player.isInitialized) {
                    val now = System.currentTimeMillis()
                    val elapsedNow = android.os.SystemClock.elapsedRealtime()
                    if (player.isPlaying && lastTickAtMs > 0) {
                        listenedMsForItem += (now - lastTickAtMs).coerceIn(0L, 2_000L)
                    }
                    lastTickAtMs = now
                    // A-B part repeat: loop back to A once B is reached.
                    val abStart = abRepeatStartMs
                    val abEnd = abRepeatEndMs
                    if (player.isPlaying && abStart != null && abEnd != null &&
                        abEnd > abStart && player.currentPosition >= abEnd
                    ) {
                        player.seekTo(abStart)
                    }
                    if (player.isPlaying || player.playWhenReady) {
                        lastIdleKey = null
                        if (TickerPolicy.shouldPublishPosition(
                                hasUiSubscriber =
                                    PlaybackBus.uiSubscriberCount.value > 0,
                                msSinceLastPublish =
                                    elapsedNow - lastTickerPublishAtMs,
                            )
                        ) {
                            lastTickerPublishAtMs = elapsedNow
                            publishState()
                        }
                    } else {
                        val key = listOf(
                            player.currentMediaItemIndex,
                            player.currentPosition,
                            player.playbackState,
                            queueManager.queue.size,
                            queueManager.currentIndex,
                            streamTitle,
                            reconnecting,
                            sleepState?.endsAtMs,
                            sleepState?.tracksRemaining,
                            sleepState?.waitingForTrackFinish,
                            abRepeatStartMs,
                            abRepeatEndMs,
                            _state.value.errorMessage,
                        ).joinToString("|")
                        if (key != lastIdleKey) {
                            lastIdleKey = key
                            publishState()
                        }
                    }
                    // Position progress for stuck-stream idle
                    // detection: any forward movement (or a track
                    // change) counts as alive.
                    val progressIndex = player.currentMediaItemIndex
                    val progressPosition = player.currentPosition
                    if (progressIndex != lastProgressIndex ||
                        progressPosition > lastProgressPositionMs + 250L
                    ) {
                        lastProgressIndex = progressIndex
                        lastProgressPositionMs = progressPosition
                        lastPositionProgressAtMs = now
                    }
                    checkIdleAutoClose(now)
                    ticks++
                    // Periodic persist: every
                    // [TickerPolicy.PERSIST_INTERVAL_MS] of playing,
                    // not every 5s. Pause/transition/close persist
                    // immediately on their own paths, so this only
                    // bounds what a process death can lose. The
                    // interval restarts when playback (re)starts, so
                    // a resume does not write at once.
                    if (player.isPlaying && !wasPlaying) {
                        lastPeriodicPersistAtMs = elapsedNow
                    }
                    wasPlaying = player.isPlaying
                    if (player.isPlaying &&
                        TickerPolicy.shouldPersistPeriodically(
                            elapsedNow - lastPeriodicPersistAtMs,
                        )
                    ) {
                        lastPeriodicPersistAtMs = elapsedNow
                        // Position tick: meta row only, never a queue rewrite.
                        persistQueueMeta()
                        saveAutoBookmark()
                    }
                    if (ticks % 20 == 0) publishOutput()
                }
            }
        }

        registerVolumeObserver()
        // Live control settings: every change (Activity edit or the
        // cold persisted load landing) applies without a restart.
        scope.launch {
            ControlBus.settings.collect { settings ->
                val safe = settings.sanitized()
                if (::player.isInitialized) {
                    player.setHandleAudioBecomingNoisy(safe.pauseOnHeadsetDisconnect)
                }
                val minutes = safe.autoCloseIdleMinutes
                if (minutes != lastAutoCloseIdleMinutes) {
                    lastAutoCloseIdleMinutes = minutes
                    // The idle window starts when the setting turns
                    // on, not retroactively from an old pause.
                    idleSinceMs = 0L
                    refreshIdleCloseTimer()
                }
                // Auto-bookmark / smart shuffle used to arrive only
                // from the Activity; they ride the mirror now.
                autoBookmarkEnabled = safe.autoBookmarkEnabled
                if (queueManager.queue.isNotEmpty() &&
                    safe.smartShuffle != queueManager.smartShuffle
                ) {
                    setSmartShuffle(safe.smartShuffle)
                }
                // Manual crossfade length/enable, live.
                crossfader?.manualFadeMs =
                    if (safe.manualCrossfadeEnabled) safe.manualCrossfadeMs else 0L
                // Manual crossfade also gates hardware offload.
                reconcilePlayerMode(DspBus.settings.value)
                // Pause-between-tracks holds advance by trimming;
                // toggling it reconciles the player playlist.
                refreshPlayerTrim()
                // Android Auto visibility: tell connected controllers
                // the tree changed instead of serving a cached one.
                val visibility = AutoBrowse.Visibility(
                    showLibrary = safe.showLibraryInAuto,
                    showFavorites = safe.showFavoritesInAuto,
                    showFolders = safe.showFoldersInAuto,
                )
                if (visibility != lastAutoVisibility) {
                    val first = lastAutoVisibility == null
                    lastAutoVisibility = visibility
                    if (!first) notifyAutoTreeChanged(visibility)
                }
                // Sleep-timer setting applies live (audit item 12).
                if (safe.sleepTimerMinutes != lastSleepSettingMinutes) {
                    val first = lastSleepSettingMinutes < 0
                    lastSleepSettingMinutes = safe.sleepTimerMinutes
                    if (!first) applySleepTimerSetting(safe.sleepTimerMinutes)
                }
                refreshShakeRegistration()
            }
        }
        // Stream buffer applies live to the running player.
        scope.launch {
            StreamBus.settings.collect { settings ->
                liveLoadControl.updateBufferSeconds(
                    settings.sanitized().bufferSeconds,
                )
            }
        }
        // Notification-button set edits apply to the live
        // notification, not only at the next track change.
        scope.launch {
            var lastButtons: Set<NotificationButton>? = null
            PersistedSettings.settings.collect { settings ->
                val buttons = settings?.notificationButtons ?: return@collect
                if (lastButtons != null && buttons != lastButtons) {
                    runCatching { triggerNotificationUpdate() }
                        .onFailure {
                            Log.e(TAG, "Notification update failed", it)
                        }
                }
                lastButtons = buttons
            }
        }
        // First playback can start before persisted settings land
        // (fresh queue, no restore): arm the settings sleep timer
        // when the load arrives instead of never.
        scope.launch {
            PersistedSettings.loaded.collect { loaded ->
                if (loaded && ::player.isInitialized &&
                    player.playWhenReady && queueManager.queue.isNotEmpty()
                ) {
                    maybeArmSleepTimerFromSettings()
                }
            }
        }
        registerDeviceReceiver()
        restoreQueue()
        instance.value = this
    }

    /**
     * Wired headset and Bluetooth connect/disconnect behaviour (phase 5),
     * driven by [ControlBus] settings. Every path is guarded: a device
     * event with an empty queue or a deleted track does nothing.
     */
    private val deviceReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val settings = ControlBus.settings.value.sanitized()
            when (intent.action) {
                AudioManager.ACTION_HEADSET_PLUG -> {
                    val plugged = intent.getIntExtra("state", 0) == 1
                    if (plugged) {
                        if (settings.resumeOnHeadsetConnect) play()
                    } else {
                        wasPlayingBeforeDisconnect = ::player.isInitialized && player.isPlaying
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
                    wasPlayingBeforeDisconnect = ::player.isInitialized && player.isPlaying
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
    private val volumeObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            if (!::player.isInitialized) return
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

    private fun registerVolumeObserver() {
        runCatching {
            lastMusicVolume = getSystemService(AudioManager::class.java)
                ?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: -1
            contentResolver.registerContentObserver(
                Settings.System.CONTENT_URI,
                true,
                volumeObserver,
            )
        }.onFailure { Log.e(TAG, "Volume observer registration failed", it) }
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
    private fun refreshIdleCloseTimer() {
        checkIdleAutoClose(System.currentTimeMillis())
    }

    private fun checkIdleAutoClose(nowMs: Long) {
        if (!::player.isInitialized) return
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
    private fun closeAppForIdle() {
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
            .onFailure { Log.e(TAG, "Finishing activity for auto-close failed", it) }
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
            .onFailure { Log.e(TAG, "stopForeground failed", it) }
        stopSelf()
    }

    /** Tell Android Auto controllers the browse tree changed. */
    private fun notifyAutoTreeChanged(visibility: AutoBrowse.Visibility) {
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
        }.onFailure { Log.e(TAG, "notifyChildrenChanged failed", it) }
    }

    /**
     * Sleep-timer setting changed while the service lives: apply it
     * now instead of at the next service start. Turning it on while
     * playing arms from now; while paused it arms at the next play
     * (the existing first-play path). Turning it off cancels only a
     * timer the setting itself armed — a plan the user set in the
     * sleep dialog is theirs and stays.
     */
    private fun applySleepTimerSetting(minutes: Int) {
        if (minutes > 0) {
            sleepTimerFromSettingsArmed = false
            if (::player.isInitialized &&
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

    private val shakeListener = object : SensorEventListener {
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
                            isPlaying = ::player.isInitialized && player.isPlaying,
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
    private fun refreshShakeRegistration() {
        val control = ControlBus.settings.value.sanitized()
        val want = ShakeGuard.shouldRegister(
            shakeEnabled = control.shakeEnabled,
            isPlaying = ::player.isInitialized && player.isPlaying,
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
    private fun applyJumpBackIfNeeded() {
        val pausedAt = pausedAtMs
        pausedAtMs = 0L
        if (pausedAt <= 0L || !::player.isInitialized) return
        if (!ControlBus.settings.value.sanitized().jumpBackAfterLongPause) return
        if (System.currentTimeMillis() - pausedAt <= LONG_PAUSE_MS) return
        if (queueManager.isEmpty || player.currentPosition <= 0L) return
        player.seekTo((player.currentPosition - JUMP_BACK_MS).coerceAtLeast(0L))
    }

    private fun registerDeviceReceiver() {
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
        }.onFailure { Log.e(TAG, "Device receiver registration failed", it) }
    }

    override fun onGetSession(
        controllerInfo: MediaSession.ControllerInfo,
    ): MediaLibrarySession? = mediaSession

    /**
     * Widget/Tile command entry point. A surface that cannot bind (dead
     * process) starts this service with [ACTION_COMMAND] + [EXTRA_COMMAND]
     * ("TOGGLE"/"NEXT"/"PREVIOUS", any [ControlCommand] name works) via
     * startForegroundService. That contract requires startForeground()
     * promptly: Media3 only promotes once playback is user-engaged, so when
     * nothing is playing we post our own media-style foreground notification
     * first, run the command (restoring the persisted queue if needed), and
     * then either hand the foreground slot to Media3 (playing) or drop it
     * with STOP_FOREGROUND_REMOVE (still not playing). Everything else
     * (media-button intents) stays with MediaSessionService.
     */
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action != ACTION_COMMAND) {
            return super.onStartCommand(intent, flags, startId)
        }
        val command = intent.getStringExtra(EXTRA_COMMAND)
            ?.let { name -> ControlCommand.entries.firstOrNull { it.name == name } }
            ?: ControlCommand.TOGGLE
        val engaged = ::player.isInitialized &&
            (player.isPlaying || player.playWhenReady)
        if (!engaged) postOwnForegroundNotification()
        runCommand(command) { settleOwnForegroundNotification() }
        if (ownForegroundNotification) {
            // Safety net: a hung restore must not leave our notification up
            // forever (the FGS contract is already satisfied by posting it).
            scope.launch {
                delay(OWN_FOREGROUND_TIMEOUT_MS)
                settleOwnForegroundNotification()
            }
        }
        return START_STICKY
    }

    /**
     * Tap target for both notifications: the app, opened on now-playing.
     * The extra key/value mirror MainActivity's EXTRA_SHORTCUT /
     * SHORTCUT_NOW_PLAYING literals; this module cannot depend on :app.
     */
    private fun nowPlayingContentIntent(): PendingIntent? =
        packageManager.getLaunchIntentForPackage(packageName)?.let { intent ->
            intent.putExtra(EXTRA_SHORTCUT_KEY, SHORTCUT_NOW_PLAYING_VALUE)
            PendingIntent.getActivity(
                this,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

    /** Service PendingIntent running one [ControlCommand] via [ACTION_COMMAND]. */
    private fun commandPendingIntent(command: ControlCommand): PendingIntent {
        val intent = Intent(this, PlaybackService::class.java)
            .setAction(ACTION_COMMAND)
            .putExtra(EXTRA_COMMAND, command.name)
        return PendingIntent.getService(
            this,
            // Distinct request code per command, or the extras would
            // collapse into whichever PendingIntent was created first.
            command.ordinal,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun postOwnForegroundNotification() {
        runCatching {
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(
                NotificationChannel(
                    COMMAND_CHANNEL_ID,
                    getString(R.string.notification_channel_playback),
                    NotificationManager.IMPORTANCE_LOW,
                ),
            )
            val track = queueManager.current
            val notification = buildOwnMediaNotification(
                context = this,
                channelId = COMMAND_CHANNEL_ID,
                title = notificationContentTitle(
                    track?.title,
                    getString(R.string.auto_app_name),
                ),
                text = notificationContentText(track?.artistDisplay, track?.album),
                largeIcon = track?.let { decodeNotificationArtwork(it) },
                isPlaying = ::player.isInitialized && player.playWhenReady,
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
                    COMMAND_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
                )
            } else {
                startForeground(COMMAND_NOTIFICATION_ID, notification)
            }
            ownForegroundNotification = true
        }.onFailure { Log.e(TAG, "Posting command foreground notification failed", it) }
    }

    /**
     * Large icon for our own notification: the full-resolution cached
     * cover when present, else the track's artwork URI (MediaStore
     * thumbnail), decoded downsampled to <=512px. Bounded synchronous
     * decode: this runs on the widget-command path, which must call
     * startForeground promptly, and 512px is a few ms from a local file.
     */
    private fun decodeNotificationArtwork(track: Track): android.graphics.Bitmap? {
        cachedArtworkFile(track.uri)?.let { file ->
            ArtworkCache.decodeDownsampled(file, NOTIFICATION_ARTWORK_MAX_PX)
                ?.let { return it }
        }
        val uri = track.artworkUri?.let { runCatching { Uri.parse(it) }.getOrNull() }
            ?: return null
        return ArtworkCache.decodeDownsampled(this, uri, NOTIFICATION_ARTWORK_MAX_PX)
    }

    /**
     * After a widget command: playing means Media3 owns the foreground
     * notification now (prompt it to replace ours); not playing means drop
     * ours and let Media3 repost its paused notification if it wants one.
     */
    private fun settleOwnForegroundNotification() {
        if (!ownForegroundNotification) return
        ownForegroundNotification = false
        val engaged = ::player.isInitialized &&
            (player.isPlaying || player.playWhenReady) &&
            player.playbackState != Player.STATE_ENDED &&
            player.playbackState != Player.STATE_IDLE
        if (engaged) {
            runCatching { triggerNotificationUpdate() }
                .onFailure { Log.e(TAG, "Notification handover failed", it) }
        } else {
            runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
                .onFailure { Log.e(TAG, "stopForeground failed", it) }
            runCatching { triggerNotificationUpdate() }
                .onFailure { Log.e(TAG, "Notification update failed", it) }
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        flushItemStats(completed = false)
        saveAutoBookmark(force = true)
        // The task going away is a close: persist the exact position
        // now instead of waiting for the periodic tick, even though
        // playback itself keeps going in the background.
        persistQueueMeta()
        // Keep playing in the background; stop only when paused with an empty queue.
        if (::player.isInitialized && !player.isPlaying && queueManager.isEmpty) stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        DspBus.audioSessionId.value = 0
        runCatching { unregisterReceiver(deviceReceiver) }
        runCatching { contentResolver.unregisterContentObserver(volumeObserver) }
        headsetPressJob?.cancel()
        fadeJob?.cancel()
        fadeJob = null
        pendingFadeEndAction = null
        pendingFadeIn = false
        pauseBetweenJob?.cancel()
        if (shakeRegistered) {
            runCatching {
                (getSystemService(Context.SENSOR_SERVICE) as? SensorManager)
                    ?.unregisterListener(shakeListener)
            }
            shakeRegistered = false
        }
        restoreJob?.cancel()
        artworkExtractionJob?.cancel()
        crossfader?.release()
        crossfader = null
        if (::outputMonitor.isInitialized) outputMonitor.clearBitPerfect()
        // Final surface update (playing=false) + synchronous-ish persist:
        // the scope is about to be cancelled, so an async persist here
        // would simply never run.
        broadcastFinalSurfaceState()
        saveAutoBookmarkBlocking()
        persistQueueBlocking()
        PlaybackBus.state.value = PlaybackState()
        instance.value = null
        mediaSession?.run {
            removeSession(this)
            player.release()
            release()
        }
        mediaSession = null
        scope.cancel()
        super.onDestroy()
    }

    // Queue control (called by ServicePlaybackController, main thread) ----------

    fun playQueue(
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

    fun playNext(track: Track) {
        val wasEmpty = queueManager.isEmpty
        if (wasEmpty) restoreGate.supersede()
        queueManager.playNext(track)
        if (wasEmpty) {
            loadQueueIntoPlayer(0, 0L, playWhenReady = true)
        } else {
            if (!playerTrimmed) player.addMediaItem(
                (queueManager.currentIndex + 1).coerceIn(0, player.mediaItemCount),
                track.toMediaItem(),
            )
            publishState()
            persistQueue()
        }
    }

    fun addToQueue(track: Track) {
        val wasEmpty = queueManager.isEmpty
        if (wasEmpty) restoreGate.supersede()
        queueManager.addToQueue(track)
        if (wasEmpty) {
            loadQueueIntoPlayer(0, 0L, playWhenReady = false)
        } else {
            if (!playerTrimmed) player.addMediaItem(track.toMediaItem())
            publishState()
            persistQueue()
        }
    }

    fun addToQueueBeginning(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        val wasEmpty = queueManager.isEmpty
        if (wasEmpty) restoreGate.supersede()
        markRewriteUserMoved()
        queueManager.addToQueueBeginning(tracks)
        if (wasEmpty) {
            loadQueueIntoPlayer(0, 0L, playWhenReady = false)
        } else {
            if (!playerTrimmed) player.addMediaItems(0, tracks.map { it.toMediaItem() })
            publishState()
            persistQueue()
        }
    }

    fun addAllToQueue(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        val wasEmpty = queueManager.isEmpty
        if (wasEmpty) restoreGate.supersede()
        queueManager.addAllToQueue(tracks)
        if (wasEmpty) {
            loadQueueIntoPlayer(0, 0L, playWhenReady = false)
        } else {
            if (!playerTrimmed) player.addMediaItems(tracks.map { it.toMediaItem() })
            publishState()
            persistQueue()
        }
    }

    fun playNextAll(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        val wasEmpty = queueManager.isEmpty
        if (wasEmpty) restoreGate.supersede()
        queueManager.playNextAll(tracks)
        if (wasEmpty) {
            loadQueueIntoPlayer(0, 0L, playWhenReady = true)
        } else {
            if (!playerTrimmed) player.addMediaItems(
                (queueManager.currentIndex + 1).coerceIn(0, player.mediaItemCount),
                tracks.map { it.toMediaItem() },
            )
            publishState()
            persistQueue()
        }
    }

    fun removeFromQueue(index: Int) {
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

    fun moveInQueue(fromIndex: Int, toIndex: Int) {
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

    fun clearQueue() {
        // Clearing during a restore must not be resurrected by it.
        restoreGate.supersede()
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
            .onFailure { Log.e(TAG, "Notification update failed", it) }
        publishState()
        pendingClearJob = scope.launch {
            runCatching { repository.clearQueue() }
                .onFailure { Log.e(TAG, "Clearing persisted queue failed", it) }
        }
    }

    /** Explicit user move during a file rewrite: finish must not restore. */
    private fun markRewriteUserMoved() {
        rewriteGuard?.userMoved = true
    }

    /**
     * Cold command against a still-empty queue: while a restore is in
     * flight, [action] is queued to run on the restored queue (arrival
     * order) instead of acting on the empty manager and being lost.
     * True = deferred, caller returns. Playback actions (next/previous)
     * pass [playback] so a later pause/stop can still cancel them.
     */
    private fun deferUntilRestored(
        playback: Boolean = false,
        action: () -> Unit,
    ): Boolean = queueManager.isEmpty && restoreGate.defer(playback, action)

    /**
     * True when the player needs prepare() before it can play again: after
     * stop() (STATE_IDLE) or after an error. Plain player.play() there is a
     * silent no-op, which is how "play does nothing after stop/error" felt.
     */
    private fun needsPrepare(): Boolean =
        player.playbackState == Player.STATE_IDLE || player.playerError != null

    fun play() {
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

    fun pause() {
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

    fun togglePlayPause() {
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

    private fun playPauseFadeMs(): Int =
        ControlBus.settings.value.sanitized().playPauseFadeMs

    /** Write fadeGain x crossfadeGain to the player(s), exactly. */
    private fun applyFadeGain() {
        if (!::player.isInitialized) return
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
    private fun startFadeRamp(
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
                delay(minOf(FADE_TICK_MS, durationMs - elapsed))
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
    private fun completeFadeEndAction() {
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
    private fun cancelFadeRamp(restoreGain: Float?) {
        fadeJob?.cancel()
        fadeJob = null
        pendingFadeEndAction = null
        if (restoreGain != null) {
            fadeGain = restoreGain.coerceIn(0f, 1f)
            applyFadeGain()
        }
    }

    /** Start the fade-in once audio is actually playing. */
    private fun startPendingFadeIn() {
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
    private fun interruptFadeForSeek() {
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

    fun next() {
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
    private fun tryManualCrossfadeTo(targetIndex: Int): Boolean {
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

    private fun nextInternal() {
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

    fun previous() {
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

    private fun previousInternal() {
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
    fun previousTrack() {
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

    private fun previousTrackInternal() {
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

    fun seekTo(positionMs: Long) {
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

    fun seekToIndex(index: Int) {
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
    fun setQueueSuspended(suspended: Boolean) {
        if (deferUntilRestored { setQueueSuspended(suspended) }) return
        if (queueManager.suspended == suspended) return
        queueManager.setSuspended(suspended)
        if (suspended) crossfader?.stop()
        refreshPlayerTrim()
        publishState()
        persistQueue()
    }

    fun setShuffle(enabled: Boolean) {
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

    fun setSmartShuffle(enabled: Boolean) {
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

    fun setRepeat(mode: RepeatMode) {
        if (deferUntilRestored { setRepeat(mode) }) return
        queueManager.repeat = mode
        refreshPlayerTrim()
        publishState()
        persistQueueMeta()
        // The notification repeat icon is state-aware; setShuffle
        // reloads the queue (player events rebuild it), repeat does
        // not touch the player playlist the same way.
        runCatching { triggerNotificationUpdate() }
            .onFailure { Log.e(TAG, "Notification update failed", it) }
    }

    fun setSleepTimer(minutes: Int) {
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
    fun setSleepTimerPlan(plan: SleepTimerPlan?) {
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

    private fun onSleepTimeFired() {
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
    fun cycleAbRepeat() {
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

    fun stopPlayback() {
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

    fun seekForward() {
        if (deferUntilRestored { seekForward() }) return
        val step = ControlBus.settings.value.sanitized().seekStepSeconds * 1_000L
        val duration = player.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
        seekTo((player.currentPosition + step).coerceAtMost(duration))
    }

    fun seekBackward() {
        if (deferUntilRestored { seekBackward() }) return
        val step = ControlBus.settings.value.sanitized().seekStepSeconds * 1_000L
        seekTo((player.currentPosition - step).coerceAtLeast(0L))
    }

    fun toggleShuffle() {
        if (deferUntilRestored { toggleShuffle() }) return
        setShuffle(!queueManager.shuffle)
    }

    fun cycleRepeat() {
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
    fun nextAlbum() {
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
    fun previousAlbum() {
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
    private fun favoriteOf(track: Track?): Boolean =
        track?.let { favoriteOverrides[it.id] ?: it.isFavorite } ?: false

    private fun currentFavorite(): Boolean = favoriteOf(queueManager.current)

    fun toggleFavoriteCurrent() {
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
                    .onFailure { Log.e(TAG, "Notification update failed", it) }
            }.onFailure { Log.e(TAG, "Favorite toggle failed", it) }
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
    fun applyAnalyzedReplayGain(trackId: Long, gainDb: Float, peak: Float) {
        if (!gainDb.isFinite() || !peak.isFinite()) return
        queueManager.updateReplayGain(
            trackId,
            gainDb.coerceIn(-24f, 15f),
            peak.coerceIn(0f, 4f),
        )
        if (queueManager.current?.id == trackId) applyReplayGain()
        publishState()
    }

    fun applyRatingToQueue(trackId: Long, rating: Int) {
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
    fun applyFavoriteToQueue(trackId: Long, favorite: Boolean) {
        favoriteOverrides[trackId] = favorite
        queueManager.updateFavorite(trackId, favorite)
        publishState()
        runCatching { triggerNotificationUpdate() }
            .onFailure { Log.e(TAG, "Notification update failed", it) }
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
    fun applyMetadataToQueue(updated: Track) {
        queueManager.updateMetadata(updated)
        if (::player.isInitialized) {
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
                Log.e(TAG, "Metadata media item update failed", it)
            }
        }
        publishState()
        runCatching { triggerNotificationUpdate() }
            .onFailure { Log.e(TAG, "Notification update failed", it) }
        persistQueueMeta()
    }

    /** See PlaybackController.onTrackFileRewriteStarted. */
    fun onTrackFileRewriteStarted(trackId: Long) {
        if (queueManager.current?.id != trackId) return
        if (!::player.isInitialized) return
        // One rewrite guard at a time: a second concurrent rewrite is
        // rejected (its finish is ignored by track id) instead of
        // overwriting the first capture and restoring over it.
        if (rewriteGuard != null) {
            Log.w(TAG, "Rewrite already in flight; ignoring second start")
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
    fun onTrackFileRewriteFinished(trackId: Long, fileRewritten: Boolean) {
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
        if (!::player.isInitialized) {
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
        }.onFailure { Log.e(TAG, "Rewrite playback restore failed", it) }
        rewriteGuard = null
        publishState()
        persistQueueMeta()
    }

    private fun updateCurrentUserRating(rating: Int) {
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
        }.onFailure { Log.e(TAG, "User rating metadata update failed", it) }
    }

    /**
     * Media-session rating (docs/RATING-fa.md): star/percentage ratings go
     * to the database rating, heart toggles favorites exactly as the reference player's
     * session handler does. [mediaId] null means the current track.
     */
    private fun handleSessionRating(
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
                            Log.e(TAG, "Notification update failed", it)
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
    fun addBookmarkCurrent() {
        if (deferUntilRestored { addBookmarkCurrent() }) return
        val track = queueManager.current ?: return
        val position = if (::player.isInitialized) {
            player.currentPosition.coerceAtLeast(0L)
        } else {
            0L
        }
        scope.launch {
            runCatching { repository.addBookmark(track.id, position) }
                .onFailure { Log.e(TAG, "Remote bookmark failed", it) }
        }
    }

    fun stopAndClear() {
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
    fun executeButtonAction(action: ButtonAction) {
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
        }.onFailure { Log.e(TAG, "Button action $action failed", it) }
    }

    /**
     * Single entry point for every remote surface's command. [onSettled]
     * runs once the command has actually been applied — after the restore
     * when the queue had to be restored first (widget FGS handover).
     */
    fun runCommand(command: ControlCommand, onSettled: (() -> Unit)? = null) {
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
        }.onFailure { Log.e(TAG, "Control command $command failed", it) }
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
    private fun wantsTrim(): Boolean =
        queueManager.queue.isNotEmpty() &&
            (queueManager.suspended ||
                sleepState?.stopAtCurrentTrackEnd == true ||
                ControlBus.settings.value.sanitized().pauseBetweenTracksMs > 0)

    private fun playerRepeatMode(): Int = when {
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
    private fun refreshPlayerTrim() {
        if (!::player.isInitialized) return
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
    private fun maybeAdvanceAfterPauseBetween() {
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
            if (!::player.isInitialized || !player.playWhenReady) return@launch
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

    private fun loadQueueIntoPlayer(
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
        val wasPlayWhenReady = ::player.isInitialized && player.playWhenReady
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
                    current.toMediaItem(), startPositionMs.coerceAtLeast(0L),
                )
            } else {
                player.clearMediaItems()
            }
        } else {
            player.setMediaItems(
                queueManager.queue.map { it.toMediaItem() },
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
            .onFailure { Log.e(TAG, "Notification update failed", it) }
        if (playWhenReady) maybeArmSleepTimerFromSettings()
    }

    /**
     * Network streams need WAKE_MODE_NETWORK or Wi-Fi sleeps mid-radio;
     * local files stay on WAKE_MODE_LOCAL. Updated on every transition.
     */
    private fun updateWakeMode() {
        if (!::player.isInitialized) return
        val track = queueManager.queue
            .getOrNull(player.currentMediaItemIndex) ?: queueManager.current
        val network = track != null && isNetworkTrack(track)
        player.setWakeMode(
            if (network) C.WAKE_MODE_NETWORK else C.WAKE_MODE_LOCAL,
        )
    }

    private fun isNetworkTrack(track: Track): Boolean =
        track.source == io.github.asterlywin.navora.core.model.TrackSource.RADIO ||
            track.source == io.github.asterlywin.navora.core.model.TrackSource.NETWORK ||
            track.uri.startsWith("http://") ||
            track.uri.startsWith("https://") ||
            track.uri.startsWith("navora-net://")

    /**
     * The sleep-timer setting arms once per service start, when playback
     * first actually starts after a restore (not on every play press).
     */
    private fun maybeArmSleepTimerFromSettings() {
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
        if (::player.isInitialized && !player.playWhenReady) return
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
    private fun restoreQueue(after: (() -> Unit)? = null) {
        if (queueManager.queue.isNotEmpty()) {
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
                    .onFailure { Log.e(TAG, "Restoring persisted queue failed", it) }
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
                val finish = restoreGate.finish(generation)
                if (isActive && finish != null) {
                    // Arrival order; settled handover callbacks run
                    // even when superseded. Skipped when the service
                    // is being destroyed (job cancelled).
                    finish.actions.forEach { action ->
                        runCatching { action() }
                            .onFailure { Log.e(TAG, "Post-restore action failed", it) }
                    }
                    finish.settled.forEach { callback ->
                        runCatching { callback() }
                            .onFailure { Log.e(TAG, "Restore settled callback failed", it) }
                    }
                }
            }
        }
    }

    private fun resetItemStats() {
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
    private fun flushItemStats(completed: Boolean) {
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
            }.onFailure { Log.e(TAG, "Play statistics failed", it) }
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
    private fun saveAutoBookmark(force: Boolean = false) {
        val work = autoBookmarkWork(force) ?: return
        scope.launch {
            runCatching { work() }
                .onFailure {
                    Log.e(TAG, "Auto bookmark failed", it)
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
    private fun saveAutoBookmarkBlocking() {
        val work = autoBookmarkWork(force = true) ?: return
        runCatching {
            runBlocking {
                withTimeoutOrNull(PERSIST_BLOCKING_TIMEOUT_MS) { work() }
            }
        }.onFailure { Log.e(TAG, "Blocking auto bookmark failed", it) }
    }

    /**
     * Decide the auto-bookmark write for the current position, or
     * null when there is nothing worth writing. The decision (and
     * the last-written bookkeeping) happens synchronously on the
     * caller thread; only the database write is deferred.
     */
    private fun autoBookmarkWork(
        force: Boolean,
    ): (suspend () -> Unit)? {
        if (!autoBookmarkEnabled || !::player.isInitialized) return null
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
    private fun launchPersist(isFull: Boolean, block: suspend () -> Unit) {
        val previous = persistJob
        val cancelPrevious = isFull || !persistJobIsFull
        if (cancelPrevious) previous?.cancel()
        persistJobIsFull = isFull
        persistJob = scope.launch {
            if (!cancelPrevious) previous?.join()
            block()
        }
    }

    private fun persistQueue(positionOverrideMs: Long? = null) {
        if (!::player.isInitialized) return
        // A full save rewrites items+meta together: healed by construction.
        queuePersistHealPending = false
        if (queueManager.isEmpty && player.mediaItemCount > 0) {
            Log.w(TAG, "Skipping persist: empty manager, player has items")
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
            }.onFailure { Log.e(TAG, "Persisting queue failed", it) }
        }
    }

    /**
     * Meta-only persist (ticker/seek/pause): one row update. Falls back to
     * a full save when no queue row exists yet.
     */
    private fun persistQueueMeta() {
        if (!::player.isInitialized || queueManager.isEmpty) return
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
            }.onFailure { Log.e(TAG, "Persisting queue meta failed", it) }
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
    private fun persistQueueBlocking() {
        if (!::player.isInitialized || queueManager.isEmpty) return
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
                withTimeoutOrNull(PERSIST_BLOCKING_TIMEOUT_MS) {
                    repository.saveQueue(
                        tracks, original, index, position, shuffle, repeat,
                        smartShuffle, suspended,
                    )
                }
            }
        }.onFailure { Log.e(TAG, "Blocking queue persist failed", it) }
    }

    /** Applies the whole DSP state live: chains, speed/pitch, crossfade, bit-perfect. */
    private fun applyDsp(raw: DspSettings) {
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
        if (::player.isInitialized) {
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

    private fun publishOutput(force: Boolean = false) {
        if (!::player.isInitialized) return
        val now = android.os.SystemClock.elapsedRealtime()
        // report() queries AudioManager devices; slider ticks and the
        // ticker must not turn that into main-thread binder churn.
        if (!force && now - lastOutputAtMs < 1_000L) return
        lastOutputAtMs = now
        DspBus.output.value = outputMonitor.report(player, bitPerfectState)
    }

    private fun applyReplayGain() {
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

    private fun publishState(error: String? = _state.value.errorMessage) {
        if (!::player.isInitialized) return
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
    private fun notifySurfaces(state: PlaybackState, force: Boolean = false) {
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

    private fun notifySurfaces(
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
        val signature = surfaceSignature(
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
                Intent(ACTION_SURFACE_UPDATE).setPackage(packageName).apply {
                    putExtra(EXTRA_TITLE, shownTitle)
                    putExtra(EXTRA_ARTIST, artist)
                    putExtra(EXTRA_ALBUM, album)
                    putExtra(EXTRA_ARTWORK, artworkUri)
                    putExtra(EXTRA_PLAYING, playing)
                    putExtra(EXTRA_HAS_TRACK, hasTrack)
                    putExtra(EXTRA_STREAM_TITLE, streamTitle)
                    putExtra(EXTRA_SHUFFLE, shuffle)
                    putExtra(EXTRA_REPEAT, repeat.name)
                    putExtra(EXTRA_FAVORITE, favorite)
                    putExtra(EXTRA_POSITION_MS, positionMs)
                    putExtra(EXTRA_DURATION_MS, durationMs)
                    putExtra(EXTRA_QUEUE_INDEX, queueIndex)
                    putExtra(EXTRA_QUEUE_COUNT, queueCount)
                },
            )
        }.onFailure { Log.e(TAG, "Surface update broadcast failed", it) }
    }

    /** Final playing=false surface update before the service goes away. */
    private fun broadcastFinalSurfaceState() {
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
            positionMs = if (::player.isInitialized) {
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
    private fun tryAutoSkipAfterError(): Boolean {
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
            TAG,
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

    private val playerListener = object : Player.Listener {
        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            DspBus.audioSessionId.value = audioSessionId
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            // Focus-loss / becoming-noisy pauses happen inside
            // ExoPlayer and bypass pause(): they still cancel a
            // pending unmute-resume (audit item 13).
            if (!playWhenReady &&
                (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS ||
                    reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY)
            ) {
                wasPlayingBeforeMute = false
            }
            refreshShakeRegistration()
            // Our own fade completion pausing/stopping is not external.
            if (applyingFadeEndAction) return
            if (playWhenReady) {
                // External resume (notification/session/Bluetooth) after
                // a faded pause: gain is still 0 and no ramp is running,
                // so arm the fade-in here or it would play stuck silent.
                // Our own play() arms pendingFadeIn/the ramp itself.
                if (fadeGain < 1f && fadeJob?.isActive != true &&
                    !pendingFadeIn && pendingFadeEndAction == null
                ) {
                    if (playPauseFadeMs() > 0) {
                        pendingFadeIn = true
                        if (player.isPlaying) startPendingFadeIn()
                    } else {
                        fadeGain = 1f
                        applyFadeGain()
                    }
                }
            } else if (reason != Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS) {
                // External pause/stop/becoming-noisy: audio already cut,
                // so cancel any ramp and restore exact full gain for
                // the next start. Audio-focus loss is transient and
                // ExoPlayer resumes by itself, so it must not cancel a
                // user's fade-out-to-pause intent.
                if (fadeJob?.isActive == true || pendingFadeIn) {
                    cancelFadeRamp(restoreGain = 1f)
                    pendingFadeIn = false
                }
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            refreshShakeRegistration()
            if (isPlaying) {
                // The idle ticker polls slowly; do not count the gap.
                lastTickAtMs = System.currentTimeMillis()
                // Covers session/headset play that bypasses play() above;
                // play() already cleared pausedAtMs when it applied the jump.
                applyJumpBackIfNeeded()
                // Fade-in starts when audio is audible, not buffering.
                startPendingFadeIn()
            } else if (!player.playWhenReady &&
                player.playbackState != Player.STATE_ENDED
            ) {
                // A real pause, not buffering (playWhenReady stays true then).
                pausedAtMs = System.currentTimeMillis()
            }
            publishState()
            if (!isPlaying) {
                flushItemStats(completed = false)
                // Pause: exact resume point + position, ungated.
                saveAutoBookmark(force = true)
                persistQueueMeta()
            }
            refreshIdleCloseTimer()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            // A seek/natural advance away from the rewrite-captured
            // track (raw session seeks included) ends the guard's
            // claim: finish must not yank playback back. Playlist
            // changes are covered by the queue generation instead.
            val guard = rewriteGuard
            if (guard != null && !playerTrimmed &&
                (reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK ||
                    reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) &&
                player.currentMediaItemIndex != guard.capturedQueueIndex
            ) {
                guard.userMoved = true
            }
            // A track change cancels a play/pause fade ramp. Exceptions:
            // a crossfade's own seek (the fade composes with it, both
            // songs keep fading) and playlist changes (loadQueueIntoPlayer
            // already made the fade decision for the new queue).
            if (crossfader?.isFading != true &&
                reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED
            ) {
                when {
                    pendingFadeEndAction != null &&
                        reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK -> {
                        // User picked another track mid fade-out: they
                        // want to hear it, so cancel pause/stop, ramp up.
                        startFadeRamp(
                            targetGain = 1f,
                            fullDurationMs = playPauseFadeMs(),
                            endAction = null,
                        )
                    }
                    pendingFadeEndAction != null -> {
                        // Natural advance/repeat mid fade-out: the
                        // pause/stop intent stands, apply it now instead
                        // of ramping on the new track.
                        fadeJob?.cancel()
                        fadeJob = null
                        fadeGain = 0f
                        applyFadeGain()
                        completeFadeEndAction()
                    }
                    pendingFadeIn ||
                        (fadeJob?.isActive == true && fadeTargetGain == 1f) -> {
                        cancelFadeRamp(restoreGain = 1f)
                        pendingFadeIn = false
                    }
                    // Faded pause (gain 0, no ramp) then a seek to
                    // another track while paused: stay silent-paused;
                    // play() will fade in. Nothing to cancel.
                }
            }
            pausedAtMs = 0L
            abRepeatStartMs = null
            abRepeatEndMs = null
            streamTitle = null
            reconnectAttempt = 0
            reconnecting = false
            reconnectJob?.cancel()
            // The queue still points at the item that just ended here;
            // publishState() below syncs it to the new item.
            flushItemStats(
                completed = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO,
            )
            // W7 sleep timer: a natural advance consumes one allowed track.
            val sleep = sleepState
            if (sleep != null &&
                reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO
            ) {
                sleepState = SleepTimerLogic.onTrackAdvanced(
                    sleep,
                    queueSize = queueManager.queue.size,
                    currentIndex = player.currentMediaItemIndex,
                )
                if (sleepState?.stopAtCurrentTrackEnd == true) {
                    crossfader?.stop()
                    refreshPlayerTrim()
                }
            }
            resetItemStats()
            applyReplayGain()
            val seedPeak = queueManager.queue
                .getOrNull(player.currentMediaItemIndex)
                ?.let { it.replayGainTrackPeak ?: it.replayGainAlbumPeak }
            mainChain.onTrackChanged(seedPeak)
            helperChain.onTrackChanged(seedPeak)
            publishOutput(force = true)
            updateWakeMode()
            publishState()
            persistQueueMeta()
            ensureArtworkCached(queueManager.current)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) {
                reconnectAttempt = 0
                reconnecting = false
                consecutiveErrorSkips = 0
                publishState(error = null)
                if (player.playWhenReady) maybeArmSleepTimerFromSettings()
            }
            if (playbackState == Player.STATE_BUFFERING ||
                playbackState == Player.STATE_IDLE
            ) {
                publishState()
            }
            if (playbackState == Player.STATE_ENDED) {
                flushItemStats(completed = true)
                // W7: stopping at this track's end was the timer's job; it
                // is done now. A suspended queue stays suspended.
                if (sleepState?.stopAtCurrentTrackEnd == true) {
                    sleepState = null
                    sleepJob?.cancel()
                    sleepJob = null
                    refreshPlayerTrim()
                }
                persistQueueMeta()
                publishState()
                refreshIdleCloseTimer()
                maybeAdvanceAfterPauseBetween()
            }
        }

        override fun onMetadata(metadata: androidx.media3.common.Metadata) {
            var icyTitle: String? = null
            var id3Title: String? = null
            var id3Artist: String? = null
            for (i in 0 until metadata.length()) {
                when (val entry = metadata.get(i)) {
                    is IcyInfo -> icyTitle = entry.title
                    is TextInformationFrame -> when (entry.id) {
                        "TIT2" -> id3Title = entry.value
                        "TPE1" -> id3Artist = entry.value
                    }
                }
            }
            // ICY is the live title for progressive radio. HLS has no
            // ICY; its segments may carry ID3 (TIT2/TPE1), which is the
            // honest equivalent — used only for HLS tracks, so a local
            // file's tags never masquerade as a live stream title, and
            // a segment without ID3 keeps the previous title instead of
            // clearing it. No title is ever invented: with neither, the
            // station/track name stays.
            val current = queueManager.current
            val title = when {
                !icyTitle.isNullOrBlank() -> icyTitle.orEmpty()
                id3Title != null && current != null &&
                    HlsStream.isHls(current.uri, current.mimeType) -> {
                    val artist = id3Artist?.trim()?.takeIf { it.isNotEmpty() }
                    val song = id3Title.trim()
                    if (artist != null && !song.contains(artist, ignoreCase = true)) {
                        "$artist - $song"
                    } else {
                        song
                    }
                }
                else -> return
            }
            // Stream-controlled text: cap it before it reaches state,
            // the widget broadcast and the notification.
            val capped = title.trim().take(512).takeIf { it.isNotEmpty() }
            if (capped != streamTitle) {
                streamTitle = capped
                publishState()
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            // Our own in-place rewrite truncated the playing file:
            // hold this track (no auto-skip, no error surface); the
            // rewrite-finish handler reopens it at the same position.
            val guard = rewriteGuard
            if (guard != null && !guard.userMoved &&
                guard.queueGeneration == queueGeneration &&
                queueManager.current?.id == guard.trackId
            ) {
                guard.errored = true
                Log.w(TAG, "Player error during file rewrite; holding track", error)
                publishState(error = null)
                return
            }
            // Offload scheduling failed on this device/format: latch
            // offload off and rebuild with the DSP chain at the same
            // index/position instead of skipping or stopping. An
            // incompatible format never reaches here (offload mode
            // ENABLED decodes it in the same player).
            if (playerOffloadMode &&
                AudioOffloadPolicy.shouldFallback(error.errorCode)
            ) {
                Log.w(TAG, "Offload failed; falling back to DSP player", error)
                offloadFallbackLatched = true
                swapPlayer(offload = false, forcePrepare = true)
                publishState(error = null)
                return
            }
            // Phase 6: a dropped radio/network stream reconnects with
            // bounded exponential backoff; local file errors do not.
            val track = queueManager.current
            val settings = StreamBus.settings.value.sanitized()
            val isStream = track != null && isNetworkTrack(track)
            val delayMs = if (isStream && settings.reconnect && player.playWhenReady) {
                ReconnectPolicy.delayForAttempt(
                    reconnectAttempt + 1,
                    settings.reconnectAttempts,
                )
            } else {
                null
            }
            if (delayMs == null) {
                reconnecting = false
                // Local file error: skip to the next item instead of
                // stopping the queue, bounded so an all-corrupt queue
                // cannot spin. The error surfaces only when there is no
                // playable next within the skip budget.
                if (!isStream && tryAutoSkipAfterError()) return
                publishState(error = error.errorCodeName)
                return
            }
            reconnectAttempt++
            reconnecting = true
            publishState(error = null)
            reconnectJob?.cancel()
            reconnectJob = scope.launch {
                delay(delayMs)
                if (!::player.isInitialized) return@launch
                // Only reconnect if the user still wants this stream.
                if (queueManager.current?.id == track?.id && player.playWhenReady) {
                    runCatching {
                        player.prepare()
                        player.play()
                    }.onFailure { Log.e(TAG, "Stream reconnect failed", it) }
                }
                reconnecting = false
                publishState()
            }
        }
    }

    /**
     * Full-resolution cached cover for [trackUri], if the shared artwork
     * cache holds one. The directory listing is indexed once and reused
     * until the directory's mtime changes, so mapping a whole queue to
     * media items does not list the directory per track.
     */
    private fun cachedArtworkFile(trackUri: String): java.io.File? {
        val dir = ArtworkCache.dir(this)
        val modified = runCatching { dir.lastModified() }.getOrDefault(-1L)
        if (modified != artworkIndexDirModified) {
            artworkIndexDirModified = modified
            artworkIndex = runCatching { dir.listFiles() }.getOrNull()
                ?.let { ArtworkCache.buildIndex(it.asList()) }
                ?: emptyMap()
        }
        return artworkIndex[ArtworkCache.keyPrefix(trackUri)]
    }

    /**
     * Make sure the current track's embedded cover reaches the shared
     * cache: MediaStore's albumart thumbnail is what the notification
     * would otherwise show. Extraction is async IO, attempted once per
     * track URI per service run, and only for local files.
     */
    private fun ensureArtworkCached(track: Track?) {
        if (track == null) return
        if (!ArtworkCache.isLocalTrackUri(track.uri)) return
        if (cachedArtworkFile(track.uri) != null) return
        if (!artworkExtractionAttempted.add(track.uri)) return
        artworkExtractionJob?.cancel()
        artworkExtractionJob = scope.launch {
            val file = withContext(Dispatchers.IO) {
                ArtworkCache.extractEmbeddedArtwork(this@PlaybackService, track.uri)
            } ?: return@launch
            // The directory changed; drop the stale index.
            artworkIndexDirModified = -1L
            if (queueManager.current?.uri != track.uri) return@launch
            // Point the live media item at the full-resolution cover.
            // Media3's bitmap cache is keyed by artwork URI, so a plain
            // notification update would keep serving the thumbnail.
            runCatching {
                val index = player.currentMediaItemIndex
                val item = player.currentMediaItem
                if (item != null && index in 0 until player.mediaItemCount &&
                    item.mediaId == track.id.toString()
                ) {
                    player.replaceMediaItem(
                        index,
                        item.buildUpon()
                            .setMediaMetadata(
                                item.mediaMetadata.buildUpon()
                                    .setArtworkUri(Uri.fromFile(file))
                                    .build(),
                            )
                            .build(),
                    )
                }
            }.onFailure { Log.e(TAG, "Artwork media item update failed", it) }
            runCatching { triggerNotificationUpdate() }
                .onFailure { Log.e(TAG, "Notification update failed", it) }
        }
    }

    private fun Track.toMediaItem(): MediaItem =
        MediaItem.Builder()
            .setMediaId(id.toString())
            .setUri(Uri.parse(uri))
            .apply {
                // Tag HLS even when the stored track has no MIME type
                // (persisted queues, URL imports), so the media-source
                // factory routes it to HlsMediaSource.
                val mime = mimeType
                    ?: HlsStream.MIME_TYPE.takeIf { HlsStream.isHls(uri) }
                mime?.let { setMimeType(it) }
            }
            .apply {
                // CUE track: play only its segment of the album file.
                if (cueStartMs > 0 || cueEndMs > cueStartMs) {
                    setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(cueStartMs.coerceAtLeast(0L))
                            .apply {
                                if (cueEndMs > cueStartMs) setEndPositionMs(cueEndMs)
                            }
                            .build(),
                    )
                }
            }
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(artistDisplay)
                    .setAlbumTitle(album)
                    .setAlbumArtist(albumArtist)
                    // Prefer the full-resolution cached cover over the
                    // MediaStore albumart thumbnail in artworkUri.
                    .setArtworkUri(
                        cachedArtworkFile(uri)?.let { Uri.fromFile(it) }
                            ?: artworkUri?.let { Uri.parse(it) },
                    )
                    .setUserRating(userRatingOf(rating))
                    .build(),
            )
            .build()

    // Android Auto / media library -------------------------------------------

    private fun autoTitles(): AutoBrowse.Titles = AutoBrowse.Titles(
        songs = getString(R.string.auto_songs),
        albums = getString(R.string.auto_albums),
        artists = getString(R.string.auto_artists),
        playlists = getString(R.string.auto_playlists),
        favorites = getString(R.string.auto_favorites),
        appName = getString(R.string.auto_app_name),
        folders = getString(R.string.auto_folders),
    )

    private fun autoVisibility(): AutoBrowse.Visibility {
        val settings = ControlBus.settings.value.sanitized()
        return AutoBrowse.Visibility(
            showLibrary = settings.showLibraryInAuto,
            showFavorites = settings.showFavoritesInAuto,
            showFolders = settings.showFoldersInAuto,
        )
    }

    private var snapshotCache: Triple<
        List<Track>,
        List<io.github.asterlywin.navora.core.model.Playlist>,
        Map<Long, List<Track>>,
        >? = null
    private var snapshotCacheAtMs: Long = 0L

    private suspend fun librarySnapshot(): Triple<
        List<Track>,
        List<io.github.asterlywin.navora.core.model.Playlist>,
        Map<Long, List<Track>>,
        > {
        // Three queries total, however many playlists exist (was
        // 2 + 2-per-playlist on every Auto browse/item call). A short TTL
        // cache absorbs the root -> children -> item burst Android Auto
        // fires per screen, which remapped the whole library each time.
        val now = android.os.SystemClock.elapsedRealtime()
        snapshotCache?.let { cached ->
            if (now - snapshotCacheAtMs < SNAPSHOT_TTL_MS) return cached
        }
        val fresh = withContext(Dispatchers.IO) {
            runCatching { repository.libraryWithPlaylistsOnce() }
                .getOrDefault(Triple(emptyList(), emptyList(), emptyMap()))
        }
        snapshotCache = fresh
        snapshotCacheAtMs = now
        return fresh
    }

    private fun <T> future(block: suspend () -> T): ListenableFuture<T> {
        val future = com.google.common.util.concurrent.SettableFuture.create<T>()
        scope.launch {
            runCatching { block() }
                .onSuccess { future.set(it) }
                .onFailure { future.setException(it) }
        }
        return future
    }

    private fun AutoNode.toMediaItem(): MediaItem {
        val mediaType = when (kind) {
            AutoNode.Kind.ROOT -> MediaMetadata.MEDIA_TYPE_FOLDER_MIXED
            AutoNode.Kind.SONGS -> MediaMetadata.MEDIA_TYPE_FOLDER_MIXED
            AutoNode.Kind.ALBUMS -> MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS
            AutoNode.Kind.ARTISTS -> MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS
            AutoNode.Kind.PLAYLISTS -> MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS
            AutoNode.Kind.FAVORITES -> MediaMetadata.MEDIA_TYPE_PLAYLIST
            AutoNode.Kind.FOLDERS -> MediaMetadata.MEDIA_TYPE_FOLDER_MIXED
            AutoNode.Kind.FOLDER -> MediaMetadata.MEDIA_TYPE_FOLDER_MIXED
            AutoNode.Kind.ALBUM -> MediaMetadata.MEDIA_TYPE_ALBUM
            AutoNode.Kind.ARTIST -> MediaMetadata.MEDIA_TYPE_ARTIST
            AutoNode.Kind.PLAYLIST -> MediaMetadata.MEDIA_TYPE_PLAYLIST
            AutoNode.Kind.TRACK -> MediaMetadata.MEDIA_TYPE_MUSIC
        }
        val builder = MediaItem.Builder()
            .setMediaId(mediaId)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setSubtitle(subtitle.ifBlank { null })
                    .setArtist(track?.artistDisplay ?: subtitle.ifBlank { null })
                    .setAlbumTitle(track?.album)
                    .setArtworkUri(artworkUri?.let { runCatching { Uri.parse(it) }.getOrNull() })
                    .setIsBrowsable(isBrowsable)
                    .setIsPlayable(isPlayable)
                    .setMediaType(mediaType)
                    .apply {
                        track?.let { setUserRating(userRatingOf(it.rating)) }
                    }
                    .build(),
            )
        track?.let { builder.setUri(Uri.parse(it.uri)) }
        return builder.build()
    }

    /**
     * Map session media items back to tracks: by mediaId (plain id from our
     * own items, "track:<id>" from Auto browse) against the repository, the
     * persisted queue and the live queue; unknown items become a minimal
     * track built from their metadata/uri instead of being dropped.
     */
    private suspend fun resolveTracks(items: List<MediaItem>): List<Track> {
        if (items.isEmpty()) return emptyList()
        fun idOf(item: MediaItem): Long? =
            item.mediaId.toLongOrNull() ?: AutoBrowse.trackIdOf(item.mediaId)
        val ids = items.mapNotNull { idOf(it) }
        val fromRepository = runCatching { repository.tracksByIds(ids) }
            .getOrDefault(emptyMap())
        val fromLive = queueManager.queue.associateBy { it.id }
        // The persisted queue is a full DB read; only pay it when an id is
        // in neither the library nor the live queue.
        val fromPersisted = if (ids.any { it !in fromRepository && it !in fromLive }) {
            runCatching { repository.loadQueue() }.getOrNull()
                ?.tracks?.associateBy { it.id }.orEmpty()
        } else {
            emptyMap()
        }
        return items.mapNotNull { item ->
            val id = idOf(item)
            val known = id?.let {
                fromRepository[it] ?: fromPersisted[it] ?: fromLive[it]
            }
            if (known != null) return@mapNotNull known
            val uri = item.localConfiguration?.uri?.toString()
                ?: return@mapNotNull null
            val metadata = item.mediaMetadata
            Track(
                // Stable negative id for unknown items: never collides with
                // a library id, same uri maps to the same placeholder.
                id = id ?: -(uri.hashCode().toLong() and 0x7fff_ffffL) - 1L,
                title = metadata.title?.toString()?.takeIf { it.isNotBlank() }
                    ?: uri.substringAfterLast('/').substringBefore('?')
                        .ifBlank { uri },
                artist = metadata.artist?.toString().orEmpty(),
                album = metadata.albumTitle?.toString().orEmpty(),
                albumArtist = metadata.albumArtist?.toString()
                    ?: metadata.artist?.toString().orEmpty(),
                uri = uri,
                artworkUri = metadata.artworkUri?.toString(),
                mimeType = item.localConfiguration?.mimeType,
            )
        }
    }

    /**
     * Session-set queues (Auto, resumption, external controllers) must land
     * in QueueManager BEFORE anything persists, or the next persist would
     * write the stale/empty manager over the real queue.
     */
    private suspend fun syncQueueFromMediaItems(
        items: List<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): List<Track> {
        val tracks = resolveTracks(items)
        if (tracks.isEmpty()) return tracks
        restoreGate.supersede()
        queueGeneration++
        val repeat = queueManager.repeat
        queueManager.setQueue(
            tracks,
            startIndex.coerceIn(0, tracks.lastIndex),
        )
        queueManager.repeat = repeat
        persistQueue(positionOverrideMs = startPositionMs)
        return tracks
    }

    private val libraryCallback = object : MediaLibrarySession.Callback {

        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            val commands = SessionCommands.Builder()
                .addSessionCommands(
                    MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.commands,
                )
                .apply {
                    ControlCommand.entries.forEach { command ->
                        add(SessionCommand(COMMAND_PREFIX + command.name, Bundle.EMPTY))
                    }
                }
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(commands)
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            val name = customCommand.customAction.removePrefix(COMMAND_PREFIX)
            val command = ControlCommand.entries.firstOrNull { it.name == name }
            return if (command == null) {
                Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
            } else {
                runCommand(command)
                Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
        }

        override fun onMediaButtonEvent(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            intent: Intent,
        ): Boolean {
            val event = if (android.os.Build.VERSION.SDK_INT >= 33) {
                intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra<KeyEvent>(Intent.EXTRA_KEY_EVENT)
            } ?: return super.onMediaButtonEvent(session, controller, intent)
            if (!PersistedSettings.loaded.value) {
                // Cold press before settings landed: wait for the
                // persisted actions (bounded) instead of deciding
                // from defaults, then handle the same event.
                PersistedSettings.ensureLoaded(applicationContext)
                scope.launch {
                    PersistedSettings.awaitLoaded(applicationContext)
                    handleMediaKeyEvent(event)
                }
                return true
            }
            return handleMediaKeyEvent(event) ||
                super.onMediaButtonEvent(session, controller, intent)
        }

        /**
         * One media key, decided by [HeadsetKeyLogic]: hook presses
         * count into the selectable single/double/triple gesture
         * (long-press fires the double action once), dedicated
         * Bluetooth/car keys act directly (PLAY plays, PAUSE
         * pauses), repeats/key-up are consumed. Returns false only
         * for keys we do not own.
         */
        private fun handleMediaKeyEvent(event: KeyEvent): Boolean {
            val control = ControlBus.settings.value.sanitized()
            val single = control.headsetSinglePress
            val double = control.headsetDoublePress
            val triple = control.headsetTriplePress
            when (HeadsetKeyLogic.decide(
                keyCode = event.keyCode,
                actionDown = event.action == KeyEvent.ACTION_DOWN,
                repeatCount = event.repeatCount,
                single = single,
                double = double,
                triple = triple,
            )) {
                HeadsetKeyLogic.Decision.PASS_THROUGH -> return false
                HeadsetKeyLogic.Decision.IGNORE -> Unit
                HeadsetKeyLogic.Decision.PLAY -> play()
                HeadsetKeyLogic.Decision.PAUSE -> pause()
                HeadsetKeyLogic.Decision.NEXT -> next()
                HeadsetKeyLogic.Decision.PREVIOUS -> previousTrack()
                HeadsetKeyLogic.Decision.STOP -> stopPlayback()
                HeadsetKeyLogic.Decision.SEEK_FORWARD -> seekForward()
                HeadsetKeyLogic.Decision.SEEK_BACK -> seekBackward()
                HeadsetKeyLogic.Decision.LONG_PRESS -> {
                    // The pending single-press gesture is superseded.
                    headsetPressJob?.cancel()
                    headsetPressCount = 0
                    executeButtonAction(double)
                }
                HeadsetKeyLogic.Decision.PRESS_GESTURE -> {
                    headsetPressJob?.cancel()
                    headsetPressCount++
                    if (HeadsetPressLogic.shouldFireImmediately(
                            headsetPressCount, single, double, triple,
                        )
                    ) {
                        val count = headsetPressCount
                        headsetPressCount = 0
                        executeButtonAction(
                            HeadsetPressLogic.actionForCount(
                                count, single, double, triple,
                            ),
                        )
                    } else {
                        headsetPressJob = scope.launch {
                            delay(headsetPressWindowMs(single, double, triple))
                            val count = headsetPressCount
                            headsetPressCount = 0
                            // Re-read settings at resolve time: the
                            // user may have changed actions mid-window.
                            val latest = ControlBus.settings.value.sanitized()
                            executeButtonAction(
                                HeadsetPressLogic.actionForCount(
                                    count,
                                    latest.headsetSinglePress,
                                    latest.headsetDoublePress,
                                    latest.headsetTriplePress,
                                ),
                            )
                        }
                    }
                }
            }
            return true
        }

        override fun onSetRating(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            rating: Rating,
        ): ListenableFuture<SessionResult> = handleSessionRating(null, rating)

        override fun onSetRating(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaId: String,
            rating: Rating,
        ): ListenableFuture<SessionResult> = handleSessionRating(mediaId, rating)

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            controller: MediaSession.ControllerInfo,
            params: MediaLibraryService.LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> =
            Futures.immediateFuture(
                LibraryResult.ofItem(AutoBrowse.root(autoTitles()).toMediaItem(), params),
            )

        override fun onGetChildren(
            session: MediaLibrarySession,
            controller: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: MediaLibraryService.LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = future {
            PersistedSettings.awaitLoaded(applicationContext)
            val (tracks, playlists, playlistTracks) = librarySnapshot()
            // Grouping/sorting the whole library is CPU work: off Main,
            // and windowed before nodes are built.
            val children = withContext(Dispatchers.Default) {
                AutoBrowse.children(
                    parentId, tracks, playlists, playlistTracks, autoTitles(),
                    autoVisibility(),
                    offset = page.coerceAtLeast(0) * pageSize.coerceAtLeast(1),
                    limit = pageSize.coerceAtLeast(1),
                )
            }
            LibraryResult.ofItemList(children.map { it.toMediaItem() }, params)
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            controller: MediaSession.ControllerInfo,
            mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> = future {
            PersistedSettings.awaitLoaded(applicationContext)
            val (tracks, playlists, playlistTracks) = librarySnapshot()
            val node = withContext(Dispatchers.Default) {
                AutoBrowse.item(
                    mediaId, tracks, playlists, playlistTracks, autoTitles(),
                    autoVisibility(),
                )
            }
            if (node == null) {
                LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
            } else {
                LibraryResult.ofItem(node.toMediaItem(), null)
            }
        }

        override fun onSearch(
            session: MediaLibrarySession,
            controller: MediaSession.ControllerInfo,
            query: String,
            params: MediaLibraryService.LibraryParams?,
        ): ListenableFuture<LibraryResult<Void>> {
            lastSearchQuery = query
            scope.launch {
                runCatching { session.notifySearchResultChanged(controller, query, 100, params) }
            }
            return Futures.immediateFuture(LibraryResult.ofVoid(params))
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            controller: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: MediaLibraryService.LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = future {
            PersistedSettings.awaitLoaded(applicationContext)
            val tracks = runCatching { repository.allTracksOnce() }
                .getOrDefault(emptyList())
            val visibility = autoVisibility()
            val results = withContext(Dispatchers.Default) {
                AutoBrowse.search(
                    query.ifBlank { lastSearchQuery }, tracks, visibility,
                )
            }
            val paged = results.drop(page.coerceAtLeast(0) * pageSize.coerceAtLeast(1))
                .take(pageSize.coerceAtLeast(1))
            LibraryResult.ofItemList(paged.map { it.toMediaItem() }, params)
        }

        override fun onSetMediaItems(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = future {
            resolveForPlayback(mediaItems, startIndex, startPositionMs)
        }

        override fun onAddMediaItems(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>,
        ): ListenableFuture<List<MediaItem>> = future {
            PersistedSettings.awaitLoaded(applicationContext)
            val (tracks, playlists, playlistTracks) = librarySnapshot()
            val expandedItems = mediaItems.flatMap { item ->
                val expanded = AutoBrowse.expandForPlayback(
                    item.mediaId, tracks, playlists, playlistTracks, autoTitles(),
                    autoVisibility(),
                )
                when {
                    expanded != null -> expanded.first.map { it.toMediaItem() }
                    // A browse id that does not expand is hidden or
                    // stale: drop it instead of resolving it through
                    // the explicit-item fallback (audit item 6).
                    AutoBrowse.isBrowseId(item.mediaId) -> emptyList()
                    else -> listOf(item)
                }
            }
            val added = resolveTracks(expandedItems)
            if (added.isNotEmpty()) {
                restoreGate.supersede()
                // Sync manager (appending to whatever the player already
                // holds) before persisting, preserving shuffle/repeat.
                val base = if (queueManager.queue.isNotEmpty()) {
                    queueManager.queue
                } else if (player.mediaItemCount > 0) {
                    resolveTracks(
                        (0 until player.mediaItemCount)
                            .map { player.getMediaItemAt(it) },
                    )
                } else {
                    emptyList()
                }
                val originalBase = if (queueManager.originalQueue.isNotEmpty()) {
                    queueManager.originalQueue
                } else {
                    base
                }
                queueManager.restore(
                    tracks = base + added,
                    originalTracks = originalBase + added,
                    currentIndex = queueManager.currentIndex
                        .coerceIn(0, (base + added).lastIndex),
                    shuffle = queueManager.shuffle,
                    repeat = queueManager.repeat,
                )
                persistQueue()
            }
            added.map { it.toMediaItem() }
        }

        override fun onPlaybackResumption(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            isForPlayback: Boolean,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = future {
            // Playback resumption after process death (MIUI killing
            // the app in the background is the common case): the
            // system/headset/Bluetooth play press lands here with an
            // empty player, and the saved queue + position are what
            // resume. Reuses the same persisted queue restoreQueue()
            // reads on a plain service start.
            val loadedSettings =
                PersistedSettings.awaitLoaded(applicationContext)
            if (!AutoBrowse.canResume(
                    autoVisibility(),
                    isForPlayback = isForPlayback,
                    controllerPackage = controller.packageName,
                )
            ) {
                throw UnsupportedOperationException(
                    "Android Auto categories are hidden",
                )
            }
            val persisted = runCatching { repository.loadQueue() }.getOrNull()
            if (persisted == null || persisted.tracks.isEmpty()) {
                throw UnsupportedOperationException("No queue to resume")
            }
            // Sync the manager with what the session is about to play, so a
            // later persist cannot clear/replace the resumed queue. This
            // supersedes any in-flight restore of the same queue; the
            // heal flag covers stale items from deleted tracks.
            restoreGate.supersede()
            queueGeneration++
            queuePersistHealPending = true
            queueManager.restore(
                tracks = persisted.tracks,
                originalTracks = persisted.originalTracks,
                currentIndex = persisted.currentIndex,
                shuffle = persisted.shuffle,
                repeat = runCatching { RepeatMode.valueOf(persisted.repeat) }
                    .getOrDefault(RepeatMode.OFF),
                suspended = persisted.suspended,
            )
            // Same preference order as restoreQueue: the setting
            // wins, the persisted queue value is the fallback.
            queueManager.applySmartShufflePreference(
                loadedSettings?.smartShuffle ?: persisted.smartShuffle,
            )
            // A suspended (or pause-between) queue must not advance
            // on its own: hand the session only the current track,
            // exactly what loadQueueIntoPlayer would load trimmed.
            playerTrimmed = wantsTrim()
            if (::player.isInitialized) {
                player.repeatMode = playerRepeatMode()
            }
            val currentIndex =
                persisted.currentIndex.coerceIn(0, persisted.tracks.lastIndex)
            if (playerTrimmed) {
                MediaSession.MediaItemsWithStartPosition(
                    listOf(persisted.tracks[currentIndex].toMediaItem()),
                    0,
                    persisted.positionMs.coerceAtLeast(0L),
                )
            } else {
                MediaSession.MediaItemsWithStartPosition(
                    persisted.tracks.map { it.toMediaItem() },
                    currentIndex,
                    persisted.positionMs.coerceAtLeast(0L),
                )
            }
        }

        private suspend fun resolveForPlayback(
            mediaItems: List<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): MediaSession.MediaItemsWithStartPosition {
            PersistedSettings.awaitLoaded(applicationContext)
            val (tracks, playlists, playlistTracks) = librarySnapshot()
            val first = mediaItems.getOrNull(startIndex.coerceAtLeast(0))
                ?: mediaItems.firstOrNull()
            // A browsable container or a single track expands to its context;
            // an explicit multi-item queue is honoured as sent.
            if (mediaItems.size == 1 && first != null) {
                AutoBrowse.expandForPlayback(
                    first.mediaId, tracks, playlists, playlistTracks, autoTitles(),
                    autoVisibility(),
                )?.let { (queue, start) ->
                    // Keep our queue manager in sync with what Auto plays,
                    // and persist that queue (not the stale previous one).
                    restoreGate.supersede()
                    queueGeneration++
                    val repeat = queueManager.repeat
                    queueManager.setQueue(queue, start)
                    queueManager.repeat = repeat
                    persistQueue(positionOverrideMs = startPositionMs)
                    return MediaSession.MediaItemsWithStartPosition(
                        queue.map { it.toMediaItem() },
                        start,
                        startPositionMs.coerceAtLeast(0L),
                    )
                }
                if (AutoBrowse.isBrowseId(first.mediaId)) {
                    // Hidden/stale browse id: play nothing rather
                    // than resolving it past the visibility switches.
                    return MediaSession.MediaItemsWithStartPosition(
                        emptyList(), 0, 0L,
                    )
                }
            }
            // Explicit queue: sync manager from the items (unknown items
            // become minimal tracks, never silently dropped) before persist.
            val resolved = syncQueueFromMediaItems(
                mediaItems,
                startIndex,
                startPositionMs.coerceAtLeast(0L),
            )
            return MediaSession.MediaItemsWithStartPosition(
                resolved.map { it.toMediaItem() },
                startIndex.coerceIn(0, maxOf(0, resolved.lastIndex)),
                startPositionMs.coerceAtLeast(0L),
            )
        }
    }


    companion object {
        private const val TAG = "PlaybackService"
        private const val LONG_PAUSE_MS = 5 * 60_000L
        private const val JUMP_BACK_MS = 10_000L
        /** Play/pause fade ramp tick; ~60 fps keeps steps inaudible. */
        private const val FADE_TICK_MS = 16L

        /** Broadcast the app widget/Tile receiver listens to. */
        const val ACTION_SURFACE_UPDATE =
            "io.github.asterlywin.navora.action.SURFACE_UPDATE"
        const val EXTRA_TITLE = "title"
        const val EXTRA_ARTIST = "artist"
        const val EXTRA_ALBUM = "album"
        const val EXTRA_ARTWORK = "artwork"
        const val EXTRA_PLAYING = "playing"
        const val EXTRA_HAS_TRACK = "has_track"
        const val EXTRA_STREAM_TITLE = "stream_title"
        const val EXTRA_SHUFFLE = "shuffle"
        /** Repeat mode name: OFF / ALL / ONE ([RepeatMode] name). */
        const val EXTRA_REPEAT = "repeat"
        const val EXTRA_FAVORITE = "favorite"
        /** Position snapshot at broadcast time (no per-tick broadcasts). */
        const val EXTRA_POSITION_MS = "position_ms"
        const val EXTRA_DURATION_MS = "duration_ms"
        const val EXTRA_QUEUE_INDEX = "queue_index"
        const val EXTRA_QUEUE_COUNT = "queue_count"

        /**
         * Change signature for surface broadcasts. Position is
         * deliberately absent (it would broadcast on every tick;
         * seek-end forces instead). Duration and the queue identity
         * hash are present: a same-title track swap or a queue edit
         * that keeps index/count must still repaint the widget.
         */
        internal fun surfaceSignature(
            shownTitle: String,
            playing: Boolean,
            artist: String,
            album: String,
            artworkUri: String?,
            hasTrack: Boolean,
            shuffle: Boolean,
            repeat: RepeatMode,
            favorite: Boolean,
            queueIndex: Int,
            queueCount: Int,
            durationMs: Long = 0L,
            queueHash: Long = 0L,
        ): String = listOf(
            shownTitle, playing, artist, album, artworkUri, hasTrack,
            shuffle, repeat.name, favorite, queueIndex, queueCount,
            durationMs, queueHash,
        ).joinToString("|")

        /** Widget/Tile command start: action + [EXTRA_COMMAND] name. */
        const val ACTION_COMMAND =
            "io.github.asterlywin.navora.action.COMMAND"
        const val EXTRA_COMMAND = "command"

        private const val COMMAND_CHANNEL_ID = "navora_playback_command"
        private const val COMMAND_NOTIFICATION_ID = 0x4E56
        private const val NOTIFICATION_ARTWORK_MAX_PX = 512

        // Mirrors of MainActivity.EXTRA_SHORTCUT / SHORTCUT_NOW_PLAYING
        // (this module cannot depend on :app). Keep in sync.
        private const val EXTRA_SHORTCUT_KEY = "shortcut"
        private const val SHORTCUT_NOW_PLAYING_VALUE = "now_playing"
        private const val OWN_FOREGROUND_TIMEOUT_MS = 10_000L
        private const val PERSIST_BLOCKING_TIMEOUT_MS = 2_000L
        private const val DSP_COALESCE_MS = 50L
        private const val SNAPSHOT_TTL_MS = 2_000L

        /** Custom session command prefix: prefix + ControlCommand name. */
        const val COMMAND_PREFIX = "io.github.asterlywin.navora.command."

        /** The running service in this process, for the UI controller. */
        val instance = MutableStateFlow<PlaybackService?>(null)
    }
}
