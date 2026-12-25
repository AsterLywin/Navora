@file:OptIn(UnstableApi::class)

package io.github.asterlywin.navora.player.service

import android.app.PendingIntent
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.metadata.icy.IcyInfo
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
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
import io.github.asterlywin.navora.core.dspmath.DspSettings
import io.github.asterlywin.navora.core.dspmath.ReplayGainMath
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.player.api.BitPerfectState
import io.github.asterlywin.navora.player.api.ControlBus
import io.github.asterlywin.navora.player.api.ControlCommand
import io.github.asterlywin.navora.player.api.DspBus
import io.github.asterlywin.navora.player.api.PlaybackBus
import io.github.asterlywin.navora.player.api.PlaybackState
import io.github.asterlywin.navora.player.api.QueueManager
import io.github.asterlywin.navora.player.api.StreamBus
import io.github.asterlywin.navora.sources.network.CredentialStore
import io.github.asterlywin.navora.sources.network.NetworkDataSource
import io.github.asterlywin.navora.sources.network.NetworkSourceStore
import io.github.asterlywin.navora.sources.network.ReconnectPolicy
import io.github.asterlywin.navora.player.api.RepeatMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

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
    private var idleCloseJob: Job? = null
    private var lastAutoCloseIdleMinutes: Int = -1

    // One DSP chain per player: crossfade's helper must sound identical.
    private class DspChain(onLevel: (io.github.asterlywin.navora.core.dspmath.LevelReading) -> Unit) {
        val equalizer = EqualizerProcessor()
        val gain = GainProcessor()
        val dynamics = DynamicsProcessor(onLevel)

        fun apply(settings: DspSettings, bypassed: Boolean) {
            equalizer.update(settings.equalizer)
            equalizer.setBypassed(bypassed)
            gain.setBypassed(bypassed)
            dynamics.update(settings)
            dynamics.setBypassed(bypassed)
        }
    }

    private val mainChain = DspChain { reading -> DspBus.level.value = reading }
    private val helperChain = DspChain { /* meter follows the main player */ }
    private var crossfader: Crossfader? = null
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
    private var sleepEndsAtMs: Long? = null
    private var abRepeatStartMs: Long? = null
    private var abRepeatEndMs: Long? = null
    private var restored = false

    // Phase 2 statistics: listened time accumulates per media item while
    // actually playing; a play is counted once per item instance.
    private var listenedMsForItem: Long = 0L
    private var flushedMsForItem: Long = 0L
    private var lastTickAtMs: Long = 0L
    private var playCountedForItem: Boolean = false
    /** Set from settings by the app; automatic resume bookmarks on/off. */
    var autoBookmarkEnabled: Boolean = true

    /**
     * Data source chain: local/content/http via Media3 defaults, and
     * navora-net:// locators resolved (with Keystore credentials) by the
     * network module. Buffer target comes from the stream settings.
     */
    private fun mediaSourceFactory(): DefaultMediaSourceFactory {
        val store = NetworkSourceStore(this, CredentialStore(this))
        val networkFactory = NetworkDataSource.Factory(store) {
            StreamBus.settings.value.sanitized().networkTimeoutSeconds * 1000
        }
        return DefaultMediaSourceFactory(this)
            .setDataSourceFactory(DefaultDataSource.Factory(this, networkFactory))
    }

    private fun loadControl(): DefaultLoadControl {
        val bufferMs = StreamBus.settings.value.sanitized().bufferSeconds * 1000
        return DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ bufferMs,
                /* maxBufferMs = */ (bufferMs * 2).coerceAtLeast(bufferMs),
                /* bufferForPlaybackMs = */ minOf(2_500, bufferMs),
                /* bufferForPlaybackAfterRebufferMs = */ minOf(5_000, bufferMs),
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()
    }

    override fun onCreate() {
        super.onCreate()
        repository = LibraryRepository(NavoraDatabase.get(this))
        outputMonitor = OutputMonitor(this)

        fun renderersFactory(chain: DspChain) = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: android.content.Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setAudioProcessors(
                        arrayOf(chain.equalizer, chain.gain, chain.dynamics),
                    )
                    .build()
            }
        }

        player = ExoPlayer.Builder(this, renderersFactory(mainChain))
            .setMediaSourceFactory(mediaSourceFactory())
            .setLoadControl(loadControl())
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()

        player.addListener(playerListener)

        val sessionActivity = packageManager.getLaunchIntentForPackage(packageName)?.let { intent ->
            PendingIntent.getActivity(
                this,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
        mediaSession = MediaLibrarySession.Builder(this, player, libraryCallback)
            .apply { sessionActivity?.let { setSessionActivity(it) } }
            .build()

        // Crossfade's silent second player: same DSP, no audio focus.
        crossfader = Crossfader(
            main = player,
            newHelper = {
                ExoPlayer.Builder(this, renderersFactory(helperChain))
                    .setMediaSourceFactory(mediaSourceFactory())
                    .setLoadControl(loadControl())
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
        )

        // Live DSP settings from the UI.
        scope.launch {
            DspBus.settings.collect { applyDsp(it) }
        }

        // Position ticker for the UI + periodic queue persistence.
        scope.launch {
            var ticks = 0
            while (true) {
                delay(500)
                if (::player.isInitialized) {
                    val now = System.currentTimeMillis()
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
                    publishState()
                    ticks++
                    if (player.isPlaying && ticks % 10 == 0) {
                        persistQueue()
                        saveAutoBookmark()
                    }
                    if (ticks % 20 == 0) publishOutput()
                }
            }
        }

        registerVolumeObserver()
        // Idle auto-close reacts live to its setting changing.
        scope.launch {
            ControlBus.settings.collect { settings ->
                val minutes = settings.sanitized().autoCloseIdleMinutes
                if (minutes != lastAutoCloseIdleMinutes) {
                    lastAutoCloseIdleMinutes = minutes
                    refreshIdleCloseTimer()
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
                    if (settings.pauseOnBluetoothDisconnect && wasPlayingBeforeDisconnect) {
                        pause()
                    }
                }
                AudioManager.ACTION_AUDIO_BECOMING_NOISY -> {
                    // ExoPlayer already pauses (handleAudioBecomingNoisy);
                    // honour the user's choice to keep playing instead.
                    if (!settings.pauseOnHeadsetDisconnect &&
                        ::player.isInitialized && queueManager.current != null
                    ) {
                        player.play()
                    }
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
     * W5 idle auto-close: while paused (or ended), stop the service after
     * the configured minutes. Any playback or setting change re-arms it;
     * the UI controller restarts the service on the next command.
     */
    private fun refreshIdleCloseTimer() {
        idleCloseJob?.cancel()
        idleCloseJob = null
        if (!::player.isInitialized) return
        val minutes = ControlBus.settings.value.sanitized().autoCloseIdleMinutes
        val idle = !player.isPlaying &&
            (!player.playWhenReady || player.playbackState == Player.STATE_ENDED)
        if (minutes <= 0 || !idle) return
        idleCloseJob = scope.launch {
            delay(minutes * 60_000L)
            if (::player.isInitialized && !player.isPlaying) {
                flushItemStats(completed = false)
                saveAutoBookmark()
                persistQueue()
                runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
                    .onFailure { Log.e(TAG, "stopForeground failed", it) }
                stopSelf()
            }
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
            }
            registerReceiver(deviceReceiver, filter)
        }.onFailure { Log.e(TAG, "Device receiver registration failed", it) }
    }

    override fun onGetSession(
        controllerInfo: MediaSession.ControllerInfo,
    ): MediaLibrarySession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        flushItemStats(completed = false)
        saveAutoBookmark()
        // Keep playing in the background; stop only when paused with an empty queue.
        if (::player.isInitialized && !player.isPlaying && queueManager.isEmpty) stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(deviceReceiver) }
        runCatching { contentResolver.unregisterContentObserver(volumeObserver) }
        headsetPressJob?.cancel()
        idleCloseJob?.cancel()
        crossfader?.release()
        crossfader = null
        if (::outputMonitor.isInitialized) outputMonitor.clearBitPerfect()
        persistQueue()
        instance.value = null
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        scope.cancel()
        super.onDestroy()
    }

    // Queue control (called by ServicePlaybackController, main thread) ----------

    fun playQueue(tracks: List<Track>, startIndex: Int, startPositionMs: Long) {
        flushItemStats(completed = false)
        resetItemStats()
        queueManager.setQueue(tracks, startIndex)
        queueManager.repeat = _state.value.repeat
        loadQueueIntoPlayer(
            startIndex = queueManager.currentIndex.coerceAtLeast(0),
            startPositionMs = startPositionMs,
            playWhenReady = true,
        )
    }

    fun playNext(track: Track) {
        val wasEmpty = queueManager.isEmpty
        queueManager.playNext(track)
        if (wasEmpty) {
            loadQueueIntoPlayer(0, 0L, playWhenReady = true)
        } else {
            player.addMediaItem(
                (queueManager.currentIndex + 1).coerceIn(0, player.mediaItemCount),
                track.toMediaItem(),
            )
            publishState()
            persistQueue()
        }
    }

    fun addToQueue(track: Track) {
        val wasEmpty = queueManager.isEmpty
        queueManager.addToQueue(track)
        if (wasEmpty) {
            loadQueueIntoPlayer(0, 0L, playWhenReady = false)
        } else {
            player.addMediaItem(track.toMediaItem())
            publishState()
            persistQueue()
        }
    }

    fun addToQueueBeginning(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        val wasEmpty = queueManager.isEmpty
        queueManager.addToQueueBeginning(tracks)
        if (wasEmpty) {
            loadQueueIntoPlayer(0, 0L, playWhenReady = false)
        } else {
            player.addMediaItems(0, tracks.map { it.toMediaItem() })
            publishState()
            persistQueue()
        }
    }

    fun addAllToQueue(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        val wasEmpty = queueManager.isEmpty
        queueManager.addAllToQueue(tracks)
        if (wasEmpty) {
            loadQueueIntoPlayer(0, 0L, playWhenReady = false)
        } else {
            player.addMediaItems(tracks.map { it.toMediaItem() })
            publishState()
            persistQueue()
        }
    }

    fun playNextAll(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        val wasEmpty = queueManager.isEmpty
        queueManager.playNextAll(tracks)
        if (wasEmpty) {
            loadQueueIntoPlayer(0, 0L, playWhenReady = true)
        } else {
            player.addMediaItems(
                (queueManager.currentIndex + 1).coerceIn(0, player.mediaItemCount),
                tracks.map { it.toMediaItem() },
            )
            publishState()
            persistQueue()
        }
    }

    fun removeFromQueue(index: Int) {
        if (index !in queueManager.queue.indices) return
        val removingCurrent = index == queueManager.currentIndex
        queueManager.removeAt(index)
        if (index in 0 until player.mediaItemCount) player.removeMediaItem(index)
        if (queueManager.isEmpty) {
            player.stop()
            player.clearMediaItems()
        } else if (removingCurrent) {
            player.seekTo(queueManager.currentIndex, 0L)
        }
        publishState()
        persistQueue()
    }

    fun moveInQueue(fromIndex: Int, toIndex: Int) {
        // A stale UI index must not reach the player: Media3 throws on
        // out-of-range moves.
        if (fromIndex !in queueManager.queue.indices ||
            toIndex !in queueManager.queue.indices ||
            fromIndex !in 0 until player.mediaItemCount ||
            toIndex !in 0 until player.mediaItemCount
        ) return
        queueManager.move(fromIndex, toIndex)
        player.moveMediaItem(fromIndex, toIndex)
        publishState()
        persistQueue()
    }

    fun clearQueue() {
        queueManager.clear()
        player.stop()
        player.clearMediaItems()
        publishState()
        scope.launch {
            runCatching { repository.clearQueue() }
                .onFailure { Log.e(TAG, "Clearing persisted queue failed", it) }
        }
    }

    fun play() {
        if (queueManager.isEmpty) {
            // Widget/Tile/Auto resume after process death: restore the
            // persisted queue first, then play it.
            scope.launch {
                val persisted = runCatching { repository.loadQueue() }.getOrNull()
                if (persisted != null && queueManager.isEmpty) {
                    restored = true
                    queueManager.restore(
                        tracks = persisted.tracks,
                        originalTracks = persisted.originalTracks,
                        currentIndex = persisted.currentIndex,
                        shuffle = persisted.shuffle,
                        repeat = runCatching { RepeatMode.valueOf(persisted.repeat) }
                            .getOrDefault(RepeatMode.OFF),
                    )
                    queueManager.setSmartShuffle(persisted.smartShuffle)
                    loadQueueIntoPlayer(
                        startIndex = persisted.currentIndex,
                        startPositionMs = persisted.positionMs,
                        playWhenReady = true,
                    )
                }
            }
        } else {
            applyJumpBackIfNeeded()
            player.play()
        }
        if (!muteActionInProgress) wasPlayingBeforeMute = false
    }
    fun pause() {
        reconnectJob?.cancel()
        reconnecting = false
        player.pause()
        persistQueue()
        // A manual pause while muted cancels a pending unmute-resume.
        if (!muteActionInProgress) wasPlayingBeforeMute = false
    }

    fun togglePlayPause() {
        if (player.isPlaying) pause() else play()
    }

    fun next() {
        if (player.hasNextMediaItem()) {
            player.seekToNextMediaItem()
        } else if (queueManager.repeat == RepeatMode.ALL && queueManager.queue.isNotEmpty()) {
            player.seekTo(0, 0L)
            player.play()
        }
    }

    fun previous() {
        // Classic behaviour: restart the track unless we are near its start.
        if (player.currentPosition > 3_000) {
            player.seekTo(0L)
        } else if (player.hasPreviousMediaItem()) {
            player.seekToPreviousMediaItem()
        } else {
            player.seekTo(0L)
        }
    }

    fun seekTo(positionMs: Long) {
        player.seekTo(positionMs.coerceAtLeast(0L))
        publishState()
        persistQueue()
    }

    fun seekToIndex(index: Int) {
        if (index in queueManager.queue.indices) {
            player.seekTo(index, 0L)
            player.play()
        }
    }

    fun setShuffle(enabled: Boolean) {
        if (enabled == queueManager.shuffle) return
        val position = player.currentPosition
        val wasPlaying = player.isPlaying
        queueManager.setShuffle(enabled)
        loadQueueIntoPlayer(queueManager.currentIndex, position, playWhenReady = wasPlaying)
    }

    fun setSmartShuffle(enabled: Boolean) {
        if (enabled == queueManager.smartShuffle) return
        val position = player.currentPosition
        val wasPlaying = player.isPlaying
        queueManager.setSmartShuffle(enabled)
        // Re-spreading changed the tail order: mirror it into the player.
        if (queueManager.shuffle && queueManager.queue.isNotEmpty()) {
            loadQueueIntoPlayer(queueManager.currentIndex, position, playWhenReady = wasPlaying)
        } else {
            publishState()
            persistQueue()
        }
    }

    fun setRepeat(mode: RepeatMode) {
        queueManager.repeat = mode
        player.repeatMode = when (mode) {
            RepeatMode.OFF -> Player.REPEAT_MODE_OFF
            RepeatMode.ALL -> Player.REPEAT_MODE_ALL
            RepeatMode.ONE -> Player.REPEAT_MODE_ONE
        }
        publishState()
        persistQueue()
    }

    fun setSleepTimer(minutes: Int) {
        val safeMinutes = minutes.coerceIn(0, 24 * 60)
        sleepJob?.cancel()
        sleepJob = null
        sleepEndsAtMs = null
        if (safeMinutes > 0) {
            val endsAt = System.currentTimeMillis() + safeMinutes * 60_000L
            sleepEndsAtMs = endsAt
            sleepJob = scope.launch {
                delay(safeMinutes * 60_000L)
                pause()
                sleepEndsAtMs = null
                publishState()
            }
        }
        publishState()
    }

    /** A-B part repeat cycle: set A -> set B -> clear (audit W3). */
    fun cycleAbRepeat() {
        val position = player.currentPosition.coerceAtLeast(0L)
        when {
            abRepeatStartMs == null -> {
                abRepeatStartMs = position
                abRepeatEndMs = null
            }
            abRepeatEndMs == null -> {
                if (position > (abRepeatStartMs ?: 0L) + 500L) {
                    abRepeatEndMs = position
                } else {
                    abRepeatStartMs = position
                }
            }
            else -> {
                abRepeatStartMs = null
                abRepeatEndMs = null
            }
        }
        publishState()
    }

    fun stopPlayback() {
        reconnectJob?.cancel()
        reconnecting = false
        player.stop()
        persistQueue()
        publishState()
    }

    // Phase 5 extended control commands --------------------------------------

    fun seekForward() {
        val step = ControlBus.settings.value.sanitized().seekStepSeconds * 1_000L
        val duration = player.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
        seekTo((player.currentPosition + step).coerceAtMost(duration))
    }

    fun seekBackward() {
        val step = ControlBus.settings.value.sanitized().seekStepSeconds * 1_000L
        seekTo((player.currentPosition - step).coerceAtLeast(0L))
    }

    fun toggleShuffle() = setShuffle(!queueManager.shuffle)

    fun cycleRepeat() {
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
        val queue = queueManager.queue
        val current = queueManager.current ?: return
        val index = (queueManager.currentIndex + 1 until queue.size)
            .firstOrNull { queue[it].album != current.album || queue[it].albumArtist != current.albumArtist }
            ?: return
        seekToIndex(index)
    }

    /** First track of the previous different album in the queue. */
    fun previousAlbum() {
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

    fun toggleFavoriteCurrent() {
        val track = queueManager.current ?: return
        scope.launch {
            runCatching {
                val fresh = repository.trackById(track.id) ?: track
                repository.setFavorite(track.id, !fresh.isFavorite)
            }.onFailure { Log.e(TAG, "Favorite toggle failed", it) }
        }
    }

    fun stopAndClear() {
        flushItemStats(completed = false)
        saveAutoBookmark()
        clearQueue()
        publishState()
    }

    /** Single entry point for every remote surface's command. */
    fun runCommand(command: ControlCommand) {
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
            }
        }.onFailure { Log.e(TAG, "Control command $command failed", it) }
    }

    // Internals -----------------------------------------------------------------

    private fun loadQueueIntoPlayer(startIndex: Int, startPositionMs: Long, playWhenReady: Boolean) {
        pausedAtMs = 0L
        player.setMediaItems(queueManager.queue.map { it.toMediaItem() }, startIndex, startPositionMs)
        player.repeatMode = when (queueManager.repeat) {
            RepeatMode.OFF -> Player.REPEAT_MODE_OFF
            RepeatMode.ALL -> Player.REPEAT_MODE_ALL
            RepeatMode.ONE -> Player.REPEAT_MODE_ONE
        }
        player.prepare()
        player.playWhenReady = playWhenReady
        applyReplayGain()
        publishState()
        persistQueue()
    }

    private fun restoreQueue() {
        scope.launch {
            val persisted = runCatching { repository.loadQueue() }
                .onFailure { Log.e(TAG, "Restoring persisted queue failed", it) }
                .getOrNull() ?: return@launch
            if (restored || queueManager.queue.isNotEmpty()) return@launch
            restored = true
            queueManager.restore(
                tracks = persisted.tracks,
                originalTracks = persisted.originalTracks,
                currentIndex = persisted.currentIndex,
                shuffle = persisted.shuffle,
                repeat = runCatching { RepeatMode.valueOf(persisted.repeat) }
                    .getOrDefault(RepeatMode.OFF),
            )
            queueManager.setSmartShuffle(persisted.smartShuffle)
            loadQueueIntoPlayer(
                startIndex = persisted.currentIndex,
                startPositionMs = persisted.positionMs,
                playWhenReady = false,
            )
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
            PlaybackStatsPolicy.countsAsPlay(listenedMsForItem, duration, completed)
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

    /** Automatic resume point for the current track (audiobooks). */
    private fun saveAutoBookmark() {
        if (!autoBookmarkEnabled || !::player.isInitialized) return
        val track = queueManager.current ?: return
        val position = player.currentPosition.coerceAtLeast(0L)
        val duration = player.duration.takeIf { it > 0 } ?: track.durationMs
        val thresholdMs =
            ControlBus.settings.value.sanitized().autoBookmarkThresholdSeconds * 1_000L
        scope.launch {
            runCatching {
                // W5: only tracks longer than the threshold get a bookmark
                // (threshold 0 keeps the old every-track behaviour).
                val longEnough = thresholdMs == 0L || duration > thresholdMs
                if (longEnough &&
                    PlaybackStatsPolicy.shouldKeepAutoBookmark(position, duration)
                ) {
                    repository.saveAutoBookmark(track.id, position)
                } else if (duration > 0 && position >= duration - 10_000L) {
                    repository.clearAutoBookmark(track.id)
                }
            }.onFailure { Log.e(TAG, "Auto bookmark failed", it) }
        }
    }

    private fun persistQueue() {
        if (!::player.isInitialized) return
        val tracks = queueManager.queue
        val original = queueManager.originalQueue
        val index = queueManager.currentIndex
        val position = player.currentPosition.coerceAtLeast(0L)
        val shuffle = queueManager.shuffle
        val repeat = queueManager.repeat.name
        val smartShuffle = queueManager.smartShuffle
        scope.launch {
            runCatching {
                repository.saveQueue(tracks, original, index, position, shuffle, repeat, smartShuffle)
            }.onFailure { Log.e(TAG, "Persisting queue failed", it) }
        }
    }

    /** Applies the whole DSP state live: chains, speed/pitch, crossfade, bit-perfect. */
    private fun applyDsp(raw: DspSettings) {
        val settings = raw.sanitized()
        bitPerfectState = outputMonitor.applyBitPerfect(settings.bitPerfect)
        val bypassed = bitPerfectState == BitPerfectState.ACTIVE
        mainChain.apply(settings, bypassed)
        helperChain.apply(settings, bypassed)
        if (::player.isInitialized) {
            player.playbackParameters = if (bypassed) {
                PlaybackParameters.DEFAULT
            } else {
                PlaybackParameters(settings.speed, settings.pitchRatio)
            }
            // Bit-perfect has room for one stream: crossfade stands down.
            crossfader?.fadeMs = if (bypassed) 0L else settings.crossfadeMs
            publishOutput()
        }
        applyReplayGain()
    }

    private fun publishOutput() {
        if (!::player.isInitialized) return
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
        mainChain.gain.setGain(linear)
        helperChain.gain.setGain(linear)
    }

    private fun publishState(error: String? = _state.value.errorMessage) {
        if (!::player.isInitialized) return
        // Keep QueueManager's index in sync with the player's.
        val playerIndex = player.currentMediaItemIndex
        if (playerIndex in queueManager.queue.indices &&
            playerIndex != queueManager.currentIndex
        ) {
            queueManager.seekToIndex(playerIndex)
        }
        val newState = PlaybackState(
            queue = queueManager.queue,
            currentIndex = queueManager.currentIndex,
            isPlaying = player.isPlaying,
            positionMs = player.currentPosition.coerceAtLeast(0L),
            durationMs = player.duration.takeIf { it > 0 }
                ?: queueManager.current?.durationMs ?: 0L,
            shuffle = queueManager.shuffle,
            repeat = queueManager.repeat,
            smartShuffle = queueManager.smartShuffle,
            sleepTimerEndsAtMs = sleepEndsAtMs,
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
     * Widget/Tile sync: broadcast only when what they show changed (track or
     * playing), never on the position ticker.
     */
    private fun notifySurfaces(state: PlaybackState) {
        val track = state.currentTrack
        val signature = "${track?.id}|${state.isPlaying}|${track?.title}|${track?.artistDisplay}"
        if (signature == lastWidgetSignature) return
        lastWidgetSignature = signature
        runCatching {
            sendBroadcast(
                Intent(ACTION_SURFACE_UPDATE).setPackage(packageName).apply {
                    putExtra(EXTRA_TITLE, track?.title.orEmpty())
                    putExtra(EXTRA_ARTIST, track?.artistDisplay.orEmpty())
                    putExtra(EXTRA_ARTWORK, track?.artworkUri)
                    putExtra(EXTRA_PLAYING, state.isPlaying)
                    putExtra(EXTRA_HAS_TRACK, track != null)
                },
            )
        }.onFailure { Log.e(TAG, "Surface update broadcast failed", it) }
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                // Covers session/headset play that bypasses play() above;
                // play() already cleared pausedAtMs when it applied the jump.
                applyJumpBackIfNeeded()
            } else if (!player.playWhenReady &&
                player.playbackState != Player.STATE_ENDED
            ) {
                // A real pause, not buffering (playWhenReady stays true then).
                pausedAtMs = System.currentTimeMillis()
            }
            publishState()
            if (!isPlaying) {
                flushItemStats(completed = false)
                saveAutoBookmark()
                persistQueue()
            }
            refreshIdleCloseTimer()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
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
            resetItemStats()
            applyReplayGain()
            val seedPeak = queueManager.queue
                .getOrNull(player.currentMediaItemIndex)
                ?.let { it.replayGainTrackPeak ?: it.replayGainAlbumPeak }
            mainChain.dynamics.onTrackChanged(seedPeak)
            helperChain.dynamics.onTrackChanged(seedPeak)
            publishOutput()
            publishState()
            persistQueue()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) {
                reconnectAttempt = 0
                reconnecting = false
                publishState(error = null)
            }
            if (playbackState == Player.STATE_ENDED) {
                flushItemStats(completed = true)
                persistQueue()
                refreshIdleCloseTimer()
            }
        }

        override fun onMetadata(metadata: androidx.media3.common.Metadata) {
            for (i in 0 until metadata.length()) {
                val entry = metadata.get(i)
                if (entry is IcyInfo) {
                    val title = entry.title?.trim()?.takeIf { it.isNotEmpty() }
                    if (title != streamTitle) {
                        streamTitle = title
                        publishState()
                    }
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            // Phase 6: a dropped radio/network stream reconnects with
            // bounded exponential backoff; local file errors do not.
            val track = queueManager.current
            val settings = StreamBus.settings.value.sanitized()
            val isStream = track != null && (
                track.source == io.github.asterlywin.navora.core.model.TrackSource.RADIO ||
                    track.source == io.github.asterlywin.navora.core.model.TrackSource.NETWORK ||
                    track.uri.startsWith("http://") ||
                    track.uri.startsWith("https://") ||
                    track.uri.startsWith("navora-net://")
                )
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

    private fun Track.toMediaItem(): MediaItem =
        MediaItem.Builder()
            .setMediaId(id.toString())
            .setUri(Uri.parse(uri))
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
                    .setArtworkUri(artworkUri?.let { Uri.parse(it) })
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

    private suspend fun librarySnapshot(): Triple<
        List<Track>,
        List<io.github.asterlywin.navora.core.model.Playlist>,
        Map<Long, List<Track>>,
        > {
        val tracks = runCatching { repository.allTracksOnce() }.getOrDefault(emptyList())
        val realPlaylists = runCatching { repository.playlistsOnce() }
            .getOrDefault(emptyList())
        val playlistTracks = realPlaylists.associate { playlist ->
            playlist.id to runCatching { repository.playlistTracksOnce(playlist.id) }
                .getOrDefault(emptyList())
        }
        return Triple(tracks, realPlaylists, playlistTracks)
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
                    .build(),
            )
        track?.let { builder.setUri(Uri.parse(it.uri)) }
        return builder.build()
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
            // Headset presses (phase 5 + W5): single = play/pause after a
            // short wait, double = next, triple = previous track. With
            // triple off, double still fires immediately as before; with
            // triple on, the gesture resolves when the window expires.
            val control = ControlBus.settings.value.sanitized()
            if (!control.headsetDoublePressNext && !control.headsetTriplePressPrev) {
                return super.onMediaButtonEvent(session, controller, intent)
            }
            val event = if (android.os.Build.VERSION.SDK_INT >= 33) {
                intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra<KeyEvent>(Intent.EXTRA_KEY_EVENT)
            } ?: return super.onMediaButtonEvent(session, controller, intent)
            val isHeadsetButton = event.keyCode == KeyEvent.KEYCODE_HEADSETHOOK ||
                event.keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            if (!isHeadsetButton || event.action != KeyEvent.ACTION_DOWN ||
                event.repeatCount > 0
            ) {
                return super.onMediaButtonEvent(session, controller, intent)
            }
            headsetPressJob?.cancel()
            headsetPressCount++
            when {
                control.headsetTriplePressPrev && headsetPressCount >= 3 -> {
                    headsetPressCount = 0
                    // Previous track itself, not previous()'s restart-if-deep.
                    if (player.hasPreviousMediaItem()) {
                        player.seekToPreviousMediaItem()
                    } else {
                        player.seekTo(0L)
                    }
                }
                !control.headsetTriplePressPrev && headsetPressCount >= 2 -> {
                    headsetPressCount = 0
                    next()
                }
                else -> {
                    headsetPressJob = scope.launch {
                        delay(420)
                        val count = headsetPressCount
                        headsetPressCount = 0
                        if (count >= 2 && control.headsetDoublePressNext) {
                            next()
                        } else {
                            togglePlayPause()
                        }
                    }
                }
            }
            return true
        }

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
            val (tracks, playlists, playlistTracks) = librarySnapshot()
            val children = AutoBrowse.children(
                parentId, tracks, playlists, playlistTracks, autoTitles(),
                autoVisibility(),
            )
            val paged = children.drop(page.coerceAtLeast(0) * pageSize.coerceAtLeast(1))
                .take(pageSize.coerceAtLeast(1))
            LibraryResult.ofItemList(paged.map { it.toMediaItem() }, params)
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            controller: MediaSession.ControllerInfo,
            mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> = future {
            val (tracks, playlists, playlistTracks) = librarySnapshot()
            val node = AutoBrowse.item(
                mediaId, tracks, playlists, playlistTracks, autoTitles(),
                autoVisibility(),
            )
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
            val tracks = runCatching { repository.allTracksOnce() }
                .getOrDefault(emptyList())
            val results = AutoBrowse.search(query.ifBlank { lastSearchQuery }, tracks)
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
            val (tracks, playlists, playlistTracks) = librarySnapshot()
            mediaItems.flatMap { item ->
                val expanded = AutoBrowse.expandForPlayback(
                    item.mediaId, tracks, playlists, playlistTracks, autoTitles(),
                    autoVisibility(),
                )
                expanded?.first?.map { it.toMediaItem() }
                    ?: listOfNotNull(
                        AutoBrowse.trackIdOf(item.mediaId)
                            ?.let { id -> tracks.firstOrNull { it.id == id } }
                            ?.toMediaItem(),
                    )
            }
        }

        override fun onPlaybackResumption(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            isForPlayback: Boolean,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = future {
            val persisted = runCatching { repository.loadQueue() }.getOrNull()
            if (persisted == null || persisted.tracks.isEmpty()) {
                throw UnsupportedOperationException("No queue to resume")
            }
            MediaSession.MediaItemsWithStartPosition(
                persisted.tracks.map { it.toMediaItem() },
                persisted.currentIndex.coerceIn(0, persisted.tracks.lastIndex),
                persisted.positionMs.coerceAtLeast(0L),
            )
        }

        private suspend fun resolveForPlayback(
            mediaItems: List<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): MediaSession.MediaItemsWithStartPosition {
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
                    // Keep our queue manager in sync with what Auto plays.
                    queueManager.setQueue(queue, start)
                    return MediaSession.MediaItemsWithStartPosition(
                        queue.map { it.toMediaItem() },
                        start,
                        startPositionMs.coerceAtLeast(0L),
                    )
                }
            }
            val resolved = mediaItems.mapNotNull { item ->
                AutoBrowse.trackIdOf(item.mediaId)
                    ?.let { id -> tracks.firstOrNull { it.id == id } }
                    ?: tracks.firstOrNull { it.uri == item.localConfiguration?.uri?.toString() }
            }
            if (resolved.isNotEmpty()) {
                queueManager.setQueue(
                    resolved,
                    startIndex.coerceIn(0, resolved.lastIndex),
                )
            }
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

        /** Broadcast the app widget/Tile receiver listens to. */
        const val ACTION_SURFACE_UPDATE =
            "io.github.asterlywin.navora.action.SURFACE_UPDATE"
        const val EXTRA_TITLE = "title"
        const val EXTRA_ARTIST = "artist"
        const val EXTRA_ARTWORK = "artwork"
        const val EXTRA_PLAYING = "playing"
        const val EXTRA_HAS_TRACK = "has_track"

        /** Custom session command prefix: prefix + ControlCommand name. */
        const val COMMAND_PREFIX = "io.github.asterlywin.navora.command."

        /** The running service in this process, for the UI controller. */
        val instance = MutableStateFlow<PlaybackService?>(null)
    }
}
