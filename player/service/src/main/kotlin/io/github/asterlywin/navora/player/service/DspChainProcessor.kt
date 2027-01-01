@file:OptIn(UnstableApi::class)

package io.github.asterlywin.navora.player.service

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import io.github.asterlywin.navora.core.dspmath.DspSettings
import io.github.asterlywin.navora.core.dspmath.LevelReading
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * The whole DSP chain — equalizer, ReplayGain gain, dynamics — as ONE
 * audio processor (playback-stability item 5). The three stages used
 * to be three processors in a row, so every buffer was converted
 * bytes->float and back three times (and copied between stages);
 * here samples are converted once, shaped by the same stage cores
 * ([EqStage], [GainStage], [DynamicsStage]) in the same order, and
 * converted back once.
 *
 * Output is identical to the three-processor chain, including its
 * intermediate steps: the float path keeps the per-stage clamps
 * (EQ output and gain output were each coerced to -1..1 before the
 * next stage saw them), and the 16-bit path keeps the per-stage
 * quantization round-trip (a stage's output short, divided by 32768,
 * is exactly what the next stage read). When every stage is inactive
 * the buffer passes through byte-identical, with only the meter tap
 * reading it while someone collects the level. The hot loop
 * allocates nothing.
 *
 * This processor only ever sits in the non-offload player: with all
 * DSP off/flat the service builds the offload player with no
 * processors at all (item 1), so nothing here can block offload.
 */
