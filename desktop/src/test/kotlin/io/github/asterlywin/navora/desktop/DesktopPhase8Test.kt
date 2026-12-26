package io.github.asterlywin.navora.desktop

import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.settingsschema.AppLanguage
import io.github.asterlywin.navora.core.settingsschema.BackupResult
import io.github.asterlywin.navora.core.settingsschema.NavoraSettings
import io.github.asterlywin.navora.core.settingsschema.ThemeFileCodec
import io.github.asterlywin.navora.core.settingsschema.ThemeFileResult
import io.github.asterlywin.navora.core.settingsschema.FileTheme
import io.github.asterlywin.navora.player.api.RepeatMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DesktopPhase8Test {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun track(path: String, title: String = "Song", artist: String = "Artist") = Track(
        id = LibraryScanner.stableId(path),
        title = title, artist = artist, album = "Album",
        durationMs = 180_000, uri = path,
    )

    @Test
    fun stringParityFaEn() {
        assertEquals(DesktopStrings.keys(true), DesktopStrings.keys(false))
        assertTrue(DesktopStrings(persian = true).rtl)
        assertTrue(DesktopStrings(persian = true).get("format_exotic").contains("%s"))
    }

    @Test
    fun formatBoundaryIsHonest() {
        assertTrue(Formats.desktopVerdict("mp3") is Formats.Verdict.Playable)
        assertTrue(Formats.desktopVerdict("wav") is Formats.Verdict.Playable)
        for (ext in listOf("ape", "dsf", "wv", "tta", "mpc", "mod", "xm")) {
            val verdict = Formats.desktopVerdict(ext)
            assertTrue(ext, verdict is Formats.Verdict.Refused)
            assertEquals("format_exotic", (verdict as Formats.Verdict.Refused).key)
            assertEquals("format_exotic", Formats.androidBoundaryKey(ext))
        }
        // ALAC: no bundled decoder anywhere; declared, not claimed.
        assertEquals(
            "format_alac",
            (Formats.desktopVerdict("alac") as Formats.Verdict.Refused).key,
        )
        assertEquals("format_alac", Formats.androidBoundaryKey("alac"))
        // FLAC plays on Android, refused honestly on desktop.
        assertEquals(
            "format_desktop_unsupported",
            (Formats.desktopVerdict("flac") as Formats.Verdict.Refused).key,
        )
        assertEquals(null, Formats.androidBoundaryKey("flac"))
    }

    @Test
    fun scannerIsBoundedAndSkipsHostileEntries() {
        val root = tmp.newFolder("music")
        File(root, "a.mp3").writeBytes(byteArrayOf(1, 2, 3))
        File(root, "b.flac").writeBytes(byteArrayOf(1))
        File(root, "c.txt").writeText("not music")
        val sub = File(root, "sub").apply { mkdirs() }
        File(sub, "d.ape").writeBytes(byteArrayOf(1))
        // Symlink loop back to the root must not hang or duplicate.
        runCatching {
            java.nio.file.Files.createSymbolicLink(
                File(sub, "loop").toPath(), root.toPath(),
            )
        }
        val result = LibraryScanner.scan(listOf(root, File(root, "missing")))
        assertEquals(3, result.tracks.size)
        assertTrue(result.tracks.any { it.uri.endsWith("d.ape") })
    }

    @Test
    fun id3v1TagsAreReadAndCorruptTagsNeverCrash() {
        val file = File(tmp.root, "tagged.mp3")
        val audio = ByteArray(2048) { 0xFF.toByte() }
        val tail = ByteArray(128)
        "TAG".toByteArray().copyInto(tail)
        "دارمت".toByteArray(Charsets.UTF_8).copyInto(tail, 3)
        "Themoons".toByteArray().copyInto(tail, 33)
        file.writeBytes(audio + tail)
        val tags = Id3Tags.read(file)
        assertEquals("Themoons", tags.artist)

        val corrupt = File(tmp.root, "corrupt.mp3")
        corrupt.writeBytes("ID3".toByteArray() + ByteArray(64) { 0x7F })
        assertEquals(Id3Tags.EMPTY, Id3Tags.read(corrupt))
    }

    @Test
    fun settingsBackupThemeRoundTripWithAndroidFormats() {
        val store = DesktopStore(File(tmp.root, "store"))
        val settings = NavoraSettings(
            language = AppLanguage.PERSIAN,
            smartShuffle = false,
            textScalePercent = 115,
        )
        store.saveSettings(settings)
        val loaded = store.loadSettings()
        assertEquals(AppLanguage.PERSIAN, loaded.language)
        assertEquals(false, loaded.smartShuffle)
        assertEquals(115, loaded.textScalePercent)

        val library = listOf(
            track(File(tmp.root, "one.mp3").canonicalPath, "One", "A"),
            track(File(tmp.root, "two.mp3").canonicalPath, "Two", "B"),
        )
        val playlist = DesktopPlaylist("مورد علاقه", 123L, library)
        val backupFile = File(tmp.root, "backup.json")
        store.exportBackup(backupFile, settings, listOf(playlist))
        val imported = store.importBackup(backupFile)
        assertTrue(imported is BackupResult.Ok)
        val restored = store.restorePlaylists(
            (imported as BackupResult.Ok).value, library,
        )
        assertEquals(1, restored.size)
        assertEquals(2, restored[0].tracks.size)
        assertEquals("مورد علاقه", restored[0].name)

        // Corrupt backup is refused, not half-applied.
        val corrupt = File(tmp.root, "corrupt.json").apply { writeText("{nope") }
        assertTrue(store.importBackup(corrupt) is BackupResult.Failed)
        assertTrue(store.importSettings(corrupt) is BackupResult.Failed)

        val theme = FileTheme(
            name = "Midnight Silver", dark = true,
            background = 0xFF050607, card = 0xFF101214, border = 0xFF2A2E33,
            text = 0xFFF2F3F5, textSecondary = 0xFF9AA3AD,
            accent = 0xFFC7CDD6, live = 0xFFE11D2E,
        )
        val themeFile = File(tmp.root, "theme.json").apply {
            writeText(ThemeFileCodec.encode(theme))
        }
        val themeResult = store.importTheme(themeFile)
        assertTrue(themeResult is ThemeFileResult.Ok)
        assertEquals(theme.name, store.loadTheme(theme.id)?.name)
        val badTheme = File(tmp.root, "bad-theme.json").apply { writeText("{}") }
        assertTrue(store.importTheme(badTheme) is ThemeFileResult.Failed)
    }

    @Test
    fun playlistM3uAndXspfRoundTripAndTraversalGuard() {
        val store = DesktopStore(File(tmp.root, "store2"))
        val music = tmp.newFolder("lib")
        val song = File(music, "song.mp3").apply { writeBytes(byteArrayOf(1)) }
        val library = listOf(track(song.canonicalPath, "Song", "Artist"))
        val playlist = DesktopPlaylist("List", 1L, library)

        val m3u = File(tmp.root, "list.m3u8")
        store.exportPlaylist(m3u, playlist)
        val back = store.readPlaylistFile(m3u, library)
        assertEquals("List", back.name)
        assertEquals(1, back.tracks.size)
        assertEquals(song.canonicalPath, back.tracks[0].uri)

        val xspf = File(tmp.root, "list.xspf")
        store.exportPlaylist(xspf, playlist)
        assertEquals(1, store.readPlaylistFile(xspf, library).tracks.size)

        // Hostile entries: non-audio path is dropped; the remote URL is
        // kept as a radio track (streamed on play, never fetched here).
        val hostile = File(tmp.root, "hostile.m3u8").apply {
            writeText(
                "#EXTM3U\nhttps://example.com/evil.mp3\n" +
                    "../../etc/passwd\n${song.canonicalPath}\n",
            )
        }
        val cleaned = store.readPlaylistFile(hostile, library)
        assertEquals(2, cleaned.tracks.size)
        assertEquals(
            io.github.asterlywin.navora.core.model.TrackSource.RADIO,
            cleaned.tracks[0].source,
        )
    }

    @Test
    fun desktopPlayerQueueShuffleRepeatAndRefusal() {
        val engine = FakeEngine()
        val player = DesktopPlayer(engine, DesktopStrings(persian = false))
        val tracks = (1..3).map { track("/music/$it.mp3", "T$it") }
        player.playQueue(tracks, 0)
        assertEquals("T1", player.state.value.currentTrack?.title)
        assertTrue(player.state.value.isPlaying)

        engine.fireEnded()
        assertEquals("T2", player.state.value.currentTrack?.title)

        player.setRepeat(RepeatMode.ONE)
        engine.fireEnded()
        assertEquals("T2", player.state.value.currentTrack?.title)

        player.setRepeat(RepeatMode.OFF)
        player.next()
        assertEquals("T3", player.state.value.currentTrack?.title)
        engine.fireEnded()
        assertEquals(false, player.state.value.isPlaying)

        player.setShuffle(true)
        assertTrue(player.state.value.shuffle)
        assertEquals(3, player.state.value.queue.size)
        player.setShuffle(false)
        assertEquals(listOf("T1", "T2", "T3"), player.state.value.queue.map { it.title })

        // Exotic format: refused with the boundary message, not played.
        val refused = DesktopPlayer(JavaSoundEngine(), DesktopStrings(persian = false))
        refused.playQueue(listOf(track("/music/x.ape", "X")), 0)
        assertEquals(false, refused.state.value.isPlaying)
        assertTrue(refused.state.value.errorMessage!!.contains("native decoder"))
    }

    @Test
    fun wavProbeAndStateRoundTrip() {
        val store = DesktopStore(File(tmp.root, "store3"))
        val state = DesktopStore.DesktopState(
            roots = listOf("/music"), queuePaths = listOf("/music/a.mp3"),
            queueIndex = 0, queuePositionMs = 42_000, volumePercent = 55,
        )
        store.saveState(state)
        assertEquals(state, store.loadState())

        // A real 1-second 8 kHz mono WAV, generated in-test.
        val wav = File(tmp.root, "tone.wav")
        writeWav(wav, sampleRate = 8000, seconds = 1)
        val duration = JavaSoundEngine().probeDurationMs(wav)
        assertTrue("duration=$duration", duration in 900..1100)
    }

    private fun writeWav(file: File, sampleRate: Int, seconds: Int) {
        val samples = sampleRate * seconds
        val dataSize = samples * 2
        val out = java.io.ByteArrayOutputStream()
        fun writeIntLE(v: Int) {
            out.write(v and 0xFF); out.write((v shr 8) and 0xFF)
            out.write((v shr 16) and 0xFF); out.write((v shr 24) and 0xFF)
        }
        fun writeShortLE(v: Int) {
            out.write(v and 0xFF); out.write((v shr 8) and 0xFF)
        }
        out.write("RIFF".toByteArray()); writeIntLE(36 + dataSize)
        out.write("WAVEfmt ".toByteArray()); writeIntLE(16)
        writeShortLE(1); writeShortLE(1); writeIntLE(sampleRate)
        writeIntLE(sampleRate * 2); writeShortLE(2); writeShortLE(16)
        out.write("data".toByteArray()); writeIntLE(dataSize)
        repeat(samples) { writeShortLE(0) }
        file.writeBytes(out.toByteArray())
    }

    private class FakeEngine : AudioEngine {
        override var onEnded: (() -> Unit)? = null
        override var onError: ((String, String) -> Unit)? = null
        override var onPosition: ((Long, Long) -> Unit)? = null
        override var isPlaying: Boolean = false
            private set
        override var positionMs: Long = 0L
            private set
        override var durationMs: Long = 180_000L
            private set

        override fun load(file: File, startMs: Long) {
            isPlaying = true
            positionMs = startMs
        }

        override fun play() { isPlaying = true }
        override fun pause() { isPlaying = false }
        override fun stop() { isPlaying = false; positionMs = 0L }
        override fun seekTo(positionMs: Long) { this.positionMs = positionMs }
        override fun setVolume(percent: Int) = Unit
        fun fireEnded() = onEnded?.invoke()
    }
}
