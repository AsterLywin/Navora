package io.github.asterlywin.navora.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MissingFilesMatchTest {

    private fun track(
        uri: String = "content://media/external/audio/media/7",
        title: String = "Blue Song",
        sizeBytes: Long = 5_000_000,
        durationMs: Long = 200_000,
        source: TrackSource = TrackSource.MEDIASTORE,
    ) = Track(
        id = 7,
        title = title,
        artist = "Singer",
        album = "Album",
        durationMs = durationMs,
        uri = uri,
        sizeBytes = sizeBytes,
        source = source,
    )

    private fun candidate(
        uri: String = "content://media/external/audio/media/99",
        displayName: String = "Blue Song.mp3",
        sizeBytes: Long = 5_000_000,
        durationMs: Long = 200_500,
        title: String? = "Blue Song",
    ) = RelinkCandidate(
        uri = uri,
        displayName = displayName,
        sizeBytes = sizeBytes,
        durationMs = durationMs,
        title = title,
    )

    @Test
    fun `name size and duration agree relinks`() {
        val match = matchMissingTrack(track(), listOf(candidate()))
        assertTrue(match is MissingMatch.Found)
        assertEquals(
            "content://media/external/audio/media/99",
            (match as MissingMatch.Found).candidate.uri,
        )
    }

    @Test
    fun `same name but different size is a different rip`() {
        val match = matchMissingTrack(
            track(),
            listOf(candidate(sizeBytes = 9_000_000)),
        )
        assertEquals(MissingMatch.None, match)
    }

    @Test
    fun `same name and size but different duration is rejected`() {
        val match = matchMissingTrack(
            track(),
            listOf(candidate(durationMs = 90_000)),
        )
        assertEquals(MissingMatch.None, match)
    }

    @Test
    fun `two equally good candidates are ambiguous never guessed`() {
        val match = matchMissingTrack(
            track(),
            listOf(
                candidate(uri = "content://media/external/audio/media/98"),
                candidate(uri = "content://media/external/audio/media/99"),
            ),
        )
        assertEquals(MissingMatch.Ambiguous(2), match)
    }

    @Test
    fun `the track itself is not a candidate`() {
        val match = matchMissingTrack(
            track(),
            listOf(candidate(uri = "content://media/external/audio/media/7")),
        )
        assertEquals(MissingMatch.None, match)
    }

    @Test
    fun `saf track matches by the file name inside its uri`() {
        val saf = track(
            uri = "content://com.android.externalstorage.documents/tree/" +
                "primary%3AMusic/document/primary%3AMusic%2FBlue%20Song.mp3",
            title = "A Tag Title That Differs",
            source = TrackSource.SAF,
        )
        assertEquals("Blue Song.mp3", trackUriFileName(saf))
        // SAF candidates know name + size, not duration.
        val match = matchMissingTrack(
            saf,
            listOf(candidate(durationMs = 0, title = null)),
        )
        assertTrue(match is MissingMatch.Found)
    }

    @Test
    fun `mediastore uri remembers no file name`() {
        assertNull(trackUriFileName(track()))
    }

    @Test
    fun `name alone never relinks a track that knows its size`() {
        val match = matchMissingTrack(
            track(),
            listOf(candidate(sizeBytes = 0, durationMs = 0, title = null)),
        )
        assertEquals(MissingMatch.None, match)
    }

    @Test
    fun `track knowing neither size nor duration relinks on a unique name`() {
        val bare = track(sizeBytes = 0, durationMs = 0)
        val match = matchMissingTrack(
            bare,
            listOf(candidate(sizeBytes = 0, durationMs = 0, title = null)),
        )
        assertTrue(match is MissingMatch.Found)
    }

    @Test
    fun `persian letter variants match`() {
        val persian = track(title = "آهنگ یگانه")
        val match = matchMissingTrack(
            persian,
            listOf(
                candidate(
                    displayName = "آهنگ يگانه.mp3",
                    title = "آهنگ يگانه",
                ),
            ),
        )
        assertTrue(match is MissingMatch.Found)
    }

    @Test
    fun `only local tracks are checked`() {
        assertTrue(isLocalTrack(track(source = TrackSource.MEDIASTORE)))
        assertTrue(isLocalTrack(track(source = TrackSource.SAF)))
        assertTrue(isLocalTrack(track(source = TrackSource.EXTERNAL)))
        assertTrue(!isLocalTrack(track(source = TrackSource.NETWORK)))
        assertTrue(!isLocalTrack(track(source = TrackSource.RADIO)))
    }
}
