package io.github.asterlywin.navora.core.dspmath

/**
 * Equalizer settings: one gain per band. Phase 1 ships the 10-band layout proven by Podium
 * (GPL-3.0, credited in NOTICE); phase 3 widens it to AIMP's 20 bands.
 */
data class EqualizerSettings(
    val enabled: Boolean = false,
    val preset: EqualizerPreset = EqualizerPreset.FLAT,
    val gainsDb: List<Float> = EqualizerPreset.FLAT.gainsDb,
) {
    init {
        require(gainsDb.size == BANDS_HZ.size) { "one gain per band" }
    }

    /** Whether it changes the sound at all. */
    val isAudible: Boolean get() = enabled && gainsDb.any { it != 0f }

    fun withPreset(preset: EqualizerPreset): EqualizerSettings =
        if (preset == EqualizerPreset.CUSTOM) copy(preset = preset)
        else copy(preset = preset, gainsDb = preset.gainsDb)

    /** One band moved by hand: the result is a custom curve unless it matches a preset. */
    fun withGain(band: Int, gainDb: Float): EqualizerSettings {
        if (band !in gainsDb.indices) return this
        val safe = if (gainDb.isFinite()) gainDb.coerceIn(-MAX_GAIN_DB, MAX_GAIN_DB) else 0f
        val gains = gainsDb.toMutableList().also { it[band] = safe }
        return copy(gainsDb = gains, preset = EqualizerPreset.matching(gains) ?: EqualizerPreset.CUSTOM)
    }

    companion object {
        val BANDS_HZ = listOf(31, 62, 125, 250, 500, 1_000, 2_000, 4_000, 8_000, 16_000)
        const val MAX_GAIN_DB = 12f
    }
}

enum class EqualizerPreset(val gainsDb: List<Float>) {
    FLAT(listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)),
    BASS(listOf(6f, 5f, 4f, 2f, 0f, 0f, 0f, 0f, 0f, 0f)),
    BASS_CUT(listOf(-6f, -5f, -4f, -2f, 0f, 0f, 0f, 0f, 0f, 0f)),
    TREBLE(listOf(0f, 0f, 0f, 0f, 0f, 1f, 2f, 4f, 5f, 6f)),
    VOCAL(listOf(-3f, -2f, -1f, 1f, 3f, 4f, 3f, 1f, 0f, -1f)),
    ROCK(listOf(5f, 4f, 2f, 0f, -1f, 0f, 2f, 4f, 5f, 5f)),
    POP(listOf(-1f, 0f, 2f, 4f, 4f, 2f, 0f, -1f, -1f, -2f)),
    JAZZ(listOf(4f, 3f, 1f, 2f, -1f, -1f, 0f, 1f, 3f, 4f)),
    CLASSICAL(listOf(4f, 3f, 2f, 1f, -1f, -1f, 0f, 2f, 3f, 4f)),
    ELECTRONIC(listOf(6f, 5f, 1f, 0f, -2f, 1f, 0f, 1f, 4f, 5f)),
    ACOUSTIC(listOf(4f, 3f, 1f, 1f, 2f, 2f, 3f, 3f, 2f, 1f)),
    LOUDNESS(listOf(6f, 4f, 0f, 0f, -2f, -1f, 0f, 4f, 6f, 6f)),
    CUSTOM(List(EqualizerSettings.BANDS_HZ.size) { 0f }),
    ;

    companion object {
        /** The preset with exactly these gains, if there is one. */
        fun matching(gains: List<Float>): EqualizerPreset? =
            entries.firstOrNull { it != CUSTOM && it.gainsDb == gains }
    }
}
