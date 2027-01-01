package io.github.asterlywin.navora

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager

/**
 * When heavy background work may run next to playback
 * (playback-stability item 4). Two jobs used to compete with the
 * player on a weak phone:
 *
 * - ReplayGain analysis decoded the playing file a second time, for
 *   up to ten minutes of audio, starting the moment the track did.
 * - Library scans (start-up, SAF auto-scan, MediaStore observer)
 *   ran whenever they were triggered, including while the player
 *   was still buffering its first seconds.
 *
 * The rules here only defer; nothing is dropped. Settings keep
 * their meaning (analysis/scan toggles still decide whether the
 * work happens at all), manual scans are never deferred, and a
 * cached ReplayGain result still applies immediately.
 */
internal object BackgroundWorkPolicy {

    /** Automatic scans wait this long after playback (re)starts. */
    const val SCAN_DELAY_AFTER_PLAYBACK_START_MS = 5_000L

    /** Poll cadence while a scan is deferred for buffering. */
    const val SCAN_DEFER_POLL_MS = 500L

    /** Poll cadence while ReplayGain analysis waits for its window. */
    const val ANALYSIS_DEFER_POLL_MS = 1_000L

    /**
     * ReplayGain decoding may run only while charging, or while
     * playback is idle (not playing and not buffering towards
     * play). While a track plays unplugged, decoding it again is
     * exactly the contention this item removes; the gain applies
     * from the next idle/charging window instead, and from cache
     * on every later play.
     */
    fun replayGainMayRun(
        charging: Boolean,
        playWhenReady: Boolean,
        isBuffering: Boolean,
    ): Boolean = charging || (!playWhenReady && !isBuffering)

    /**
     * How long an automatic library scan must still wait, in ms;
     * 0 = run now. While the player is buffering the scan is
     * deferred outright ([SCAN_DEFER_POLL_MS] re-checks, however
     * long buffering lasts — a manual scan still runs at once).
     * After playback (re)starts the scan waits out
     * [SCAN_DELAY_AFTER_PLAYBACK_START_MS] so the first seconds of
     * audio get the CPU/IO to themselves. Not playing: no wait,
     * the library is what the user is looking at.
     *
     * [playbackStartedAtMs] is elapsed-realtime of the last
     * not-playing -> playing transition, 0 when unknown (already
     * playing before anyone observed it): unknown counts as just
     * started, so the first automatic scan still waits one window
     * instead of racing the player.
     */
    fun scanWaitMs(
        playWhenReady: Boolean,
        isBuffering: Boolean,
        playbackStartedAtMs: Long,
        nowMs: Long,
    ): Long {
        if (isBuffering) return SCAN_DEFER_POLL_MS
        if (!playWhenReady) return 0L
        if (playbackStartedAtMs <= 0L) {
            return SCAN_DELAY_AFTER_PLAYBACK_START_MS
        }
        val elapsed = nowMs - playbackStartedAtMs
        return (SCAN_DELAY_AFTER_PLAYBACK_START_MS - elapsed)
            .coerceAtLeast(0L)
    }

    /**
     * Charging or full on external power, from the sticky battery
     * intent (no receiver to register/unregister for a poll).
     * Unknown battery state counts as not charging: deferring is
     * the safe side.
     */
    fun isCharging(context: Context): Boolean {
        val intent = runCatching {
            context.registerReceiver(
                null,
                IntentFilter(Intent.ACTION_BATTERY_CHANGED),
            )
        }.getOrNull() ?: return false
        val status = intent.getIntExtra(
            BatteryManager.EXTRA_STATUS,
            BatteryManager.BATTERY_STATUS_UNKNOWN,
        )
        if (status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        ) {
            return true
        }
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        return plugged != 0
    }
}
