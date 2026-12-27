package io.github.asterlywin.navora.player.service

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.player.api.PlaybackController
import io.github.asterlywin.navora.player.api.PlaybackState
import io.github.asterlywin.navora.player.api.RepeatMode
import io.github.asterlywin.navora.player.api.SleepTimerPlan
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * UI-side [PlaybackController]: starts the service and delegates to it in-process.
 * Commands issued before the service is up are queued and replayed in order.
 * System controls (notification, headset, Bluetooth) go through the MediaSession.
 */
class ServicePlaybackController(context: Context) : PlaybackController {

    // Never retain an Activity: the controller outlives screens.
    private val context: Context = context.applicationContext

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val mainHandler = Handler(Looper.getMainLooper())

    // Commands waiting for the service, with enqueue time: stale commands
    // (a play pressed half a minute ago) must not replay on a later start,
    // and the queue is capped so a dead service cannot grow it unboundedly.
    private val pending = ArrayDeque<Pair<Long, (PlaybackService) -> Unit>>()

    // The one live state collector; cancelled before a new service instance
    // replaces it, so restarts never stack collectors (the old code leaked
    // one collector per service start).
    private var stateJob: Job? = null

    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state

    init {
        scope.launch {
            PlaybackService.instance.collect { service ->
                stateJob?.cancel()
                stateJob = null
                if (service != null) {
                    val now = System.currentTimeMillis()
                    val queued = pending.filter { now - it.first <= PENDING_TTL_MS }
                    pending.clear()
                    queued.forEach { (_, block) ->
                        runCatching { block(service) }
                            .onFailure { e -> Log.e(TAG, "Queued command failed", e) }
                    }
                    stateJob = launch {
                        service.state.collect { _state.value = it }
                    }
                }
            }
        }
    }

    /**
     * Start the service (restores the persisted queue) without playing anything.
     *
     * Deliberately NOT startForegroundService: that contract requires the
     * service to call startForeground() within seconds, and with nothing
     * playing MediaSessionService posts no notification — on Android 12 the
     * system then kills the app with ForegroundServiceDidNotStartInTimeException
     * (the crash right after granting the music permission). Media3 promotes
     * the service to foreground itself once playback actually starts.
     */
    fun ensureStarted() {
        if (PlaybackService.instance.value != null) return
        try {
            context.startService(Intent(context, PlaybackService::class.java))
        } catch (e: IllegalStateException) {
            // Started from the background: the service will start on the next
            // foreground command instead of crashing the app.
            Log.w(TAG, "Playback service start deferred (background)", e)
        } catch (e: SecurityException) {
            Log.w(TAG, "Playback service start denied", e)
        }
    }

    private fun command(block: (PlaybackService) -> Unit) {
        ensureStarted()
        val service = PlaybackService.instance.value
        if (service != null) {
            mainHandler.post { runCatching { block(service) }.onFailure { e -> Log.e(TAG, "Playback command failed", e) } }
        } else {
            val now = System.currentTimeMillis()
            pending.removeAll { now - it.first > PENDING_TTL_MS }
            while (pending.size >= MAX_PENDING) pending.removeFirst()
            pending.addLast(now to block)
        }
    }

    override fun playQueue(tracks: List<Track>, startIndex: Int, startPositionMs: Long) =
        command { it.playQueue(tracks, startIndex, startPositionMs) }

    override fun playQueue(
        tracks: List<Track>,
        startIndex: Int,
        startPositionMs: Long,
        shuffle: Boolean,
    ) = command { it.playQueue(tracks, startIndex, startPositionMs, shuffle) }

    override fun playNext(track: Track) = command { it.playNext(track) }
    override fun addToQueue(track: Track) = command { it.addToQueue(track) }
    override fun addToQueueBeginning(tracks: List<Track>) =
        command { it.addToQueueBeginning(tracks) }
    override fun addAllToQueue(tracks: List<Track>) = command { it.addAllToQueue(tracks) }
    override fun playNextAll(tracks: List<Track>) = command { it.playNextAll(tracks) }
    override fun removeFromQueue(index: Int) = command { it.removeFromQueue(index) }
    override fun moveInQueue(fromIndex: Int, toIndex: Int) =
        command { it.moveInQueue(fromIndex, toIndex) }

    override fun clearQueue() = command { it.clearQueue() }
    override fun play() = command { it.play() }
    override fun pause() = command { it.pause() }
    override fun togglePlayPause() = command { it.togglePlayPause() }
    override fun next() = command { it.next() }
    override fun previous() = command { it.previous() }
    override fun previousTrack() = command { it.previousTrack() }
    override fun seekTo(positionMs: Long) = command { it.seekTo(positionMs) }
    override fun seekToIndex(index: Int) = command { it.seekToIndex(index) }
    override fun setShuffle(enabled: Boolean) = command { it.setShuffle(enabled) }
    override fun setSmartShuffle(enabled: Boolean) = command { it.setSmartShuffle(enabled) }
    override fun setRepeat(mode: RepeatMode) = command { it.setRepeat(mode) }
    override fun setSleepTimer(minutes: Int) = command { it.setSleepTimer(minutes) }
    override fun setSleepTimerPlan(plan: SleepTimerPlan?) =
        command { it.setSleepTimerPlan(plan) }
    override fun setQueueSuspended(suspended: Boolean) =
        command { it.setQueueSuspended(suspended) }
    override fun cycleAbRepeat() = command { it.cycleAbRepeat() }
    override fun stop() = command { it.stopPlayback() }
    override fun seekForward() = command { it.seekForward() }
    override fun seekBackward() = command { it.seekBackward() }
    override fun toggleShuffle() = command { it.toggleShuffle() }
    override fun cycleRepeat() = command { it.cycleRepeat() }
    override fun nextAlbum() = command { it.nextAlbum() }
    override fun previousAlbum() = command { it.previousAlbum() }
    override fun toggleFavoriteCurrent() = command { it.toggleFavoriteCurrent() }
    override fun addBookmarkCurrent() = command { it.addBookmarkCurrent() }
    override fun stopAndClear() = command { it.stopAndClear() }
    override fun onTrackRated(trackId: Long, rating: Int) =
        command { it.applyRatingToQueue(trackId, rating) }
    override fun onAnalyzedReplayGain(trackId: Long, gainDb: Float, peak: Float) =
        command { it.applyAnalyzedReplayGain(trackId, gainDb, peak) }
    override fun onTrackFavoriteChanged(trackId: Long, favorite: Boolean) =
        command { it.applyFavoriteToQueue(trackId, favorite) }
    override fun onTrackMetadataChanged(
        track: io.github.asterlywin.navora.core.model.Track,
    ) = command { it.applyMetadataToQueue(track) }
    override fun onTrackFileRewriteStarted(trackId: Long) =
        command { it.onTrackFileRewriteStarted(trackId) }
    override fun onTrackFileRewriteFinished(trackId: Long, fileRewritten: Boolean) =
        command { it.onTrackFileRewriteFinished(trackId, fileRewritten) }

    /** Settings -> service: automatic resume bookmarks on/off. */
    fun setAutoBookmarkEnabled(enabled: Boolean) =
        command { it.autoBookmarkEnabled = enabled }

    private companion object {
        const val TAG = "ServicePlaybackController"
        const val PENDING_TTL_MS = 30_000L
        const val MAX_PENDING = 32
    }
}
