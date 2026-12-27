package io.github.asterlywin.navora.core.dspmath

import kotlin.math.pow

enum class ReplayGainMode {
    OFF,
    TRACK,
    ALBUM,
}

/**
 * ReplayGain from file tags: the gain that brings a track to the reference loudness, capped
 * so the loudest sample never passes full scale. Pure math, unit-tested on the JVM.
 */
object ReplayGainMath {

    /** Hard ceiling for applied gain; beyond this the tag is not trusted. */
    const val MAX_GAIN_DB = 15f
    const val MIN_GAIN_DB = -24f

    /**
     * Linear gain to apply for one track.
     *
     * @param mode track or album gain; OFF always returns 1.
     * @param preampDb user preamp added on top (the reference player exposes this; default 0).
     * @param preventClipping when true, the gain is limited by the peak tag so peak*gain <= 1.
     */
    fun linearGain(
        mode: ReplayGainMode,
        trackGainDb: Float?,
        albumGainDb: Float?,
        trackPeak: Float?,
        albumPeak: Float?,
        preampDb: Float = 0f,
        preventClipping: Boolean = true,
    ): Float {
        if (mode == ReplayGainMode.OFF) return 1f
        val safePreamp = if (preampDb.isFinite()) preampDb else 0f
        val gainDb = when (mode) {
            ReplayGainMode.TRACK -> trackGainDb ?: albumGainDb
            ReplayGainMode.ALBUM -> albumGainDb ?: trackGainDb
            ReplayGainMode.OFF -> null
        } ?: return 1f
        val peak = when (mode) {
            ReplayGainMode.TRACK -> trackPeak ?: albumPeak
            ReplayGainMode.ALBUM -> albumPeak ?: trackPeak
            ReplayGainMode.OFF -> null
        }
        if (!gainDb.isFinite()) return 1f
        var totalDb = (gainDb + safePreamp).coerceIn(MIN_GAIN_DB, MAX_GAIN_DB)
        if (preventClipping && peak != null && peak.isFinite() && peak > 0f) {
            val maxDbWithoutClip = -20f * kotlin.math.log10(peak)
            if (totalDb > maxDbWithoutClip) totalDb = maxDbWithoutClip
        }
        return 10f.pow(totalDb / 20f)
    }

    /** Parses a tag value like "-6.54 dB" or "+3.20" into dB; null when unparsable. */
    fun parseGainTag(raw: String?): Float? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.trim().removeSuffix("dB").removeSuffix("db").trim()
        return cleaned.toFloatOrNull()?.takeIf { it.isFinite() }
    }

    /** Parses a peak tag value like "0.987654"; null when unparsable or out of range. */
    fun parsePeakTag(raw: String?): Float? {
        if (raw.isNullOrBlank()) return null
        return raw.trim().toFloatOrNull()?.takeIf { it.isFinite() && it > 0f && it <= 4f }
    }
}
