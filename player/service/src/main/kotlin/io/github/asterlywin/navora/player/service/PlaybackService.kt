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

    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    internal lateinit var repository: LibraryRepository
    internal lateinit var player: ExoPlayer
    internal var mediaSession: MediaLibrarySession? = null
    internal var lastSearchQuery: String = ""
    internal var lastWidgetSignature: String = ""
    internal var headsetPressCount: Int = 0
    internal var headsetPressJob: Job? = null
    internal var wasPlayingBeforeDisconnect: Boolean = false
    // W5: long-pause jump-back, mute pause/resume, idle auto-close.
    internal var pausedAtMs: Long = 0L
    internal var lastMusicVolume: Int = -1
    internal var wasPlayingBeforeMute: Boolean = false
    internal var muteActionInProgress: Boolean = false
    internal var lastAutoCloseIdleMinutes: Int = -1
    // Auto-close idle tracking (audit item 13): when the current idle
    // stretch began, and when the position last actually progressed
    // (a stuck stream with playWhenReady=true is idle, not playing).
    internal var idleSinceMs: Long = 0L
    internal var lastPositionProgressAtMs: Long = 0L
    internal var lastProgressPositionMs: Long = -1L
    internal var lastProgressIndex: Int = -1
    /** True while the armed sleep timer came from the setting. */
    internal var sleepTimerFromSettings: Boolean = false
    internal var lastSleepSettingMinutes: Int = -1
    /** Between-track silence in flight (pause-between-tracks). */
    internal var pauseBetweenJob: Job? = null
    /** Last Auto visibility triple, for notifyChildrenChanged. */
    internal var lastAutoVisibility: AutoBrowse.Visibility? = null
    // Service-level shake (audit item 13): registered only while
    // playing a non-empty queue; proximity covers the pocket case.
    internal var shakeDetector: ShakeDetector? = null
    internal var shakeSensitivityApplied: Int = -1
    internal var shakeRegistered: Boolean = false
    internal var proximityNear: Boolean = false
    internal val liveLoadControl = LiveLoadControl(
        StreamBus.settings.value.sanitized().bufferSeconds,
    )

    internal val mainChain = DspChain(
        onLevel = { reading -> DspBus.level.value = reading },
        // Meter publishes only while the DSP page actually collects it.
        hasMeterSubscribers = { DspBus.level.subscriptionCount.value > 0 },
    )
    internal val helperChain = DspChain(onLevel = { /* meter follows main */ })
    internal var crossfader: Crossfader? = null

    // Crossfade restraint (playback-stability item 5): Power Save
    // mode and the current screen-off stretch, tracked by the device
    // receiver below. While restrained the crossfader starts no
    // fade and joins are gapless; see CrossfadeRules.restrained.
    internal var powerSaveMode: Boolean = false
    internal var screenOffSinceMs: Long = 0L

    internal fun crossfadeRestrained(): Boolean = CrossfadeRules.restrained(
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
    internal var playerOffloadMode: Boolean = false
    internal var offloadFallbackLatched: Boolean = false

    // Play/pause fade: one multiplier composed with the crossfade gain
    // (player volume = fadeGain x crossfadeGain; the DSP gain stage is
    // separate and untouched). A fade-out keeps playing until the ramp
    // reaches silence, then [pendingFadeEndAction] actually pauses or
    // stops; a fade-in starts silent and ramps once audio is playing.
    internal var fadeGain: Float = 1f
    internal var fadeJob: Job? = null
    internal var fadeTargetGain: Float = 1f
    internal var pendingFadeEndAction: FadeEndAction? = null
    internal var pendingFadeIn: Boolean = false
    /** True while the fade completion itself pauses/stops the player,
     *  so the playWhenReady listener does not treat it as external. */
    internal var applyingFadeEndAction: Boolean = false

    internal lateinit var outputMonitor: OutputMonitor
    internal var bitPerfectState: BitPerfectState = BitPerfectState.OFF
    val queueManager = QueueManager()
    internal fun isPlayerInitialized(): Boolean = ::player.isInitialized
    internal fun isRepositoryInitialized(): Boolean = ::repository.isInitialized
    internal fun isOutputMonitorInitialized(): Boolean = ::outputMonitor.isInitialized
    internal val offloadListener = createOffloadListener()
    internal val deviceReceiver = createDeviceReceiver()
    internal val volumeObserver = createVolumeObserver()
    internal val shakeListener = createShakeListener()
    internal val playerListener = createPlayerListener()
    internal val libraryCallback = createLibraryCallback()

    internal val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state

    internal var sleepJob: Job? = null
    // Phase 6 stream state: live ICY title + bounded reconnect.
    internal var streamTitle: String? = null
    internal var reconnecting: Boolean = false
    internal var reconnectAttempt: Int = 0
    internal var reconnectJob: Job? = null
    /** W7 sleep timer (audit §4-4): full event state, not just a deadline. */
    internal var sleepState: SleepTimerState? = null
    /**
     * W7: the player playlist is trimmed to the current track only while the
     * queue is suspended or the sleep timer stops at this track's end, so
     * Media3 cannot auto-advance/consume the queue. QueueManager keeps the
     * full queue; untrimming reloads it at the current index/position.
     */
    internal var playerTrimmed: Boolean = false
    internal var abRepeatStartMs: Long? = null
    internal var abRepeatEndMs: Long? = null

    // Restore serialization: one restore job at a time; commands arriving
    // during it are arbitrated by the gate (deferred state commands,
    // pause/stop suppressing autoplay, clear/fresh queue superseding)
    // instead of racing a second restore or being lost/overridden.
    internal var restoreJob: Job? = null
    internal val restoreGate = RestoreGate()
    /** False until the first persisted-queue restore settles (or a
     *  fresh queue/clear supersedes it); drives PlaybackState.restorePending. */
    internal var restoreSettled: Boolean = false
    /** Surface-signature queue hash, cached by queue-list identity. */
    internal val queueHashCache = QueueHashCache()
    /**
     * Bumped whenever the player queue is (re)loaded or cleared; the
     * rewrite guard captures it so a fresh queue during a file rewrite
     * is never yanked back to the rewritten track.
     */
    internal var queueGeneration: Int = 0
    /**
     * A restore skipped the full queue rewrite (identity unchanged);
     * the first later meta persist must do one full save instead, so
     * persisted items left behind by deleted tracks are healed before
     * a meta index can drift against them (see restoreQueue).
     */
    internal var queuePersistHealPending: Boolean = false
    /**
     * In-flight persisted-queue clear. Restores and full saves join it
     * first, so a clear issued during a restore cannot be undone by
     * the restore reading (or a save landing before) the delete.
     */
    internal var pendingClearJob: Job? = null
    /** Sleep-timer-from-settings arms once, at first playback after restore. */
    internal var sleepTimerFromSettingsArmed: Boolean = false
    /** Consecutive local-error auto-skips since the last STATE_READY. */
    internal var consecutiveErrorSkips: Int = 0

    internal var rewriteGuard: RewriteGuard? = null
    /** Serial conflated persist (see launchPersist). */
    internal var persistJob: Job? = null
    internal var persistJobIsFull: Boolean = false
    /** True while our own media-style FGS notification (widget command) is up. */
    internal var ownForegroundNotification: Boolean = false

    /**
     * Favorite state toggled from a remote surface (notification heart),
     * by track id. The queue's [Track] copies are immutable snapshots and
     * QueueManager has no replace-track API, so without this the heart
     * would keep showing the state from when the queue was loaded.
     */
    internal val favoriteOverrides = mutableMapOf<Long, Boolean>()

    /** Cached-cover index (see [cachedArtworkFile]), keyed by dir mtime. */
    internal var artworkIndex: Map<String, java.io.File> = emptyMap()
    internal var artworkIndexDirModified: Long = -1L

    /** Track URIs whose embedded artwork extraction was already attempted. */
    internal val artworkExtractionAttempted = mutableSetOf<String>()
    internal var artworkExtractionJob: Job? = null

    /** True after an explicit STOP hid the idle notification (see stopPlayback). */
    private var idleNotificationSuppressed: Boolean = false

    internal fun setIdleNotificationSuppressed(suppressed: Boolean) {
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
    internal var listenedMsForItem: Long = 0L
    internal var flushedMsForItem: Long = 0L
    internal var lastTickAtMs: Long = 0L
    internal var playCountedForItem: Boolean = false
    /** Set from settings by the app; automatic resume bookmarks on/off. */
    var autoBookmarkEnabled: Boolean = true

    /**
     * Last auto-bookmark actually written (track + position), so the
     * periodic save can skip its delete+insert until the position
     * moved [TickerPolicy.AUTO_BOOKMARK_MIN_MOVE_MS] (see
     * [saveAutoBookmark]). Null track = nothing written this session.
     */
    internal var lastAutoBookmarkTrackId: Long? = null
    internal var lastAutoBookmarkPositionMs: Long = 0L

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

    internal var lastOutputAtMs: Long = 0L
    internal var snapshotCache: Triple<
        List<Track>,
        List<io.github.asterlywin.navora.core.model.Playlist>,
        Map<Long, List<Track>>,
        >? = null
    internal var snapshotCacheAtMs: Long = 0L
    companion object {
        internal const val TAG = "PlaybackService"
        internal const val LONG_PAUSE_MS = 5 * 60_000L
        internal const val JUMP_BACK_MS = 10_000L
        /** Play/pause fade ramp tick; ~60 fps keeps steps inaudible. */
        internal const val FADE_TICK_MS = 16L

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

        internal const val COMMAND_CHANNEL_ID = "navora_playback_command"
        internal const val COMMAND_NOTIFICATION_ID = 0x4E56
        internal const val NOTIFICATION_ARTWORK_MAX_PX = 512

        // Mirrors of MainActivity.EXTRA_SHORTCUT / SHORTCUT_NOW_PLAYING
        // (this module cannot depend on :app). Keep in sync.
        internal const val EXTRA_SHORTCUT_KEY = "shortcut"
        internal const val SHORTCUT_NOW_PLAYING_VALUE = "now_playing"
        internal const val OWN_FOREGROUND_TIMEOUT_MS = 10_000L
        internal const val PERSIST_BLOCKING_TIMEOUT_MS = 2_000L
        internal const val DSP_COALESCE_MS = 50L
        internal const val SNAPSHOT_TTL_MS = 2_000L

        /** Custom session command prefix: prefix + ControlCommand name. */
        const val COMMAND_PREFIX = "io.github.asterlywin.navora.command."

        /** The running service in this process, for the UI controller. */
        val instance = MutableStateFlow<PlaybackService?>(null)
    }
}
