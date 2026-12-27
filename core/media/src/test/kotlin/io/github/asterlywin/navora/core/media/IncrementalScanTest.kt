package io.github.asterlywin.navora.core.media

import io.github.asterlywin.navora.core.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure skip decision for incremental rescans: no Android, no IO. */
class IncrementalScanTest {

    private val known = KnownTrackFile(
        sizeBytes = 5_000_000L,
        dateModifiedMs = 1_700_100_000_000L,
        replayGainTrackDb = -7.5f,
    )

    @Test
    fun `same size and mtime is unchanged`() {
        assertTrue(
            IncrementalScan.isUnchanged(known, 5_000_000L, 1_700_100_000_000L),
        )
    }

    @Test
    fun `size or mtime change re-probes`() {
        assertFalse(
            IncrementalScan.isUnchanged(known, 5_000_001L, 1_700_100_000_000L),
        )
        assertFalse(
            IncrementalScan.isUnchanged(known, 5_000_000L, 1_700_100_001_000L),
        )
    }

    @Test
    fun `unknown file or unknown identity re-probes`() {
        // No stored row.
        assertFalse(
            IncrementalScan.isUnchanged(null, 5_000_000L, 1_700_100_000_000L),
        )
        // Provider reports no size / no mtime: nothing to trust, even
        // when the stored row has the same zeroes.
        val zeroed = known.copy(sizeBytes = 0L, dateModifiedMs = 0L)
        assertFalse(IncrementalScan.isUnchanged(zeroed, 0L, 0L))
        assertFalse(
            IncrementalScan.isUnchanged(known, 0L, 1_700_100_000_000L),
        )
        assertFalse(IncrementalScan.isUnchanged(known, 5_000_000L, 0L))
        // Stored row predates size/mtime capture.
        assertFalse(
            IncrementalScan.isUnchanged(zeroed, 5_000_000L, 1_700_100_000_000L),
        )
    }

    private fun track(
        id: Long,
        uri: String,
        cueStartMs: Long = 0L,
        cueEndMs: Long = 0L,
    ) = Track(
        id = id,
        title = "Title $id",
        artist = "Artist",
        album = "Album",
        uri = uri,
        sizeBytes = 8_192L,
        dateModifiedMs = 1_700_000_000_000L,
        durationMs = 200_000L,
        cueStartMs = cueStartMs,
        cueEndMs = cueEndMs,
    )

    @Test
    fun `knownByUri keeps whole-file row over cue segments`() {
        val uri = "content://docs/tree/root/document/albumFlac"
        val segments = listOf(
            track(-1, uri, cueStartMs = 0L, cueEndMs = 90_000L),
            track(-2, uri, cueStartMs = 90_000L, cueEndMs = 200_000L),
        )
        // Segments only: flagged, so SAF metadata reuse refuses them.
        val segmentOnly = IncrementalScan.knownByUri(segments).getValue(uri)
        assertTrue(segmentOnly.isCueSegment)

        // A whole-file row for the same URI wins regardless of order.
        val whole = track(-3, uri)
        for (tracks in listOf(segments + whole, listOf(whole) + segments)) {
            val entry = IncrementalScan.knownByUri(tracks).getValue(uri)
            assertFalse(entry.isCueSegment)
            assertEquals("Title -3", entry.title)
            assertEquals(8_192L, entry.sizeBytes)
            assertEquals(1_700_000_000_000L, entry.dateModifiedMs)
        }
        assertTrue(IncrementalScan.knownByUri(emptyList()).isEmpty())
    }
}
