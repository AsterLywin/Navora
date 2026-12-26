package io.github.asterlywin.navora.core.domain

import io.github.asterlywin.navora.core.model.SmartCondition
import io.github.asterlywin.navora.core.model.SmartField
import io.github.asterlywin.navora.core.model.SmartMatch
import io.github.asterlywin.navora.core.model.SmartOperator
import io.github.asterlywin.navora.core.model.SmartPlaylistRules
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.TrackSort
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Rule-based smart playlists: evaluate conditions over the library, sort,
 * cap. Pure Kotlin so the Windows version reuses it; hostile stored rules
 * decode to a safe default instead of crashing.
 */
object SmartPlaylistEngine {

    const val MAX_CONDITIONS = 20
    const val MAX_LIMIT = 10_000

    fun evaluate(
        tracks: List<Track>,
        rules: SmartPlaylistRules,
        nowMs: Long = System.currentTimeMillis(),
    ): List<Track> {
        val safe = sanitize(rules)
        // Prepare once: the condition's sort key / numeric value used to
        // be recomputed for every track (and every condition evaluated
        // even after ALL/ANY was already decided).
        val prepared = safe.conditions.map { Prepared(it) }
        val matched = if (prepared.isEmpty()) {
            tracks
        } else {
            tracks.filter { track ->
                if (safe.match == SmartMatch.ALL) {
                    prepared.all { it.matches(track, nowMs) }
                } else {
                    prepared.any { it.matches(track, nowMs) }
                }
            }
        }
        val sorted = LibraryGrouping.sortTracks(matched, safe.sort, safe.ascending)
        return if (safe.limit > 0) sorted.take(safe.limit) else sorted
    }

    fun matches(track: Track, condition: SmartCondition, nowMs: Long): Boolean =
        Prepared(condition).matches(track, nowMs)

    /** A condition with its comparison value normalized/parsed once. */
    private class Prepared(private val condition: SmartCondition) {
        private val value: String = condition.value.trim()
        private val valueKey: String = LibraryGrouping.sortKey(value)
        private val numericValue: Long? =
            value.toLongOrNull() ?: value.toDoubleOrNull()
                ?.takeIf { it.isFinite() }?.toLong()

        fun matches(track: Track, nowMs: Long): Boolean {
            return when (condition.field) {
                SmartField.TITLE -> textMatches(track.title, condition.operator, value)
                SmartField.ARTIST -> textMatches(track.artistDisplay, condition.operator, value)
                SmartField.ALBUM -> textMatches(track.album, condition.operator, value)
                SmartField.GENRE -> textMatches(track.genre.orEmpty(), condition.operator, value)
                SmartField.FOLDER -> textMatches(track.folderPath, condition.operator, value)
                SmartField.YEAR -> numberMatches(track.year.toLong(), condition.operator, value)
                SmartField.DURATION_SEC ->
                    numberMatches(track.durationMs.coerceAtLeast(0L) / 1000, condition.operator, value)
                SmartField.RATING ->
                    numberMatches(track.rating.coerceIn(0, 5).toLong(), condition.operator, value)
                SmartField.PLAY_COUNT ->
                    numberMatches(track.playCount.coerceAtLeast(0).toLong(), condition.operator, value)
                SmartField.DATE_ADDED_SEC ->
                numberMatches(track.dateAddedSec, condition.operator, value)
                SmartField.LAST_PLAYED_DAYS_AGO -> {
                // Never played counts as infinitely long ago, so "not played
                // in 30 days" includes it and "played in the last 7" does not.
                val days = if (track.lastPlayedAtMs <= 0L) {
                    Long.MAX_VALUE / 2
                } else {
                    ((nowMs - track.lastPlayedAtMs).coerceAtLeast(0L)) / DAY_MS
                }
                numberMatches(days, condition.operator, value)
            }
                SmartField.FAVORITE -> when (condition.operator) {
                    SmartOperator.IS_FALSE -> !track.isFavorite
                    else -> track.isFavorite
                }
            }
        }

        private fun textMatches(actual: String, operator: SmartOperator, value: String): Boolean {
            val a = LibraryGrouping.sortKey(actual)
            val v = valueKey
            return when (operator) {
                SmartOperator.CONTAINS -> v.isNotEmpty() && a.contains(v)
                SmartOperator.EQUALS -> a == v
                SmartOperator.NOT_EQUALS -> a != v
                else -> false
            }
        }

