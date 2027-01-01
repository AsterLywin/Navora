package io.github.asterlywin.navora.core.media

import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Recorded-shape Cover Art Archive fixtures; no live network. */
class CoverArtArchiveTest {

    private val mbid1 = "11111111-2222-3333-4444-555555555555"
    private val mbid2 = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"

    private val coverJson = """
        {"images":[
          {"id":1,"front":true,"back":false,"types":["Front"],
           "image":"https://coverartarchive.org/release/$mbid1/1.jpg",
           "thumbnails":{
             "250":"https://coverartarchive.org/release/$mbid1/1-250.jpg",
             "500":"https://coverartarchive.org/release/$mbid1/1-500.jpg"}},
          {"id":2,"front":false,"back":true,"types":["Back"],
           "image":"https://coverartarchive.org/release/$mbid1/2.jpg",
           "thumbnails":{"500":"https://coverartarchive.org/release/$mbid1/2-500.jpg"}},
          {"id":3,"front":true,"types":["Front"],
           "image":"http://coverartarchive.org/release/$mbid1/3.jpg",
           "thumbnails":{}},
          {"id":4,"front":true,"types":["Front"],
           "image":"https://evil.example.com/4.jpg","thumbnails":{}}
        ],"release":"https://musicbrainz.org/release/$mbid1"}
    """.trimIndent()

    private fun recording(score: Int, vararg releases: MusicBrainzRelease) =
        MusicBrainzRecording("Song", "Artist", score, null, releases.toList())

    @Test
    fun `parses front covers only with https archive urls`() {
        val found = CoverArtArchive.parseCoverArt(coverJson, "Album", 2021, 100)!!
        assertEquals(1, found.size)
        assertEquals("Album", found[0].releaseTitle)
        assertEquals(2021, found[0].releaseYear)
        assertTrue(found[0].thumbnailUrl.endsWith("1-500.jpg"))
        assertTrue(found[0].imageUrl.endsWith("/1.jpg"))
    }

    @Test
    fun `malformed json is null and empty images is empty`() {
        assertNull(CoverArtArchive.parseCoverArt("not json", "A", null, 1))
        assertEquals(
            emptyList<CoverCandidate>(),
            CoverArtArchive.parseCoverArt("""{"images":[]}""", "A", null, 1),
        )
    }

    @Test
    fun `probes best recording earliest release first deduped`() {
        val recordings = listOf(
            recording(
                90,
                MusicBrainzRelease("Later", mbid2, year = 2024),
            ),
            recording(
                100,
                MusicBrainzRelease("Remaster", mbid2, year = 2024),
                MusicBrainzRelease("Original", mbid1, year = 2021),
                MusicBrainzRelease("NoId", null, year = 2020),
            ),
        )
        val probes = CoverArtArchive.releasesToProbe(recordings)
        assertEquals(listOf(mbid1, mbid2), probes.map { it.second.mbid })
    }

    @Test
    fun `search skips releases without art`() = runBlocking {
        val client = CoverArtClient(
            appVersion = "test",
            jsonFetcher = { url, _ ->
                if (url.endsWith(mbid1)) {
                    throw CoverArtHttpException(404)
                }
                coverJson
            },
        )
        val result = client.search(
            listOf(
                recording(
                    100,
                    MusicBrainzRelease("Original", mbid1, year = 2021),
                    MusicBrainzRelease("Remaster", mbid2, year = 2024),
                ),
            ),
        )
        assertTrue(result is CoverSearchResult.Found)
        assertEquals(
            1,
            (result as CoverSearchResult.Found).candidates.size,
        )
    }

    @Test
    fun `search reports offline and no cover distinctly`() = runBlocking {
        val recordings = listOf(
            recording(100, MusicBrainzRelease("Original", mbid1)),
        )
        val offline = CoverArtClient(
            appVersion = "test",
            jsonFetcher = { _, _ -> throw IOException("no route") },
        )
        assertEquals(CoverSearchResult.Offline, offline.search(recordings))
        val noArt = CoverArtClient(
            appVersion = "test",
            jsonFetcher = { _, _ -> throw CoverArtHttpException(404) },
        )
        assertEquals(CoverSearchResult.NoCover, noArt.search(recordings))
    }

    @Test
    fun `download sniffs mime and rejects non images and oversize`() =
        runBlocking {
            val candidate = CoverCandidate(
                "Album", 2021, 100,
                "https://coverartarchive.org/release/$mbid1/1-500.jpg",
                "https://coverartarchive.org/release/$mbid1/1.jpg",
            )
            val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 1)
            val ok = CoverArtClient(
                appVersion = "test",
                bytesFetcher = { _, _, _ -> jpeg },
            )
            assertEquals("image/jpeg", ok.downloadCover(candidate)?.second)

            val html = CoverArtClient(
                appVersion = "test",
                bytesFetcher = { _, _, _ -> "<html>".toByteArray() },
            )
            assertNull(html.downloadCover(candidate))

            val huge = CoverArtClient(
                appVersion = "test",
                bytesFetcher = { _, _, max ->
                    ByteArray(max + 1).also {
                        it[0] = 0xFF.toByte(); it[1] = 0xD8.toByte()
                        it[2] = 0xFF.toByte()
                    }
                },
            )
            assertNull(huge.downloadCover(candidate))
        }

    @Test
    fun `musicbrainz parse keeps valid release mbid only`() {
        val json = """
            {"recordings":[{"score":100,"title":"Song",
             "artist-credit":[{"name":"Artist"}],
             "releases":[
               {"id":"$mbid1","title":"Album"},
               {"id":"not-a-mbid","title":"Other"}]}]}
        """.trimIndent()
        val recordings = MusicBrainz.parseSearchResponse(json)!!
        assertEquals(mbid1, recordings[0].releases[0].mbid)
        assertNull(recordings[0].releases[1].mbid)
    }
}
