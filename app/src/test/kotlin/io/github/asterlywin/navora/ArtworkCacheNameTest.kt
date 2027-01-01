package io.github.asterlywin.navora

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtworkCacheNameTest {
    @Test
    fun cacheNameIsDeterministicAndSizeAware() {
        val uri = "content://media/external/audio/media/42"
        assertEquals(
            artworkCacheFileName(uri, 1234L),
            artworkCacheFileName(uri, 1234L),
        )
        // A tag edit changes file size -> different name -> re-extract.
        assertNotEquals(
            artworkCacheFileName(uri, 1234L),
            artworkCacheFileName(uri, 5678L),
        )
        assertTrue(
            artworkCacheFileName(uri, 1234L)
                .startsWith(artworkCachePrefix(uri)),
        )
        assertTrue(artworkCacheFileName(uri, 1234L).endsWith("-1600.jpg"))
    }

    @Test
    fun noneMarkerIsSizeAwareAndDistinctFromCacheFile() {
        val uri = "content://media/external/audio/media/42"
        // Corrupt/missing cover is remembered per file version: a tag
        // edit (size change) must miss the marker and re-extract.
        assertEquals(
            artworkNoneMarkerName(uri, 1234L),
            artworkNoneMarkerName(uri, 1234L),
        )
        assertNotEquals(
            artworkNoneMarkerName(uri, 1234L),
            artworkNoneMarkerName(uri, 5678L),
        )
        assertNotEquals(
            artworkNoneMarkerName(uri, 1234L),
            artworkCacheFileName(uri, 1234L),
        )
        assertTrue(artworkNoneMarkerName(uri, 1234L).endsWith("-1600.none"))
        assertTrue(
            artworkNoneMarkerName(uri, 1234L)
                .startsWith(artworkCachePrefix(uri)),
        )
    }

    @Test
    fun widgetFailedArtworkIsRememberedOnce() {
        val uri = "content://media/external/audio/albumart/4242"
        assertFalse(NavoraWidgetProvider.isWidgetArtworkKnownFailed(uri))
        assertTrue(NavoraWidgetProvider.markWidgetArtworkFailed(uri))
        assertFalse(NavoraWidgetProvider.markWidgetArtworkFailed(uri))
        assertTrue(NavoraWidgetProvider.isWidgetArtworkKnownFailed(uri))
    }
}
