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
 * every [DynamicsStage.METER_INTERVAL_MS] and only while someone collects it.
 */
class DynamicsProcessor(
    onLevel: (LevelReading) -> Unit,
    /**
     * Whether anyone collects the level meter right now (the service passes
     * the StateFlow's subscription count). With no subscribers and no active
     * processing, audio passes through byte-identical and nothing publishes.
     */
    hasMeterSubscribers: () -> Boolean = { true },
) : BaseAudioProcessor() {

    private val stage = DynamicsStage(onLevel, hasMeterSubscribers)
    private var channels = 0
    private var encoding = C.ENCODING_INVALID
    private var frame = FloatArray(0)

    fun update(settings: DspSettings) {
        stage.update(settings)
    }

    fun setBypassed(bypassed: Boolean) {
        stage.setBypassed(bypassed)
    }

    /** New track: restart the normalizer's analysis, seeded by the peak tag. */
    fun onTrackChanged(seedPeak: Float?) {
        stage.onTrackChanged(seedPeak)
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
        stage.configure(inputAudioFormat.sampleRate, channels)
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val bytes = inputBuffer.remaining()
        if (bytes == 0) return
        stage.applyPending()
        val out = replaceOutputBuffer(bytes)
        if (channels <= 0 || stage.sampleRate <= 0) {
            out.put(inputBuffer)
            out.flip()
            return
        }
        if (!stage.active) {
            // Inactive/bypassed: byte-identical passthrough, no float
            // round-trip. The meter still taps the samples read-only, and
            // only while someone actually collects it.
            if (!stage.hasMeterSubscribers()) {
                out.put(inputBuffer)
                out.flip()
                return
            }
            val scan = inputBuffer.duplicate().order(ByteOrder.nativeOrder())
            out.put(inputBuffer)
            out.flip()
            stage.beginMeterBuffer()
            val scanBytesPerSample = if (encoding == C.ENCODING_PCM_16BIT) 2 else 4
            while (scan.remaining() >= scanBytesPerSample * channels) {
                for (ch in 0 until channels) {
                    val y = if (encoding == C.ENCODING_PCM_16BIT) {
                        scan.getShort() / 32768f
                    } else {
                        scan.getFloat().let { if (it.isFinite()) it else 0f }
                    }.coerceIn(-1f, 1f)
                    stage.meterSample(y)
                }
                stage.endMeterFrame()
            }
            stage.publishLevel()
            return
        }
        val input = inputBuffer.order(ByteOrder.nativeOrder())
        val bytesPerSample = if (encoding == C.ENCODING_PCM_16BIT) 2 else 4
        // Meter/waveform work per sample only while someone collects it;
        // with the DSP page closed it was pure hot-loop overhead.
        val metering = stage.hasMeterSubscribers()
        if (metering) stage.beginMeterBuffer()
        while (input.remaining() >= bytesPerSample * channels) {
            for (ch in 0 until channels) {
                frame[ch] = if (encoding == C.ENCODING_PCM_16BIT) {
                    input.getShort() / 32768f
                } else {
                    input.getFloat().let { if (it.isFinite()) it else 0f }
                }
            }
            stage.processFrame(frame)
            for (ch in 0 until channels) {
                val y = frame[ch].coerceIn(-1f, 1f)
                if (metering) stage.meterSample(y)
                if (encoding == C.ENCODING_PCM_16BIT) {
                    out.putShort((y * 32767f).coerceIn(-32768f, 32767f).toInt().toShort())
                } else {
                    out.putFloat(y)
                }
            }
            if (metering) stage.endMeterFrame()
        }
        while (input.hasRemaining()) out.put(input.get())
        out.flip()
        stage.publishLevel()
    }

    override fun onFlush() {
        stage.flush()
    }

    override fun onReset() {
        stage.reset()
        channels = 0
        encoding = C.ENCODING_INVALID
        frame = FloatArray(0)
    }

    companion object {
        const val WAVEFORM_BUCKETS = DynamicsStage.WAVEFORM_BUCKETS
        const val METER_INTERVAL_MS = DynamicsStage.METER_INTERVAL_MS
    }
}

/**
 * The dynamics stage without byte IO, shared by [DynamicsProcessor]
 * and the single-pass [DspChainProcessor]: balance/mono, normalizer,
 * limiter and the meter tap, with the same state and publish cadence
 * either way. Settings/track resets are published by callers and
 * applied on the audio thread in [applyPending].
 */
