package io.github.asterlywin.navora.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import java.time.Duration
import java.time.LocalDateTime
import kotlinx.coroutines.delay

/**
 * Night-schedule boundary timing: while the app sits open across the
 * night start/end hour, the theme must flip by the clock, not on the
 * next settings change. The delay is computed straight to the next
 * boundary — no polling loop.
 */
object NightBoundary {

    /** Whether [hour] is inside the (possibly midnight-wrapping) window. */
    fun isNightAt(hour: Int, startHour: Int, endHour: Int): Boolean {
        val start = startHour.coerceIn(0, 23)
        val end = endHour.coerceIn(0, 23)
        if (start == end) return false
        val h = ((hour % 24) + 24) % 24
        return if (start < end) h in start until end else h >= start || h < end
    }

    /**
     * Milliseconds from [now] to the next start/end boundary (strictly
     * after [now], so a boundary this exact second waits for the next
     * one), or null when the schedule is disabled or start == end
     * (never night, nothing to flip).
     */
    fun millisUntilNextBoundary(
        now: LocalDateTime,
        enabled: Boolean,
        startHour: Int,
        endHour: Int,
    ): Long? {
        if (!enabled) return null
        val start = startHour.coerceIn(0, 23)
        val end = endHour.coerceIn(0, 23)
        if (start == end) return null
        val today = now.toLocalDate()
        val candidates = listOf(
            today.atTime(start, 0),
            today.atTime(end, 0),
            today.plusDays(1).atTime(start, 0),
            today.plusDays(1).atTime(end, 0),
        )
        val next = candidates.filter { it.isAfter(now) }.minOrNull() ?: return null
        return Duration.between(now, next).toMillis().coerceAtLeast(1L)
    }
}

/**
 * A tick that increments at each night boundary while composed. The
 * caller must read the returned [State] in its own composition scope
 * (e.g. `val tick by rememberNightBoundaryTick(...)`) so that scope
 * re-runs at the boundary; between boundaries nothing wakes up.
 * Restarts (recomputing the delay) whenever the schedule changes.
 */
@Composable
fun rememberNightBoundaryTick(
    enabled: Boolean,
    startHour: Int,
    endHour: Int,
): State<Int> {
    val tick = remember { mutableIntStateOf(0) }
    LaunchedEffect(enabled, startHour, endHour) {
        while (true) {
            val waitMs = NightBoundary.millisUntilNextBoundary(
                LocalDateTime.now(), enabled, startHour, endHour,
            ) ?: return@LaunchedEffect
            // Land just past the boundary so the hour has actually flipped.
            delay(waitMs + BOUNDARY_GRACE_MS)
            tick.intValue++
        }
    }
    return tick
}

private const val BOUNDARY_GRACE_MS = 250L
