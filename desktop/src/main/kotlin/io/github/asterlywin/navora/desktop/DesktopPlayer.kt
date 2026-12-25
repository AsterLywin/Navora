package io.github.asterlywin.navora.desktop

import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.player.api.PlaybackController
import io.github.asterlywin.navora.player.api.PlaybackState
import io.github.asterlywin.navora.player.api.QueueManager
import io.github.asterlywin.navora.player.api.RepeatMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.util.Timer
import java.util.TimerTask

/**
 * Desktop implementation of the shared [PlaybackController] contract — the
 * same contract the Android Media3 service implements. Queue order, shuffle
 * and repeat come from the shared [QueueManager]; only decoding is desktop.
 */
class DesktopPlayer(
    private val engine: AudioEngine = JavaSoundEngine(),
    private val strings: DesktopStrings = DesktopStrings(persian = true),
) : PlaybackController {

    private val queueManager = QueueManager()
    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state

    private var sleepTimer: Timer? = null
    private var sleepEndsAtMs: Long? = null

    init {
        engine.onEnded = { onTrackEnded() }
        engine.onError = { key, detail ->
            publish(error = strings.format(key, detail), playing = false)
        }
        engine.onPosition = { position, duration ->
            _state.value = _state.value.copy(
                positionMs = position,
                durationMs = if (duration > 0) duration else _state.value.durationMs,
            )
        }
    }

    override fun playQueue(tracks: List<Track>, startIndex: Int, startPositionMs: Long) {
        queueManager.setQueue(tracks, startIndex)
        queueManager.current?.let { start(it, startPositionMs) } ?: publish(playing = false)
    }

    override fun playNext(track: Track) {
        val wasEmpty = queueManager.isEmpty
        queueManager.playNext(track)
        if (wasEmpty) queueManager.current?.let { start(it, 0L) } else publish()
    }

    override fun addToQueue(track: Track) {
        queueManager.addToQueue(track)
        publish()
    }

    override fun removeFromQueue(index: Int) {
        val removingCurrent = index == queueManager.currentIndex
        queueManager.removeAt(index)
        if (removingCurrent) {
            queueManager.current?.let { start(it, 0L) } ?: run {
                engine.stop(); publish(playing = false)
            }
        } else publish()
    }

    override fun moveInQueue(fromIndex: Int, toIndex: Int) {
        queueManager.move(fromIndex, toIndex)
        publish()
    }

    override fun clearQueue() {
        queueManager.clear()
        engine.stop()
        publish(playing = false)
    }

    override fun play() {
        if (queueManager.current == null) return
        engine.play()
        publish(playing = true)
    }

    override fun pause() {
        engine.pause()
        publish(playing = false)
    }

    override fun togglePlayPause() = if (_state.value.isPlaying) pause() else play()

    override fun next() {
        queueManager.next()?.let { start(it, 0L) } ?: run {
            engine.stop(); publish(playing = false)
        }
    }

    override fun previous() {
        if (engine.positionMs > 3000) {
            seekTo(0L)
            return
        }
        queueManager.previous()?.let { start(it, 0L) } ?: seekTo(0L)
    }

    override fun seekTo(positionMs: Long) {
        engine.seekTo(positionMs.coerceAtLeast(0L))
        publish(positionMs = positionMs.coerceAtLeast(0L))
    }

    override fun seekToIndex(index: Int) {
        queueManager.seekToIndex(index)?.let { start(it, 0L) }
    }

    override fun setShuffle(enabled: Boolean) {
        queueManager.setShuffle(enabled)
        publish()
    }

    override fun setSmartShuffle(enabled: Boolean) {
        queueManager.setSmartShuffle(enabled)
        publish()
    }

    override fun setRepeat(mode: RepeatMode) {
        queueManager.repeat = mode
        publish()
    }

    override fun setSleepTimer(minutes: Int) {
        sleepTimer?.cancel()
        sleepTimer = null
        sleepEndsAtMs = null
        if (minutes > 0) {
            val capped = minutes.coerceAtMost(24 * 60)
            sleepEndsAtMs = System.currentTimeMillis() + capped * 60_000L
            sleepTimer = Timer("navora-sleep", true).also { timer ->
                timer.schedule(object : TimerTask() {
                    override fun run() = pause()
                }, capped * 60_000L)
            }
        }
        publish()
    }

    override fun stop() {
        engine.stop()
        publish(playing = false, positionMs = 0L)
    }

    override fun seekForward() = seekTo(engine.positionMs + 15_000L)
    override fun seekBackward() = seekTo((engine.positionMs - 15_000L).coerceAtLeast(0L))
    override fun toggleShuffle() = setShuffle(!queueManager.shuffle)
    override fun cycleRepeat() = setRepeat(
        when (queueManager.repeat) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        },
    )

    override fun stopAndClear() = clearQueue()

    fun setVolume(percent: Int) = engine.setVolume(percent)

    private fun onTrackEnded() {
        when (queueManager.repeat) {
            RepeatMode.ONE -> queueManager.current?.let { start(it, 0L) }
            else -> queueManager.advanceOnEnded()?.let { start(it, 0L) }
                ?: publish(playing = false, positionMs = 0L)
        }
    }

    private fun start(track: Track, positionMs: Long) {
        publish(playing = true, positionMs = positionMs, error = null)
        engine.load(File(track.uri), positionMs)
        // A refused format reports through onError and flips isPlaying off.
        if (_state.value.errorMessage == null) {
            _state.value = _state.value.copy(
                isPlaying = true,
                durationMs = engine.durationMs.takeIf { it > 0 } ?: track.durationMs,
            )
        }
    }

    private fun publish(
        playing: Boolean = _state.value.isPlaying,
        positionMs: Long = engine.positionMs,
        error: String? = _state.value.errorMessage,
    ) {
        _state.value = PlaybackState(
            queue = queueManager.queue,
            currentIndex = queueManager.currentIndex,
            isPlaying = playing,
            positionMs = positionMs,
            durationMs = engine.durationMs.takeIf { it > 0 }
                ?: queueManager.current?.durationMs ?: 0L,
            shuffle = queueManager.shuffle,
            repeat = queueManager.repeat,
            smartShuffle = queueManager.smartShuffle,
            sleepTimerEndsAtMs = sleepEndsAtMs,
            errorMessage = error,
        )
    }
}
