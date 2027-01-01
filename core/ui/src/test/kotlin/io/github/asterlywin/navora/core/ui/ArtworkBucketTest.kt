package io.github.asterlywin.navora.core.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtworkBucketTest {
    @Test
    fun bucketRoundsUpTo128AndCapsAt1024() {
        assertEquals(1024, artworkRequestBucket(0f))
        assertEquals(128, artworkRequestBucket(1f))
        assertEquals(896, artworkRequestBucket(850f))
        assertEquals(896, artworkRequestBucket(896f))
        assertEquals(1024, artworkRequestBucket(897f))
        assertEquals(1024, artworkRequestBucket(2400f))
    }

    @Test
    fun failedArtworkUriIsRememberedUntilCleared() {
        val uri = "content://media/external/audio/albumart/999001"
        clearFailedArtworkUris()
        try {
            assertFalse(isArtworkUriFailed(uri))
            assertFalse(isArtworkUriFailed(null))
            markArtworkUriFailed(uri)
            // Recycled rows must not retry the corrupt decode.
            assertTrue(isArtworkUriFailed(uri))
            assertFalse(isArtworkUriFailed("$uri-other"))
            clearFailedArtworkUris()
            assertFalse(isArtworkUriFailed(uri))
        } finally {
            clearFailedArtworkUris()
        }
    }
}
