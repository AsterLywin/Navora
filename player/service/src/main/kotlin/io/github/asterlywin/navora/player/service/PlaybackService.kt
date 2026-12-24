@file:OptIn(UnstableApi::class)

package io.github.asterlywin.navora.player.service

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import io.github.asterlywin.navora.core.database.LibraryRepository
import io.github.asterlywin.navora.core.domain.PlaybackStatsPolicy
import io.github.asterlywin.navora.core.database.NavoraDatabase
import io.github.asterlywin.navora.core.dspmath.DspSettings
import io.github.asterlywin.navora.core.dspmath.ReplayGainMath
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.player.api.BitPerfectState
import io.github.asterlywin.navora.player.api.DspBus
import io.github.asterlywin.navora.player.api.PlaybackState
import io.github.asterlywin.navora.player.api.QueueManager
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
class PlaybackService : MediaSessionService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var repository: LibraryRepository
    private lateinit var player: ExoPlayer
    private var mediaSession: MediaSession? = null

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
    private var sleepEndsAtMs: Long? = null
    private var restored = false

    // Phase 2 statistics: listened time accumulates per media item while
    // actually playing; a play is counted once per item instance.
    private var listenedMsForItem: Long = 0L
    private var flushedMsForItem: Long = 0L
    private var lastTickAtMs: Long = 0L
    private var playCountedForItem: Boolean = false
    /** Set from settings by the app; automatic resume bookmarks on/off. */
    var autoBookmarkEnabled: Boolean = true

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
        mediaSession = MediaSession.Builder(this, player)
            .apply { sessionActivity?.let { setSessionActivity(it) } }
            .build()

        // Crossfade's silent second player: same DSP, no audio focus.
        crossfader = Crossfader(
            main = player,
            newHelper = {
                ExoPlayer.Builder(this, renderersFactory(helperChain))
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

        restoreQueue()
        instance.value = this
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        flushItemStats(completed = false)
        saveAutoBookmark()
        // Keep playing in the background; stop only when paused with an empty queue.
        if (::player.isInitialized && !player.isPlaying && queueManager.isEmpty) stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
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

    fun play() = player.play()
    fun pause() {
        player.pause()
        persistQueue()
    }

    fun togglePlayPause() {
        if (player.isPlaying) pause() else player.play()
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

    fun stopPlayback() {
        player.stop()
        persistQueue()
        publishState()
    }

    // Internals -----------------------------------------------------------------

    private fun loadQueueIntoPlayer(startIndex: Int, startPositionMs: Long, playWhenReady: Boolean) {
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
        scope.launch {
            runCatching {
                if (PlaybackStatsPolicy.shouldKeepAutoBookmark(position, duration)) {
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
        _state.value = PlaybackState(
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
            errorMessage = error,
        )
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            publishState()
            if (!isPlaying) {
                flushItemStats(completed = false)
                saveAutoBookmark()
                persistQueue()
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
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
            publishState()
            if (playbackState == Player.STATE_ENDED) {
                flushItemStats(completed = true)
                persistQueue()
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            publishState(error = error.errorCodeName)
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

    companion object {
        private const val TAG = "PlaybackService"

        /** The running service in this process, for the UI controller. */
        val instance = MutableStateFlow<PlaybackService?>(null)
    }
}
