package io.github.asterlywin.navora.desktop

import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.player.api.PlaybackController
import io.github.asterlywin.navora.player.api.PlaybackState
import io.github.asterlywin.navora.player.api.QueueManager
import io.github.asterlywin.navora.player.api.RepeatMode
import io.github.asterlywin.navora.player.api.SleepEvent
import io.github.asterlywin.navora.player.api.SleepTimerLogic
import io.github.asterlywin.navora.player.api.SleepTimerPlan
import io.github.asterlywin.navora.player.api.SleepTimerState
import java.time.ZoneId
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
    private var sleepState: SleepTimerState? = null

    init {
        // Engine callbacks arrive on the decode worker thread; serialize
        // them with the UI-thread entry points (all @Synchronized) so
        // queue/state mutations cannot interleave mid-operation.
        engine.onEnded = { synchronized(this) { onTrackEnded() } }
        engine.onError = { key, detail ->
            synchronized(this) {
                publish(error = strings.format(key, detail), playing = false)
            }
        }
        engine.onPosition = { position, duration ->
            synchronized(this) {
                _state.value = _state.value.copy(
                    positionMs = position,
                    durationMs = if (duration > 0) duration else _state.value.durationMs,
                )
            }
        }
    }

    @Synchronized
    override fun playQueue(tracks: List<Track>, startIndex: Int, startPositionMs: Long) {
        queueManager.setQueue(tracks, startIndex)
        queueManager.current?.let { start(it, startPositionMs) } ?: publish(playing = false)
    }

    @Synchronized
    override fun playNext(track: Track) {
        val wasEmpty = queueManager.isEmpty
        queueManager.playNext(track)
        if (wasEmpty) queueManager.current?.let { start(it, 0L) } else publish()
    }

    @Synchronized
    override fun addToQueue(track: Track) {
        queueManager.addToQueue(track)
        publish()
    }

    @Synchronized
    override fun removeFromQueue(index: Int) {
        val removingCurrent = index == queueManager.currentIndex
        queueManager.removeAt(index)
        if (removingCurrent) {
            queueManager.current?.let { start(it, 0L) } ?: run {
                engine.stop(); publish(playing = false)
            }
        } else publish()
    }

    @Synchronized
    override fun moveInQueue(fromIndex: Int, toIndex: Int) {
        queueManager.move(fromIndex, toIndex)
        publish()
    }

    @Synchronized
    override fun clearQueue() {
        queueManager.clear()
        engine.stop()
        publish(playing = false)
    }

    @Synchronized
    override fun play() {
        if (queueManager.current == null) return
        engine.play()
        publish(playing = true)
    }

    @Synchronized
    override fun pause() {
        engine.pause()
        publish(playing = false)
    }

    @Synchronized
    override fun togglePlayPause() = if (_state.value.isPlaying) pause() else play()

    @Synchronized
    override fun next() {
        // Suspended queue / sleep-stop: next must not consume the queue.
        if (queueManager.suspended || sleepState?.stopAtCurrentTrackEnd == true) {
            publish()
            return
        }
        queueManager.next()?.let { start(it, 0L) } ?: run {
            engine.stop(); publish(playing = false)
        }
    }

    override fun setQueueSuspended(suspended: Boolean) {
        queueManager.setSuspended(suspended)
        publish()
    }

    @Synchronized
    override fun previous() {
        if (engine.positionMs > 3000) {
            seekTo(0L)
            return
        }
        queueManager.previous()?.let { start(it, 0L) } ?: seekTo(0L)
    }

    @Synchronized
    override fun seekTo(positionMs: Long) {
        engine.seekTo(positionMs.coerceAtLeast(0L))
        publish(positionMs = positionMs.coerceAtLeast(0L))
    }

    @Synchronized
    override fun seekToIndex(index: Int) {
        queueManager.seekToIndex(index)?.let { start(it, 0L) }
    }

    @Synchronized
    override fun setShuffle(enabled: Boolean) {
        queueManager.setShuffle(enabled)
        publish()
    }

    @Synchronized
    override fun setSmartShuffle(enabled: Boolean) {
        queueManager.setSmartShuffle(enabled)
        publish()
    }

    @Synchronized
    override fun setRepeat(mode: RepeatMode) {
        queueManager.repeat = mode
        publish()
    }

    @Synchronized
    override fun setSleepTimer(minutes: Int) {
        val capped = minutes.coerceIn(0, 24 * 60)
        setSleepTimerPlan(
            if (capped > 0) SleepTimerPlan(SleepEvent.ELAPSED, minutes = capped)
            else null,
        )
    }

    override fun setSleepTimerPlan(plan: SleepTimerPlan?) {
        sleepTimer?.cancel()
        sleepTimer = null
        sleepState = plan?.let {
            SleepTimerLogic.arm(
                it, System.currentTimeMillis(), ZoneId.systemDefault(),
                queueManager.queue.size, queueManager.currentIndex,
            )
        }
        val endsAt = sleepState?.endsAtMs
        if (endsAt != null) {
            val waitMs = (endsAt - System.currentTimeMillis()).coerceAtLeast(1_000L)
            sleepTimer = Timer("navora-sleep", true).also { timer ->
                timer.schedule(object : TimerTask() {
                    override fun run() {
                        val state = sleepState ?: return
                        sleepState = SleepTimerLogic.onTimeFired(
                            state, _state.value.isPlaying,
                        )
                        if (sleepState == null) pause() else publish()
                    }
                }, waitMs)
            }
        }
        publish()
    }

    @Synchronized
    override fun stop() {
        engine.stop()
        publish(playing = false, positionMs = 0L)
    }

    @Synchronized
    override fun seekForward() = seekTo(engine.positionMs + 15_000L)
    @Synchronized
    override fun seekBackward() = seekTo((engine.positionMs - 15_000L).coerceAtLeast(0L))
    @Synchronized
    override fun toggleShuffle() = setShuffle(!queueManager.shuffle)
    @Synchronized
    override fun cycleRepeat() = setRepeat(
        when (queueManager.repeat) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        },
    )

    @Synchronized
    override fun stopAndClear() = clearQueue()

    @Synchronized
    fun setVolume(percent: Int) = engine.setVolume(percent)

    private fun onTrackEnded() {
        // Sleep-stop and suspension win over repeat/advance (W7).
        if (sleepState?.stopAtCurrentTrackEnd == true) {
            sleepState = null
            publish(playing = false, positionMs = 0L)
            return
        }
        when (queueManager.repeat) {
            RepeatMode.ONE -> queueManager.current?.let { start(it, 0L) }
            else -> {
                val next = queueManager.advanceOnEnded()
                if (next == null) {
                    publish(playing = false, positionMs = 0L)
                } else {
                    sleepState = sleepState?.let {
                        SleepTimerLogic.onTrackAdvanced(
                            it, queueManager.queue.size, queueManager.currentIndex,
                        )
                    }
                    start(next, 0L)
                }
            }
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
            sleepTimerEndsAtMs = sleepState?.endsAtMs,
            sleepTimer = sleepState,
            queueSuspended = queueManager.suspended,
            errorMessage = error,
        )
    }
}
