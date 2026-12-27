package io.github.asterlywin.navora.core.media

import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Recorded-shape MusicBrainz fixtures; no live network in tests. */
class MusicBrainzTest {

    private val fixture = """
        {"created":"2026-12-27T00:00:00.000Z","count":2,"offset":0,
         "recordings":[
          {"id":"r1","score":100,"title":"Daramet",
           "artist-credit":[{"name":"Themoons","artist":{"name":"Themoons"}}],
           "tags":[{"count":2,"name":"pop"},{"count":5,"name":"persian pop"}],
           "releases":[
             {"id":"rel2","title":"Single (Remaster)","date":"2024-05-01",
              "artist-credit":[{"name":"Themoons"}],
              "media":[{"position":1,"track":[{"number":"3","position":3}]}]},
             {"id":"rel1","title":"Single","date":"2021-03-02",
              "artist-credit":[{"name":"Themoons"}],
              "media":[{"position":1,"track":[{"number":"1","position":1}]}]}
           ]},
          {"id":"r2","score":97,"title":"Daramet (Live)",
           "artist-credit":[{"name":"Themoons"}],
           "releases":[
             {"id":"rel3","title":"Live in Tehran","date":"2023-01-01",
              "media":[{"position":2,"track":[{"number":"7"}]}]}
           ]}
         ]}
    """.trimIndent()

    @Test
    fun `parses recorded response with releases and tags`() {
        val recordings = MusicBrainz.parseSearchResponse(fixture)!!
        assertEquals(2, recordings.size)
        assertEquals(100, recordings[0].score)
        assertEquals("Themoons", recordings[0].artist)
        assertEquals("persian pop", recordings[0].genre)
        assertEquals(2, recordings[0].releases.size)
        assertEquals(2021, recordings[0].releases[1].year)
        assertEquals(1, recordings[0].releases[1].trackNumber)
    }

    @Test
    fun `suggestions only for empty fields from earliest release`() {
        val recordings = MusicBrainz.parseSearchResponse(fixture)!!
        val suggestions = MusicBrainz.suggestions(
            setOf(TagField.ALBUM, TagField.YEAR, TagField.GENRE),
            recordings,
        )
        assertEquals(
            listOf(TagField.ALBUM, TagField.GENRE, TagField.YEAR),
            suggestions.map { it.field },
        )
        // Earliest dated release wins over the remaster.
        assertEquals("Single", suggestions[0].value)
        assertEquals("2021", suggestions[2].value)
        assertEquals(100, suggestions[0].score)
        // Filled fields are never suggested.
        val none = MusicBrainz.suggestions(emptySet(), recordings)
        assertTrue(none.isEmpty())
    }

    @Test
    fun `accept writes only chosen fields and never overwrites`() {
        val recordings = MusicBrainz.parseSearchResponse(fixture)!!
        val suggestions = MusicBrainz.suggestions(
            TagField.entries.toSet(), recordings,
        )
        val current = mapOf(
            TagField.ALBUM to "",
            TagField.YEAR to "1999",
            TagField.GENRE to "",
        )
        val accepted = suggestions.filter {
            it.field == TagField.ALBUM || it.field == TagField.YEAR
        }
        val updated = MusicBrainz.applyAccepted(current, accepted)
        assertEquals("Single", updated[TagField.ALBUM])
        // Year was filled meanwhile: not overwritten.
        assertEquals("1999", updated[TagField.YEAR])
        // Genre not accepted: untouched.
        assertEquals("", updated[TagField.GENRE])
    }

    @Test
    fun `ambiguous albums surface as alternatives`() {
        val recordings = MusicBrainz.parseSearchResponse(fixture)!!
        val alternatives = MusicBrainz.alternativeAlbums(recordings)
        val titles = alternatives.map { it.value }
        assertTrue("Single (Remaster)" in titles)
        // Near-tied recording (97 vs 100) contributes its album.
        assertTrue("Live in Tehran" in titles)
        assertTrue("Single" !in titles)
    }

    @Test
    fun `no match and malformed responses`() {
        assertEquals(
            emptyList<MusicBrainzRecording>(),
            MusicBrainz.parseSearchResponse("""{"recordings":[]}"""),
        )
        assertNull(MusicBrainz.parseSearchResponse("not json"))
        assertNull(MusicBrainz.parseSearchResponse("""{"count":0}"""))
    }

    @Test
    fun `query escapes lucene and keeps persian names`() {
        val url = MusicBrainz.searchUrl("دارمت", "ماه‌ها")
        assertTrue(url.startsWith("https://musicbrainz.org/ws/2/recording/"))
        val decoded = java.net.URLDecoder.decode(url, "UTF-8")
        assertTrue(decoded.contains("recording:\"دارمت\""))
        assertTrue(decoded.contains("artist:\"ماه‌ها\""))
        val tricky = java.net.URLDecoder.decode(
            MusicBrainz.searchUrl("a \"quoted\" +song", "x"), "UTF-8",
        )
        assertTrue(tricky.contains("\\\"quoted\\\""))
        assertTrue(tricky.contains("\\+song"))
    }

    @Test
    fun `client paces requests and identifies itself`() = runBlocking {
        MusicBrainzClient.resetPacingForTest()
        var now = 10_000L
        val sleeps = mutableListOf<Long>()
        val agents = mutableListOf<String>()
        val client = MusicBrainzClient(
            appVersion = "0.7.0",
            fetcher = { _, agent -> agents += agent; fixture },
            clockMs = { now },
            sleeper = { ms -> sleeps += ms; now += ms },
        )
        val first = client.search("Daramet", "Themoons")
        assertTrue(first is MusicBrainzResult.Found)
        // Second search 200ms later must wait out the 1 req/s limit.
        now += 200
        client.search("Daramet", "Themoons")
        assertEquals(listOf(900L), sleeps)
        assertTrue(agents.all { it.startsWith("Navora/0.7.0") })
    }

    @Test
    fun `client maps offline and rate limit failures`() = runBlocking {
        MusicBrainzClient.resetPacingForTest()
        val offline = MusicBrainzClient(
            appVersion = "0.7.0",
            fetcher = { _, _ -> throw IOException("no route") },
        )
        assertEquals(
            MusicBrainzResult.Offline,
            offline.search("Daramet", "Themoons"),
        )
        val limited = MusicBrainzClient(
            appVersion = "0.7.0",
            fetcher = { _, _ -> throw MusicBrainzHttpException(503) },
        )
        assertEquals(
            MusicBrainzResult.RateLimited,
            limited.search("Daramet", "Themoons"),
        )
        // Blank title/artist never hits the network.
        assertEquals(MusicBrainzResult.NoMatch, offline.search("", "x"))
    }
}