        private fun numberMatches(actual: Long, operator: SmartOperator, value: String): Boolean {
            val expected = numericValue ?: return false
            return when (operator) {
                SmartOperator.EQUALS -> actual == expected
                SmartOperator.NOT_EQUALS -> actual != expected
                SmartOperator.GREATER_THAN -> actual > expected
                SmartOperator.LESS_THAN -> actual < expected
                SmartOperator.AT_LEAST -> actual >= expected
                SmartOperator.AT_MOST -> actual <= expected
                else -> false
            }
        }
    }

    fun sanitize(rules: SmartPlaylistRules): SmartPlaylistRules = rules.copy(
        conditions = rules.conditions.take(MAX_CONDITIONS).map {
            it.copy(value = it.value.take(200))
        },
        limit = rules.limit.coerceIn(0, MAX_LIMIT),
    )

    // Storage encoding: one line, URL-escaped values, tolerant reader. ------

    fun encode(rules: SmartPlaylistRules): String {
        val safe = sanitize(rules)
        val head = listOf(
            safe.match.name,
            safe.sort.name,
            if (safe.ascending) "1" else "0",
            safe.limit.toString(),
        ).joinToString("|")
        val body = safe.conditions.joinToString(";") { c ->
            "${c.field.name},${c.operator.name},${URLEncoder.encode(c.value, "UTF-8")}"
        }
        return "$head#$body"
    }

    fun decode(raw: String?): SmartPlaylistRules {
        if (raw.isNullOrBlank() || raw.length > 65_536) return SmartPlaylistRules()
        return runCatching {
            val head = raw.substringBefore('#').split('|')
            val body = raw.substringAfter('#', "")
            val conditions = if (body.isBlank()) {
                emptyList()
            } else {
                body.split(';').take(MAX_CONDITIONS).mapNotNull { part ->
                    val pieces = part.split(',', limit = 3)
                    if (pieces.size < 2) return@mapNotNull null
                    val field = SmartField.entries.firstOrNull { it.name == pieces[0] }
                        ?: return@mapNotNull null
                    val operator = SmartOperator.entries.firstOrNull { it.name == pieces[1] }
                        ?: return@mapNotNull null
                    SmartCondition(
                        field = field,
                        operator = operator,
                        value = runCatching {
                            URLDecoder.decode(pieces.getOrElse(2) { "" }, "UTF-8")
                        }.getOrDefault(""),
                    )
                }
            }
            sanitize(
                SmartPlaylistRules(
                    conditions = conditions,
                    match = SmartMatch.entries.firstOrNull { it.name == head.getOrNull(0) }
                        ?: SmartMatch.ALL,
                    sort = TrackSort.entries.firstOrNull { it.name == head.getOrNull(1) }
                        ?: TrackSort.TITLE,
                    ascending = head.getOrNull(2) != "0",
                    limit = head.getOrNull(3)?.toIntOrNull() ?: 0,
                ),
            )
        }.getOrDefault(SmartPlaylistRules())
    }

    private const val DAY_MS = 24L * 60 * 60 * 1000
}

/**
 * When a listen counts as a play, and when an automatic bookmark is worth
 * keeping. Pure rules, unit-tested; the service only feeds them numbers.
 */
object PlaybackStatsPolicy {

    /** Default play-count threshold, seconds (the historic fixed value). */
    const val DEFAULT_THRESHOLD_SECONDS = 30

    /**
     * A play counts after [thresholdSeconds] (user setting, audit 18), or
     * half the track when the track is short. Both the service's play
     * counting and the app's scrobble observer pass the user's setting.
     */
    fun countsAsPlay(
        listenedMs: Long,
        durationMs: Long,
        completed: Boolean,
        thresholdSeconds: Int = DEFAULT_THRESHOLD_SECONDS,
    ): Boolean {
        if (completed) return listenedMs > 0
        if (listenedMs <= 0) return false
        val capMs = thresholdSeconds.coerceIn(1, 600) * 1_000L
        val threshold = if (durationMs > 0) minOf(capMs, durationMs / 2) else capMs
        return listenedMs >= threshold.coerceAtLeast(1_000L)
    }

    /**
     * Keep an automatic resume point only when there is something to resume:
     * at least 10s in, and not within the last 10s (that is just "finished").
     */
    fun shouldKeepAutoBookmark(positionMs: Long, durationMs: Long): Boolean {
        if (positionMs < 10_000L) return false
        if (durationMs > 0 && positionMs >= durationMs - 10_000L) return false
        return true
    }
}
