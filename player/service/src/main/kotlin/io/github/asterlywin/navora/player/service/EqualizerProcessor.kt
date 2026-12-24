@file:OptIn(UnstableApi::class)

package io.github.asterlywin.navora.player.service

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import io.github.asterlywin.navora.core.dspmath.Biquad
import io.github.asterlywin.navora.core.dspmath.EqualizerSettings
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 10-band peaking equalizer in the player's own audio path: one octave-wide biquad per
 * band in the decoded audio, before Android's mixer — the same sound on every phone.
 *
 * Adapted from Podium's EqualizerProcessor (GHOSTxASR/podium-music-player, GPL-3.0;
 * credited in NOTICE): off or flat passes audio through untouched; boosting lowers
 * everything first by the curve's peak so a boost never clips; changes apply live.
 * Filter math lives in core:dsp-math so it is unit-tested on the JVM.
 */
class EqualizerProcessor : BaseAudioProcessor() {

    @Volatile private var settings: EqualizerSettings = EqualizerSettings()
    @Volatile private var filters: Filters? = null
    private var sampleRate = 0
    private var channels = 0
    private var encoding = C.ENCODING_INVALID

    /** Called from any thread; the next buffer is shaped by it. */
    fun update(settings: EqualizerSettings) {
        if (settings == this.settings) return
        this.settings = settings
        filters = if (sampleRate > 0) {
            Filters.of(settings, sampleRate, channels, previous = filters)
        } else {
            null
        }
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT &&
            inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT
        ) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        sampleRate = inputAudioFormat.sampleRate
        channels = inputAudioFormat.channelCount
        encoding = inputAudioFormat.encoding
        filters = Filters.of(settings, sampleRate, channels, previous = null)
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val bytes = inputBuffer.remaining()
        if (bytes == 0) return
        if (channels <= 0 || sampleRate <= 0) {
            val out = replaceOutputBuffer(bytes)
            out.put(inputBuffer)
            out.flip()
            return
        }
        val out = replaceOutputBuffer(bytes)
        val shape = filters?.takeIf { settings.isAudible }
        if (shape == null) {
            out.put(inputBuffer)
        } else {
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
        }
        out.flip()
    }

    override fun onFlush() {
        filters?.clearState()
    }

    override fun onReset() {
        filters = null
        sampleRate = 0
        channels = 0
        encoding = C.ENCODING_INVALID
    }

    /** The bands' filters for one sample rate, with each channel's memory and headroom. */
    internal class Filters private constructor(
        private val b0: FloatArray,
        private val b1: FloatArray,
        private val b2: FloatArray,
        private val a1: FloatArray,
        private val a2: FloatArray,
        private val preamp: Float,
        channels: Int,
        previous: Filters?,
    ) {
        private val bands: Int = b0.size
        private val z1: FloatArray =
            previous?.z1?.takeIf { it.size == bands * channels } ?: FloatArray(bands * channels)
        private val z2: FloatArray =
            previous?.z2?.takeIf { it.size == bands * channels } ?: FloatArray(bands * channels)

        fun process(channel: Int, sample: Float): Float {
            var x = sample * preamp
            val base = channel * bands
            for (b in 0 until bands) {
                val i = base + b
                val y = b0[b] * x + z1[i]
                z1[i] = b1[b] * x - a1[b] * y + z2[i]
                z2[i] = b2[b] * x - a2[b] * y
                x = y
            }
            return x
        }

        fun clearState() {
            z1.fill(0f)
            z2.fill(0f)
        }

        companion object {
            fun of(
                settings: EqualizerSettings,
                sampleRate: Int,
                channels: Int,
                previous: Filters?,
            ): Filters {
                val active = EqualizerSettings.BANDS_HZ.indices.filter {
                    settings.gainsDb[it] != 0f &&
                        EqualizerSettings.BANDS_HZ[it] < sampleRate * 0.45
                }
                val coefficients = active.map {
                    Biquad.peaking(
                        EqualizerSettings.BANDS_HZ[it].toDouble(),
                        settings.gainsDb[it].toDouble(),
                        sampleRate.toDouble(),
                    )
                }
                return Filters(
                    b0 = FloatArray(active.size) { coefficients[it][0].toFloat() },
                    b1 = FloatArray(active.size) { coefficients[it][1].toFloat() },
                    b2 = FloatArray(active.size) { coefficients[it][2].toFloat() },
                    a1 = FloatArray(active.size) { coefficients[it][3].toFloat() },
                    a2 = FloatArray(active.size) { coefficients[it][4].toFloat() },
                    preamp = Biquad.headroomGain(coefficients, sampleRate.toDouble()),
                    channels = channels,
                    previous = previous,
                )
            }
        }
    }
}
