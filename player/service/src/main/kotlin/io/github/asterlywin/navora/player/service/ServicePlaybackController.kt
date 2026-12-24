package io.github.asterlywin.navora.player.service

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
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
                    queued.forEach { it(service) }
                    launch {
                        service.state.collect { _state.value = it }
                    }
                }
            }
        }
    }

    /** Start the service (restores the persisted queue) without playing anything. */
    fun ensureStarted() {
        ContextCompat.startForegroundService(
            context,
            Intent(context, PlaybackService::class.java),
        )
    }

    private fun command(block: (PlaybackService) -> Unit) {
        ensureStarted()
        val service = PlaybackService.instance.value
        if (service != null) {
            mainHandler.post { block(service) }
        } else {
            pending.addLast(block)
        }
    }

    override fun playQueue(tracks: List<Track>, startIndex: Int, startPositionMs: Long) =
        command { it.playQueue(tracks, startIndex, startPositionMs) }

    override fun playNext(track: Track) = command { it.playNext(track) }
    override fun addToQueue(track: Track) = command { it.addToQueue(track) }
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
    override fun setRepeat(mode: RepeatMode) = command { it.setRepeat(mode) }
    override fun setSleepTimer(minutes: Int) = command { it.setSleepTimer(minutes) }
    override fun stop() = command { it.stopPlayback() }
}