class DspChainProcessor(
    onLevel: (LevelReading) -> Unit,
    /**
     * Whether anyone collects the level meter right now (the service
     * passes the StateFlow's subscription count).
     */
    hasMeterSubscribers: () -> Boolean = { false },
) : BaseAudioProcessor() {

    private val eq = EqStage()
    private val gain = GainStage()
    private val dynamics = DynamicsStage(onLevel, hasMeterSubscribers)

    private var channels = 0
    private var encoding = C.ENCODING_INVALID
    private var frame = FloatArray(0)

    /** Apply the whole DSP state; each stage publishes to its core. */
    fun apply(settings: DspSettings, bypassed: Boolean) {
        eq.update(settings.equalizer)
        eq.setBypassed(bypassed)
        gain.setBypassed(bypassed)
        dynamics.update(settings)
        dynamics.setBypassed(bypassed)
    }

    /** ReplayGain linear gain for the current track (ramped). */
    fun setGain(gain: Float) {
        this.gain.setGain(gain)
    }

    /** New track: restart the normalizer's analysis, seeded by the peak tag. */
    fun onTrackChanged(seedPeak: Float?) {
        dynamics.onTrackChanged(seedPeak)
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT &&
            inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT
        ) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        channels = inputAudioFormat.channelCount
        encoding = inputAudioFormat.encoding
        frame = FloatArray(channels.coerceAtLeast(0))
        // Same order the sink configured the three processors in.
        eq.configure(inputAudioFormat.sampleRate, channels)
        gain.configure(inputAudioFormat.sampleRate)
        dynamics.configure(inputAudioFormat.sampleRate, channels)
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val bytes = inputBuffer.remaining()
        if (bytes == 0) return
        // Per-buffer stage preparation, as each processor did at the
        // head of its own queueInput: EQ filter rebuild on a settings
        // change, dynamics pending settings/track reset.
        val shape = eq.prepareBuffer()
        dynamics.applyPending()
        val out = replaceOutputBuffer(bytes)
        if (channels <= 0 || dynamics.sampleRate <= 0) {
            out.put(inputBuffer)
            out.flip()
            return
        }
        val eqActive = shape != null
        val gainActive = gain.active
        val dynamicsActive = dynamics.active
        if (!eqActive && !gainActive && !dynamicsActive) {
            passthroughWithMeterTap(inputBuffer, out)
            return
        }
        val input = inputBuffer.order(ByteOrder.nativeOrder())
        val metering = dynamics.hasMeterSubscribers()
        if (metering) dynamics.beginMeterBuffer()
        if (encoding == C.ENCODING_PCM_16BIT) {
            queueInput16(input, out, shape, gainActive, dynamicsActive, metering)
        } else {
            queueInputFloat(input, out, shape, gainActive, dynamicsActive, metering)
        }
        while (input.hasRemaining()) out.put(input.get())
        out.flip()
        // The dynamics stage published after every active buffer and
        // after every metered passthrough buffer; the metered case
        // above covers both (publishLevel itself checks subscribers
        // and the 100 ms cadence). With dynamics inactive and no
        // subscribers it published nothing, and neither do we.
        if (dynamicsActive || metering) dynamics.publishLevel()
    }

    /**
     * Every stage inactive: byte-identical copy, meter tap read-only
     * while someone collects it — the old chain's behaviour when the
     * dynamics stage was inactive and EQ/gain passed through.
     */
    private fun passthroughWithMeterTap(inputBuffer: ByteBuffer, out: ByteBuffer) {
        if (!dynamics.hasMeterSubscribers()) {
            out.put(inputBuffer)
            out.flip()
            return
        }
        val scan = inputBuffer.duplicate().order(ByteOrder.nativeOrder())
        out.put(inputBuffer)
        out.flip()
        dynamics.beginMeterBuffer()
        val bytesPerSample = if (encoding == C.ENCODING_PCM_16BIT) 2 else 4
        while (scan.remaining() >= bytesPerSample * channels) {
            for (ch in 0 until channels) {
                val y = if (encoding == C.ENCODING_PCM_16BIT) {
                    scan.getShort() / 32768f
                } else {
                    scan.getFloat().let { if (it.isFinite()) it else 0f }
                }.coerceIn(-1f, 1f)
                dynamics.meterSample(y)
            }
            dynamics.endMeterFrame()
        }
        dynamics.publishLevel()
    }

    private fun queueInputFloat(
        input: ByteBuffer,
        out: ByteBuffer,
        shape: EqualizerProcessor.Filters?,
        gainActive: Boolean,
        dynamicsActive: Boolean,
        metering: Boolean,
    ) {
        while (input.remaining() >= 4 * channels) {
            if (gainActive) gain.stepFrame()
            for (ch in 0 until channels) {
                var x = input.getFloat()
                if (shape != null) {
                    // The EQ processor coerced its float output.
                    x = shape.process(ch, x).coerceIn(-1f, 1f)
                }
                if (gainActive) {
                    // The gain processor zeroed non-finite samples
                    // and coerced its output.
                    x = if (x.isFinite()) {
                        (x * gain.currentGain).coerceIn(-1f, 1f)
                    } else {
                        0f
                    }
                }
                if (dynamicsActive) {
                    // The dynamics stage read non-finite as 0.
                    frame[ch] = if (x.isFinite()) x else 0f
                } else {
                    if (metering) {
                        dynamics.meterSample(
                            (if (x.isFinite()) x else 0f).coerceIn(-1f, 1f),
                        )
                    }
                    out.putFloat(x)
                }
            }
            if (dynamicsActive) {
                dynamics.processFrame(frame)
                for (ch in 0 until channels) {
                    val y = frame[ch].coerceIn(-1f, 1f)
                    if (metering) dynamics.meterSample(y)
                    out.putFloat(y)
                }
            }
            if (metering) dynamics.endMeterFrame()
        }
    }

    private fun queueInput16(
        input: ByteBuffer,
        out: ByteBuffer,
        shape: EqualizerProcessor.Filters?,
        gainActive: Boolean,
        dynamicsActive: Boolean,
        metering: Boolean,
    ) {
        while (input.remaining() >= 2 * channels) {
            if (gainActive) gain.stepFrame()
            for (ch in 0 until channels) {
                var x = input.getShort() / 32768f
                // Int, not Short?, so the hot loop never boxes.
                var quantized = Int.MIN_VALUE
                if (shape != null) {
                    // The EQ processor wrote a short; the next stage
                    // read that short back as short / 32768.
                    quantized = quantize16(shape.process(ch, x)).toInt()
                    x = quantized / 32768f
                }
                if (gainActive) {
                    quantized = quantize16(x * gain.currentGain).toInt()
                    x = quantized / 32768f
                }
                if (dynamicsActive) {
                    frame[ch] = x
                } else {
                    // Dynamics inactive passed the previous stage's
                    // short through untouched; the meter read it as
                    // short / 32768, coerced.
                    // Reached only when EQ or gain shaped the
                    // sample, so quantized always holds its short.
                    if (metering) {
                        dynamics.meterSample((quantized / 32768f).coerceIn(-1f, 1f))
                    }
                    out.putShort(quantized.toShort())
                }
            }
            if (dynamicsActive) {
                dynamics.processFrame(frame)
                for (ch in 0 until channels) {
                    val y = frame[ch].coerceIn(-1f, 1f)
                    if (metering) dynamics.meterSample(y)
                    out.putShort(quantize16(y))
                }
            }
            if (metering) dynamics.endMeterFrame()
        }
    }

    override fun onFlush() {
        eq.flush()
        dynamics.flush()
    }

    override fun onReset() {
        eq.reset()
        gain.reset()
        dynamics.reset()
        channels = 0
        encoding = C.ENCODING_INVALID
        frame = FloatArray(0)
    }

    private companion object {
        /** The 16-bit write every stage used: scale, clamp, truncate. */
        fun quantize16(y: Float): Short =
            (y * 32767f).coerceIn(-32768f, 32767f).toInt().toShort()
    }
}
