package io.github.asterlywin.navora.core.ui

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.TrackSource

class WaveformPeaksTest {

    @Test
    fun `peaks from synthetic pcm land in the right buckets`() {
        // 800 mono frames, 8 buckets: silence, then a loud second half.
        val samples = FloatArray(800) { if (it < 400) 0.1f else -0.8f }
        val peaks = WaveformPeaks.peaksFromPcm(samples, channels = 1, bucketCount = 8)
        assertEquals(8, peaks.size)
        // Absolute peaks (fixed scale): no normalize-to-max rescale.
        assertEquals(0.1f, peaks[0], 0.001f)
        assertEquals(0.1f, peaks[3], 0.001f)
        assertEquals(0.8f, peaks[4], 0.001f)
        assertEquals(0.8f, peaks[7], 0.001f)
    }

    @Test
    fun `stereo peak is the louder channel and silence stays zero`() {
        val stereo = floatArrayOf(0.2f, -0.6f, 0.1f, 0.1f)
        val peaks = WaveformPeaks.peaksFromPcm(stereo, channels = 2, bucketCount = 2)
        assertEquals(0.6f, peaks[0], 0.001f)
        assertEquals(0.1f, peaks[1], 0.001f)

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
        val peaks = acc.snapshot()
        assertEquals(0.5f, peaks[0], 0.001f)
        assertEquals(0.9f, peaks[1], 0.001f)
        assertEquals(0f, peaks[2], 0.001f)
        assertEquals(1f, peaks[3], 0.001f)
        assertTrue(acc.hasSignal)
    }

