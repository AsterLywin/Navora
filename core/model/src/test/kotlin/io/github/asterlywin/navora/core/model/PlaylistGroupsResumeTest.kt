package io.github.asterlywin.navora.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistGroupsResumeTest {

    private fun playlist(
        id: Long,
        name: String,
        group: String? = null,
        resumeTrackId: Long? = null,
        resumePositionMs: Long = 0L,
        resumeIndex: Int = -1,
    ) = Playlist(
        id = id,
        name = name,
        createdAtMs = id,
        groupName = group,
        resumeTrackId = resumeTrackId,
        resumePositionMs = resumePositionMs,
        resumeIndex = resumeIndex,
    )

    private fun track(id: Long, durationMs: Long = 200_000) = Track(
        id = id,
        title = "Song $id",
        artist = "Artist",
        album = "Album",
        durationMs = durationMs,
        uri = "content://media/external/audio/media/$id",
    )

    @Test
    fun `no groups means no sections`() {
        assertTrue(playlistSections(listOf(playlist(1, "A"), playlist(2, "B"))).isEmpty())
        assertTrue(playlistGroupNames(listOf(playlist(1, "A"))).isEmpty())
    }

    @Test
    fun `sections put named groups first and ungrouped last`() {
        val sections = playlistSections(
            listOf(
                playlist(1, "Loose"),
                playlist(2, "Rock 2", group = "Rock"),
                playlist(3, "Jazz 1", group = "Jazz"),
                playlist(4, "Rock 1", group = "Rock"),
                playlist(5, "Blank", group = "  "),
            ),
        )
        assertEquals(listOf("Jazz", "Rock", null), sections.map { it.groupName })
        // Caller order survives inside a section.
        assertEquals(listOf(2L, 4L), sections[1].playlists.map { it.id })
        assertEquals(listOf(1L, 5L), sections[2].playlists.map { it.id })
        assertEquals(listOf("Jazz", "Rock"), playlistGroupNames(
            listOf(playlist(2, "x", group = "Rock"), playlist(3, "y", group = "Jazz")),
        ))
    }

    @Test
    fun `resume lands on the saved occurrence`() {
        val tracks = listOf(track(1), track(2), track(1))
        val point = resolvePlaylistResume(
            playlist(9, "P", resumeTrackId = 1, resumePositionMs = 42_000, resumeIndex = 2),
            tracks,
        )
        assertEquals(PlaylistResumePoint(2, 42_000), point)
    }

    @Test
    fun `resume follows the track when the list moved`() {
        val tracks = listOf(track(3), track(1), track(2))
        val point = resolvePlaylistResume(
            playlist(9, "P", resumeTrackId = 2, resumePositionMs = 5_000, resumeIndex = 0),
            tracks,
        )
        assertEquals(PlaylistResumePoint(2, 5_000), point)
    }

    @Test
    fun `resume with the track gone falls back to the clamped index at zero`() {
        val tracks = listOf(track(1), track(2))
        val point = resolvePlaylistResume(
            playlist(9, "P", resumeTrackId = 99, resumePositionMs = 5_000, resumeIndex = 7),
            tracks,
        )
        assertEquals(PlaylistResumePoint(1, 0L), point)
    }

    @Test
    fun `resume past the end of the track restarts it`() {
        val tracks = listOf(track(1, durationMs = 60_000))
        val point = resolvePlaylistResume(
            playlist(9, "P", resumeTrackId = 1, resumePositionMs = 60_000, resumeIndex = 0),
            tracks,
        )
        assertEquals(PlaylistResumePoint(0, 0L), point)
    }

    @Test
    fun `no resume point resolves to null`() {
        assertNull(resolvePlaylistResume(playlist(9, "P"), listOf(track(1))))
        assertNull(
            resolvePlaylistResume(
                playlist(9, "P", resumeTrackId = 1, resumeIndex = 0),
                emptyList(),
            ),
        )
    }

    @Test
    fun `go-to targets use the library grouping keys`() {
        val song = track(1).copy(album = "Kind of Blue", albumArtist = "Miles Davis")
        assertEquals(
            GoToTarget.Album("Kind of Blue", "Miles Davis"),
            goToAlbumTarget(song),
        )
        assertEquals(GoToTarget.Artist("Artist"), goToArtistTarget(song))
        assertNull(goToAlbumTarget(song.copy(album = " ")))
        assertNull(goToArtistTarget(song.copy(artist = "", albumArtist = "")))
        // Album artist is the artist fallback, like the Artists tab.
        assertEquals(
            GoToTarget.Artist("Miles Davis"),
            goToArtistTarget(song.copy(artist = "")),
        )
    }
}
