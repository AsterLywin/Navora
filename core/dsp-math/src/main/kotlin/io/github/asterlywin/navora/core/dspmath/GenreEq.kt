package io.github.asterlywin.navora.core.dspmath

/**
 * EQ auto-by-genre (audit 19): maps a free-form genre tag to a built-in
 * preset. Matching is substring-based on the normalized tag so compound
 * tags ("Progressive Rock", "Hip-Hop/Rap", "راک") land somewhere sane;
 * unknown or blank genres return null and the current preset stays.
 * Order matters: more specific names are checked before their parents
 * (e.g. "metal" before "rock", "hip hop" before "pop").
 */
object GenreEq {

    private val RULES: List<Pair<List<String>, EqualizerPreset>> = listOf(
        listOf("metal", "متال") to EqualizerPreset.METAL,
        listOf("hip hop", "hip-hop", "hiphop", "rap", "هیپ هاپ", "رپ") to
            EqualizerPreset.HIP_HOP,
        listOf("r&b", "rnb", "rhythm and blues", "soul", "آر اند بی") to
            EqualizerPreset.RNB,
        listOf("reggae", "رگه") to EqualizerPreset.REGGAE,
        listOf("blues", "بلوز") to EqualizerPreset.BLUES,
        listOf("jazz", "جاز") to EqualizerPreset.JAZZ,
        listOf("classical", "classic", "orchestra", "symphony", "کلاسیک") to
            EqualizerPreset.CLASSICAL,
        listOf("piano", "پیانو") to EqualizerPreset.PIANO,
        listOf("electronic", "edm", "techno", "trance", "house", "dubstep",
            "الکترونیک") to EqualizerPreset.ELECTRONIC,
        listOf("dance", "رقص") to EqualizerPreset.DANCE,
        listOf("country", "کانتری") to EqualizerPreset.COUNTRY,
        listOf("folk", "فولک", "محلی") to EqualizerPreset.FOLK,
        listOf("acoustic", "آکوستیک") to EqualizerPreset.ACOUSTIC,
        listOf("speech", "podcast", "audiobook", "spoken", "گفتار", "پادکست") to
            EqualizerPreset.SPEECH,
        listOf("rock", "راک") to EqualizerPreset.ROCK,
        listOf("pop", "پاپ") to EqualizerPreset.POP,
        listOf("vocal", "آواز") to EqualizerPreset.VOCAL,
    )

    /** The preset for [genre], or null when nothing matches. */
    fun presetFor(genre: String?): EqualizerPreset? {
        val normalized = genre?.trim()?.lowercase()?.take(200)
            ?.takeIf { it.isNotEmpty() } ?: return null
        for ((needles, preset) in RULES) {
            if (needles.any { it in normalized }) return preset
        }
        return null
    }
}
