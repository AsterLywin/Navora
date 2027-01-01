@file:OptIn(UnstableApi::class)

package io.github.asterlywin.navora.player.service

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import io.github.asterlywin.navora.core.dspmath.Biquad
import io.github.asterlywin.navora.core.dspmath.EqQuality
import io.github.asterlywin.navora.core.dspmath.EqualizerSettings
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.pow

/**
 * 20-band peaking equalizer (31.5 Hz–22 kHz, ±15 dB) in the player's own audio
 * path: half-octave biquads in the decoded audio, before Android's mixer — the
 * same sound on every phone. Phase 1's 10-band design was adapted from
 * Podium's EqualizerProcessor (GHOSTxASR/podium-music-player, GPL-3.0;
 * credited in NOTICE); the 20-band layout, preamp and quality levels are
 * Navora's. Filter math lives in core:dsp-math so it is unit-tested.
 *
 * Off, flat or bypassed (bit-perfect) passes audio through untouched.
 * Boosting lowers everything first by the curve's peak so it never clips;
 * the user's preamp is applied after that headroom. Changes apply live.
 * The hot loop allocates nothing.
 */
class EqualizerProcessor : BaseAudioProcessor() {

    private val stage = EqStage()
    private var channels = 0
    private var encoding = C.ENCODING_INVALID

    /** Called from any thread; the next buffer is shaped by it. */
    fun update(settings: EqualizerSettings) {
        stage.update(settings)
    }

    /** Bit-perfect: samples pass through exactly as decoded. */
    fun setBypassed(bypassed: Boolean) {
        stage.setBypassed(bypassed)
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT &&
            inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT
        ) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        channels = inputAudioFormat.channelCount
        encoding = inputAudioFormat.encoding
        stage.configure(inputAudioFormat.sampleRate, channels)
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val bytes = inputBuffer.remaining()
        if (bytes == 0) return
        val shape = stage.prepareBuffer()
        val out = replaceOutputBuffer(bytes)
        if (channels <= 0 || stage.sampleRate <= 0 || shape == null) {
            out.put(inputBuffer)
            out.flip()
            return
        }
        val input = inputBuffer.order(ByteOrder.nativeOrder())
        if (encoding == C.ENCODING_PCM_16BIT) {
            while (input.remaining() >= 2 * channels) {
                for (ch in 0 until channels) {
                    val y = shape.process(ch, input.getShort() / 32768f)
                    out.putShort((y * 32767f).coerceIn(-32768f, 32767f).toInt().toShort())
                }
            }
        } else {
            while (input.remaining() >= 4 * channels) {
                for (ch in 0 until channels) {
                    out.putFloat(shape.process(ch, input.getFloat()).coerceIn(-1f, 1f))
                }
            }
        }
        while (input.hasRemaining()) out.put(input.get())
        out.flip()
    }

    override fun onFlush() {
        stage.flush()
    }

    override fun onReset() {
        stage.reset()
        channels = 0
        encoding = C.ENCODING_INVALID
    }

    /**
     * The bands' filters for one sample rate. HIGH/ULTRA cascade two half-gain
     * sections per band; ULTRA keeps coefficients and state in float64.
     */
    internal class Filters private constructor(
        private val sections: Int,
        coefficients: List<DoubleArray>,
        private val preamp: Double,
        private val doublePrecision: Boolean,
        channels: Int,
        previous: Filters?,
    ) {
        // Float path (ECONOMY/STANDARD/HIGH) keeps everything in FloatArray:
        // no per-sample conversions in the hot loop.
        private val fb0 = FloatArray(sections) { coefficients[it][0].toFloat() }
        private val fb1 = FloatArray(sections) { coefficients[it][1].toFloat() }
        private val fb2 = FloatArray(sections) { coefficients[it][2].toFloat() }
        private val fa1 = FloatArray(sections) { coefficients[it][3].toFloat() }
        private val fa2 = FloatArray(sections) { coefficients[it][4].toFloat() }
        private val fz1: FloatArray =
            previous?.fz1?.takeIf { it.size == sections * channels }
                ?: FloatArray(sections * channels)
        private val fz2: FloatArray =
            previous?.fz2?.takeIf { it.size == sections * channels }
                ?: FloatArray(sections * channels)

        // ULTRA path: float64 coefficients and state.
        private val db0 = DoubleArray(sections) { coefficients[it][0] }
        private val db1 = DoubleArray(sections) { coefficients[it][1] }
        private val db2 = DoubleArray(sections) { coefficients[it][2] }
        private val da1 = DoubleArray(sections) { coefficients[it][3] }
        private val da2 = DoubleArray(sections) { coefficients[it][4] }
        private val dz1: DoubleArray =
            previous?.dz1?.takeIf { it.size == sections * channels }
                ?: DoubleArray(sections * channels)
        private val dz2: DoubleArray =
            previous?.dz2?.takeIf { it.size == sections * channels }
                ?: DoubleArray(sections * channels)

        fun process(channel: Int, sample: Float): Float {
            if (!sample.isFinite()) return 0f
            val base = channel * sections
            if (doublePrecision) {
                var x = sample * preamp
                for (b in 0 until sections) {
                    val i = base + b
                    val y = db0[b] * x + dz1[i]
                    dz1[i] = db1[b] * x - da1[b] * y + dz2[i]
                    dz2[i] = db2[b] * x - da2[b] * y
                    x = y
                }
                return if (x.isFinite()) x.toFloat() else 0f
            }
            var x = sample * preamp.toFloat()
            for (b in 0 until sections) {
                val i = base + b
                val y = fb0[b] * x + fz1[i]
                fz1[i] = fb1[b] * x - fa1[b] * y + fz2[i]
                fz2[i] = fb2[b] * x - fa2[b] * y
                x = y
            }
            return if (x.isFinite()) x else 0f
        }

        fun clearState() {
            fz1.fill(0f)
            fz2.fill(0f)
            dz1.fill(0.0)
            dz2.fill(0.0)
        }

        companion object {
            fun of(
                settings: EqualizerSettings,
                sampleRate: Int,
                channels: Int,
                previous: Filters?,
            ): Filters {
                val cascade = when (settings.quality) {
                    EqQuality.ECONOMY, EqQuality.STANDARD -> 1
                    EqQuality.HIGH, EqQuality.ULTRA -> 2
                }
                val active = EqualizerSettings.BANDS_HZ.indices.filter {
                    settings.gainsDb[it] != 0f &&
                        EqualizerSettings.BANDS_HZ[it] < sampleRate * 0.45
                }
                val coefficients = ArrayList<DoubleArray>(active.size * cascade)
                for (band in active) {
                    val gain = settings.gainsDb[band].toDouble() / cascade
                    repeat(cascade) {
                        coefficients += Biquad.peaking(
                            EqualizerSettings.BANDS_HZ[band],
                            gain,
                            sampleRate.toDouble(),
                            q = Biquad.HALF_OCTAVE_Q,
                        )
                    }
                }
                val headroom = when (settings.quality) {
                    // Cheapest: the highest band gain bounds the curve well
                    // enough for half-octave bands; no curve measurement.
                    EqQuality.ECONOMY -> {
                        val peakDb = active.maxOfOrNull { settings.gainsDb[it] } ?: 0f
                        10.0.pow(-peakDb.coerceAtLeast(0f) / 20.0)
                    }
                    else -> Biquad.headroomGain(coefficients, sampleRate.toDouble()).toDouble()
                }
                val userPreamp = 10.0.pow(
                    (if (settings.preampDb.isFinite()) settings.preampDb else 0f) / 20.0,
                )
                return Filters(
                    sections = coefficients.size,
                    coefficients = coefficients,
                    preamp = headroom * userPreamp,
                    doublePrecision = settings.quality == EqQuality.ULTRA,
                    channels = channels.coerceAtLeast(0),
                    previous = previous,
                )
            }
        }
    }
}

