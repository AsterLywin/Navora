package io.github.asterlywin.navora.desktop

import io.github.asterlywin.navora.core.dspmath.CrossfadeRules
import io.github.asterlywin.navora.core.dspmath.DspSettings
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.TrackSource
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
    engine: AudioEngine = JavaSoundEngine(),
    private val strings: DesktopStrings = DesktopStrings(persian = true),
    private val engineFactory: () -> AudioEngine = { JavaSoundEngine() },
) : PlaybackController {

    /** Primary engine; swapped with the fading engine during crossfade. */
    private var engine: AudioEngine = engine
    private var fadingEngine: AudioEngine? = null
    private var crossfadeArmedForIndex: Int = -1

    @Volatile
    var dspSettings: DspSettings = DspSettings()
        private set

    /** Session headers per stream URL (WebDAV Basic auth; never persisted). */
    @Volatile
    var streamHeaders: (String) -> Map<String, String> = { emptyMap() }

    private var streamTitle: String? = null
    private var volumePercent: Int = 80

    private val queueManager = QueueManager()
    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state

    private var sleepTimer: Timer? = null
    private var sleepState: SleepTimerState? = null

    init {
        wireEngine(engine)
    }

    private fun wireEngine(target: AudioEngine) {
        // Engine callbacks arrive on the decode worker thread; serialize
        // them with the UI-thread entry points (all @Synchronized) so
        // queue/state mutations cannot interleave mid-operation. Only the
        // primary engine may advance the queue; a fading-out engine's end
        // is expected and ignored.
        target.onEnded = {
            synchronized(this) {
                if (target === fadingEngine) {
                    fadingEngine = null
                } else if (target === engine) {
                    onTrackEnded()
                }
            }
        }
        target.onError = { key, detail ->
            synchronized(this) {
                if (target === engine) {
                    publish(error = strings.format(key, detail), playing = false)
                }
            }
        }
        target.onPosition = { position, duration ->
            synchronized(this) {
                if (target === engine) {
                    _state.value = _state.value.copy(
                        positionMs = position,
                        durationMs = if (duration > 0) duration
                        else _state.value.durationMs,
                    )
                    maybeStartCrossfade(position, duration)
                }
            }
        }
        target.onStreamTitle = { title ->
            synchronized(this) {
                if (target === engine) {
                    streamTitle = title
                    _state.value = _state.value.copy(streamTitle = title)
                }
            }
        }
    }

    @Synchronized
    fun applyDsp(settings: DspSettings) {
        dspSettings = settings.sanitized()
        engine.applyDsp(dspSettings)
        fadingEngine?.applyDsp(dspSettings)
        queueManager.current?.let { track ->
            engine.setTrackReplayGain(
                track.replayGainTrackDb, track.replayGainAlbumDb,
                track.replayGainTrackPeak, track.replayGainAlbumPeak,
            )
        }
    }

    private fun stopFading() {
        fadingEngine?.stop()
        fadingEngine = null
        crossfadeArmedForIndex = -1
    }

    /**
     * Crossfade (shared CrossfadeRules): when the remaining time fits the
     * configured fade, the next track starts on a second engine with an
     * equal-power fade-in while this one fades out. Gapless album joins,
     * short tracks, repeat-one, sleep-stop and streams never crossfade.
     */
    private fun maybeStartCrossfade(positionMs: Long, durationMs: Long) {
        val fadeMs = dspSettings.crossfadeMs
        if (fadeMs <= 0 || durationMs <= 0 || fadingEngine != null) return
        if (queueManager.repeat == RepeatMode.ONE || queueManager.suspended) return
        if (sleepState?.stopAtCurrentTrackEnd == true) return
        val current = queueManager.current ?: return
        if (current.source == TrackSource.RADIO || Streams.isStreamUrl(current.uri)) return
        if (crossfadeArmedForIndex == queueManager.currentIndex) return
        val remaining = durationMs - positionMs
        if (remaining <= 0 || remaining > fadeMs + 300) return
        val queue = queueManager.queue
        val nextIndex = when {
            queueManager.currentIndex < queue.lastIndex -> queueManager.currentIndex + 1
            queueManager.repeat == RepeatMode.ALL && queue.isNotEmpty() -> 0
            else -> return
        }
        val next = queue[nextIndex]
        if (next.source == TrackSource.RADIO || Streams.isStreamUrl(next.uri)) return
        val allowed = CrossfadeRules.fadeDurationMs(
            requestedMs = fadeMs,
            currentDurationMs = durationMs,
            nextDurationMs = next.durationMs,
            sameAlbumGapless = CrossfadeRules.isGaplessContinuation(
                current.album, current.artistDisplay, current.trackNumber,
                next.album, next.artistDisplay, next.trackNumber,
            ),
            userSkipped = false,
        )
        if (allowed <= 0) return
        val fade = minOf(allowed, remaining).coerceAtLeast(1L)
        crossfadeArmedForIndex = queueManager.currentIndex
        val old = engine
        val incoming = engineFactory()
        wireEngine(incoming)
        incoming.applyDsp(dspSettings)
        incoming.setVolume(volumePercent)
        engine = incoming
        fadingEngine = old
        old.setFade(1f, 0f, fade)
        val advanced = queueManager.advanceOnEnded() ?: run {
            engine = old; fadingEngine = null; return
        }
        incoming.setFade(0f, 1f, fade)
        streamTitle = null
        start(advanced, 0L)
    }

    @Synchronized
    override fun playQueue(tracks: List<Track>, startIndex: Int, startPositionMs: Long) {
        stopFading()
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
        stopFading()
        queueManager.clear()
        engine.stop()
        publish(playing = false)
    }

    @Synchronized
    override fun play() {
        if (queueManager.current == null) return
        engine.play()
        fadingEngine?.play()
        publish(playing = true)
    }

    @Synchronized
    override fun pause() {
        engine.pause()
        fadingEngine?.pause()
        publish(playing = false)
    }

    @Synchronized
    override fun togglePlayPause() = if (_state.value.isPlaying) pause() else play()

    @Synchronized
    override fun next() {
        stopFading()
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
        stopFading()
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
        stopFading()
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
        stopFading()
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
    fun setVolume(percent: Int) {
        volumePercent = percent.coerceIn(0, 100)
        engine.setVolume(volumePercent)
        fadingEngine?.setVolume(volumePercent)
    }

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
        streamTitle = null
        publish(playing = true, positionMs = positionMs, error = null)
        engine.applyDsp(dspSettings)
        engine.setTrackReplayGain(
            track.replayGainTrackDb, track.replayGainAlbumDb,
            track.replayGainTrackPeak, track.replayGainAlbumPeak,
        )
        if (Streams.isStreamUrl(track.uri)) {
            engine.loadStream(
                url = track.uri,
                extHint = track.mimeType?.takeIf { it.isNotBlank() }
                    ?: Formats.extensionOfName(track.uri).ifBlank { "mp3" },
                headers = streamHeaders(track.uri),
                icy = track.source == TrackSource.RADIO,
            )
        } else {
            engine.load(File(track.uri), positionMs)
        }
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
            streamTitle = streamTitle,
            restorePending = false,
        )
    }
}
