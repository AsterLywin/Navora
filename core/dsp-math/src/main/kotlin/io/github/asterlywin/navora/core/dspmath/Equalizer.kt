package io.github.asterlywin.navora.core.dspmath

import kotlin.math.ln

/**
 * Processing quality for the equalizer (the reference player exposes four levels; phase 3).
 *
 * The levels are real, measurable trade-offs, not labels:
 * - [ECONOMY]: one float32 biquad per non-zero band, headroom from the highest
 *   band gain only (no curve measurement). Cheapest on an old phone.
 * - [STANDARD]: one float32 biquad per non-zero band, headroom from the measured
 *   peak of the whole curve, so a boost never clips.
 * - [HIGH]: two cascaded half-gain biquads per band — a steeper, smoother curve
 *   closer to the drawn shape between bands; twice the filter work.
 * - [ULTRA]: like [HIGH] but coefficients and filter state in float64, so deep
 *   bass bands at high sample rates keep their precision.
 */
enum class EqQuality { ECONOMY, STANDARD, HIGH, ULTRA }

/**
 * Equalizer settings: one gain per band. Phase 1 shipped Podium's 10-band layout
 * (GPL-3.0, credited in NOTICE); phase 3 widens it to the reference player's 20 bands from
 * 31.5 Hz to 22 kHz at ±15 dB, with a separate preamp and user presets.
 * A phase-1 curve is mapped onto the 20 bands by [fromLegacy10Band] so the
 * user's sound survives the upgrade.
 */
data class EqualizerSettings(
    val enabled: Boolean = false,
    val preset: EqualizerPreset = EqualizerPreset.FLAT,
    val gainsDb: List<Float> = EqualizerPreset.FLAT.gainsDb,
    /** Extra gain before the bands, -15..+15 dB (the reference player's preamp slider). */
    val preampDb: Float = 0f,
    val quality: EqQuality = EqQuality.STANDARD,
    /** Name of the applied user preset, when [preset] is [EqualizerPreset.USER]. */
    val userPresetName: String? = null,
) {
    init {
        require(gainsDb.size == BANDS_HZ.size) { "one gain per band" }
    }

    /** Whether it changes the sound at all. */
    val isAudible: Boolean
        get() = enabled && (gainsDb.any { it.isFinite() && it != 0f } ||
            (preampDb.isFinite() && preampDb != 0f))

    fun withPreset(preset: EqualizerPreset): EqualizerSettings =
        if (preset == EqualizerPreset.CUSTOM || preset == EqualizerPreset.USER) {
            copy(preset = preset, userPresetName = null)
        } else {
            copy(preset = preset, gainsDb = preset.gainsDb, userPresetName = null)
        }

    fun withUserPreset(user: UserEqPreset): EqualizerSettings = copy(
        preset = EqualizerPreset.USER,
        gainsDb = user.gainsDb,
        preampDb = user.preampDb,
        userPresetName = user.name,
    )

    /** One band moved by hand: the result is a custom curve unless it matches a preset. */
    fun withGain(band: Int, gainDb: Float): EqualizerSettings {
        if (band !in gainsDb.indices) return this
        val safe = if (gainDb.isFinite()) gainDb.coerceIn(-MAX_GAIN_DB, MAX_GAIN_DB) else 0f
        val gains = gainsDb.toMutableList().also { it[band] = safe }
        return copy(
            gainsDb = gains,
            preset = EqualizerPreset.matching(gains) ?: EqualizerPreset.CUSTOM,
            userPresetName = null,
        )
    }

    fun withPreamp(preampDb: Float): EqualizerSettings = copy(
        preampDb = if (preampDb.isFinite()) {
            preampDb.coerceIn(-MAX_GAIN_DB, MAX_GAIN_DB)
        } else {
            0f
        },
    )

    companion object {
        /** Reference-player's 20 centres, 31.5 Hz to 22 kHz, half an octave apart. */
        val BANDS_HZ = listOf(
            31.5, 45.0, 63.0, 90.0, 125.0, 180.0, 250.0, 355.0, 500.0, 710.0,
            1_000.0, 1_400.0, 2_000.0, 2_800.0, 4_000.0, 5_600.0, 8_000.0,
            11_200.0, 16_000.0, 22_000.0,
        )
        const val MAX_GAIN_DB = 15f

        /** Phase 1's 10 centres, kept only to map old settings forward. */
        val LEGACY_BANDS_HZ = listOf(31, 62, 125, 250, 500, 1_000, 2_000, 4_000, 8_000, 16_000)

        /**
         * Maps a phase-1 10-band curve onto the 20 bands by interpolating in
         * log-frequency between the old centres (flat extrapolation past the
         * ends), so the shape the user dialled in is preserved. A known preset
         * name is re-applied from the new 20-band definitions instead.
         */
        fun fromLegacy10Band(
            enabled: Boolean,
            preset: EqualizerPreset,
            gainsDb: List<Float>,
        ): EqualizerSettings {
            if (preset != EqualizerPreset.CUSTOM && preset != EqualizerPreset.USER) {
                return EqualizerSettings(enabled = enabled, preset = preset, gainsDb = preset.gainsDb)
            }
            val safe = gainsDb.map {
                if (it.isFinite()) it.coerceIn(-MAX_GAIN_DB, MAX_GAIN_DB) else 0f
            }
            if (safe.size != LEGACY_BANDS_HZ.size) {
                return EqualizerSettings(enabled = enabled)
            }
            val mapped = BANDS_HZ.map { hz ->
                val x = ln(hz)
                val first = ln(LEGACY_BANDS_HZ.first().toDouble())
                val last = ln(LEGACY_BANDS_HZ.last().toDouble())
                when {
                    x <= first -> safe.first()
                    x >= last -> safe.last()
                    else -> {
                        var i = 0
                        while (ln(LEGACY_BANDS_HZ[i + 1].toDouble()) < x) i++
                        val x0 = ln(LEGACY_BANDS_HZ[i].toDouble())
                        val x1 = ln(LEGACY_BANDS_HZ[i + 1].toDouble())
                        val f = ((x - x0) / (x1 - x0)).toFloat()
                        safe[i] + (safe[i + 1] - safe[i]) * f
                    }
                }
            }
            return EqualizerSettings(
                enabled = enabled,
                preset = EqualizerPreset.matching(mapped) ?: EqualizerPreset.CUSTOM,
                gainsDb = mapped,
            )
        }
    }
}

