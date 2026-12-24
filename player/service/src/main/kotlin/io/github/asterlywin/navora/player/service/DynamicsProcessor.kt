@file:OptIn(UnstableApi::class)

package io.github.asterlywin.navora.player.service

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import io.github.asterlywin.navora.core.dspmath.ChannelMix
import io.github.asterlywin.navora.core.dspmath.DspSettings
import io.github.asterlywin.navora.core.dspmath.LevelMeter
import io.github.asterlywin.navora.core.dspmath.LevelReading
import io.github.asterlywin.navora.core.dspmath.PeakLimiter
import io.github.asterlywin.navora.core.dspmath.PeakNormalizer
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * The last DSP stage: balance/mono, the peak normalizer (online analysis),
 * the playback limiter, and the level meter tap — in that order, so the
 * meter shows what really leaves the player and the limiter sees the final
 * signal. Math lives in core:dsp-math (unit-tested); this class only moves
 * samples. The hot loop allocates nothing; the meter publishes at most
 * every [METER_INTERVAL_MS] and only while someone collects it.
 */
class DynamicsProcessor(
    private val onLevel: (LevelReading) -> Unit,
) : BaseAudioProcessor() {

    @Volatile private var settings: DspSettings = DspSettings()
    @Volatile private var bypassed: Boolean = false

    private val limiter = PeakLimiter()
    private val normalizer = PeakNormalizer()
    private val meter = LevelMeter()

    private var sampleRate = 0
    private var channels = 0
    private var encoding = C.ENCODING_INVALID
    private var riseCoeff = 0f
    private var frame = FloatArray(0)

    // Waveform strip: peak of each ~50 ms slice, ring of the last 64.
    private val waveform = FloatArray(WAVEFORM_BUCKETS)
    private var waveformIndex = 0
    private var slicePeak = 0f
    private var sliceFrames = 0
    private var lastPublishMs = 0L

    fun update(settings: DspSettings) {
        val safe = settings.sanitized()
        if (safe == this.settings) return
        this.settings = safe
        if (sampleRate > 0) configureDynamics()
    }

    fun setBypassed(bypassed: Boolean) {
        this.bypassed = bypassed
    }

    /** New track: restart the normalizer's analysis, seeded by the peak tag. */
    fun onTrackChanged(seedPeak: Float?) {
        normalizer.reset(seedPeak)
        limiter.reset()
    }

    private fun configureDynamics() {
        limiter.configure(sampleRate, settings.limiterCeilingDb)
        normalizer.configure(settings.normalizerTargetDb)
        // Normalizer gain rises over ~2 s of audio, never pumps.
        riseCoeff = if (sampleRate > 0) 1f / (sampleRate * 2f) else 0f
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
        frame = FloatArray(channels.coerceAtLeast(0))
        configureDynamics()
        return inputAudioFormat
    }

    private val active: Boolean
        get() = !bypassed && (settings.limiterEnabled || settings.normalizerEnabled ||
            settings.balance != 0f || settings.mono)

    override fun queueInput(inputBuffer: ByteBuffer) {
        val bytes = inputBuffer.remaining()
        if (bytes == 0) return
        val out = replaceOutputBuffer(bytes)
        if (channels <= 0 || sampleRate <= 0) {
            out.put(inputBuffer)
            out.flip()
            return
        }
        val input = inputBuffer.order(ByteOrder.nativeOrder())
        val bytesPerSample = if (encoding == C.ENCODING_PCM_16BIT) 2 else 4
        meter.reset()
        while (input.remaining() >= bytesPerSample * channels) {
            for (ch in 0 until channels) {
                frame[ch] = if (encoding == C.ENCODING_PCM_16BIT) {
                    input.getShort() / 32768f
                } else {
                    input.getFloat().let { if (it.isFinite()) it else 0f }
                }
            }
            if (active) processFrame()
            for (ch in 0 until channels) {
                val y = frame[ch].coerceIn(-1f, 1f)
                meter.add(y)
                val a = abs(y)
                if (a > slicePeak) slicePeak = a
                if (encoding == C.ENCODING_PCM_16BIT) {
                    out.putShort((y * 32767f).coerceIn(-32768f, 32767f).toInt().toShort())
                } else {
                    out.putFloat(y)
                }
            }
            sliceFrames++
            if (sliceFrames >= sampleRate / 20) { // ~50 ms slice
                waveform[waveformIndex] = slicePeak.coerceAtMost(1f)
                waveformIndex = (waveformIndex + 1) % WAVEFORM_BUCKETS
                slicePeak = 0f
                sliceFrames = 0
            }
        }
        while (input.hasRemaining()) out.put(input.get())
        out.flip()
        publishLevel()
    }

    private fun processFrame() {
        val s = settings
        if (s.mono && channels >= 2) {
            val mixed = ChannelMix.mono(frame[0], frame[1])
            frame[0] = mixed
            frame[1] = mixed
        }
        if (s.balance != 0f && channels >= 2) {
            val (left, right) = ChannelMix.balanceGains(s.balance)
            frame[0] *= left
            frame[1] *= right
        }
        var peak = 0f
        for (ch in 0 until channels) {
            val a = abs(frame[ch])
            if (a > peak) peak = a
        }
        var gain = 1f
        if (s.normalizerEnabled) gain *= normalizer.gainForFrame(peak, riseCoeff)
        if (s.limiterEnabled) gain *= limiter.gainForFrame(peak * gain)
        if (gain != 1f) {
            for (ch in 0 until channels) frame[ch] *= gain
        }
    }

    private fun publishLevel() {
        val now = System.currentTimeMillis()
        if (now - lastPublishMs < METER_INTERVAL_MS) return
        lastPublishMs = now
        val reading = meter.reading()
        val strip = List(WAVEFORM_BUCKETS) { i ->
            waveform[(waveformIndex + i) % WAVEFORM_BUCKETS]
        }
        onLevel(reading.copy(waveform = strip))
    }

    override fun onFlush() {
        limiter.reset()
    }

    override fun onReset() {
        sampleRate = 0
        channels = 0
        encoding = C.ENCODING_INVALID
        frame = FloatArray(0)
        waveform.fill(0f)
        slicePeak = 0f
        sliceFrames = 0
    }

    companion object {
        const val WAVEFORM_BUCKETS = 64
        const val METER_INTERVAL_MS = 100L
    }
}
