package io.github.asterlywin.navora.feature.files

import io.github.asterlywin.navora.core.model.FileBrowserSort
import io.github.asterlywin.navora.sources.local.SafEntry
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class FileSortTest {

    private fun entry(
        name: String,
        dir: Boolean = false,
        size: Long = 0,
        modified: Long = 0,
    ) = SafEntry(
        uri = "content://tree/$name",
        name = name,
        isDirectory = dir,
        sizeBytes = size,
        lastModifiedMs = modified,
    )

    @Test
    fun `name sort folders first natural numbers`() {
        val entries = listOf(
            entry("Track 10.mp3"),
            entry("Zeta", dir = true),
            entry("Track 2.mp3"),
            entry("Alpha", dir = true),
        )
        assertEquals(
            listOf("Alpha", "Zeta", "Track 2.mp3", "Track 10.mp3"),
            sortSafEntries(entries, FileBrowserSort.NAME, true, Locale.ENGLISH)
                .map { it.name },
        )
        // Descending flips within each group; folders stay first.
        assertEquals(
            listOf("Zeta", "Alpha", "Track 10.mp3", "Track 2.mp3"),
            sortSafEntries(entries, FileBrowserSort.NAME, false, Locale.ENGLISH)
                .map { it.name },
        )
    }

    @Test
    fun `modified and size missing last both directions`() {
        val entries = listOf(
            entry("a.mp3", size = 300, modified = 30),
            entry("b.mp3", size = 0, modified = 0),
            entry("c.mp3", size = 100, modified = 10),
        )
        assertEquals(
            listOf("c.mp3", "a.mp3", "b.mp3"),
            sortSafEntries(entries, FileBrowserSort.SIZE, true).map { it.name },
        )
        assertEquals(
            listOf("a.mp3", "c.mp3", "b.mp3"),
            sortSafEntries(entries, FileBrowserSort.SIZE, false).map { it.name },
        )
        assertEquals(
            listOf("a.mp3", "c.mp3", "b.mp3"),
            sortSafEntries(entries, FileBrowserSort.MODIFIED, false).map { it.name },
        )
    }

    @Test
    fun `multi-select toggle adds and removes`() {
        var selected = emptySet<String>()
        selected = toggleSelected(selected, "a")
        selected = toggleSelected(selected, "b")
        assertEquals(setOf("a", "b"), selected)
        selected = toggleSelected(selected, "a")
        assertEquals(setOf("b"), selected)
        selected = toggleSelected(selected, "b")
        assertEquals(emptySet<String>(), selected)
    }
}
