package io.github.asterlywin.navora.sources.local

import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsProvider
import androidx.test.core.app.ApplicationProvider
import io.github.asterlywin.navora.core.model.TrackSource
import java.io.File
import java.io.FileNotFoundException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SAF data layer against a fake [DocumentsProvider]: a tree with a plain song
 * (+ .lrc), a cue-split album (+ album .lrc), a subfolder song (+ .txt), a
 * non-audio file and a broken zero-size audio file. Metadata probing of the
 * fake audio bytes must fail soft — tracks come from file names and the cue
 * sheet, never from a crash.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31]) // Android 12, Aster's Redmi 9
class SafLibraryTest {

    private lateinit var context: Context
    private lateinit var provider: FakeDocumentsProvider
    private lateinit var library: SafLibrary

    private val rootUri: String =
        DocumentsContract.buildTreeDocumentUri(FakeDocumentsProvider.AUTHORITY, "root").toString()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        // DocumentsProvider.attachInfo refuses a provider that is not exported
        // with URI grants — exactly how a real SAF provider is declared.
        val info = android.content.pm.ProviderInfo().apply {
            authority = FakeDocumentsProvider.AUTHORITY
            packageName = context.packageName
            name = FakeDocumentsProvider::class.java.name
            exported = true
            grantUriPermissions = true
            readPermission = "android.permission.MANAGE_DOCUMENTS"
            writePermission = "android.permission.MANAGE_DOCUMENTS"
        }
        provider = Robolectric.buildContentProvider(FakeDocumentsProvider::class.java)
            .create(info).get()
        library = SafLibrary(context)
    }

    @Test
    fun `children lists folders first then files by name`() = runBlocking {
        val children = library.children(rootUri).getOrThrow()
        assertEquals(
            listOf(
                "Sub", "album.cue", "album.flac", "album.lrc",
                "broken.mp3", "readme.pdf", "song.lrc", "song.mp3",
            ),
            children.map { it.name },
        )
        assertTrue(children.first().isDirectory)
        assertTrue(children.drop(1).none { it.isDirectory })
        val song = children.single { it.name == "song.mp3" }
        assertEquals("audio/mpeg", song.mimeType)
        assertEquals(1_700_000_000_000L, song.lastModifiedMs)
        assertTrue(song.uri.startsWith("content://${FakeDocumentsProvider.AUTHORITY}/tree/root/document/"))
    }

    @Test
    fun `children of a subfolder by its entry uri`() = runBlocking {
        val sub = library.children(rootUri).getOrThrow().single { it.name == "Sub" }
        val children = library.children(rootUri, sub.uri).getOrThrow()
        assertEquals(listOf("deep.flac", "deep.txt"), children.map { it.name })
    }

    @Test
    fun `scan builds tracks, splits the cue album and attaches lyrics`() = runBlocking {
        val result = library.scan(rootUri).getOrThrow()

        assertEquals(rootUri, result.rootUri)
        assertEquals(1, result.cueSheets)
        assertEquals(1, result.skipped) // readme.pdf only
        assertEquals(0, result.errors)
        // song, broken, two cue tracks (album.flac is not also one whole track), deep.
        assertEquals(5, result.tracks.size)
        assertTrue(result.tracks.none { it.title == "album" })

        val byTitle = result.tracks.associateBy { it.title }
        val song = byTitle.getValue("song")
        assertTrue(song.lyricsUri!!.endsWith("/songLrc"))
        assertEquals("", song.folderPath)
        assertEquals(1_700_000_000L, song.dateAddedSec)
        assertEquals("audio/mpeg", song.mimeType)
        assertNull(song.artworkUri)
        assertEquals(0L, song.cueStartMs)
        assertEquals(0L, song.cueEndMs)

        // Zero-size broken audio: still a track, named from the file.
        assertNotNull(byTitle["broken"])

        val first = byTitle.getValue("First")
        val second = byTitle.getValue("Second")
        assertEquals("Cue Artist", first.artist)
        assertEquals("Second Artist", second.artist)
        assertEquals("Cue Album", first.album)
        assertEquals("Cue Artist", first.albumArtist)
        assertEquals(2021, first.year)
        assertEquals("Rock", first.genre)
        assertEquals(1, first.trackNumber)
        assertEquals(2, second.trackNumber)
        assertEquals(0L, first.cueStartMs)
        assertEquals(90_000L, first.cueEndMs)
        assertEquals(90_000L, first.durationMs)
        assertEquals(90_000L, second.cueStartMs)
        // File duration unknown (fake bytes): the last cue track is open-ended.
        assertEquals(0L, second.cueEndMs)
        assertEquals(0L, second.durationMs)
        assertEquals(first.uri, second.uri)
        assertTrue(first.lyricsUri!!.endsWith("/albumLrc"))
        assertEquals(first.lyricsUri, second.lyricsUri)

        val deep = byTitle.getValue("deep")
        assertEquals("Sub", deep.folderPath)
        assertTrue(deep.lyricsUri!!.endsWith("/deepTxt"))

        for (track in result.tracks) {
            assertEquals(TrackSource.SAF, track.source)
            assertEquals(rootUri, track.sourceRoot)
            assertTrue("id must be negative: ${track.id}", track.id < 0)
        }
        assertEquals(result.tracks.size, result.tracks.map { it.id }.distinct().size)

        // Ids are stable across rescans of the same tree.
        val rescanned = library.scan(rootUri).getOrThrow()
        assertEquals(result.tracks.map { it.id }, rescanned.tracks.map { it.id })
    }

    @Test
    fun `unchanged file reuses known metadata without probing`() = runBlocking {
        val songUri = library.children(rootUri).getOrThrow()
            .single { it.name == "song.mp3" }.uri
        // Fake bytes carry no tags, so these values can only come from
        // the known map (size 2_048 + mtime match the fake node).
        val known = mapOf(
            songUri to io.github.asterlywin.navora.core.media.KnownTrackFile(
                sizeBytes = 2_048L,
                dateModifiedMs = 1_700_000_000_000L,
                title = "Known Title",
                artist = "Known Artist",
                albumArtist = "Known Album Artist",
                album = "Known Album",
                genre = "Jazz",
                year = 1999,
                trackNumber = 4,
                durationMs = 123_000L,
            ),
        )
        val reused = library.scan(rootUri, known = known).getOrThrow()
            .tracks.single { it.fileName == "song.mp3" }
        assertEquals("Known Title", reused.title)
        assertEquals("Known Artist", reused.artist)
        assertEquals("Known Album", reused.album)
        assertEquals(123_000L, reused.durationMs)
        assertEquals(4, reused.trackNumber)

        // Size changed since the stored row: probe again (fake bytes
        // yield no tags, so the title falls back to the file name).
        val changed = library.scan(
            rootUri,
            known = known.mapValues {
                it.value.copy(sizeBytes = it.value.sizeBytes + 1)
            },
        ).getOrThrow().tracks.single { it.fileName == "song.mp3" }
        assertEquals("song", changed.title)
        assertEquals(0L, changed.durationMs)
    }

    @Test
    fun `scan without subfolders stays at the root`() = runBlocking {
        val result = library.scan(rootUri, includeSubfolders = false).getOrThrow()
        assertEquals(4, result.tracks.size)
        assertTrue(result.tracks.none { it.title == "deep" })
        assertTrue(result.tracks.all { it.folderPath.isEmpty() })
    }

    @Test
    fun `scan picks up fla files by extension`() = runBlocking {
        // .fla is FLAC with the short extension; providers often report a
        // generic mime for it, so extension detection must catch it and
        // the track mime must be audio/flac for the player.
        provider.addFile("flaSong", "root", "short.fla", "application/octet-stream")
        val result = library.scan(rootUri).getOrThrow()
        val fla = result.tracks.single { it.title == "short" }
        assertEquals("audio/flac", fla.mimeType)
        assertEquals(6, result.tracks.size)
    }

    @Test
    fun `lost permission and malformed uris fail instead of crashing`() = runBlocking {
        provider.denyAccess = true
        assertTrue(library.children(rootUri).isFailure)
        assertTrue(library.scan(rootUri).isFailure)
        provider.denyAccess = false

        assertTrue(library.children("not a uri").isFailure)
        assertTrue(library.children("https://example.com/tree/root").isFailure)
        assertTrue(library.scan("").isFailure)
        assertTrue(library.scan("content://unknown.authority/tree/root").isFailure)
        assertTrue(library.children(rootUri, "content://other.authority/tree/root/document/sub").isFailure)
        assertTrue(library.readText("not a uri").isFailure)

        assertFalse(library.hasPersistedPermission(rootUri))
        assertFalse(library.hasPersistedPermission("not a uri"))
    }

    @Test
    fun `scan hidden off skips dot folders and dot files`() = runBlocking {
        provider.addFolder("hiddenDir", "root", ".secret")
        provider.addFile("hiddenSong", "hiddenDir", "hidden.mp3", "audio/mpeg")
        provider.addFile("dotSong", "root", ".dot.mp3", "audio/mpeg")

        val shown = library.scan(rootUri).getOrThrow()
        assertTrue(shown.tracks.any { it.title == "hidden" })
        assertTrue(shown.tracks.any { it.fileName == ".dot.mp3" })

        val hidden = library.scan(rootUri, showHiddenFolders = false)
            .getOrThrow()
        assertTrue(hidden.tracks.none { it.title == "hidden" })
        assertTrue(hidden.tracks.none { it.fileName == ".dot.mp3" })
        assertEquals(5, hidden.tracks.size)
    }

    @Test
    fun `scan fills sort fields and skip-short drops known-short cue`() =
        runBlocking {
            val result = library.scan(rootUri).getOrThrow()
            val song = result.tracks.single { it.title == "song" }
            assertEquals("song.mp3", song.fileName)
            assertEquals(1_700_000_000_000L, song.dateModifiedMs)

            // Cue "First" is a known 90s; a 120s threshold drops it while
            // unknown-duration tracks (fake bytes) are kept.
            val skipped = library.scan(
                rootUri,
                skipShortTracksSeconds = 120,
            ).getOrThrow()
            assertTrue(skipped.tracks.none { it.title == "First" })
            assertTrue(skipped.tracks.any { it.title == "song" })
            assertTrue(skipped.skipped > result.skipped)
        }

    @Test
    fun `create folder and delete document`() = runBlocking {
        val created = library.createDirectory(rootUri, null, "New Folder")
            .getOrThrow()
        assertEquals("New Folder", created.name)
        assertTrue(created.isDirectory)
        assertTrue(
            library.children(rootUri).getOrThrow()
                .any { it.name == "New Folder" && it.isDirectory },
        )
        assertTrue(library.createDirectory(rootUri, null, "a/b").isFailure)
        assertTrue(library.createDirectory(rootUri, null, "  ").isFailure)

        val song = library.children(rootUri).getOrThrow()
            .single { it.name == "song.mp3" }
        assertTrue(library.deleteDocument(song.uri).getOrThrow())
        assertTrue(
            library.children(rootUri).getOrThrow()
                .none { it.name == "song.mp3" },
        )
        assertTrue(library.deleteDocument("not a uri").isFailure)
    }

    @Test
    fun `readText returns content and honours the byte cap`() = runBlocking {
        val song = library.children(rootUri).getOrThrow().single { it.name == "song.lrc" }
        assertEquals("[00:01.00]hello", library.readText(song.uri).getOrThrow())
        assertEquals("[00:01", library.readText(song.uri, maxBytes = 6).getOrThrow())
        assertTrue(library.readText(song.uri, maxBytes = 0).isFailure)
    }

    /**
     * In-memory documents tree:
     * ```
     * root/
     *   Sub/deep.flac, Sub/deep.txt
     *   album.cue, album.flac, album.lrc
     *   broken.mp3 (zero bytes)
     *   readme.pdf
     *   song.lrc, song.mp3
     * ```
     */
    class FakeDocumentsProvider : DocumentsProvider() {

        var denyAccess = false

        private data class Node(
            val id: String,
            val parentId: String?,
            val name: String,
            val mimeType: String,
            val sizeBytes: Long = 0,
            val lastModifiedMs: Long = 1_700_000_000_000L,
            val content: ByteArray = ByteArray(0),
        )

        private val dir = DocumentsContract.Document.MIME_TYPE_DIR
        private val extraNodes = mutableListOf<Node>()

        /** Adds a file to the fake tree (per-test fixtures, e.g. .fla). */
        fun addFile(id: String, parentId: String, name: String, mimeType: String) {
            extraNodes += Node(id, parentId, name, mimeType, 4_096,
                content = "not audio".toByteArray())
        }

        fun addFolder(id: String, parentId: String, name: String) {
            extraNodes += Node(id, parentId, name, dir)
        }

        override fun createDocument(
            parentDocumentId: String,
            mimeType: String,
            displayName: String,
        ): String {
            checkAccess()
            val id = "created-${extraNodes.size}"
            extraNodes += Node(id, parentDocumentId, displayName, mimeType)
            return id
        }

        override fun deleteDocument(documentId: String) {
            checkAccess()
            val removed = extraNodes.removeAll { it.id == documentId }
            if (!removed) {
                // Base-tree nodes: remember deletions via a tombstone list.
                deletedIds += documentId
            }
        }

        private val deletedIds = mutableSetOf<String>()

        private val nodes: Map<String, Node>
            get() = (baseNodes + extraNodes)
                .filter { it.id !in deletedIds }
                .associateBy { it.id }

        private val baseNodes = listOf(
            Node("root", null, "Music", dir),
            Node("sub", "root", "Sub", dir),
            Node("deepFlac", "sub", "deep.flac", "audio/flac", 4_096, content = "not flac".toByteArray()),
            Node("deepTxt", "sub", "deep.txt", "text/plain", 5, content = "words".toByteArray()),
            Node(
                "albumCue", "root", "album.cue", "application/octet-stream",
                content = CUE.toByteArray(),
            ),
            Node("albumFlac", "root", "album.flac", "audio/flac", 8_192, content = "not flac".toByteArray()),
            Node("albumLrc", "root", "album.lrc", "text/plain", 9, content = "album words".toByteArray()),
            Node("brokenMp3", "root", "broken.mp3", "audio/mpeg", 0),
            Node("readmePdf", "root", "readme.pdf", "application/pdf", 100, content = "%PDF".toByteArray()),
            Node("songLrc", "root", "song.lrc", "text/plain", 16, content = "[00:01.00]hello".toByteArray()),
            Node("songMp3", "root", "song.mp3", "audio/mpeg", 2_048, content = "not mp3".toByteArray()),
        )

        override fun onCreate(): Boolean = true

        // DocumentsProvider enforces tree descent through this; the default
        // (false) would reject every document under the root.
        override fun isChildDocument(parentDocumentId: String, documentId: String): Boolean {
            var current = nodes[documentId]
            while (current != null) {
                if (current.id == parentDocumentId) return true
                current = current.parentId?.let { nodes[it] }
            }
            return false
        }

        override fun queryRoots(projection: Array<out String>?): Cursor {
            val columns = projection?.toList() ?: listOf(
                DocumentsContract.Root.COLUMN_ROOT_ID,
                DocumentsContract.Root.COLUMN_DOCUMENT_ID,
                DocumentsContract.Root.COLUMN_TITLE,
                DocumentsContract.Root.COLUMN_FLAGS,
                DocumentsContract.Root.COLUMN_MIME_TYPES,
            )
            val cursor = MatrixCursor(columns.toTypedArray())
            val values = mapOf<String, Any?>(
                DocumentsContract.Root.COLUMN_ROOT_ID to "root",
                DocumentsContract.Root.COLUMN_DOCUMENT_ID to "root",
                DocumentsContract.Root.COLUMN_TITLE to "Music",
                DocumentsContract.Root.COLUMN_FLAGS to DocumentsContract.Root.FLAG_SUPPORTS_IS_CHILD,
                DocumentsContract.Root.COLUMN_MIME_TYPES to "*/*",
            )
            cursor.addRow(columns.map { values[it] }.toTypedArray())
            return cursor
        }

        override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor {
            checkAccess()
            val node = nodes[documentId] ?: throw FileNotFoundException(documentId)
            return documentCursor(listOf(node), projection)
        }

        override fun queryChildDocuments(
            parentDocumentId: String,
            projection: Array<out String>?,
            sortOrder: String?,
        ): Cursor {
            checkAccess()
            if (parentDocumentId !in nodes) throw FileNotFoundException(parentDocumentId)
            return documentCursor(nodes.values.filter { it.parentId == parentDocumentId }, projection)
        }

        override fun openDocument(
            documentId: String,
            mode: String,
            signal: CancellationSignal?,
        ): ParcelFileDescriptor {
            checkAccess()
            val node = nodes[documentId] ?: throw FileNotFoundException(documentId)
            val file = File.createTempFile("saf-fake-", ".bin")
            file.writeBytes(node.content)
            file.deleteOnExit()
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        }

        private fun checkAccess() {
            if (denyAccess) throw SecurityException("Permission revoked")
        }

        private fun documentCursor(rows: List<Node>, projection: Array<out String>?): Cursor {
            val columns = projection?.toList() ?: listOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            )
            val cursor = MatrixCursor(columns.toTypedArray())
            for (node in rows) {
                val values = mapOf<String, Any?>(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID to node.id,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME to node.name,
                    DocumentsContract.Document.COLUMN_MIME_TYPE to node.mimeType,
                    DocumentsContract.Document.COLUMN_SIZE to node.sizeBytes,
                    DocumentsContract.Document.COLUMN_LAST_MODIFIED to node.lastModifiedMs,
                    DocumentsContract.Document.COLUMN_FLAGS to
                        if (node.mimeType == dir) {
                            DocumentsContract.Document.FLAG_DIR_SUPPORTS_CREATE
                        } else {
                            DocumentsContract.Document.FLAG_SUPPORTS_DELETE
                        },
                )
                cursor.addRow(columns.map { values[it] }.toTypedArray())
            }
            return cursor
        }

        companion object {
            const val AUTHORITY = "io.github.asterlywin.navora.test.documents"

            private val CUE = """
                REM GENRE Rock
                REM DATE 2021
                PERFORMER "Cue Artist"
                TITLE "Cue Album"
                FILE "album.flac" WAVE
                  TRACK 01 AUDIO
                    TITLE "First"
                    INDEX 01 00:00:00
                  TRACK 02 AUDIO
                    TITLE "Second"
                    PERFORMER "Second Artist"
                    INDEX 01 01:30:00
            """.trimIndent()
        }
    }
}
