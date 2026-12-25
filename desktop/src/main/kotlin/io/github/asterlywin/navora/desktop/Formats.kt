package io.github.asterlywin.navora.desktop

import java.io.File

/**
 * The honest format boundary (phase 8, spec option A).
 *
 * Desktop playback is pure JVM: MP3 is decoded by JLayer (LGPL-2.1) and
 * WAV/AIFF/AU by Java Sound, both inside the JDK/JAR — no native engine, so
 * nothing here needs AVX or a GPU. Every other format is refused with a
 * typed, localized message instead of a fake attempt.
 *
 * Exotic formats (APE, DSD, WavPack, TTA, MPC, trackers) need a native
 * decoder on every platform; Navora declares them unsupported on Android
 * and desktop alike until Aster decides otherwise for a specific format.
 *
 * ALAC: verified 2026-12-25 — no ALAC decoder exists in Navora's code (the
 * spec's phase-1 claim was never implemented). On Android an ALAC file may
 * still play if the device ships a platform codec, but Navora does not
 * bundle or guarantee one; on desktop ALAC is unsupported.
 */
object Formats {

    /** Extensions the desktop engine can really decode. */
    val desktopPlayable: Set<String> = setOf("mp3", "wav", "wave", "aiff", "aif", "au", "snd")

    /** Common formats Android/Media3 plays but the pure-JVM desktop cannot. */
    val androidOnly: Set<String> =
        setOf("m4a", "m4b", "mp4", "aac", "ogg", "oga", "opus", "flac", "fla")

    /** Exotic formats unsupported everywhere without a native decoder. */
    val exoticUnsupported: Set<String> = setOf(
        "ape", "mac", // Monkey's Audio
        "dsf", "dff", "dsd", // DSD
        "wv", // WavPack
        "tta", // True Audio
        "mpc", "mp+", "mpp", // Musepack
        "mod", "s3m", "xm", "it", "mtm", "umx", "mo3", // trackers
    )

    /** ALAC is usually inside .m4a; a bare .alac file is never playable here. */
    val alacExtensions: Set<String> = setOf("alac")

    /** Everything the library scanner lists (playable or honestly refused). */
    val libraryExtensions: Set<String> =
        desktopPlayable + androidOnly + exoticUnsupported + alacExtensions

    fun extensionOf(file: File): String =
        file.name.substringAfterLast('.', "").lowercase()

    fun extensionOfName(name: String): String =
        name.substringAfterLast('.', "").lowercase().substringBefore('?')

    sealed interface Verdict {
        data object Playable : Verdict
        /** Known format, but this platform cannot decode it. [key] is a strings key. */
        data class Refused(val key: String, val extension: String) : Verdict
    }

    fun desktopVerdict(extension: String): Verdict {
        val ext = extension.lowercase()
        return when {
            ext in desktopPlayable -> Verdict.Playable
            ext in exoticUnsupported -> Verdict.Refused("format_exotic", ext)
            ext in alacExtensions -> Verdict.Refused("format_alac", ext)
            ext in androidOnly -> Verdict.Refused("format_desktop_unsupported", ext)
            else -> Verdict.Refused("format_unknown", ext)
        }
    }

    /** Android-side boundary keys, shared wording with the desktop strings. */
    fun androidBoundaryKey(extension: String): String? {
        val ext = extension.lowercase()
        return when {
            ext in exoticUnsupported -> "format_exotic"
            ext in alacExtensions -> "format_alac"
            else -> null
        }
    }
}
