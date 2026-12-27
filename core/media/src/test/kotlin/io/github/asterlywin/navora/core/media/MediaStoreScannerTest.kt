package io.github.asterlywin.navora.core.media

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The permission-grant crash path: MediaStore rows as a real phone can return
 * them — nulls, negatives, duplicates, and an OEM provider that rejects the
 * optional genre/album_artist columns. None of it may kill the scan.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31]) // Android 12, Aster's Redmi 9
class MediaStoreScannerTest {

    private lateinit var context: Context
    private lateinit var provider: FakeMediaProvider

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        provider = org.robolectric.Robolectric.buildContentProvider(FakeMediaProvider::class.java)
            .create(MediaStore.AUTHORITY).get()
    }

    private fun row(
        id: Any?,
        title: Any?,
        artist: Any? = "Artist",
        album: Any? = "Album",
        duration: Any? = 180_000L,
        track: Any? = 1001,
        relativePath: Any? = "Music/",
        displayName: Any? = "song-$id.mp3",
        dateModified: Any? = 1_700_100_000L,
    ): Array<Any?> = arrayOf(
        id, title, artist, album, 7L, 2020, duration, track,
        relativePath, 1_700_000_000L, 5_000_000L, "audio/mpeg",
        displayName, dateModified,
    )

    @Test
    fun `hostile rows are skipped or sanitized, good rows survive`() = runBlocking {
        provider.rows = listOf(
            row(1L, "Good Song"),
            row(2L, null, artist = null, album = null, duration = -5L, track = -3),
            row(1L, "Duplicate Id"),
            row(0L, "Zero Id"),
            row(-9L, "Negative Id"),
            row(3L, "  ", artist = "<unknown>"),
            row(4L, "آهنگ فارسی", artist = "خواننده"),
        )
        val tracks = MediaStoreScanner(context.contentResolver).scan(readReplayGain = false)
        assertEquals(listOf(1L, 2L, 3L, 4L), tracks.map { it.id })
        val second = tracks[1]
        assertEquals("<unknown>", second.title)
        assertEquals("", second.artist)
        assertEquals(0L, second.durationMs)
        assertEquals(0, second.trackNumber)
        assertEquals("Music", tracks[0].folderPath)
        assertEquals(1, tracks[0].discNumber)
        assertEquals(1, tracks[0].trackNumber)
    }

    @Test
    fun `provider rejecting optional columns falls back to core projection`() = runBlocking {
        provider.rejectOptionalColumns = true
        provider.rows = listOf(row(1L, "Good Song"), row(2L, "Second"))
        val tracks = MediaStoreScanner(context.contentResolver).scan(readReplayGain = false)
        assertEquals(listOf(1L, 2L), tracks.map { it.id })
        assertTrue(provider.queries >= 2)
    }

    @Test
    fun `display name and modified date land on the track`() = runBlocking {
        provider.rows = listOf(
            row(1L, "Good Song", displayName = "good-song.mp3"),
        )
        val track = MediaStoreScanner(context.contentResolver)
            .scan(readReplayGain = false).single()
        assertEquals("good-song.mp3", track.fileName)
        assertEquals(1_700_100_000_000L, track.dateModifiedMs)
        assertEquals(1_700_000_000L, track.dateAddedSec)
    }

    @Test
    fun `hidden folders and files drop only when setting is off`() =
        runBlocking {
            provider.rows = listOf(
                row(1L, "Visible"),
                row(2L, "In Hidden", relativePath = "Music/.secret/"),
                row(3L, "Dot File", displayName = ".hidden.mp3"),
            )
            val scanner = MediaStoreScanner(context.contentResolver)
            assertEquals(
                listOf(1L, 2L, 3L),
                scanner.scan(readReplayGain = false).map { it.id },
            )
            assertEquals(
                listOf(1L),
                scanner.scan(readReplayGain = false, showHiddenFolders = false)
                    .map { it.id },
            )
        }

    @Test
    fun `unchanged file reuses known replaygain without opening it`() =
        runBlocking {
            provider.rows = listOf(row(1L, "Good Song"), row(2L, "Changed"))
            // Fake provider cannot serve file bytes, so any probe yields
            // no tags: values on track 1 can only come from `known`.
            val known = mapOf(
                "content://media/external/audio/media/1" to KnownTrackFile(
                    sizeBytes = 5_000_000L,
                    dateModifiedMs = 1_700_100_000_000L,
                    replayGainTrackDb = -7.5f,
                    replayGainAlbumDb = -8.0f,
                    replayGainTrackPeak = 0.98f,
                ),
                // Same size, older mtime: file changed, must re-probe.
                "content://media/external/audio/media/2" to KnownTrackFile(
                    sizeBytes = 5_000_000L,
                    dateModifiedMs = 1_600_000_000_000L,
                    replayGainTrackDb = -3.0f,
                ),
            )
            val tracks = MediaStoreScanner(context.contentResolver)
                .scan(known = known)
            assertEquals(-7.5f, tracks[0].replayGainTrackDb)
            assertEquals(-8.0f, tracks[0].replayGainAlbumDb)
            assertEquals(0.98f, tracks[0].replayGainTrackPeak)
            assertEquals(null, tracks[1].replayGainTrackDb)
        }

    @Test
    fun `empty library scans to empty list`() = runBlocking {
        provider.rows = emptyList()
        val tracks = MediaStoreScanner(context.contentResolver).scan(readReplayGain = false)
        assertTrue(tracks.isEmpty())
    }

    /** Minimal MediaStore stand-in returning MatrixCursor rows. */
    class FakeMediaProvider : ContentProvider() {
        var rows: List<Array<Any?>> = emptyList()
        var rejectOptionalColumns = false
        var queries = 0

        override fun onCreate(): Boolean = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor {
            queries++
            val columns = projection?.toList().orEmpty()
            if (rejectOptionalColumns &&
                (MediaStore.Audio.Media.GENRE in columns ||
                    MediaStore.Audio.Media.ALBUM_ARTIST in columns)
            ) {
                throw IllegalArgumentException("Invalid column genre")
            }
            val cursor = MatrixCursor(columns.toTypedArray())
            // Rows are stored in CORE column order; map by column name.
            val coreOrder = listOf(
                MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM,
                MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.YEAR,
                MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.TRACK,
                MediaStore.Audio.Media.RELATIVE_PATH, MediaStore.Audio.Media.DATE_ADDED,
                MediaStore.Audio.Media.SIZE, MediaStore.Audio.Media.MIME_TYPE,
                MediaStore.Audio.Media.DISPLAY_NAME,
                MediaStore.Audio.Media.DATE_MODIFIED,
            )
            for (row in rows) {
                val byName = coreOrder.zip(row.toList()).toMap()
                cursor.addRow(columns.map { byName[it] }.toTypedArray())
            }
            return cursor
        }

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(
            uri: Uri,
            values: ContentValues?,
            selection: String?,
            selectionArgs: Array<out String>?,
        ): Int = 0
    }
}
