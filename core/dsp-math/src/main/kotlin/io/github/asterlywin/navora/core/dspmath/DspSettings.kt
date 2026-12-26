package io.github.asterlywin.navora.core.dspmath

import kotlin.math.pow

/**
 * The whole phase-3 DSP state in one value: what the UI edits, what the
 * settings schema persists and what the playback service applies live.
 * Every field is sanitized on construction through [sanitized] at the
 * boundaries (settings file, UI sliders); the defaults are all "off".
 */
data class DspSettings(
    val equalizer: EqualizerSettings = EqualizerSettings(),
    val replayGainMode: ReplayGainMode = ReplayGainMode.OFF,
    val replayGainPreampDb: Float = 0f,
    val replayGainPreventClipping: Boolean = true,
    /** Playback limiter (catches clipping from EQ/preamp boosts). */
    val limiterEnabled: Boolean = false,
    val limiterCeilingDb: Float = PeakLimiter.DEFAULT_CEILING_DB,
    /** Peak normalizer with online analysis, to a target level. */
    val normalizerEnabled: Boolean = false,
    val normalizerTargetDb: Float = PeakNormalizer.DEFAULT_TARGET_DB,
    /** -1 full left .. +1 full right. */
    val balance: Float = 0f,
    val mono: Boolean = false,
    /** Playback speed, independent of pitch. 1 = normal. */
    val speed: Float = 1f,
    /** Pitch shift in semitones, independent of speed. 0 = normal. */
    val pitchSemitones: Float = 0f,
    /** Rule-based crossfade length; 0 = off (gapless). */
    val crossfadeMs: Long = 0L,
    /**
     * Bit-perfect output to a USB DAC (Android 14+): the mixer is asked for
     * bit-perfect behaviour and every DSP stage stands down. On older Android
     * or without a USB device it simply does not engage.
     */
    val bitPerfect: Boolean = false,
    /** Switch EQ preset from the playing track's genre (see GenreEq). */
    val eqAutoByGenre: Boolean = false,
    /** Analyze untagged local files for ReplayGain while they play. */
    val replayGainAnalyze: Boolean = false,
) {
    /** Pitch as a frequency ratio for the player. */
    val pitchRatio: Float get() = 2f.pow(sanitizePitch(pitchSemitones) / 12f)

    /** True when any stage would alter the samples (bit-perfect must bypass). */
    val altersSamples: Boolean
        get() = equalizer.isAudible ||
            replayGainMode != ReplayGainMode.OFF ||
            limiterEnabled || normalizerEnabled ||
            balance != 0f || mono ||
            speed != 1f || pitchSemitones != 0f || crossfadeMs > 0L

    fun sanitized(): DspSettings = copy(
        // NaN gains poisoned biquad state permanently (every later sample
        // non-finite -> silence until flush); clamp them here, the one
        // boundary every consumer passes through.
        equalizer = equalizer.copy(
            gainsDb = equalizer.gainsDb.map {
                if (it.isFinite()) {
                    it.coerceIn(-EqualizerSettings.MAX_GAIN_DB, EqualizerSettings.MAX_GAIN_DB)
                } else {
                    0f
                }
            },
            preampDb = finiteOr(equalizer.preampDb, 0f)
                .coerceIn(-EqualizerSettings.MAX_GAIN_DB, EqualizerSettings.MAX_GAIN_DB),
        ),
        replayGainPreampDb = finiteOr(replayGainPreampDb, 0f).coerceIn(-15f, 15f),
        limiterCeilingDb = PeakLimiter.sanitizeCeilingDb(limiterCeilingDb),
        normalizerTargetDb = PeakNormalizer.sanitizeTargetDb(normalizerTargetDb),
        balance = finiteOr(balance, 0f).coerceIn(-1f, 1f),
        speed = sanitizeSpeed(speed),
        pitchSemitones = sanitizePitch(pitchSemitones),
        crossfadeMs = crossfadeMs.coerceIn(0L, CrossfadeRules.MAX_CROSSFADE_MS),
    )

    companion object {
        const val MIN_SPEED = 0.25f
        const val MAX_SPEED = 3f
        const val MIN_PITCH_SEMITONES = -12f
        const val MAX_PITCH_SEMITONES = 12f

        fun sanitizeSpeed(speed: Float): Float =
            if (speed.isFinite() && speed > 0f) speed.coerceIn(MIN_SPEED, MAX_SPEED) else 1f

        fun sanitizePitch(semitones: Float): Float =
            if (semitones.isFinite()) {
                semitones.coerceIn(MIN_PITCH_SEMITONES, MAX_PITCH_SEMITONES)
            } else {
                0f
            }

        private fun finiteOr(value: Float, fallback: Float): Float =
            if (value.isFinite()) value else fallback
    }
}
