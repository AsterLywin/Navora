@file:OptIn(UnstableApi::class)

package io.github.asterlywin.navora.player.service

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * A plain linear gain stage, used for ReplayGain. The service sets [gain] per track
 * from the tags (math in core:dsp-math); 1.0 passes audio through untouched.
 * Gain changes are ramped over ~50 ms so track changes never click.
 */
class GainProcessor : BaseAudioProcessor() {

    private val stage = GainStage()
    private var channels = 0
    private var encoding = C.ENCODING_INVALID

    /** Bit-perfect: samples pass through exactly as decoded. */
    fun setBypassed(bypassed: Boolean) {
        stage.setBypassed(bypassed)
    }

    fun setGain(gain: Float) {
        stage.setGain(gain)
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT &&
            inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT
        ) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        channels = inputAudioFormat.channelCount
        encoding = inputAudioFormat.encoding
        stage.configure(inputAudioFormat.sampleRate)
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val bytes = inputBuffer.remaining()
        if (bytes == 0) return
        if (channels <= 0) { // unconfigured/invalid format: pass through, never loop
            val out = replaceOutputBuffer(bytes)
            out.put(inputBuffer)
            out.flip()
            return
        }
        val out = replaceOutputBuffer(bytes)
        if (!stage.active) {
            out.put(inputBuffer)
            out.flip()
            return
        }
        val input = inputBuffer.order(ByteOrder.nativeOrder())
        if (encoding == C.ENCODING_PCM_16BIT) {
            while (input.remaining() >= 2 * channels) {
                stage.stepFrame()
                for (ch in 0 until channels) {
                    val y = input.getShort() / 32768f * stage.currentGain
                    out.putShort((y * 32767f).coerceIn(-32768f, 32767f).toInt().toShort())
                }
            }
        } else {
            while (input.remaining() >= 4 * channels) {
                stage.stepFrame()
                for (ch in 0 until channels) {
                    val sample = input.getFloat()
                    out.putFloat(
                        if (sample.isFinite()) {
                            (sample * stage.currentGain).coerceIn(-1f, 1f)
                        } else {
                            0f
                        },
                    )
                }
            }
        }
        while (input.hasRemaining()) out.put(input.get())
        out.flip()
    }

    override fun onReset() {
        channels = 0
        encoding = C.ENCODING_INVALID
        stage.reset()
    }
}

/**
 * The gain stage without byte IO, shared by [GainProcessor] and the
 * single-pass [DspChainProcessor]. The ramp advances once per frame
 * and only while the stage is active: bypassed (or settled at 1.0)
 * buffers leave [currentGain] where it was, exactly as the separate
 * processor did.
 */
internal class GainStage {

    @Volatile private var targetGain: Float = 1f
    @Volatile private var bypassed: Boolean = false

    var currentGain: Float = 1f
        private set
    private var rampStep: Float = 0f

    fun setBypassed(bypassed: Boolean) {
        this.bypassed = bypassed
    }

    fun setGain(gain: Float) {
        targetGain = if (gain.isFinite()) gain.coerceIn(0f, 4f) else 1f
    }

    fun configure(sampleRate: Int) {
        // Ramp across roughly 50 ms of audio.
        rampStep = 1f / (sampleRate * 0.05f).coerceAtLeast(1f)
    }

    /** False = byte-identical passthrough (bypassed, or settled at 1.0). */
    val active: Boolean
        get() = !bypassed && !(targetGain == 1f && currentGain == 1f)

    /** Advance the ramp by one frame; call before shaping the frame. */
    fun stepFrame() {
        val diff = targetGain - currentGain
        currentGain = when {
            diff > rampStep -> currentGain + rampStep
            diff < -rampStep -> currentGain - rampStep
            else -> targetGain
        }
    }

    fun reset() {
        currentGain = targetGain
    }
}