/**
 * The equalizer stage without byte IO, shared by [EqualizerProcessor]
 * and the single-pass [DspChainProcessor] so both shape samples with
 * exactly the same filters and state. Audio-thread confined apart
 * from the published settings/bypass flag: update() only publishes;
 * filters are (re)built in prepareBuffer()/configure(). Building them
 * on the caller's thread raced the audio loop over the shared state
 * arrays and read sampleRate/channels with no happens-before edge.
 */
internal class EqStage {

    @Volatile private var settings: EqualizerSettings = EqualizerSettings()
    @Volatile private var bypassed: Boolean = false
    private var filters: EqualizerProcessor.Filters? = null
    private var appliedSettings: EqualizerSettings? = null

    var sampleRate: Int = 0
        private set
    private var channels = 0

    fun update(settings: EqualizerSettings) {
        this.settings = settings
    }

    fun setBypassed(bypassed: Boolean) {
        this.bypassed = bypassed
    }

    fun configure(sampleRate: Int, channels: Int) {
        this.sampleRate = sampleRate
        this.channels = channels
        appliedSettings = settings
        filters = EqualizerProcessor.Filters.of(
            settings, sampleRate, channels, previous = null,
        )
    }

    /**
     * Audio-thread, once per buffer: rebuild filters if the settings
     * moved (even while bypassed, as before), then return the filters
     * to shape with, or null for byte-identical passthrough.
     */
    fun prepareBuffer(): EqualizerProcessor.Filters? {
        if (sampleRate > 0 && appliedSettings != settings) {
            appliedSettings = settings
            filters = EqualizerProcessor.Filters.of(
                settings, sampleRate, channels, previous = filters,
            )
        }
        return if (bypassed) {
            null
        } else {
            filters?.takeIf { settings.isAudible }
        }
    }

    fun flush() {
        filters?.clearState()
    }

    fun reset() {
        filters = null
        appliedSettings = null
        sampleRate = 0
        channels = 0
    }
}
