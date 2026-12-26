package io.github.asterlywin.navora.core.ui

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WaveformPeaksTest {

    @Test
    fun `peaks from synthetic pcm land in the right buckets`() {
        // 800 mono frames, 8 buckets: silence, then a loud second half.
        val samples = FloatArray(800) { if (it < 400) 0.1f else -0.8f }
        val peaks = WaveformPeaks.peaksFromPcm(samples, channels = 1, bucketCount = 8)
        assertEquals(8, peaks.size)
        // Normalized: loudest bucket is 1, quiet half is 0.1/0.8.
        assertEquals(0.125f, peaks[0], 0.001f)
        assertEquals(0.125f, peaks[3], 0.001f)
        assertEquals(1f, peaks[4], 0.001f)
        assertEquals(1f, peaks[7], 0.001f)
    }

    @Test
    fun `stereo peak is the louder channel and silence stays zero`() {
        val stereo = floatArrayOf(0.2f, -0.6f, 0.1f, 0.1f)
        val peaks = WaveformPeaks.peaksFromPcm(stereo, channels = 2, bucketCount = 2)
        assertEquals(1f, peaks[0], 0.001f)
        assertEquals(0.1f / 0.6f, peaks[1], 0.001f)

        val silence = WaveformPeaks.peaksFromPcm(FloatArray(100), 1, bucketCount = 4)
        assertTrue(silence.all { it == 0f })
        assertEquals(0, WaveformPeaks.peaksFromPcm(FloatArray(0), 1, 0).size)
    }

    @Test
    fun `accumulator buckets by fraction and clamps`() {
        val acc = PeakAccumulator(bucketCount = 4)
        acc.add(0.5f, 0.0)
        acc.add(0.9f, 0.26)
        acc.add(2f, 1.5) // clamped into the last bucket at 1.0
        acc.add(Float.NaN, 0.5) // ignored
        val peaks = acc.normalized()
        assertEquals(0.5f, peaks[0], 0.001f)
        assertEquals(0.9f, peaks[1], 0.001f)
        assertEquals(0f, peaks[2], 0.001f)
        assertEquals(1f, peaks[3], 0.001f)
        assertTrue(acc.hasSignal)
    }

    @Test
    fun `downsample max-pools to bar count`() {
        val peaks = floatArrayOf(0.1f, 0.9f, 0.2f, 0.3f, 0.4f, 0.05f, 0.6f, 0.7f)
        assertArrayEquals(
            floatArrayOf(0.9f, 0.3f, 0.4f, 0.7f),
            WaveformPeaks.downsample(peaks, 4),
            0.001f,
        )
        assertEquals(8, WaveformPeaks.downsample(peaks, 8).size)
        assertEquals(0, WaveformPeaks.downsample(peaks, 0).size)
        assertTrue(WaveformPeaks.downsample(FloatArray(0), 3).all { it == 0f })
        // Upsampling never invents values outside the source range.
        val up = WaveformPeaks.downsample(floatArrayOf(0.25f, 0.75f), 6)
        assertTrue(up.all { it == 0.25f || it == 0.75f })
    }

    @Test
    fun `cache key changes with size and mtime, stable otherwise`() {
        val uri = "content://media/external/audio/media/42"
        val key = WaveformPeaks.cacheKey(uri, 1_000L, 123L)
        assertEquals(key, WaveformPeaks.cacheKey(uri, 1_000L, 123L))
        assertNotEquals(key, WaveformPeaks.cacheKey(uri, 1_001L, 123L))
        assertNotEquals(key, WaveformPeaks.cacheKey(uri, 1_000L, 124L))
        assertNotEquals(key, WaveformPeaks.cacheKey("$uri/43", 1_000L, 123L))
        assertEquals(64, key.length) // SHA-256 hex, safe as a file name
    }

    @Test
    fun `disk cache encoding round trips and rejects garbage`() {
        val peaks = FloatArray(WaveformPeaks.BUCKET_COUNT) { it / 200f }
        val decoded = WaveformPeaks.decode(WaveformPeaks.encode(peaks))
        assertArrayEquals(peaks, decoded, 1f / 255f)
        assertNull(WaveformPeaks.decode(ByteArray(0)))
        assertNull(WaveformPeaks.decode(byteArrayOf(9) + ByteArray(WaveformPeaks.BUCKET_COUNT)))
        assertNull(WaveformPeaks.decode(WaveformPeaks.encode(FloatArray(3))))
    }

    @Test
    fun `seeded placeholder is deterministic and in range`() {
        val a = WaveformPeaks.seededPeaks(42L, 60)
        val b = WaveformPeaks.seededPeaks(42L, 60)
        assertArrayEquals(a, b, 0f)
        assertTrue(a.all { it in 0.08f..1f })
        assertTrue(!a.contentEquals(WaveformPeaks.seededPeaks(43L, 60)))
    }

    @Test
    fun `seeded placeholder shape is stable across bar counts`() {
        // Regression (Aster): the waveform suddenly deformed during
        // playback. The seeded placeholder was generated per bar count,
        // so any resize produced a different shape, and real peaks then
        // swapped in over it. The placeholder now uses the fixed bucket
        // count and is resampled like real peaks: same shape at any
        // width, deterministic for a seed.
        val full = WaveformPeaks.seededPeaks(42L, WaveformPeaks.BUCKET_COUNT)
        assertArrayEquals(full, WaveformPeaks.seededPeaks(42L, WaveformPeaks.BUCKET_COUNT), 0f)
        val narrow = WaveformZoom.windowPeaks(full, 0f, 1f, 40)
        val wide = WaveformZoom.windowPeaks(full, 0f, 1f, 80)
        // Every narrow bar max-pools the same region as its two wide
        // neighbours: the shape is one shape at two resolutions.
        for (i in narrow.indices) {
            assertEquals(
                narrow[i],
                maxOf(wide[2 * i], wide[2 * i + 1]),
                0.001f,
            )
        }
    }
}
