package io.github.asterlywin.navora.feature.nowplaying

import io.github.asterlywin.navora.core.lyrics.LrcParser
import io.github.asterlywin.navora.core.lyrics.OnlineLyricsCandidate
import io.github.asterlywin.navora.core.media.AudioTagFormat
import io.github.asterlywin.navora.core.media.AudioTags
import io.github.asterlywin.navora.core.media.SidecarWriteOutcome
import io.github.asterlywin.navora.core.media.TagEditOutcome
import io.github.asterlywin.navora.core.model.Bookmark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsSaveTest {

    private fun candidate(synced: String?, plain: String?) = OnlineLyricsCandidate(
        id = 1L,
        trackName = "Song",
        artistName = "Artist",
        albumName = "Album",
        durationSec = 200.0,
        instrumental = false,
        plainLyrics = plain,
        syncedLyrics = synced,
    )

    @Test
    fun `online lyrics save their original raw text`() {
        val synced = "[00:10.00]خط یک\n[00:20.00]خط دو"
        val doc = LrcParser.parse(synced)
        assertEquals(
            synced,
            lyricsTextForSave(doc, candidate(synced = synced, plain = "خط یک\nخط دو")),
        )
        val plainDoc = LrcParser.parse("متن ساده")
        assertEquals(
            "متن ساده",
            lyricsTextForSave(plainDoc, candidate(synced = null, plain = "متن ساده")),
        )
    }

    @Test
    fun `local synced lyrics rebuild lrc with word tags`() {
        val doc = LrcParser.parse(
            "[00:10.10]<00:10.10>خط <00:10.60>اول\n[00:20.505]second\nplain tail",
        )
        assertEquals(
            "[00:10.10]<00:10.10>خط <00:10.60>اول\n[00:20.505]second\nplain tail",
            lyricsTextForSave(doc, null),
        )
    }

    @Test
    fun `translation embed text inherits original timestamps`() {
        val doc = LrcParser.parse("[00:10.00]one\n[00:20.50]two")
        assertEquals(
            "[00:10.00]یک\n[00:20.50]دو",
            translationTextForEmbed(doc, listOf("یک", "دو"), "یک\nدو"),
        )
        val plainDoc = LrcParser.parse("one\ntwo")
        assertEquals(
            "یک\nدو",
            translationTextForEmbed(plainDoc, listOf("یک", "دو"), "یک\nدو"),
        )
        assertEquals(
            "یک\nدو",
            plainTranslationText("[00:10.00]یک\n[00:20.50]دو"),
        )
    }

    @Test
    fun `local plain lyrics save as plain text`() {
        val doc = LrcParser.parse("خط یک\nخط دو")
        assertFalse(doc.isSynced)
        assertEquals("خط یک\nخط دو", lyricsTextForSave(doc, null))
    }

    @Test
    fun `embed feedback is honest per outcome`() {
        assertFalse(embedFeedback(TagEditOutcome.Success(AudioTags())).isError)
        val unsupported = embedFeedback(
            TagEditOutcome.Unsupported(AudioTagFormat.OGG_OPUS),
        )
        assertTrue(unsupported.isError)
        assertEquals("OGG Opus", unsupported.argument)
        assertEquals(
            "MP4/M4A",
            embedFeedback(TagEditOutcome.Unsupported(AudioTagFormat.MP4)).argument,
        )
        assertTrue(embedFeedback(TagEditOutcome.ReadOnly).isError)
        assertTrue(embedFeedback(TagEditOutcome.Failed("x")).isError)
    }

    @Test
    fun `sidecar feedback names the saved file`() {
        val done = sidecarFeedback(
            SidecarWriteOutcome.Success("song.lrc", "content://tree/song.lrc"),
        )
        assertFalse(done.isError)
        assertEquals("song.lrc", done.argument)
        assertTrue(sidecarFeedback(SidecarWriteOutcome.NotWritable).isError)
    }

    @Test
    fun `bookmark icon fills only for user bookmarks of this track`() {
        val user = Bookmark(id = 1L, trackId = 7L, positionMs = 59_000L)
        val auto = Bookmark(id = 2L, trackId = 7L, positionMs = 10_000L, isAuto = true)
        val other = Bookmark(id = 3L, trackId = 8L, positionMs = 5_000L)
        assertFalse(hasUserBookmark(emptyList(), 7L))
        assertFalse(hasUserBookmark(listOf(auto), 7L))
        assertFalse(hasUserBookmark(listOf(other), 7L))
        // After adding one (tap), the icon fills.
        assertTrue(hasUserBookmark(listOf(auto, user), 7L))
        // After deleting the last user bookmark, it outlines again.
        assertFalse(hasUserBookmark(listOf(auto), 7L))
    }

    @Test
    fun `consent denied embed feedback is the honest message`() {
        val feedback = embedFeedback(TagEditOutcome.ConsentDenied)
        assertEquals(R.string.lyrics_embed_consent_denied, feedback.messageRes)
        assertTrue(feedback.isError)
    }
}
