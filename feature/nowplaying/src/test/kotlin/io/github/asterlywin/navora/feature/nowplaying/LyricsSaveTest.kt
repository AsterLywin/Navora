package io.github.asterlywin.navora.feature.nowplaying

import io.github.asterlywin.navora.core.lyrics.LrcParser
import io.github.asterlywin.navora.core.lyrics.OnlineLyricsCandidate
import io.github.asterlywin.navora.core.media.AudioTagFormat
import io.github.asterlywin.navora.core.media.AudioTags
import io.github.asterlywin.navora.core.media.SidecarWriteOutcome
import io.github.asterlywin.navora.core.media.TagEditOutcome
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
}