    @Test
    fun `quiet verse and loud chorus differ visibly`() {
        // Aster: bars were uniform ~90% tall. Mastered music peaks
        // near full scale in both passages; RMS separates them.
        // Verse: sine bursts peaking 0.2 (RMS ~0.05 with gaps).
        // Chorus: dense sine peaking 0.95 (RMS ~0.5).
        val frames = 16_000
        val samples = FloatArray(frames) { i ->
            val t = i.toDouble() / 1000.0
            if (i < frames / 2) {
                if (i % 200 < 50) {
                    (0.2 * kotlin.math.sin(t * 40)).toFloat()
                } else {
                    0f
                }
            } else {
                (0.95 * kotlin.math.sin(t * 40)).toFloat()
            }
        }
        val levels = WaveformPeaks.peaksFromPcm(samples, 1, bucketCount = 16)
        val verse = levels.take(8).average()
        val chorus = levels.drop(8).average()
        assertTrue("verse level $verse", verse < 0.15)
        assertTrue("chorus level $chorus", chorus > 0.4)
        val verseAmp = WaveformPeaks.displayAmp(verse.toFloat())
        val chorusAmp = WaveformPeaks.displayAmp(chorus.toFloat())
        assertTrue(
            "bar heights differ: verse=$verseAmp chorus=$chorusAmp",
            chorusAmp - verseAmp > 0.25f,
        )
        // dB scale anchors: silence floor, full scale top, and the
        // old sqrt saturation point (0.5 -> 0.73) now reads higher
        // only for genuinely loud levels.
        assertEquals(0.08f, WaveformPeaks.displayAmp(0f), 0.001f)
        assertEquals(1f, WaveformPeaks.displayAmp(1f), 0.001f)
        assertTrue(WaveformPeaks.displayAmp(0.09f) < 0.6f)
        assertTrue(WaveformPeaks.displayAmp(0.5f) > 0.8f)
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

    private fun track(uri: String, source: TrackSource, durationMs: Long = 180_000L) =
        Track(
            id = 7L, title = "t", artist = "a", album = "al",
            durationMs = durationMs, uri = uri, source = source,
        )

    @Test
    fun `loading bars are flat uniform, never the seeded shape`() {
        // Aster regression: the seeded placeholder deformed into the
        // real shape mid-playback. While decoding, bars must be flat.
        val local = track("content://media/external/audio/media/43", TrackSource.MEDIASTORE)
        assertEquals(WaveformPeaksState.Loading, WaveformPeaks.initialState(local))
        val amps = WaveformPeaks.barAmps(WaveformPeaksState.Loading, 7L, 80, 0f, 1f)
        assertEquals(80, amps.size)
        assertTrue(amps.all { it == WaveformPeaks.FLAT_AMP })
        val seeded = WaveformPeaks.barAmps(
            WaveformPeaksState.Unavailable(stableSeeded = true), 7L, 80, 0f, 1f,
        )
        assertTrue(!amps.contentEquals(seeded))
    }

    @Test
    fun `real peaks replace flat exactly once with no intermediate shape`() {
        val real = FloatArray(WaveformPeaks.BUCKET_COUNT) { (it % 10) / 10f }
        val ready = WaveformPeaks.barAmps(
            WaveformPeaksState.Ready(real), 7L, 80, 0f, 1f,
        )
        // Ready amps are the resampled real peaks, deterministically:
        // recomputing (every recomposition) yields the identical array,
        // so there is no morph sequence between flat and real.
        val again = WaveformPeaks.barAmps(
            WaveformPeaksState.Ready(real), 7L, 80, 0f, 1f,
        )
        assertArrayEquals(ready, again, 0f)
        assertTrue(ready.any { it > WaveformPeaks.FLAT_AMP })
        // A failed decode stays flat instead of swapping to a fake shape.
        val failed = WaveformPeaks.barAmps(
            WaveformPeaksState.Unavailable(stableSeeded = false), 7L, 80, 0f, 1f,
        )
        assertTrue(failed.all { it == WaveformPeaks.FLAT_AMP })
    }

    @Test
    fun `undecodable sources are stable seeded from the first frame`() {
        val radio = track("https://example.com/live", TrackSource.RADIO, durationMs = 0L)
        val net = track("navora-net://smb/share/song.mp3", TrackSource.NETWORK)
        for (t in listOf(radio, net)) {
            val state = WaveformPeaks.initialState(t)
            assertEquals(WaveformPeaksState.Unavailable(stableSeeded = true), state)
            val a = WaveformPeaks.barAmps(state, 7L, 60, 0f, 1f)
            val b = WaveformPeaks.barAmps(state, 7L, 60, 0f, 1f)
            assertArrayEquals(a, b, 0f)
        }
        // Finite HTTP (podcast) is decodable: flat while loading.
        val podcast = track("https://example.com/ep.mp3", TrackSource.NETWORK)
        assertEquals(WaveformPeaksState.Loading, WaveformPeaks.initialState(podcast))
    }

    @Test
    fun `partial peaks show decoded buckets final and rest flat`() {
        val peaks = FloatArray(WaveformPeaks.BUCKET_COUNT) { 0.64f }
        val amps = WaveformPeaks.barAmps(
            WaveformPeaksState.Partial(peaks, filledBuckets = 80),
            7L, 160, 0f, 1f,
        )
        // Decoded half at fixed-scale height, rest flat.
        assertEquals(WaveformPeaks.displayAmp(0.64f), amps[0], 0.001f)
        assertEquals(WaveformPeaks.displayAmp(0.64f), amps[79], 0.001f)
        assertTrue(amps.drop(81).all { it == WaveformPeaks.FLAT_AMP })
        // More buckets landing never changes already-shown bars.
        val later = WaveformPeaks.barAmps(
            WaveformPeaksState.Partial(peaks, filledBuckets = 160),
            7L, 160, 0f, 1f,
        )
        assertArrayEquals(amps.copyOf(80), later.copyOf(80), 0f)
        // A louder later bucket does not rescale earlier bars either:
        // fixed scale, no normalize-to-max.
        val louder = peaks.copyOf().also { it[120] = 1f }
        val rescaled = WaveformPeaks.barAmps(
            WaveformPeaksState.Ready(louder), 7L, 160, 0f, 1f,
        )
        assertEquals(amps[0], rescaled[0], 0f)
        assertEquals(1f, rescaled[120], 0.001f)
    }

    @Test
    fun `window sampling budget is a small slice of any track`() {
        // 160 buckets x 180 ms = 28.8 s decoded, whatever the length.
        val totalWindowMs = WaveformPeaks.BUCKET_COUNT *
            WaveformPeaks.WINDOW_US / 1_000L
        assertEquals(28_800L, totalWindowMs)
        assertTrue(totalWindowMs < 180_000L / 6)
    }

    @Test
    fun `cached peaks are ready on the first frame, no flat flash`() {
        val local = track("content://media/external/audio/media/43", TrackSource.MEDIASTORE)
        val cached = FloatArray(WaveformPeaks.BUCKET_COUNT) { 0.5f }
        val state = WaveformPeaks.initialState(local, cached)
        assertTrue(state is WaveformPeaksState.Ready)
        assertArrayEquals(
            cached,
            (state as WaveformPeaksState.Ready).peaks,
            0f,
        )
    }

    @Test
    fun `detection progress is tied to filled buckets only`() {
        assertEquals(0f, WaveformDetection.progress(WaveformPeaksState.Loading)!!, 0f)
        val partial = WaveformPeaksState.Partial(FloatArray(160) { 0.5f }, 80)
        assertEquals(0.5f, WaveformDetection.progress(partial)!!, 0.001f)
        // Cached Ready and seeded Unavailable: no fake sweep.
        assertNull(WaveformDetection.progress(
            WaveformPeaksState.Ready(FloatArray(160) { 0.5f })))
        assertNull(WaveformDetection.progress(
            WaveformPeaksState.Unavailable(stableSeeded = true)))
        assertNull(WaveformDetection.progress(
            WaveformPeaksState.Unavailable(stableSeeded = false)))
    }

    @Test
    fun `wave rise eases from flat at edge to true height behind it`() {
        val edge = 50f
        assertEquals(0f, WaveformDetection.riseFactor(50, edge), 0f)
        assertEquals(0f, WaveformDetection.riseFactor(60, edge), 0f)
        assertEquals(1f, WaveformDetection.riseFactor(36, edge), 0.001f)
        assertEquals(1f, WaveformDetection.riseFactor(0, edge), 0f)
        var prev = -1f
        for (i in 50 downTo 30) {
            val rise = WaveformDetection.riseFactor(i, edge)
            assertTrue("rise monotonic behind edge", rise >= prev)
            prev = rise
        }
        assertEquals(WaveformPeaks.FLAT_AMP,
            WaveformDetection.barAmp(0.9f, 0f), 0f)
        assertEquals(0.9f, WaveformDetection.barAmp(0.9f, 1f), 0.001f)
        val mid = WaveformDetection.barAmp(0.9f, 0.5f)
        assertTrue(mid > WaveformPeaks.FLAT_AMP && mid < 0.9f)
    }

    @Test
    fun `edge tint peaks at edge and fades within three bars`() {
        assertEquals(1f, WaveformDetection.edgeTint(50, 50f), 0f)
        assertTrue(WaveformDetection.edgeTint(49, 50f) >
            WaveformDetection.edgeTint(48, 50f))
        assertEquals(0f, WaveformDetection.edgeTint(40, 50f), 0f)
        assertEquals(0f, WaveformDetection.edgeTint(60, 50f), 0f)
    }
}
