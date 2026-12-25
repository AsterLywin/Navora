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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * UI-side [PlaybackController]: starts the service and delegates to it in-process.
 * Commands issued before the service is up are queued and replayed in order.
 * System controls (notification, headset, Bluetooth) go through the MediaSession.
 */
class ServicePlaybackController(private val context: Context) : PlaybackController {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val pending = ArrayDeque<(PlaybackService) -> Unit>()

    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state

    init {
        scope.launch {
            PlaybackService.instance.collect { service ->
                if (service != null) {
                    val queued = pending.toList()
                    pending.clear()
                    queued.forEach { runCatching { it(service) }.onFailure { e -> Log.e(TAG, "Queued command failed", e) } }
                    launch {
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
            pending.addLast(block)
        }
    }

    override fun playQueue(tracks: List<Track>, startIndex: Int, startPositionMs: Long) =
        command { it.playQueue(tracks, startIndex, startPositionMs) }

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
    override fun seekTo(positionMs: Long) = command { it.seekTo(positionMs) }
    override fun seekToIndex(index: Int) = command { it.seekToIndex(index) }
    override fun setShuffle(enabled: Boolean) = command { it.setShuffle(enabled) }
    override fun setSmartShuffle(enabled: Boolean) = command { it.setSmartShuffle(enabled) }
    override fun setRepeat(mode: RepeatMode) = command { it.setRepeat(mode) }
    override fun setSleepTimer(minutes: Int) = command { it.setSleepTimer(minutes) }
    override fun cycleAbRepeat() = command { it.cycleAbRepeat() }
    override fun stop() = command { it.stopPlayback() }
    override fun seekForward() = command { it.seekForward() }
    override fun seekBackward() = command { it.seekBackward() }
    override fun toggleShuffle() = command { it.toggleShuffle() }
    override fun cycleRepeat() = command { it.cycleRepeat() }
    override fun nextAlbum() = command { it.nextAlbum() }
    override fun previousAlbum() = command { it.previousAlbum() }
    override fun toggleFavoriteCurrent() = command { it.toggleFavoriteCurrent() }
    override fun stopAndClear() = command { it.stopAndClear() }

    /** Settings -> service: automatic resume bookmarks on/off. */
    fun setAutoBookmarkEnabled(enabled: Boolean) =
        command { it.autoBookmarkEnabled = enabled }

    private companion object {
        const val TAG = "ServicePlaybackController"
    }
}
