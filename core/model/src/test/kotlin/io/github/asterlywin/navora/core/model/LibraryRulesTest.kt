package io.github.asterlywin.navora.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryRulesTest {

    private fun track(
        source: TrackSource,
        folderPath: String,
        sourceRoot: String = "",
        durationMs: Long = 60_000,
    ) = Track(
        id = 1,
        title = "t",
        artist = "a",
        album = "",
        durationMs = durationMs,
        uri = "content://x/1",
        source = source,
        folderPath = folderPath,
        sourceRoot = sourceRoot,
    )

    @Test
    fun mediaStoreLegacyKeyStillMatches() {
        val excluded = setOf("Music/Trash")
        assertTrue(
            FolderExclusions.isExcluded(
                track(TrackSource.MEDIASTORE, "Music/Trash"),
                excluded,
            ),
        )
        assertFalse(
            FolderExclusions.isExcluded(
                track(TrackSource.MEDIASTORE, "Music"),
                excluded,
            ),
        )
    }

    @Test
    fun safRelativePathDoesNotCollideWithMediaStore() {
        val root = "content://com.android.externalstorage.documents/tree/primary%3AMusic"
        val saf = track(TrackSource.SAF, "Music", sourceRoot = root)
        // Excluding the MediaStore folder "Music" must not hide the SAF one.
        assertFalse(FolderExclusions.isExcluded(saf, setOf("Music")))
        // Excluding the SAF folder (source-scoped key) hides only it.
        val key = FolderExclusions.safKey(root, "Music")
        assertTrue(FolderExclusions.isExcluded(saf, setOf(key)))
        assertFalse(
            FolderExclusions.isExcluded(
                track(TrackSource.MEDIASTORE, "Music"),
                setOf(key),
            ),
        )
    }

    @Test
    fun safDisplayNameIsHumanReadable() {
        val root = "content://com.android.externalstorage.documents/tree/primary%3AMusic"
        assertEquals(
            "Music/Rock",
            FolderExclusions.displayName(FolderExclusions.safKey(root, "Rock")),
        )
        assertEquals(
            "Music",
            FolderExclusions.displayName(FolderExclusions.safKey(root, "")),
        )
        assertEquals("Music/Trash", FolderExclusions.displayName("Music/Trash"))
    }

    @Test
    fun externalAndNetworkNeverExcluded() {
        val excluded = setOf("Music", "saf:x#Music")
        assertFalse(
            FolderExclusions.isExcluded(
                track(TrackSource.EXTERNAL, "Music"),
                excluded,
            ),
        )
        assertFalse(
            FolderExclusions.isExcluded(
                track(TrackSource.NETWORK, "Music"),
                excluded,
            ),
        )
    }

    @Test
    fun hiddenDetection() {
        assertTrue(ScanRules.isHiddenPath("Music/.hidden"))
        assertTrue(ScanRules.isHiddenPath(".hidden"))
        assertTrue(ScanRules.isHiddenName(".song.mp3"))
        assertFalse(ScanRules.isHiddenPath("Music/Rock"))
        assertFalse(ScanRules.isHiddenPath("Music/my.folder"))
        assertFalse(ScanRules.isHiddenName("song.mp3"))
    }

    @Test
    fun skipShortKeepsUnknownDuration() {
        val short = track(TrackSource.SAF, "Music", durationMs = 5_000)
        val unknown = track(TrackSource.SAF, "Music", durationMs = 0)
        val long = track(TrackSource.SAF, "Music", durationMs = 60_000)
        assertFalse(ScanRules.keepScanned(short, true, 30))
        assertTrue(ScanRules.keepScanned(unknown, true, 30))
        assertTrue(ScanRules.keepScanned(long, true, 30))
        assertTrue(ScanRules.keepScanned(short, true, 0))
    }

    @Test
    fun hiddenRuleInKeepScanned() {
        val hidden = track(TrackSource.MEDIASTORE, "Music/.secret")
        assertFalse(ScanRules.keepScanned(hidden, false, 0))
        assertTrue(ScanRules.keepScanned(hidden, true, 0))
    }
}
