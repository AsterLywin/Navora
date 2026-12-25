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

    /** Anti-repeat shuffle: spread artists/albums, avoid back-to-back repeats. */
    var smartShuffle: Boolean = true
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

    /** AIMP "Add to queue beginning": insert at the head, current keeps playing. */
    fun addToQueueBeginning(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        if (order.isEmpty()) {
            setQueue(tracks, 0)
            return
        }
        val currentId = current?.id
        order = tracks + order
        original = tracks + original
        currentIndex = order.indexOfFirst { it.id == currentId }
            .takeIf { it >= 0 } ?: (currentIndex + tracks.size)
    }

    fun addAllToQueue(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        if (order.isEmpty()) {
            setQueue(tracks, 0)
            return
        }
        order = order + tracks
        original = original + tracks
    }

    /** Insert a batch right after the playing track, order preserved. */
    fun playNextAll(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        if (order.isEmpty()) {
            setQueue(tracks, 0)
            return
        }
        val at = (currentIndex + 1).coerceAtMost(order.size)
        order = order.toMutableList().also { it.addAll(at, tracks) }
        original = original.toMutableList().also {
            val originalAt = original.indexOfFirst { t -> t.id == current?.id }
            it.addAll(if (originalAt < 0) it.size else originalAt + 1, tracks)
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
            // Current track stays first; the rest is shuffled (classic player
            // behaviour), spread anti-repeat when smart shuffle is on.
            val rest = order.filterIndexed { index, _ -> index != currentIndex }
            val shuffled = if (smartShuffle) spread(rest, currentTrack) else rest.shuffled(random)
            if (currentTrack != null) listOf(currentTrack) + shuffled else shuffled
        } else {
            original.ifEmpty { order }
        }
        currentIndex = if (currentTrack == null) {
            if (order.isEmpty()) -1 else 0
        } else {
            order.indexOfFirst { it.id == currentTrack.id }.coerceAtLeast(0)
        }
    }

    /**
     * Toggle anti-repeat shuffle. Turning it on while shuffle is active
     * re-spreads the not-yet-played tail; the current track never moves.
     */
    fun setSmartShuffle(enabled: Boolean) {
        if (enabled == smartShuffle) return
        smartShuffle = enabled
        if (enabled && shuffle && order.size > 2) {
            val head = order.take(currentIndex + 1)
            val tail = order.drop(currentIndex + 1)
            order = head + spread(tail, head.lastOrNull())
        }
    }

    /**
     * Greedy anti-repeat ordering: at each step prefer a track whose artist
     * and album differ from the previous one; among those, prefer the
     * least-played / longest-unplayed, with randomness inside a small
     * candidate pool so it still feels shuffled. Falls back gracefully when
     * everything shares one artist (single-artist library).
     */
    private fun spread(tracks: List<Track>, previous: Track?): List<Track> {
        if (tracks.size <= 2) return tracks.shuffled(random)
        val remaining = tracks.shuffled(random).toMutableList()
        val result = ArrayList<Track>(tracks.size)
        var prev = previous
        while (remaining.isNotEmpty()) {
            val fresh = remaining.filter {
                prev == null || (!sameArtist(it, prev) && !sameAlbum(it, prev))
            }
            val pool = fresh.ifEmpty {
                remaining.filter { prev == null || !sameArtist(it, prev) }
            }.ifEmpty { remaining }
            val ranked = pool.sortedWith(
                compareBy<Track> { it.playCount.coerceAtLeast(0) }
                    .thenBy { it.lastPlayedAtMs.coerceAtLeast(0L) },
            )
            val candidates = ranked.take(minOf(4, ranked.size))
            val pick = candidates[random.nextInt(candidates.size)]
            result += pick
            remaining.remove(pick)
            prev = pick
        }
        return result
    }

    private fun sameArtist(a: Track, b: Track): Boolean =
        a.artistDisplay.isNotBlank() &&
            a.artistDisplay.equals(b.artistDisplay, ignoreCase = true)

    private fun sameAlbum(a: Track, b: Track): Boolean =
        a.album.isNotBlank() && a.album.equals(b.album, ignoreCase = true) &&
            sameArtist(a, b)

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