internal class DynamicsStage(
    private val onLevel: (LevelReading) -> Unit,
    /** Whether anyone collects the level meter right now. */
    val hasMeterSubscribers: () -> Boolean = { true },
) {

    @Volatile private var settings: DspSettings = DspSettings()
    @Volatile private var bypassed: Boolean = false

    private val limiter = PeakLimiter()
    private val normalizer = PeakNormalizer()
    private val meter = LevelMeter()

    var sampleRate: Int = 0
        private set
    private var channels = 0
    private var riseCoeff = 0f
    private var configuredFor: DspSettings? = null
    @Volatile private var pendingTrackReset = false
    @Volatile private var pendingSeedPeak: Float? = null

    // Balance gains cached: recomputed only when the balance value changes,
    // never per frame (ChannelMix allocates a Pair per call).
    @Volatile private var cachedBalance = Float.NaN
    @Volatile private var balanceLeft = 1f
    @Volatile private var balanceRight = 1f

    // Waveform strip: peak of each ~50 ms slice, ring of the last 64.
    private val waveform = FloatArray(WAVEFORM_BUCKETS)
    private var waveformIndex = 0
    private var slicePeak = 0f
    private var sliceFrames = 0
    private var lastPublishMs = 0L

    fun update(settings: DspSettings) {
        // Publish only: configureDynamics mutates limiter/normalizer state
        // the audio thread is using; it runs in applyPending instead.
        this.settings = settings.sanitized()
    }

    /** Audio-thread: apply pending settings/track reset before a buffer. */
    fun applyPending() {
        val safe = settings
        if (safe.balance != cachedBalance) {
            cachedBalance = safe.balance
            val (left, right) = ChannelMix.balanceGains(safe.balance)
            balanceLeft = left
            balanceRight = right
        }
        if (configuredFor != safe && sampleRate > 0) {
            configuredFor = safe
            configureDynamics()
        }
        if (pendingTrackReset) {
            pendingTrackReset = false
            normalizer.reset(pendingSeedPeak)
            limiter.reset()
        }
    }

    fun setBypassed(bypassed: Boolean) {
        this.bypassed = bypassed
    }

    /** New track: restart the normalizer's analysis, seeded by the peak tag. */
    fun onTrackChanged(seedPeak: Float?) {
        // Deferred to the audio thread (see applyPending): resetting from
        // the main thread raced processFrame's limiter/normalizer state.
        pendingSeedPeak = seedPeak
        pendingTrackReset = true
    }

    private fun configureDynamics() {
        limiter.configure(sampleRate, settings.limiterCeilingDb)
        normalizer.configure(settings.normalizerTargetDb)
        // Normalizer gain rises over ~2 s of audio, never pumps.
        riseCoeff = if (sampleRate > 0) 1f / (sampleRate * 2f) else 0f
    }

    fun configure(sampleRate: Int, channels: Int) {
        this.sampleRate = sampleRate
        this.channels = channels
        configuredFor = settings
        configureDynamics()
    }

    /** False = byte-identical passthrough (meter tap aside). */
    val active: Boolean
        get() = !bypassed && (settings.limiterEnabled || settings.normalizerEnabled ||
            settings.balance != 0f || settings.mono)

    /** Shape one frame in place: mono, balance, normalizer, limiter. */
    fun processFrame(frame: FloatArray) {
        val s = settings
        if (s.mono && channels >= 2) {
            val mixed = ChannelMix.mono(frame[0], frame[1])
            frame[0] = mixed
            frame[1] = mixed
        }
        if (s.balance != 0f && channels >= 2) {
            frame[0] *= balanceLeft
            frame[1] *= balanceRight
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

    /** Start of a metered buffer: the meter accumulates per buffer. */
    fun beginMeterBuffer() {
        meter.reset()
    }

    /** One output sample (already coerced to -1..1) into the meter. */
    fun meterSample(y: Float) {
        meter.add(y)
        val a = abs(y)
        if (a > slicePeak) slicePeak = a
    }

    /** End of one metered frame: close a ~50 ms waveform slice. */
    fun endMeterFrame() {
        sliceFrames++
        if (sliceFrames >= sampleRate / 20) {
            waveform[waveformIndex] = slicePeak.coerceAtMost(1f)
            waveformIndex = (waveformIndex + 1) % WAVEFORM_BUCKETS
            slicePeak = 0f
            sliceFrames = 0
        }
    }

    fun publishLevel() {
        if (!hasMeterSubscribers()) return
        val now = System.currentTimeMillis()
        if (now - lastPublishMs < METER_INTERVAL_MS) return
        lastPublishMs = now
        val reading = meter.reading()
        val strip = List(WAVEFORM_BUCKETS) { i ->
            waveform[(waveformIndex + i) % WAVEFORM_BUCKETS]
        }
        onLevel(reading.copy(waveform = strip))
    }

    fun flush() {
        limiter.reset()
    }

    fun reset() {
        configuredFor = null
        sampleRate = 0
        channels = 0
        waveform.fill(0f)
        slicePeak = 0f
        sliceFrames = 0
    }

    companion object {
        const val WAVEFORM_BUCKETS = 64
        const val METER_INTERVAL_MS = 100L
    }
}
