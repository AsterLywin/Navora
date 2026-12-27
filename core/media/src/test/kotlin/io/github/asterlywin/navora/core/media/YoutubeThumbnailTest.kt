package io.github.asterlywin.navora.core.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YoutubeThumbnailTest {

    @Test
    fun `watch urls in comment text yield the video id`() {
        assertEquals(
            "s2OQJy531Aw",
            YoutubeThumbnail.videoIdIn(
                "https://www.youtube.com/watch?v=s2OQJy531Aw",
            ),
        )
        assertEquals(
            "s2OQJy531Aw",
            YoutubeThumbnail.videoIdIn(
                "ripped from https://music.youtube.com/watch?list=RD" +
                    "&v=s2OQJy531Aw enjoy",
            ),
        )
        assertEquals(
            "s2OQJy531Aw",
            YoutubeThumbnail.videoIdIn("https://youtu.be/s2OQJy531Aw?t=42"),
        )
        assertEquals(
            "s2OQJy531Aw",
            YoutubeThumbnail.videoIdIn(
                "https://www.youtube.com/shorts/s2OQJy531Aw",
            ),
        )
    }

    @Test
    fun `no youtube url means no fetch`() {
        assertNull(YoutubeThumbnail.videoIdIn(null))
        assertNull(YoutubeThumbnail.videoIdIn(""))
        assertNull(YoutubeThumbnail.videoIdIn("just a comment"))
        assertNull(
            YoutubeThumbnail.videoIdIn("https://example.com/watch?v=s2OQJy531Aw"),
        )
        assertNull(
            YoutubeThumbnail.videoIdIn("https://www.youtube.com/watch?v=short"),
        )
    }

    @Test
    fun `thumbnail urls prefer maxres then hq`() {
        assertEquals(
            listOf(
                "https://i.ytimg.com/vi/s2OQJy531Aw/maxresdefault.jpg",
                "https://i.ytimg.com/vi/s2OQJy531Aw/hqdefault.jpg",
            ),
            YoutubeThumbnail.thumbnailUrls("s2OQJy531Aw"),
        )
    }
}
