@file:OptIn(UnstableApi::class)

package io.github.asterlywin.navora.player.service

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import io.github.asterlywin.navora.core.dspmath.DspSettings
import io.github.asterlywin.navora.core.dspmath.EqQuality
import io.github.asterlywin.navora.core.dspmath.EqualizerPreset
import io.github.asterlywin.navora.core.dspmath.EqualizerSettings
import io.github.asterlywin.navora.core.dspmath.LevelReading
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Item 5 equivalence: the single-pass [DspChainProcessor] must produce
 * byte-identical output to the old three-processor chain
 * (EQ -> gain -> dynamics) for the same settings, gain, buffers and
 * state history — float and 16-bit, active and passthrough stages,
 * hostile samples, trailing partial frames, meter on and off.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DspChainEquivalenceTest {

    /** The old chain: three processors fed buffer to buffer. */
    private class OldChain(metering: Boolean) {
        val levels = mutableListOf<LevelReading>()
        val eq = EqualizerProcessor()
        val gain = GainProcessor()
        val dynamics = DynamicsProcessor(
            onLevel = { levels += it },
            hasMeterSubscribers = { metering },
        )

        fun configure(encoding: Int, channels: Int) {
            val format = AudioProcessor.AudioFormat(SAMPLE_RATE, channels, encoding)
            eq.configure(format)
            gain.configure(format)
            dynamics.configure(format)
        }

        fun apply(settings: DspSettings, bypassed: Boolean) {
            eq.update(settings.equalizer)
            eq.setBypassed(bypassed)
            gain.setBypassed(bypassed)
            dynamics.update(settings)
            dynamics.setBypassed(bypassed)
        }

        fun process(input: ByteArray): ByteArray {
            eq.queueInput(wrap(input))
            gain.queueInput(wrap(drainBytes(eq)))
            dynamics.queueInput(wrap(drainBytes(gain)))
            return drainBytes(dynamics)
        }
    }

    private class NewChain(metering: Boolean) {
        val levels = mutableListOf<LevelReading>()
        val processor = DspChainProcessor(
            onLevel = { levels += it },
            hasMeterSubscribers = { metering },
        )

        fun configure(encoding: Int, channels: Int) {
            processor.configure(
                AudioProcessor.AudioFormat(SAMPLE_RATE, channels, encoding),
            )
        }

        fun process(input: ByteArray): ByteArray {
            processor.queueInput(wrap(input))
            return drainBytes(processor)
        }
    }

    @Test
    fun `single pass matches three processors float and 16-bit`() {
        val cases = listOf(
            // Everything on: EQ boost past full scale (stage clamp),
            // ReplayGain up, limiter + normalizer + balance + mono.
            Case(
                settings = DspSettings(
                    equalizer = EqualizerSettings(enabled = true)
                        .withPreset(EqualizerPreset.ROCK)
                        .copy(preampDb = 6f),
                    limiterEnabled = true,
                    normalizerEnabled = true,
                    balance = 0.4f,
                    mono = true,
                ),
                gain = 2.5f,
            ),
            // EQ only (gain settled, dynamics inactive).
            Case(
                settings = DspSettings(
                    equalizer = EqualizerSettings(enabled = true)
                        .withGain(2, 12f).withGain(15, -9f)
                        .copy(quality = EqQuality.ULTRA),
                ),
                gain = 1f,
            ),
            // Gain only, ramping down across buffers.
            Case(settings = DspSettings(), gain = 0.25f),
            // Dynamics only.
            Case(
                settings = DspSettings(
                    limiterEnabled = true,
                    limiterCeilingDb = -3f,
                    balance = -0.7f,
                ),
                gain = 1f,
            ),
            // All flat/off: byte-identical passthrough.
            Case(settings = DspSettings(), gain = 1f),
            // Bypassed (bit-perfect) with everything configured.
            Case(
                settings = DspSettings(
                    equalizer = EqualizerSettings(enabled = true)
                        .withPreset(EqualizerPreset.BASS),
                    limiterEnabled = true,
                    normalizerEnabled = true,
                ),
                gain = 3f,
                bypassed = true,
            ),
        )
        for (encoding in listOf(C.ENCODING_PCM_FLOAT, C.ENCODING_PCM_16BIT)) {
            for (metering in listOf(false, true)) {
                for ((index, case) in cases.withIndex()) {
                    assertEquivalent(encoding, metering, case, "case$index")
                }
            }
        }
    }

    @Test
    fun `single pass matches on hostile and partial buffers`() {
        val settings = DspSettings(
            equalizer = EqualizerSettings(enabled = true)
                .withPreset(EqualizerPreset.LOUDNESS),
            limiterEnabled = true,
            normalizerEnabled = true,
        )
        // NaN/Inf/huge float samples, then a trailing partial frame.
        val hostile = floatArrayOf(
            Float.NaN, Float.POSITIVE_INFINITY,
            Float.NEGATIVE_INFINITY, 1e30f, -1e30f, 0f, 0.5f, -0.5f,
        )
        val floatBytes = ByteBuffer.allocate(hostile.size * 4 + 3)
            .order(ByteOrder.nativeOrder())
        hostile.forEach { floatBytes.putFloat(it) }
        floatBytes.put(byteArrayOf(1, 2, 3))
        assertEquivalent(
            C.ENCODING_PCM_FLOAT, metering = true,
            Case(settings, gain = 2f),
            "hostile-float",
            buffers = listOf(floatBytes.array()),
        )
        // Full-scale 16-bit extremes plus a trailing odd byte.
        val shorts = shortArrayOf(
            Short.MAX_VALUE, Short.MIN_VALUE, 0, 1, -1, 16_384, -16_384, 12345,
        )
        val shortBytes = ByteBuffer.allocate(shorts.size * 2 + 1)
            .order(ByteOrder.nativeOrder())
        shorts.forEach { shortBytes.putShort(it) }
        shortBytes.put(7)
        assertEquivalent(
            C.ENCODING_PCM_16BIT, metering = true,
            Case(settings, gain = 0.5f),
            "hostile-16",
            buffers = listOf(shortBytes.array()),
        )
        // Mono channel count.
        assertEquivalent(
            C.ENCODING_PCM_FLOAT, metering = false,
            Case(settings, gain = 1.5f),
            "mono-channel",
            channels = 1,
        )
    }

    @Test
    fun `single pass matches across settings and gain changes`() {
        // State history matters: filters, gain ramp, limiter and
        // normalizer all carry over; change settings mid-stream the
        // way the service does and keep comparing every buffer.
        for (encoding in listOf(C.ENCODING_PCM_FLOAT, C.ENCODING_PCM_16BIT)) {
            val old = OldChain(metering = true)
            val new = NewChain(metering = true)
            old.configure(encoding, 2)
            new.configure(encoding, 2)
            val steps = listOf(
                DspSettings(
                    equalizer = EqualizerSettings(enabled = true)
                        .withPreset(EqualizerPreset.POP),
                    limiterEnabled = true,
                ) to 1.8f,
                DspSettings(normalizerEnabled = true, balance = 0.3f) to 0.6f,
                DspSettings() to 1f,
                DspSettings(
                    equalizer = EqualizerSettings(enabled = true)
                        .withGain(0, 15f),
                    mono = true,
                ) to 4f,
            )
            for ((step, pair) in steps.withIndex()) {
                val (settings, gain) = pair
                old.apply(settings, bypassed = false)
                old.gain.setGain(gain)
                old.dynamics.onTrackChanged(0.9f)
                new.processor.apply(settings, bypassed = false)
                new.processor.setGain(gain)
                new.processor.onTrackChanged(0.9f)
                repeat(3) { bufferIndex ->
                    val input = testBuffer(encoding, seed = step * 10 + bufferIndex)
                    assertArrayEquals(
                        "encoding=$encoding step=$step buffer=$bufferIndex",
                        old.process(input),
                        new.process(input),
                    )
                }
            }
            // Meter readings: publish cadence is wall-clock based, so
            // counts can differ by timing; the readings that did
            // publish must still agree where both published. (Exact
            // meter equality is covered by identical samples above:
            // the meter only ever reads the output samples.)
            assertEquals(
                minOf(old.levels.size, new.levels.size),
                old.levels.zip(new.levels).count { (a, b) -> a == b },
            )
        }
    }

    private data class Case(
        val settings: DspSettings,
        val gain: Float,
        val bypassed: Boolean = false,
    )

    private fun assertEquivalent(
        encoding: Int,
        metering: Boolean,
        case: Case,
        label: String,
        channels: Int = 2,
        buffers: List<ByteArray>? = null,
    ) {
        val old = OldChain(metering)
        val new = NewChain(metering)
        old.configure(encoding, channels)
        new.configure(encoding, channels)
        old.apply(case.settings, case.bypassed)
        old.gain.setGain(case.gain)
        new.processor.apply(case.settings, case.bypassed)
        new.processor.setGain(case.gain)
        val inputs = buffers ?: (0 until 4).map {
            testBuffer(encoding, seed = it, channels = channels)
        }
        for ((index, input) in inputs.withIndex()) {
            assertArrayEquals(
                "$label encoding=$encoding metering=$metering buffer=$index",
                old.process(input),
                new.process(input),
            )
        }
    }

    /** Deterministic mixed sine + noise, past full scale in places. */
    private fun testBuffer(encoding: Int, seed: Int, channels: Int = 2): ByteArray {
        val frames = 4_800
        val random = Random(seed)
        val samples = FloatArray(frames * channels)
        for (frame in 0 until frames) {
            val value = (
                0.9 * sin(2 * PI * 110 * frame / SAMPLE_RATE) +
                    0.6 * sin(2 * PI * 3_000 * frame / SAMPLE_RATE) +
                    (random.nextFloat() - 0.5f) * 0.4
                ).toFloat()
            for (ch in 0 until channels) {
                samples[frame * channels + ch] = if (ch == 0) value else value * 0.7f
            }
        }
        val bytesPerSample = if (encoding == C.ENCODING_PCM_16BIT) 2 else 4
        val buffer = ByteBuffer.allocate(samples.size * bytesPerSample)
            .order(ByteOrder.nativeOrder())
        for (sample in samples) {
            if (encoding == C.ENCODING_PCM_16BIT) {
                buffer.putShort(
                    (sample.coerceIn(-1f, 1f) * 32767f).toInt().toShort(),
                )
            } else {
                buffer.putFloat(sample)
            }
        }
        return buffer.array()
    }

    private companion object {
        const val SAMPLE_RATE = 48_000

        fun wrap(bytes: ByteArray): ByteBuffer =
            ByteBuffer.allocateDirect(bytes.size)
                .order(ByteOrder.nativeOrder())
                .put(bytes)
                .apply { flip() }

        fun drainBytes(processor: AudioProcessor): ByteArray {
            val out = processor.output
            val bytes = ByteArray(out.remaining())
            out.get(bytes)
            return bytes
        }
    }
}
