package io.github.asterlywin.navora.player.api

import io.github.asterlywin.navora.core.model.Track
import java.util.PriorityQueue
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

    /**
     * W7 queue suspension (audit §3-8): while suspended the queue does not
     * advance or get consumed — a natural track end stops instead of moving
     * on, and "next" is blocked. Explicit picks (seekToIndex, previous, a
     * fresh setQueue) still work; setQueue clears the suspension.
     */
    var suspended: Boolean = false
        private set

    fun setSuspended(value: Boolean) {
        suspended = value
    }

    val queue: List<Track> get() = order
    val originalQueue: List<Track> get() = original
    val current: Track? get() = order.getOrNull(currentIndex)
    val isEmpty: Boolean get() = order.isEmpty()

    /**
     * Duplicate tracks (same id twice in a queue) are distinct occurrences.
     * [occurrenceOf] counts how many copies of the track at [index] sit
     * before it; [indexOfOccurrence] finds that same copy in another list.
     * Id-only first-match lookups would silently jump to the wrong copy.
     */
    private fun occurrenceOf(list: List<Track>, index: Int): Int {
        if (index !in list.indices) return 0
        val id = list[index].id
        var seen = 0
        for (i in 0 until index) if (list[i].id == id) seen++
        return seen
    }

    private fun indexOfOccurrence(list: List<Track>, id: Long, occurrence: Int): Int {
        var seen = 0
        for (i in list.indices) {
            if (list[i].id == id) {
                if (seen == occurrence) return i
                seen++
            }
        }
        // The exact copy is gone (lists diverged); fall back to the last copy.
        return list.indexOfLast { it.id == id }
    }

    /** Index of the current occurrence inside [original], or -1. */
    private fun currentIndexInOriginal(): Int {
        val track = current ?: return -1
        return indexOfOccurrence(original, track.id, occurrenceOf(order, currentIndex))
    }

    /**
     * Replace the queue. With [shuffle], the track at [startIndex] plays
     * first and the rest is shuffled (smart-spread when enabled), while
     * [originalQueue] keeps the given order so unshuffling restores it.
     */
    fun setQueue(tracks: List<Track>, startIndex: Int = 0, shuffle: Boolean = false) {
        original = tracks
        // A fresh queue is never suspended (W7), whatever the old one was.
        suspended = false
        if (tracks.isEmpty()) {
            order = tracks
            this.shuffle = false
            currentIndex = -1
            return
        }
        val start = startIndex.coerceIn(0, tracks.lastIndex)
        this.shuffle = shuffle
        if (shuffle && tracks.size > 1) {
            val first = tracks[start]
            val rest = tracks.filterIndexed { index, _ -> index != start }
            val shuffled = if (smartShuffle) spread(rest, first) else rest.shuffled(random)
            order = listOf(first) + shuffled
            currentIndex = 0
        } else {
            order = tracks
            currentIndex = start
        }
    }

    /** Restore a persisted queue, including shuffle state and the pre-shuffle order. */
    fun restore(
        tracks: List<Track>,
        originalTracks: List<Track>,
        currentIndex: Int,
        shuffle: Boolean,
        repeat: RepeatMode,
        suspended: Boolean = false,
    ) {
        order = tracks
        original = originalTracks.ifEmpty { tracks }
        this.shuffle = shuffle
        this.repeat = repeat
        this.suspended = suspended
        this.currentIndex = if (tracks.isEmpty()) -1 else currentIndex.coerceIn(0, tracks.lastIndex)
    }

    fun playNext(track: Track) {
        if (order.isEmpty()) {
            setQueue(listOf(track), 0)
            return
        }
        val originalAt = currentIndexInOriginal()
        val at = (currentIndex + 1).coerceAtMost(order.size)
        order = order.toMutableList().also { it.add(at, track) }
        original = original.toMutableList().also {
            it.add(if (originalAt < 0) it.size else originalAt + 1, track)
        }
    }

    /** Reference-player "Add to queue beginning": insert at the head, current keeps playing. */
    fun addToQueueBeginning(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        if (order.isEmpty()) {
            setQueue(tracks, 0)
            return
        }
        order = tracks + order
        original = tracks + original
        // Arithmetic shift: an id lookup would land on a duplicate copy.
        currentIndex += tracks.size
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
        val originalAt = currentIndexInOriginal()
        val at = (currentIndex + 1).coerceAtMost(order.size)
        order = order.toMutableList().also { it.addAll(at, tracks) }
        original = original.toMutableList().also {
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
        val occurrence = occurrenceOf(order, index)
        order = order.toMutableList().also { it.removeAt(index) }
        original = original.toMutableList().also { list ->
            val at = indexOfOccurrence(list, removed.id, occurrence)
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
        order = order.toMutableList().also {
            val item = it.removeAt(fromIndex)
            it.add(toIndex, item)
        }
        if (!shuffle) original = order
        // Track the current occurrence arithmetically: with duplicate ids an
        // id lookup would jump to the first copy, not the playing one.
        currentIndex = when {
            currentIndex == fromIndex -> toIndex
            fromIndex < currentIndex && toIndex >= currentIndex -> currentIndex - 1
            fromIndex > currentIndex && toIndex <= currentIndex -> currentIndex + 1
            else -> currentIndex
        }
    }

    /**
     * Refresh the rating on every queued copy of [id] (duplicates share one
     * database row, so they share one rating). The queue holds track
     * snapshots; without this the now-playing stars and queue rows keep
     * showing the pre-rating value until the queue is rebuilt.
     */
    /** Refresh queued copies after a favorite toggle was persisted. */
    fun updateFavorite(id: Long, favorite: Boolean) {
        order = order.map { if (it.id == id) it.copy(isFavorite = favorite) else it }
        original = original.map {
            if (it.id == id) it.copy(isFavorite = favorite) else it
        }
    }

    /**
     * Refresh editable metadata on every queued copy after a tag
     * edit was persisted (FileInfo save). The queue holds snapshots;
     * without this now-playing/mini/widget/notification keep the
     * pre-edit title/artist/album until the queue is rebuilt.
     * User data on the queued copy (favorite, rating, stats,
     * ReplayGain, playlist stamp) is preserved — only the fields a
     * tag edit can change are taken from [updated].
     */
    fun updateMetadata(updated: Track) {
        fun merge(track: Track): Track =
            if (track.id != updated.id) {
                track
            } else {
                track.copy(
                    title = updated.title,
                    artist = updated.artist,
                    album = updated.album,
                    albumArtist = updated.albumArtist,
                    genre = updated.genre,
                    year = updated.year,
                    trackNumber = updated.trackNumber,
                    discNumber = updated.discNumber,
                    artworkUri = updated.artworkUri,
                )
            }
        order = order.map(::merge)
        original = original.map(::merge)
    }

    fun updateRating(id: Long, rating: Int) {
        val value = rating.coerceIn(0, 5)
        order = order.map { if (it.id == id) it.copy(rating = value) else it }
        original = original.map { if (it.id == id) it.copy(rating = value) else it }
    }

    /**
     * Fill analyzed ReplayGain into queued copies of [id] that have no
     * tag gain yet (analysis never overwrites tag values, mirroring
     * the DAO guard), so the gain applies live to the current track
     * and to later plays from this same queue.
     */
    fun updateReplayGain(id: Long, gainDb: Float, peak: Float) {
        fun fill(track: Track): Track =
            if (track.id == id && track.replayGainTrackDb == null) {
                track.copy(
                    replayGainTrackDb = gainDb,
                    replayGainTrackPeak = track.replayGainTrackPeak ?: peak,
                )
            } else {
                track
            }
        order = order.map(::fill)
        original = original.map(::fill)
    }

    fun clear() {
        original = emptyList()
        order = emptyList()
        currentIndex = -1
        shuffle = false
        suspended = false
    }

    fun setShuffle(enabled: Boolean) {
        if (enabled == shuffle) return
        shuffle = enabled
        val currentTrack = current
        // Which copy of a duplicated track is playing, counted in the
        // shuffled order, so unshuffling lands on the same copy.
        val occurrence = occurrenceOf(order, currentIndex)
        order = if (enabled) {
            // Current track stays first; the rest is shuffled (classic player
            // behaviour), spread anti-repeat when smart shuffle is on.
            val rest = order.filterIndexed { index, _ -> index != currentIndex }
            val shuffled = if (smartShuffle) spread(rest, currentTrack) else rest.shuffled(random)
            if (currentTrack != null) listOf(currentTrack) + shuffled else shuffled
        } else {
            original.ifEmpty { order }
        }
        currentIndex = when {
            currentTrack == null -> if (order.isEmpty()) -1 else 0
            enabled -> 0 // current was placed first
            else -> indexOfOccurrence(order, currentTrack.id, occurrence)
                .coerceAtLeast(0)
        }
    }

    /**
     * User toggle for anti-repeat shuffle (the chip / settings
     * switch). Turning it ON actually shuffles: it enables shuffle
     * itself when shuffle was off — the old behaviour only flipped
     * the preference, so with shuffle off tracks kept playing in
     * order while the chip showed red (Aster's report). Turning it
     * OFF keeps plain shuffle running (tail re-shuffled plainly);
     * restoring original order stays the shuffle toggle's job. The
     * current track never moves.
     */
    fun setSmartShuffle(enabled: Boolean) {
        if (enabled) {
            val wasSmart = smartShuffle
            smartShuffle = true
            when {
                !shuffle -> setShuffle(true)
                !wasSmart && order.size > 2 -> {
                    val head = order.take(currentIndex + 1)
                    val tail = order.drop(currentIndex + 1)
                    order = head + spread(tail, head.lastOrNull())
                }
            }
        } else {
            if (!smartShuffle) return
            smartShuffle = false
            if (shuffle && order.size > 2) {
                val head = order.take(currentIndex + 1)
                val tail = order.drop(currentIndex + 1)
                order = head + tail.shuffled(random)
            }
        }
    }

    /**
     * Preference-only apply for restore/settings sync: records the
     * anti-repeat preference and re-spreads an already-shuffled
     * tail, but never enables shuffle by itself (a cold restore
     * with smart=true default must not shuffle an ordered queue).
     */
    fun applySmartShufflePreference(enabled: Boolean) {
        if (enabled == smartShuffle) return
        smartShuffle = enabled
        if (enabled && shuffle && order.size > 2) {
            val head = order.take(currentIndex + 1)
            val tail = order.drop(currentIndex + 1)
            order = head + spread(tail, head.lastOrNull())
        }
    }

    /** Smart shuffle is only effective while shuffle itself is on. */
    val smartShuffleEffective: Boolean get() = smartShuffle && shuffle

    /**
     * Anti-repeat ordering in O(n log n): bucket tracks by artist, then
     * round-robin from the largest remaining bucket (max-heap), never picking
     * the previous artist while another bucket has tracks. Inside a bucket,
     * least-played tracks come first (seeded shuffle breaks ties, so the
     * result is deterministic for a given [random] seed but still feels
     * shuffled), and a same-album head is skipped within the bucket when a
     * different album is available. Falls back gracefully when everything
     * shares one artist (single-artist library: plain least-played order).
     * The old greedy rescan was O(n^2) with a sort per pick.
     */
    private fun spread(tracks: List<Track>, previous: Track?): List<Track> {
        if (tracks.size <= 2) return tracks.shuffled(random)

        class Bucket(val key: String, val items: ArrayDeque<Track>) {
            /** Album key once a scan proved every remaining item shares it. */
            var onlyAlbum: String? = null
        }

        // Seeded shuffle first, then a stable least-played sort: randomness
        // survives inside equal play counts, least-played still leads.
        val ranked = tracks.shuffled(random)
            .sortedBy { it.playCount.coerceAtLeast(0) }
        val buckets = LinkedHashMap<String, ArrayDeque<Track>>()
        ranked.forEachIndexed { index, track ->
            // Blank artist is not an identity: never anti-repeat against it.
            val key = track.artistDisplay.trim().lowercase()
                .ifBlank { "\u0000blank$index" }
            buckets.getOrPut(key) { ArrayDeque() }.addLast(track)
        }
        // Largest bucket first; ties go to the bucket whose head is
        // least-played / longest-unplayed.
        val heap = PriorityQueue<Bucket>(
            compareByDescending<Bucket> { it.items.size }
                .thenBy { it.items.firstOrNull()?.playCount?.coerceAtLeast(0) ?: 0 }
                .thenBy { it.items.firstOrNull()?.lastPlayedAtMs?.coerceAtLeast(0L) ?: 0L },
        )
        buckets.forEach { (key, items) -> heap.add(Bucket(key, items)) }

        val result = ArrayList<Track>(tracks.size)
        var prevArtistKey = previous?.artistDisplay?.trim()?.lowercase()
            ?.takeIf { it.isNotBlank() }
        var prev = previous
        while (heap.isNotEmpty()) {
            var bucket = heap.poll()
            if (bucket.key == prevArtistKey && heap.isNotEmpty()) {
                // Anti-repeat: take the next-largest different artist, then
                // put this bucket back for the following pick.
                val other = heap.poll()
                heap.add(bucket)
                bucket = other
            }
            val items = bucket.items
            // Album anti-repeat inside the bucket: if the head continues the
            // previous album, take a different-album track instead. The scan
            // is bounded: an unbounded indexOfFirst per pick is O(n^2) for a
            // single-artist/single-album library (measured ~4 s at n=10k),
            // and removeAt(mid) shifts the deque. A failed full scan proves
            // the bucket is single-album, so it is never scanned again.
            var pickIndex = 0
            val head = items.first()
            if (prev != null && sameAlbum(head, prev) && items.size > 1 &&
                bucket.onlyAlbum == null
            ) {
                val scanLimit = minOf(items.size, ALBUM_SCAN_LIMIT)
                var alt = -1
                for (i in 1 until scanLimit) {
                    if (!sameAlbum(items[i], prev)) {
                        alt = i
                        break
                    }
                }
                if (alt > 0) {
                    pickIndex = alt
                } else if (scanLimit == items.size) {
                    bucket.onlyAlbum = prev.album.lowercase()
                }
            }
            val pick = if (pickIndex == 0) {
                items.removeFirst()
            } else {
                // Swap the head into the picked slot: O(1), head stays near
                // the front instead of shifting everything behind the pick.
                val picked = items[pickIndex]
                items[pickIndex] = items.first()
                items.removeFirst()
                picked
            }
            result += pick
            prev = pick
            prevArtistKey = bucket.key.takeUnless { it.startsWith("\u0000") }
            if (items.isNotEmpty()) heap.add(bucket)
        }
        return result
    }

    private fun sameArtist(a: Track, b: Track): Boolean =
        a.artistDisplay.isNotBlank() &&
            a.artistDisplay.equals(b.artistDisplay, ignoreCase = true)

    private fun sameAlbum(a: Track, b: Track): Boolean =
        a.album.isNotBlank() && a.album.equals(b.album, ignoreCase = true) &&
            sameArtist(a, b)

    private companion object {
        /** Bounded album anti-repeat lookahead inside one artist bucket. */
        const val ALBUM_SCAN_LIMIT = 32
    }

    fun seekToIndex(index: Int): Track? {
        if (index !in order.indices) return null
        currentIndex = index
        return current
    }

    /** Advance for a natural track end. Returns the next track, or null when playback stops. */
    fun advanceOnEnded(): Track? {
        if (order.isEmpty()) return null
        // Suspended queue is never consumed (audit §3-8). Repeat-one still
        // repeats the current track: that is not queue advance.
        if (suspended && repeat != RepeatMode.ONE) return null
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

    /** User pressed next: repeat-one does not trap the user. Suspended: blocked. */
    fun next(): Track? {
        if (order.isEmpty() || suspended) return null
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
