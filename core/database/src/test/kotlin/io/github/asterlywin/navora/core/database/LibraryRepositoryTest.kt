package io.github.asterlywin.navora.core.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.asterlywin.navora.core.model.Track
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LibraryRepositoryTest {

    private lateinit var db: NavoraDatabase
    private lateinit var repository: LibraryRepository

    private fun track(id: Long, title: String, artist: String = "Artist") = Track(
        id = id,
        title = title,
        artist = artist,
        album = "Album",
        albumArtist = artist,
        durationMs = 200_000,
        uri = "content://media/external/audio/media/$id",
        folderPath = "Music",
    )

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, NavoraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = LibraryRepository(db)
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun `scan then library and fts search`() = runBlocking {
        repository.applyScan(
            listOf(
                track(1, "Love Song", "Singer One"),
                track(2, "Night Drive", "Singer Two"),
                track(3, "آهنگ فارسی", "خواننده"),
            ),
        )
        assertEquals(3, repository.observeTracks().first().size)

        val byTitle = repository.search("love").first()
        assertEquals(listOf(1L), byTitle.map { it.id })

        val byArtist = repository.search("singer two").first()
        assertEquals(listOf(2L), byArtist.map { it.id })

        val persian = repository.search("فارسی").first()
        assertEquals(listOf(3L), persian.map { it.id })
    }

    @Test
    fun `rescan keeps favorites and drops missing tracks`() = runBlocking {
        repository.applyScan(listOf(track(1, "One"), track(2, "Two")))
        repository.setFavorite(1, true)

        repository.applyScan(listOf(track(1, "One (Remaster)")))
        val tracks = repository.observeTracks().first()
        assertEquals(1, tracks.size)
        assertEquals("One (Remaster)", tracks[0].title)
        assertTrue(tracks[0].isFavorite)
        assertEquals(1, repository.observeFavorites().first().size)
    }

    @Test
    fun `playlist lifecycle`() = runBlocking {
        repository.applyScan(listOf(track(1, "One"), track(2, "Two"), track(3, "Three")))
        val playlistId = repository.createPlaylist("Mix")
        repository.setPlaylistTracks(playlistId, listOf(3, 1))
        repository.addToPlaylist(playlistId, listOf(2))

        val playlists = repository.observePlaylists().first()
        assertEquals(1, playlists.size)
        assertEquals(3, playlists[0].trackCount)
        assertEquals(
            listOf(3L, 1L, 2L),
            repository.observePlaylistTracks(playlistId).first().map { it.id },
        )

        repository.renamePlaylist(playlistId, "Mix 2")
        assertEquals("Mix 2", repository.observePlaylists().first()[0].name)

        repository.deletePlaylist(playlistId)
        assertTrue(repository.observePlaylists().first().isEmpty())
    }

    @Test
    fun `queue persists and restores with shuffle order`() = runBlocking {
        val tracks = listOf(track(1, "One"), track(2, "Two"), track(3, "Three"))
        repository.applyScan(tracks)
        val shuffled = listOf(tracks[1], tracks[2], tracks[0])
        repository.saveQueue(
            tracks = shuffled,
            originalTracks = tracks,
            currentIndex = 1,
            positionMs = 42_000,
            shuffle = true,
            repeat = "ALL",
        )

        val restored = repository.loadQueue()!!
        assertEquals(listOf(2L, 3L, 1L), restored.tracks.map { it.id })
        assertEquals(listOf(1L, 2L, 3L), restored.originalTracks.map { it.id })
        assertEquals(1, restored.currentIndex)
        assertEquals(42_000L, restored.positionMs)
        assertTrue(restored.shuffle)
        assertEquals("ALL", restored.repeat)

        repository.clearQueue()
        assertEquals(null, repository.loadQueue())
    }

    @Test
    fun `fts query builder`() {
        assertEquals("\"love\"* \"song\"*", LibraryRepository.toFtsQuery("love song"))
        assertEquals("", LibraryRepository.toFtsQuery("   "))
    }


    @Test
    fun `large library rescan and queue restore stay under sqlite variable limit`() = runBlocking {
        // >999 tracks: the old NOT IN (:ids) delete threw "too many SQL
        // variables" on Android 12 and the scan silently failed.
        val many = (1L..2_500L).map { track(it, "Song $it") }
        repository.applyScan(many)
        assertEquals(2_500, repository.observeTracks().first().size)
        // Rescan with half missing: chunked delete removes exactly those.
        repository.applyScan(many.take(1_200))
        assertEquals(1_200, repository.observeTracks().first().size)
        // A queue larger than the variable limit restores too.
        val queue = many.take(1_500)
        repository.applyScan(many)
        repository.saveQueue(queue, queue, 10, 0L, false, "OFF")
        assertEquals(1_500, repository.loadQueue()?.tracks?.size)
    }

    @Test
    fun `duplicate ids and nan replaygain in one scan do not crash`() = runBlocking {
        val bad = track(1, "Song").copy(
            replayGainTrackDb = Float.NaN,
            replayGainTrackPeak = Float.POSITIVE_INFINITY,
            durationMs = -100,
        )
        repository.applyScan(listOf(bad, bad.copy(title = "Copy"), track(2, "Other")))
        val tracks = repository.observeTracks().first()
        assertEquals(2, tracks.size)
        val first = tracks.first { it.id == 1L }
        assertEquals(null, first.replayGainTrackDb)
        assertEquals(null, first.replayGainTrackPeak)
        assertEquals(0L, first.durationMs)
    }

    @Test
    fun `punctuation-only search does not throw malformed fts`() = runBlocking {
        repository.applyScan(listOf(track(1, "Love Song")))
        for (q in listOf("!!!", "*", "\"", "(", "love !!!", "- - -", "\\", "NEAR(")) {
            repository.search(q).first() // must not throw
        }
        assertEquals("", LibraryRepository.toFtsQuery("!!! ***"))
        assertEquals(1, repository.search("love !!!").first().size)
    }

}
