package io.github.asterlywin.navora.core.dspmath

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ReplayGain on-the-fly analysis math (audit 12) and EQ auto-by-genre
 * mapping (audit 19). Pure JVM: the decoder is Android-side.
 */
class LoudnessGenreTest {

    private fun sine(
        seconds: Double,
        amplitude: Double,
        sampleRate: Int = 44_100,
        channels: Int = 2,
        frequency: Double = 1_000.0,
    ): FloatArray {
        val frames = (seconds * sampleRate).toInt()
        val out = FloatArray(frames * channels)
        for (frame in 0 until frames) {
            val value = (amplitude *
                sin(2 * PI * frequency * frame / sampleRate)).toFloat()
            for (channel in 0 until channels) {
                out[frame * channels + channel] = value
            }
        }
        return out
    }

    private fun analyze(
        samples: FloatArray,
        channels: Int = 2,
        chunked: Boolean = false,
    ): LoudnessResult? {
        val analyzer = LoudnessAnalyzer(44_100, channels)
        if (chunked) {
            var offset = 0
            while (offset < samples.size) {
                val length = minOf(4_096, samples.size - offset)
                analyzer.accept(samples, offset, length)
                offset += length
            }
        } else {
            analyzer.accept(samples)
        }
        return analyzer.result()
    }

    @Test
    fun `full scale sine gets negative gain and peak near one`() {
        val result = analyze(sine(3.0, 0.99))!!
        assertTrue("gain ${result.gainDb}", result.gainDb < -5f)
        assertTrue(result.gainDb >= -24f)
        assertTrue(abs(result.peak - 0.99f) < 0.02f)
        assertTrue(abs(result.analyzedSeconds - 3.0) < 0.2)
    }

    @Test
    fun `quieter sine gains about the level difference more`() {
        val loud = analyze(sine(3.0, 0.5))!!
        val quiet = analyze(sine(3.0, 0.05))!! // 20 dB quieter
        val difference = quiet.gainDb - loud.gainDb
        assertTrue("difference $difference", abs(difference - 20f) < 2f)
    }

    @Test
    fun `silence and too short return null`() {
        assertNull(analyze(FloatArray(44_100 * 2 * 2)))
        assertNull(analyze(sine(0.05, 0.9)))
        assertNull(LoudnessAnalyzer(0, 2).result())
    }

    @Test
    fun `chunked feeding matches whole feeding`() {
        val samples = sine(2.0, 0.25)
        val whole = analyze(samples)!!
        val chunked = analyze(samples, chunked = true)!!
        assertEquals(whole.gainDb.toDouble(), chunked.gainDb.toDouble(), 0.1)
        assertEquals(whole.peak.toDouble(), chunked.peak.toDouble(), 0.001)
    }

    @Test
    fun `mono works`() {
        val result = analyze(sine(2.0, 0.5, channels = 1), channels = 1)
        assertTrue(result != null)
    }

    @Test
    fun `genre mapping specific before parent`() {
        assertEquals(EqualizerPreset.METAL, GenreEq.presetFor("Heavy Metal"))
        assertEquals(EqualizerPreset.ROCK, GenreEq.presetFor("Rock"))
        assertEquals(
            EqualizerPreset.HIP_HOP, GenreEq.presetFor("Hip-Hop/Rap"),
        )
        assertEquals(EqualizerPreset.JAZZ, GenreEq.presetFor("jazz fusion"))
        assertEquals(
            EqualizerPreset.CLASSICAL, GenreEq.presetFor("Classical"),
        )
        assertEquals(EqualizerPreset.POP, GenreEq.presetFor("Pop"))
        assertNull(GenreEq.presetFor(null))
        assertNull(GenreEq.presetFor(""))
        assertNull(GenreEq.presetFor("something unknown xyz"))
    }
}
