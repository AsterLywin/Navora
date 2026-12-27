package io.github.asterlywin.navora.feature.nowplaying

import androidx.annotation.StringRes
import io.github.asterlywin.navora.core.lyrics.LyricsDocument
import io.github.asterlywin.navora.core.lyrics.OnlineLyricsCandidate
import io.github.asterlywin.navora.core.media.AudioTagFormat
import io.github.asterlywin.navora.core.media.SidecarWriteOutcome
import io.github.asterlywin.navora.core.media.TagEditOutcome

/** Which save the user asked for: into the audio file, or a `.lrc` beside it. */
internal enum class LyricsSaveKind { EMBED, EMBED_TRANSLATION, SIDECAR }

/** A save waiting for the user's confirmation; nothing writes before it. */
internal data class PendingLyricsSave(
    val kind: LyricsSaveKind,
    val targetName: String,
    val lyricsText: String,
    val synced: Boolean,
)

/** One line of save feedback under the lyrics actions row. */
internal data class LyricsSaveFeedback(
    @StringRes val messageRes: Int,
    val argument: String? = null,
    val isError: Boolean = false,
)

/**
 * The raw lyrics text to save for the document on screen. Online lyrics
 * keep their original LRCLIB text; local lyrics are rebuilt from the
 * parsed document (synced lines back to LRC, word timing back to
 * enhanced-LRC tags, plain lines as plain text).
 */
internal fun lyricsTextForSave(
    document: LyricsDocument,
    onlineCandidate: OnlineLyricsCandidate?,
): String {
    if (onlineCandidate != null) {
        val raw = if (document.isSynced) {
            onlineCandidate.syncedLyrics
        } else {
            onlineCandidate.plainLyrics
        }
        if (!raw.isNullOrBlank()) return raw.trim()
    }
    if (!document.isSynced) return document.plainText.trim()
    val out = StringBuilder()
    for (line in document.lines) {
        val timeMs = line.timeMs
        if (timeMs == null) {
            if (line.text.isNotBlank()) out.append(line.text.trim()).append('\n')
            continue
        }
        out.append('[').append(formatSaveTimestamp(timeMs)).append(']')
        if (line.words.isNotEmpty()) {
            out.append(
                line.words.joinToString(" ") { word ->
                    "<" + formatSaveTimestamp(word.timeMs) + ">" + word.text
                },
            )
        } else {
            out.append(line.text.trim())
        }
        out.append('\n')
    }
    return out.toString().trim()
}

/** `[mm:ss.cc]`, or `[mm:ss.ccc]` when the millisecond value needs it. */
internal fun formatSaveTimestamp(timeMs: Long): String {
    val minutes = timeMs / 60_000
    val seconds = (timeMs % 60_000) / 1_000
    val fraction = if (timeMs % 10L == 0L) {
        ((timeMs % 1_000) / 10).toString().padStart(2, '0')
    } else {
        (timeMs % 1_000).toString().padStart(3, '0')
    }
    return minutes.toString().padStart(2, '0') + ":" +
        seconds.toString().padStart(2, '0') + "." + fraction
}

internal fun audioFormatLabel(format: AudioTagFormat): String = when (format) {
    AudioTagFormat.MP3_ID3 -> "MP3"
    AudioTagFormat.FLAC -> "FLAC"
    AudioTagFormat.OGG_VORBIS -> "OGG Vorbis"
    AudioTagFormat.OGG_OPUS -> "OGG Opus"
    AudioTagFormat.MP4 -> "MP4/M4A"
    AudioTagFormat.WAV -> "WAV"
    AudioTagFormat.AIFF -> "AIFF"
    AudioTagFormat.UNKNOWN -> "?"
}

/** Honest feedback for an embed attempt; unsupported formats say so. */
internal fun embedFeedback(outcome: TagEditOutcome): LyricsSaveFeedback = when (outcome) {
    is TagEditOutcome.Success -> LyricsSaveFeedback(R.string.lyrics_embed_done)
    is TagEditOutcome.Unsupported -> LyricsSaveFeedback(
        R.string.lyrics_embed_unsupported,
        argument = audioFormatLabel(outcome.format),
        isError = true,
    )
    TagEditOutcome.ReadOnly -> LyricsSaveFeedback(
        R.string.lyrics_embed_read_only, isError = true,
    )
    TagEditOutcome.TooLarge -> LyricsSaveFeedback(
        R.string.lyrics_embed_too_large, isError = true,
    )
    TagEditOutcome.PermissionLost -> LyricsSaveFeedback(
        R.string.lyrics_embed_permission, isError = true,
    )
    TagEditOutcome.ConsentDenied -> LyricsSaveFeedback(
        R.string.lyrics_embed_consent_denied, isError = true,
    )
    is TagEditOutcome.NeedsConsent -> LyricsSaveFeedback(
        R.string.lyrics_embed_consent_denied, isError = true,
    )
    is TagEditOutcome.Failed -> LyricsSaveFeedback(
        R.string.lyrics_embed_failed, isError = true,
    )
}

internal fun sidecarFeedback(outcome: SidecarWriteOutcome): LyricsSaveFeedback =
    when (outcome) {
        is SidecarWriteOutcome.Success -> LyricsSaveFeedback(
            R.string.lyrics_save_lrc_done, argument = outcome.fileName,
        )
        SidecarWriteOutcome.NotWritable -> LyricsSaveFeedback(
            R.string.lyrics_save_lrc_not_writable, isError = true,
        )
        is SidecarWriteOutcome.Failed -> LyricsSaveFeedback(
            R.string.lyrics_save_lrc_failed, isError = true,
        )
    }

/**
 * Translation text to embed: synced LRC rebuilt from the aligned
 * translation lines on the original timestamps when the document is
 * synced, else the plain translation text.
 */
internal fun translationTextForEmbed(
    document: LyricsDocument,
    alignedByIndex: List<String?>,
    plainText: String,
): String {
    if (!document.isSynced) return plainText.trim()
    val out = StringBuilder()
    document.lines.forEachIndexed { index, line ->
        val translated = alignedByIndex.getOrNull(index)?.trim()
        val timeMs = line.timeMs
        if (!translated.isNullOrEmpty() && timeMs != null) {
            out.append('[').append(formatSaveTimestamp(timeMs))
                .append(']').append(translated).append('\n')
        }
    }
    return out.toString().trim().ifEmpty { plainText.trim() }
}

/** Plain lines of an embedded translation (LRC stamps stripped). */
internal fun plainTranslationText(embedded: String): String =
    embedded.lineSequence()
        .map { it.replace(Regex("^\\[[0-9:.]+\\]"), "").trim() }
        .joinToString("\n")
        .trim()
