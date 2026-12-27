package io.github.asterlywin.navora.player.api

import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Sleep timer events (audit §4-4). the reference player also has "end of playlist"; Navora
 * has no playlist-tab model — the playing queue IS the playing playlist, so
 * [END_OF_QUEUE] covers both and no duplicate dead option is offered.
 */
enum class SleepEvent {
    /** Pause after [SleepTimerPlan.minutes] elapsed. */
    ELAPSED,

    /** Pause at a wall-clock time ([SleepTimerPlan.clockHour]:[SleepTimerPlan.clockMinute]). */
    CLOCK_TIME,

    /** Pause when [SleepTimerPlan.trackCount] more tracks have finished. */
    END_OF_TRACKS,

    /** Pause at the end of the queue instead of wrapping/repeating. */
    END_OF_QUEUE,
}

/** What the user asked for in the sleep-timer dialog. Pure value, sanitized. */
data class SleepTimerPlan(
    val event: SleepEvent,
    val minutes: Int = 30,
    val clockHour: Int = 23,
    val clockMinute: Int = 0,
    val trackCount: Int = 1,
    /** Elapsed/clock only: let the playing track finish before pausing. */
    val waitForTrackFinish: Boolean = false,
) {
    fun sanitized(): SleepTimerPlan = copy(
        minutes = minutes.coerceIn(1, 24 * 60),
        clockHour = ((clockHour % 24) + 24) % 24,
        clockMinute = ((clockMinute % 60) + 60) % 60,
        trackCount = trackCount.coerceIn(1, 999),
    )
}

/** Live sleep-timer snapshot published in [PlaybackState]. */
data class SleepTimerState(
    val plan: SleepTimerPlan,
    /** Wall-clock fire time for ELAPSED/CLOCK_TIME; null for track events. */
    val endsAtMs: Long? = null,
    /** Tracks still allowed to finish (END_OF_TRACKS / END_OF_QUEUE). */
    val tracksRemaining: Int? = null,
    /** Timer fired but is waiting for the playing track to finish. */
    val waitingForTrackFinish: Boolean = false,
) {
    /** True when playback must stop at the end of the current track. */
    val stopAtCurrentTrackEnd: Boolean
        get() = waitingForTrackFinish ||
            (plan.event == SleepEvent.END_OF_TRACKS && tracksRemaining == 1) ||
            (plan.event == SleepEvent.END_OF_QUEUE && tracksRemaining == 1)
}

/**
 * Pure sleep-timer scheduling: clock delay, track-end countdown, and the
 * queue-end remainder. The service owns the actual pause; this object only
 * decides, so every rule is unit-tested without a player.
 */
object SleepTimerLogic {

    /** Milliseconds from [now] until the next [hour]:[minute] (tomorrow if passed). */
    fun delayUntilClockMs(now: ZonedDateTime, hour: Int, minute: Int): Long {
        val safeHour = ((hour % 24) + 24) % 24
        val safeMinute = ((minute % 60) + 60) % 60
        var target = now.toLocalDate().atTime(safeHour, safeMinute)
            .atZone(now.zone)
        if (!target.isAfter(now)) target = target.plusDays(1)
        return (target.toInstant().toEpochMilli() - now.toInstant().toEpochMilli())
            .coerceAtLeast(1_000L)
    }

    /** Fire time for a plan armed at [nowMs]; null for track-count events. */
    fun endsAtMs(plan: SleepTimerPlan, nowMs: Long, zone: ZoneId): Long? {
        val safe = plan.sanitized()
        return when (safe.event) {
            SleepEvent.ELAPSED -> nowMs + safe.minutes * 60_000L
            SleepEvent.CLOCK_TIME -> {
                val now = ZonedDateTime.ofInstant(
                    java.time.Instant.ofEpochMilli(nowMs), zone,
                )
                nowMs + delayUntilClockMs(now, safe.clockHour, safe.clockMinute)
            }
            SleepEvent.END_OF_TRACKS, SleepEvent.END_OF_QUEUE -> null
        }
    }

    /** Initial state for a freshly armed plan. */
    fun arm(
        plan: SleepTimerPlan,
        nowMs: Long,
        zone: ZoneId,
        queueSize: Int,
        currentIndex: Int,
    ): SleepTimerState {
        val safe = plan.sanitized()
        return SleepTimerState(
            plan = safe,
            endsAtMs = endsAtMs(safe, nowMs, zone),
            tracksRemaining = when (safe.event) {
                SleepEvent.END_OF_TRACKS -> safe.trackCount
                SleepEvent.END_OF_QUEUE -> queueRemaining(queueSize, currentIndex)
                else -> null
            },
        )
    }

    /** Tracks from the current one to the queue end, at least 1 when queued. */
    fun queueRemaining(queueSize: Int, currentIndex: Int): Int =
        if (queueSize <= 0) 0 else (queueSize - currentIndex.coerceIn(0, queueSize - 1))
            .coerceAtLeast(1)

    /**
     * A track finished naturally and the next one started. Returns the new
     * state, or null when the timer is done (playback should already have
     * stopped at that track's end — see [SleepTimerState.stopAtCurrentTrackEnd]).
     */
    fun onTrackAdvanced(
        state: SleepTimerState,
        queueSize: Int,
        currentIndex: Int,
    ): SleepTimerState? = when (state.plan.event) {
        SleepEvent.END_OF_TRACKS -> {
            val left = (state.tracksRemaining ?: state.plan.trackCount) - 1
            if (left <= 0) null else state.copy(tracksRemaining = left)
        }
        SleepEvent.END_OF_QUEUE ->
            state.copy(tracksRemaining = queueRemaining(queueSize, currentIndex))
        else -> state
    }

    /** Elapsed/clock timer fired: pause now, or wait for the track to end. */
    fun onTimeFired(state: SleepTimerState, isPlaying: Boolean): SleepTimerState? =
        if (state.plan.waitForTrackFinish && isPlaying) {
            state.copy(waitingForTrackFinish = true, endsAtMs = null)
        } else {
            null
        }

    /** Remaining whole minutes for display; null when not time-based. */
    fun remainingMinutes(state: SleepTimerState, nowMs: Long): Long? =
        state.endsAtMs?.let { ends ->
            ((ends - nowMs).coerceAtLeast(0L) + 59_999L) / 60_000L
        }

    /** Local time-of-day for a fire timestamp, for the active-state line. */
    fun fireTimeText(endsAtMs: Long, zone: ZoneId): String {
        val time = LocalDateTime.ofInstant(
            java.time.Instant.ofEpochMilli(endsAtMs), zone,
        )
        return "%02d:%02d".format(time.hour, time.minute)
    }
}
