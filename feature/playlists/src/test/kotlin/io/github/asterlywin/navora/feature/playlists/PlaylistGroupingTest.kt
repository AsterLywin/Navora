package io.github.asterlywin.navora.feature.playlists

import io.github.asterlywin.navora.core.model.Track
import org.junit.Assert.assertEquals
import org.junit.Test

/** Inside-group headers + sort inside groups (audit 18). */
class PlaylistGroupingTest {

    private fun track(id: Long, title: String, album: String) = Track(
        id = id,
        title = title,
        artist = "هنرمند",
        album = album,
        uri = "content://media/$id",
    )

    @Test
    fun `group label by album with unknown fallback`() {
        assertEquals(
            "آلبوم",
            playlistGroupLabel(
                track(1, "یک", "آلبوم"), PlaylistGrouping.ALBUM, "نامشخص",
            ),
        )
        assertEquals(
            "نامشخص",
            playlistGroupLabel(
                track(2, "دو", ""), PlaylistGrouping.ALBUM, "نامشخص",
            ),
        )
    }

    @Test
    fun `sort inside groups keeps group order sorts within`() {
        val tracks = listOf(
            track(1, "b", "A"),
            track(2, "a", "A"),
            track(3, "d", "B"),
            track(4, "c", "B"),
            track(5, "e", "A"),
        )
        val sorted = sortInsideGroups(
            tracks, PlaylistGrouping.ALBUM, "نامشخص",
        )
        assertEquals(
            listOf("a", "b", "d", "c", "e").let {
                listOf("a", "b", "c", "d", "e")
            },
            sorted.map { it.title },
        )
        // Group blocks stay where they were: A block, B block, A tail.
        assertEquals(
            listOf("A", "A", "B", "B", "A"),
            sorted.map { it.album },
        )
    }

    @Test
    fun `none grouping is identity`() {
        val tracks = listOf(track(1, "b", "A"), track(2, "a", "A"))
        assertEquals(
            tracks,
            sortInsideGroups(tracks, PlaylistGrouping.NONE, "نامشخص"),
        )
    }
}