/** A preset the user saved themselves: a name, the 20 gains and the preamp. */
data class UserEqPreset(
    val name: String,
    val gainsDb: List<Float>,
    val preampDb: Float = 0f,
) {
    init {
        require(gainsDb.size == EqualizerSettings.BANDS_HZ.size) { "one gain per band" }
    }

    companion object {
        const val MAX_PRESETS = 32
        const val MAX_NAME_LENGTH = 64

        /** A clean name, or null when nothing usable remains. */
        fun sanitizeName(raw: String): String? =
            raw.trim().replace(Regex("\\s+"), " ")
                .take(MAX_NAME_LENGTH)
                .takeIf { it.isNotEmpty() }
    }
}

/**
 * W7 preset-manager list operations (audit §3-11): pure, so rename/delete
 * rules are unit-tested. Names are unique case-insensitively; a rename that
 * collides or is blank is refused (null), never silently merged.
 */
object UserPresetManager {

    fun create(
        presets: List<UserEqPreset>,
        preset: UserEqPreset,
    ): List<UserEqPreset> =
        (presets.filterNot { it.name.equals(preset.name, ignoreCase = true) } + preset)
            .takeLast(UserEqPreset.MAX_PRESETS)

    fun rename(
        presets: List<UserEqPreset>,
        oldName: String,
        rawNewName: String,
    ): List<UserEqPreset>? {
        val newName = UserEqPreset.sanitizeName(rawNewName) ?: return null
        if (presets.none { it.name == oldName }) return null
        if (presets.any {
                it.name != oldName && it.name.equals(newName, ignoreCase = true)
            }
        ) {
            return null
        }
        return presets.map { if (it.name == oldName) it.copy(name = newName) else it }
    }

    fun delete(presets: List<UserEqPreset>, name: String): List<UserEqPreset> =
        presets.filterNot { it.name == name }
}

