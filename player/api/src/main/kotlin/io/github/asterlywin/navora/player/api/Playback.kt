package io.github.asterlywin.navora.player.api

import io.github.asterlywin.navora.core.dspmath.EqualizerSettings
import io.github.asterlywin.navora.core.dspmath.ReplayGainMode
import io.github.asterlywin.navora.core.model.Track
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class RepeatMode { OFF, ALL, ONE }

/** Immutable snapshot of playback, as the UI sees it. */
data class PlaybackState(
    val queue: List<Track> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffle: Boolean = false,
    val repeat: RepeatMode = RepeatMode.OFF,
    /** Anti-repeat shuffle preference (applies when shuffle is on). */
    val smartShuffle: Boolean = true,
    val sleepTimerEndsAtMs: Long? = null,
    val errorMessage: String? = null,
) {
    val currentTrack: Track? get() = queue.getOrNull(currentIndex)
    val hasNext: Boolean
        get() = queue.isNotEmpty() && (repeat == RepeatMode.ALL || currentIndex < queue.lastIndex)
    val hasPrevious: Boolean get() = queue.isNotEmpty() && currentIndex > 0
}

/**
 * The playback contract the UI talks to. The Android implementation lives in
 * player:service (Media3); the future Windows engine implements the same contract.
 * The contract/implementation split is Podium's best architectural lesson (GPL-3.0,
 * credited in NOTICE); this contract is written for Navora's classic-player scope.
 */
interface PlaybackController {
    val state: StateFlow<PlaybackState>

    /** Replace the queue and start at [startIndex]. */
    fun playQueue(tracks: List<Track>, startIndex: Int = 0, startPositionMs: Long = 0L)

    /** Insert after the current track (or start playing when the queue is empty). */
    fun playNext(track: Track)

    /** Append to the end of the queue. */
    fun addToQueue(track: Track)

    fun removeFromQueue(index: Int)
    fun moveInQueue(fromIndex: Int, toIndex: Int)
    fun clearQueue()

    fun play()
    fun pause()
    fun togglePlayPause()
    fun next()
    fun previous()
    fun seekTo(positionMs: Long)
    fun seekToIndex(index: Int)
    fun setShuffle(enabled: Boolean)
    fun setSmartShuffle(enabled: Boolean)
    fun setRepeat(mode: RepeatMode)

    /** Sleep timer: pause after [minutes]; 0 cancels. */
    fun setSleepTimer(minutes: Int)

    fun stop()
}

/**
 * Same-process DSP settings channel between the UI and the playback service.
 * The service observes these flows and reshapes the audio chain live.
 */
object DspBus {
    val equalizer = MutableStateFlow(EqualizerSettings())
    val replayGainMode = MutableStateFlow(ReplayGainMode.OFF)
    val replayGainPreampDb = MutableStateFlow(0f)
    val replayGainPreventClipping = MutableStateFlow(true)
}
