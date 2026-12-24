package io.github.asterlywin.navora.player.api

import io.github.asterlywin.navora.core.model.Track
import kotlin.random.Random

/**
 * Pure queue logic: ordering, shuffle with original-order restore, repeat.
 * No Android, no player — fully unit-tested on the JVM. The service mirrors this
 * order into Media3; this class is the source of truth for "what plays next".
 */
class QueueManager(private val random: Random = Random.Default) {

    private var original: List<Track> = emptyList()
    private var order: List<Track> = emptyList()

    var currentIndex: Int = -1
        private set
    var shuffle: Boolean = false
        private set
    var repeat: RepeatMode = RepeatMode.OFF

    val queue: List<Track> get() = order
    val originalQueue: List<Track> get() = original
    val current: Track? get() = order.getOrNull(currentIndex)
    val isEmpty: Boolean get() = order.isEmpty()

    fun setQueue(tracks: List<Track>, startIndex: Int = 0) {
        original = tracks
        order = tracks
        shuffle = false
        currentIndex = if (tracks.isEmpty()) -1 else startIndex.coerceIn(0, tracks.lastIndex)
    }

    /** Restore a persisted queue, including shuffle state and the pre-shuffle order. */
    fun restore(
        tracks: List<Track>,
        originalTracks: List<Track>,
        currentIndex: Int,
        shuffle: Boolean,
        repeat: RepeatMode,
    ) {
        order = tracks
        original = originalTracks.ifEmpty { tracks }
        this.shuffle = shuffle
        this.repeat = repeat
        this.currentIndex = if (tracks.isEmpty()) -1 else currentIndex.coerceIn(0, tracks.lastIndex)
    }

    fun playNext(track: Track) {
        if (order.isEmpty()) {
            setQueue(listOf(track), 0)
            return
        }
        val at = (currentIndex + 1).coerceAtMost(order.size)
        order = order.toMutableList().also { it.add(at, track) }
        original = original.toMutableList().also {
            val originalAt = original.indexOfFirst { t -> t.id == current?.id }
            it.add(if (originalAt < 0) it.size else originalAt + 1, track)
        }
    }

    fun addToQueue(track: Track) {
        if (order.isEmpty()) {
            setQueue(listOf(track), 0)
            return
        }
        order = order + track
        original = original + track
    }

    fun removeAt(index: Int) {
        if (index !in order.indices) return
        val removed = order[index]
        order = order.toMutableList().also { it.removeAt(index) }
        original = original.toMutableList().also { list ->
            val at = list.indexOfFirst { it.id == removed.id }
            if (at >= 0) list.removeAt(at)
        }
        currentIndex = when {
            order.isEmpty() -> -1
            index < currentIndex -> currentIndex - 1
            index == currentIndex -> currentIndex.coerceAtMost(order.lastIndex)
            else -> currentIndex
        }
    }

    fun move(fromIndex: Int, toIndex: Int) {
        if (fromIndex !in order.indices || toIndex !in order.indices || fromIndex == toIndex) return
        val currentId = current?.id
        order = order.toMutableList().also {
            val item = it.removeAt(fromIndex)
            it.add(toIndex, item)
        }
        if (!shuffle) original = order
        currentIndex = order.indexOfFirst { it.id == currentId }.takeIf { it >= 0 } ?: currentIndex
    }

    fun clear() {
        original = emptyList()
        order = emptyList()
        currentIndex = -1
        shuffle = false
    }

    fun setShuffle(enabled: Boolean) {
        if (enabled == shuffle) return
        shuffle = enabled
        val currentTrack = current
        order = if (enabled) {
            // Current track stays first; the rest is shuffled (classic player behaviour).
            val rest = order.filterIndexed { index, _ -> index != currentIndex }.shuffled(random)
            if (currentTrack != null) listOf(currentTrack) + rest else rest
        } else {
            original.ifEmpty { order }
        }
        currentIndex = if (currentTrack == null) {
            if (order.isEmpty()) -1 else 0
        } else {
            order.indexOfFirst { it.id == currentTrack.id }.coerceAtLeast(0)
        }
    }

    fun seekToIndex(index: Int): Track? {
        if (index !in order.indices) return null
        currentIndex = index
        return current
    }

    /** Advance for a natural track end. Returns the next track, or null when playback stops. */
    fun advanceOnEnded(): Track? {
        if (order.isEmpty()) return null
        return when (repeat) {
            RepeatMode.ONE -> current
            RepeatMode.ALL -> {
                currentIndex = (currentIndex + 1) % order.size
                current
            }
            RepeatMode.OFF -> {
                if (currentIndex >= order.lastIndex) null
                else {
                    currentIndex += 1
                    current
                }
            }
        }
    }

    /** User pressed next: repeat-one does not trap the user. */
    fun next(): Track? {
        if (order.isEmpty()) return null
        if (currentIndex < order.lastIndex) {
            currentIndex += 1
            return current
        }
        if (repeat == RepeatMode.ALL) {
            currentIndex = 0
            return current
        }
        return null
    }

    fun previous(): Track? {
        if (order.isEmpty()) return null
        if (currentIndex > 0) {
            currentIndex -= 1
            return current
        }
        if (repeat == RepeatMode.ALL) {
            currentIndex = order.lastIndex
            return current
        }
        return current
    }
}