enum class EqualizerPreset(val gainsDb: List<Float>) {
    FLAT(List(20) { 0f }),
    BASS(listOf(7f, 7f, 6f, 6f, 5f, 4f, 3f, 2f, 1f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)),
    BASS_CUT(listOf(-7f, -7f, -6f, -6f, -5f, -4f, -3f, -2f, -1f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)),
    TREBLE(listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 1f, 1f, 2f, 3f, 4f, 5f, 6f, 6f, 7f, 7f)),
    VOCAL(listOf(-4f, -3f, -3f, -2f, -2f, -1f, 0f, 1f, 2f, 3f, 4f, 4f, 3f, 2f, 1f, 0f, 0f, -1f, -1f, -2f)),
    ROCK(listOf(6f, 6f, 5f, 4f, 3f, 2f, 1f, 0f, -1f, -1f, 0f, 1f, 2f, 3f, 4f, 5f, 5f, 6f, 6f, 6f)),
    POP(listOf(-2f, -1f, 0f, 1f, 2f, 3f, 4f, 4f, 4f, 3f, 2f, 1f, 0f, -1f, -1f, -2f, -2f, -2f, -2f, -2f)),
    JAZZ(listOf(5f, 4f, 4f, 3f, 2f, 1f, 1f, 2f, 1f, 0f, -1f, -1f, 0f, 1f, 2f, 3f, 4f, 5f, 5f, 5f)),
    CLASSICAL(listOf(5f, 4f, 4f, 3f, 2f, 2f, 1f, 0f, -1f, -1f, -1f, 0f, 1f, 2f, 3f, 4f, 5f, 5f, 5f, 5f)),
    ELECTRONIC(listOf(7f, 7f, 6f, 4f, 2f, 1f, 0f, 0f, -1f, -2f, -1f, 0f, 1f, 2f, 3f, 4f, 5f, 6f, 6f, 6f)),
    ACOUSTIC(listOf(5f, 4f, 4f, 3f, 3f, 2f, 1f, 1f, 1f, 2f, 3f, 3f, 3f, 2f, 2f, 2f, 2f, 1f, 1f, 1f)),
    LOUDNESS(listOf(7f, 6f, 5f, 4f, 2f, 0f, -1f, -2f, -2f, -2f, -1f, 0f, 1f, 3f, 4f, 5f, 6f, 7f, 7f, 7f)),
    // Twelve more built-ins (24 total, the reference player parity): genre and use curves
    // on the same 20 bands, all distinct so matching() stays unambiguous.
    METAL(listOf(6f, 6f, 5f, 4f, 3f, 2f, 0f, -1f, -2f, -2f, -1f, 0f, 2f, 3f, 4f, 5f, 6f, 6f, 6f, 5f)),
    HIP_HOP(listOf(8f, 8f, 7f, 6f, 5f, 3f, 2f, 1f, 0f, -1f, -1f, 0f, 1f, 2f, 3f, 3f, 4f, 4f, 4f, 3f)),
    DANCE(listOf(7f, 7f, 6f, 5f, 3f, 2f, 1f, 0f, -1f, -1f, 0f, 1f, 2f, 3f, 4f, 5f, 5f, 6f, 6f, 5f)),
    BLUES(listOf(4f, 4f, 3f, 3f, 3f, 2f, 2f, 2f, 2f, 2f, 2f, 2f, 2f, 2f, 3f, 3f, 4f, 4f, 4f, 3f)),
    FOLK(listOf(3f, 3f, 2f, 2f, 2f, 1f, 1f, 2f, 2f, 3f, 3f, 3f, 3f, 2f, 2f, 1f, 1f, 0f, 0f, -1f)),
    COUNTRY(listOf(4f, 4f, 3f, 2f, 2f, 1f, 1f, 1f, 2f, 3f, 3f, 3f, 2f, 2f, 2f, 2f, 3f, 3f, 4f, 3f)),
    RNB(listOf(6f, 6f, 5f, 4f, 3f, 2f, 1f, 1f, 1f, 2f, 3f, 3f, 2f, 2f, 2f, 3f, 3f, 4f, 4f, 3f)),
    REGGAE(listOf(6f, 6f, 5f, 4f, 3f, 2f, 1f, 0f, 0f, 1f, 2f, 2f, 1f, 0f, 0f, 1f, 2f, 3f, 3f, 2f)),
    PIANO(listOf(2f, 2f, 2f, 1f, 1f, 1f, 1f, 1f, 2f, 2f, 3f, 3f, 3f, 3f, 3f, 2f, 2f, 2f, 1f, 1f)),
    SPEECH(listOf(-6f, -5f, -4f, -3f, -2f, -1f, 0f, 2f, 4f, 5f, 5f, 5f, 4f, 3f, 2f, 1f, 0f, -1f, -2f, -3f)),
    SOFT(listOf(3f, 3f, 2f, 2f, 1f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, -1f, -2f, -3f, -4f, -5f, -6f)),
    POWERFUL(listOf(8f, 7f, 6f, 5f, 4f, 3f, 2f, 1f, 0f, 0f, 0f, 1f, 2f, 3f, 4f, 5f, 6f, 7f, 7f, 6f)),
    CUSTOM(List(20) { 0f }),
    USER(List(20) { 0f }),
    ;

    companion object {
        /** The built-in preset with exactly these gains, if there is one. */
        fun matching(gains: List<Float>): EqualizerPreset? =
            entries.firstOrNull { it != CUSTOM && it != USER && it.gainsDb == gains }
    }
}
