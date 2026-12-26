package io.github.asterlywin.navora.desktop

import io.github.asterlywin.navora.core.dspmath.Biquad
import io.github.asterlywin.navora.core.dspmath.ChannelMix
import io.github.asterlywin.navora.core.dspmath.CrossfadeRules
import io.github.asterlywin.navora.core.dspmath.DspSettings
import io.github.asterlywin.navora.core.dspmath.EqQuality
import io.github.asterlywin.navora.core.dspmath.EqualizerSettings
import io.github.asterlywin.navora.core.dspmath.PeakLimiter
import io.github.asterlywin.navora.core.dspmath.PeakNormalizer
import io.github.asterlywin.navora.core.dspmath.ReplayGainMath
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Desktop DSP chain built on the shared pure-Kotlin `core:dsp-math` (the same
 * math Android's Media3 processors use): 20-band peaking EQ with headroom,
 * ReplayGain, balance/mono, peak normalizer, peak limiter, crossfade gain,
 * and independent speed/pitch.
 *
 * Speed/pitch honesty: javax.sound has no rate/pitch control worth using
 * (SourceDataLine has no sample-rate control; opening the line at a scaled
 * rate would be varispeed — pitch glued to speed). So speed/pitch are done
 * in software: a linear-interpolation resampler shifts pitch, then a lean
 * WSOLA time-stretcher restores/changes duration independently. Both stages
 * are bypassed entirely at speed 1 / pitch 0, so the common path costs
 * nothing. WSOLA window is small (512 frames) to stay kind to a Core 2 Duo;
 * extreme settings will sound grainy — that is the honest trade-off of a
 * pure-JVM engine with no native stretcher.
 *
 * All processing is interleaved float frames in [-1, 1] nominal. One chain
 * instance per engine (per track); [configure] may be called live from the
 * UI thread while the decode thread processes — settings swap is volatile
 * and coefficient rebuild happens on the decode thread when it notices.
 */
class DspChain {

    @Volatile
    var settings: DspSettings = DspSettings()
        private set

    /** ReplayGain linear gain for the current track (1 = none). */
    @Volatile
    var replayGainLinear: Float = 1f
        private set

    private var appliedSettings: DspSettings? = null
    private var appliedSampleRate: Int = 0
    private var appliedChannels: Int = 0

    // EQ state: sections[band][channel] biquad with Direct-Form-I state.
    private class Section(val c: DoubleArray, val channels: Int) {
        val x1 = DoubleArray(channels)
        val x2 = DoubleArray(channels)
        val y1 = DoubleArray(channels)
        val y2 = DoubleArray(channels)
    }

    private var sections: List<Section> = emptyList()
    private var eqGain: Float = 1f // preamp * headroom

    private val limiter = PeakLimiter()
    private val normalizer = PeakNormalizer()
    private var normalizerRiseCoeff: Float = 0f

    // Crossfade envelope (equal-power), driven in output frames.
    @Volatile private var fadeFrom: Float = 1f
    @Volatile private var fadeTo: Float = 1f
    @Volatile private var fadeTotalFrames: Long = 0L
    @Volatile private var fadeDoneFrames: Long = 0L
    @Volatile private var fadeSampleRate: Int = 44_100

    private var stretcher: TimePitch? = null

    fun configure(settings: DspSettings) {
        this.settings = settings.sanitized()
    }

    /** Per-track ReplayGain from the track's tags (shared math). */
    fun setTrackReplayGain(
        trackGainDb: Float?,
        albumGainDb: Float?,
        trackPeak: Float?,
        albumPeak: Float?,
    ) {
        val s = settings
        replayGainLinear = ReplayGainMath.linearGain(
            s.replayGainMode, trackGainDb, albumGainDb, trackPeak, albumPeak,
            s.replayGainPreampDb, s.replayGainPreventClipping,
        )
        // Normalizer seeds from the peak tag so gain is right from sample 0.
        normalizer.reset(trackPeak ?: albumPeak)
        limiter.reset()
    }

    /** Equal-power fade of the output gain (crossfade in/out). */
    fun setFade(from: Float, to: Float, durationMs: Long, sampleRateHz: Int) {
        fadeFrom = from.coerceIn(0f, 1f)
        fadeTo = to.coerceIn(0f, 1f)
        fadeSampleRate = sampleRateHz.coerceAtLeast(1)
        fadeTotalFrames = durationMs.coerceAtLeast(0L) * fadeSampleRate / 1000L
        fadeDoneFrames = 0L
    }

    fun clearFade() {
        fadeFrom = 1f; fadeTo = 1f; fadeTotalFrames = 0L; fadeDoneFrames = 0L
    }

    /** Current fade gain; advances the envelope by [frames] output frames. */
    internal fun fadeGainAt(frameIndexInBlock: Int, blockFrames: Int): Float {
        if (fadeTotalFrames <= 0L) return fadeTo
        val done = fadeDoneFrames + frameIndexInBlock
        if (done >= fadeTotalFrames) return fadeTo
        val fraction = done.toFloat() / fadeTotalFrames.toFloat()
        val (outGain, inGain) = CrossfadeRules.equalPowerGains(fraction)
        // Map the equal-power pair onto [from, to]: fading in uses the sine
        // leg, fading out the cosine leg, constant otherwise.
        return when {
            fadeTo > fadeFrom -> fadeFrom + (fadeTo - fadeFrom) * inGain
            fadeTo < fadeFrom -> fadeTo + (fadeFrom - fadeTo) * outGain
            else -> fadeFrom
        }
    }

    private fun advanceFade(frames: Int) {
        if (fadeTotalFrames > 0L) {
            fadeDoneFrames += frames
            if (fadeDoneFrames >= fadeTotalFrames) {
                fadeFrom = fadeTo
                fadeTotalFrames = 0L
                fadeDoneFrames = 0L
            }
        }
    }

    private fun rebuildIfNeeded(sampleRateHz: Int, channels: Int) {
        val s = settings
        if (s == appliedSettings && sampleRateHz == appliedSampleRate &&
            channels == appliedChannels
        ) return
        appliedSettings = s
        appliedSampleRate = sampleRateHz
        appliedChannels = channels

        val eq = s.equalizer
        sections = if (!eq.enabled) {
            emptyList()
        } else {
            val built = ArrayList<Section>()
            val coeffs = ArrayList<DoubleArray>()
            for (band in EqualizerSettings.BANDS_HZ.indices) {
                val gainDb = eq.gainsDb[band]
                if (gainDb == 0f) continue
                val hz = EqualizerSettings.BANDS_HZ[band]
                when (eq.quality) {
                    EqQuality.ECONOMY, EqQuality.STANDARD -> {
                        val c = Biquad.peaking(
                            hz, gainDb.toDouble(), sampleRateHz.toDouble(),
                            Biquad.HALF_OCTAVE_Q,
                        )
                        coeffs += c
                        built += Section(c, channels)
                    }
                    EqQuality.HIGH, EqQuality.ULTRA -> {
                        // Two cascaded half-gain sections (shared definition).
                        repeat(2) {
                            val c = Biquad.peaking(
                                hz, gainDb / 2.0, sampleRateHz.toDouble(),
                                Biquad.HALF_OCTAVE_Q,
                            )
                            coeffs += c
                            built += Section(c, channels)
                        }
                    }
                }
            }
            val headroom = when (eq.quality) {
                EqQuality.ECONOMY -> {
                    val peakDb = eq.gainsDb.maxOrNull()?.coerceAtLeast(0f) ?: 0f
                    10f.pow(-peakDb / 20f)
                }
                else -> Biquad.headroomGain(coeffs, sampleRateHz.toDouble())
            }
            eqGain = PeakLimiter.dbToLinear(eq.preampDb) * headroom
            built
        }
        if (!eq.enabled) eqGain = 1f

        limiter.configure(sampleRateHz, s.limiterCeilingDb)
        normalizer.configure(s.normalizerTargetDb)
        // Rise over ~2 s so a quiet intro is not pumped.
        normalizerRiseCoeff = if (sampleRateHz > 0) 1f / (sampleRateHz * 2f) else 0f

        val speed = s.speed
        val pitch = s.pitchRatio
        stretcher = if (speed == 1f && pitch == 1f) {
            null
        } else {
            TimePitch(channels, sampleRateHz, speed, pitch)
        }
    }

    /**
     * Processes [frames] interleaved frames from [input] (length >=
     * frames*channels) and returns the output frames (same buffer when no
     * time/pitch stage is active and the count is unchanged; a new buffer
     * when stretching changed the frame count). Output is clamped to
     * [-1, 1] — with the limiter on, to the limiter ceiling first.
     */
    fun process(input: FloatArray, frames: Int, channels: Int, sampleRateHz: Int): FloatArray {
        if (frames <= 0 || channels <= 0) return FloatArray(0)
        rebuildIfNeeded(sampleRateHz, channels)
        val s = settings

        var buf = input
        var count = frames
        stretcher?.let { tp ->
            buf = tp.process(buf, count)
            count = if (channels > 0) buf.size / channels else 0
            if (count == 0) return FloatArray(0)
        }

        val rg = replayGainLinear
        val (balL, balR) = ChannelMix.balanceGains(s.balance)
        val mono = s.mono && channels >= 2
        val useEq = sections.isNotEmpty() || eqGain != 1f
        val baseGain = rg * if (useEq) eqGain else 1f

        for (f in 0 until count) {
            val base = f * channels
            // Gain + EQ per channel.
            for (ch in 0 until channels) {
                var v = buf[base + ch] * baseGain
                for (section in sections) {
                    val c = section.c
                    val y = c[0] * v + c[1] * section.x1[ch] + c[2] * section.x2[ch] -
                        c[3] * section.y1[ch] - c[4] * section.y2[ch]
                    section.x2[ch] = section.x1[ch]
                    section.x1[ch] = v.toDouble()
                    section.y2[ch] = section.y1[ch]
                    section.y1[ch] = y
                    v = y.toFloat()
                }
                buf[base + ch] = if (v.isFinite()) v else 0f
            }
            // Mono / balance (stereo pair; extra channels pass through).
            if (channels >= 2) {
                var l = buf[base]
                var r = buf[base + 1]
                if (mono) {
                    val m = ChannelMix.mono(l, r)
                    l = m; r = m
                }
                buf[base] = l * balL
                buf[base + 1] = r * balR
            }
            // Dynamics: one linked gain from the frame peak.
            var peak = 0f
            for (ch in 0 until channels) {
                val a = abs(buf[base + ch])
                if (a > peak) peak = a
            }
            var dynGain = 1f
            if (s.normalizerEnabled) {
                dynGain *= normalizer.gainForFrame(peak, normalizerRiseCoeff)
                peak *= dynGain
            }
            if (s.limiterEnabled) {
                dynGain *= limiter.gainForFrame(peak)
            }
            val fade = fadeGainAt(f, count)
            val total = dynGain * fade
            for (ch in 0 until channels) {
                buf[base + ch] = (buf[base + ch] * total).coerceIn(-1f, 1f)
            }
        }
        advanceFade(count)
        return if (count * channels == buf.size) buf else buf.copyOf(count * channels)
    }

    /** Flushes the time/pitch stage at end of track (tail frames). */
    fun flush(channels: Int, sampleRateHz: Int): FloatArray {
        rebuildIfNeeded(sampleRateHz, channels)
        val tp = stretcher ?: return FloatArray(0)
        val tail = tp.flush()
        if (tail.isEmpty()) return tail
        // Run the tail through the same gain stages by processing it as a
        // block with the stretcher temporarily detached.
        val saved = stretcher
        stretcher = null
        try {
            return process(tail, tail.size / channels, channels, sampleRateHz)
        } finally {
            stretcher = saved
        }
    }

    /** True when any stage would change samples (for UI/status honesty). */
    val isActive: Boolean get() = settings.altersSamples || replayGainLinear != 1f
}

/**
 * Independent speed/pitch: resample by [pitchRatio] (pitch moves, duration
 * scales inversely), then WSOLA-stretch by pitchRatio/speed so the net
 * duration scales by 1/speed at the shifted pitch. Streaming, bounded
 * buffers, bypassed by the caller at unity.
 */
internal class TimePitch(
    private val channels: Int,
    sampleRateHz: Int,
    speed: Float,
    pitchRatio: Float,
) {
    private val resampleRatio = pitchRatio.coerceIn(0.25f, 4f) // output rate factor
    private val stretch = (pitchRatio / speed).coerceIn(0.2f, 5f) // duration factor

    // --- resampler state (linear interpolation) ---
    private var resamplePos: Double = 0.0
    private var resampleTail: FloatArray = FloatArray(0) // last frame(s) kept

    // --- WSOLA state ---
    private val window: Int =
        (512.0 * sampleRateHz / 44_100.0).toInt().coerceIn(256, 1024).let {
            var w = 256
            while (w < it) w *= 2
            w
        }
    private val synthHop: Int = window / 4
    private val hann = FloatArray(window) { i ->
        (0.5 - 0.5 * cos(2.0 * Math.PI * i / (window - 1))).toFloat()
    }
    private var inBuf = FloatArray(0) // interleaved, frames = size/channels
    private var inFrames: Int = 0
    private var analysisPos: Double = 0.0 // next expected analysis frame
    private var overlap = FloatArray(window * channels) // OLA accumulator head
    private var primed = false

    fun process(input: FloatArray, frames: Int): FloatArray {
        val resampled = if (resampleRatio == 1f) {
            input.copyOf(frames * channels)
        } else {
            resample(input, frames)
        }
        if (stretch == 1f) return resampled
        appendInput(resampled)
        return synthesize(final = false)
    }

    fun flush(): FloatArray {
        if (stretch == 1f) return FloatArray(0)
        return synthesize(final = true)
    }

    private fun resample(input: FloatArray, frames: Int): FloatArray {
        // Prepend the kept tail so interpolation is continuous across blocks.
        val tailFrames = resampleTail.size / channels
        val total = tailFrames + frames
        val src = FloatArray(total * channels)
        resampleTail.copyInto(src)
        input.copyInto(src, tailFrames * channels, 0, frames * channels)
        val out = ArrayList<Float>(frames * channels)
        var pos = resamplePos
        while (pos < total - 1) {
            val i = pos.toInt()
            val frac = (pos - i).toFloat()
            for (ch in 0 until channels) {
                val a = src[i * channels + ch]
                val b = src[(i + 1) * channels + ch]
                out.add(a + (b - a) * frac)
            }
            pos += resampleRatio
        }
        // Keep from floor(pos) onward; remember the fractional offset.
        val keepFrom = pos.toInt().coerceAtMost(total - 1).coerceAtLeast(0)
        resampleTail = src.copyOfRange(keepFrom * channels, total * channels)
        resamplePos = pos - keepFrom
        return out.toFloatArray()
    }

    private fun appendInput(framesData: FloatArray) {
        val addFrames = framesData.size / channels
        if (addFrames == 0) return
        val needed = (inFrames + addFrames) * channels
        if (inBuf.size < needed) {
            inBuf = inBuf.copyOf(maxOf(needed, inBuf.size * 2, window * channels * 4))
        }
        framesData.copyInto(inBuf, inFrames * channels)
        inFrames += addFrames
    }

    private fun synthesize(final: Boolean): FloatArray {
        val out = ArrayList<Float>()
        val searchRadius = window / 4
        while (true) {
            val expected = analysisPos.toInt()
            // Need a full window plus search room, unless flushing.
            val need = expected + searchRadius + window
            if (!final && inFrames < need) break
            if (final && expected >= inFrames) break
            if (!primed) {
                // First window goes out as-is (no overlap to match yet).
                val start = expected.coerceIn(0, maxOf(0, inFrames - 1))
                for (i in 0 until window) {
                    val srcFrame = start + i
                    val w = hann[i]
                    for (ch in 0 until channels) {
                        val v = if (srcFrame < inFrames) inBuf[srcFrame * channels + ch] else 0f
                        overlap[i * channels + ch] += v * w
                    }
                }
                primed = true
                analysisPos += synthHop / stretch
                emitHop(out)
                continue
            }
            // WSOLA: find the offset near [expected] whose start best
            // continues the overlap tail (correlation on the first
            // synthHop frames of the overlap region, mono-summed).
            var bestOffset = expected
            var bestScore = Double.NEGATIVE_INFINITY
            val corrLen = synthHop
            var candidate = expected - searchRadius
            val lastCandidate = expected + searchRadius
            while (candidate <= lastCandidate) {
                if (candidate >= 0 && candidate + corrLen <= inFrames) {
                    var score = 0.0
                    var energy = 0.0
                    for (i in 0 until corrLen) {
                        var ref = 0f
                        var cand = 0f
                        for (ch in 0 until channels) {
                            ref += overlap[(synthHop + i) * channels + ch]
                            cand += inBuf[(candidate + i) * channels + ch]
                        }
                        score += ref * cand
                        energy += cand * cand
                    }
                    val normalized = score / sqrt(energy + 1e-9)
                    if (normalized > bestScore) {
                        bestScore = normalized
                        bestOffset = candidate
                    }
                }
                candidate += 2 // step 2: half the search cost, inaudible here
            }
            for (i in 0 until window) {
                val srcFrame = bestOffset + i
                val w = hann[i]
                for (ch in 0 until channels) {
                    val v = if (srcFrame in 0 until inFrames) {
                        inBuf[srcFrame * channels + ch]
                    } else {
                        0f
                    }
                    overlap[i * channels + ch] += v * w
                }
            }
            analysisPos += synthHop / stretch
            emitHop(out)
            // Drop input that can never be referenced again.
            val drop = (analysisPos.toInt() - searchRadius - window).coerceAtLeast(0)
            if (drop > window * 4) {
                val keep = inFrames - drop
                inBuf.copyInto(inBuf, 0, drop * channels, inFrames * channels)
                inFrames = keep
                analysisPos -= drop
            }
        }
        if (final) {
            // Emit the remaining overlap tail.
            for (i in 0 until window - synthHop) {
                for (ch in 0 until channels) {
                    out.add(overlap[(synthHop + i) * channels + ch].coerceIn(-1f, 1f))
                }
            }
            overlap = FloatArray(window * channels)
            primed = false
            inFrames = 0
            analysisPos = 0.0
        }
        return out.toFloatArray()
    }

    private fun emitHop(out: ArrayList<Float>) {
        // Hann OLA with hop W/4 sums to 2; normalize by that.
        val norm = 0.5f
        for (i in 0 until synthHop) {
            for (ch in 0 until channels) {
                out.add((overlap[i * channels + ch] * norm).coerceIn(-1f, 1f))
            }
        }
        // Shift the accumulator left by one hop.
        val keep = (window - synthHop) * channels
        overlap.copyInto(overlap, 0, synthHop * channels, window * channels)
        overlap.fill(0f, keep, window * channels)
    }
}

private fun ArrayList<Float>.toFloatArray(): FloatArray {
    val result = FloatArray(size)
    for (i in indices) result[i] = this[i]
    return result
}

/** Sine helper for tests/UI meters: peak of an interleaved block. */
fun blockPeak(samples: FloatArray, frames: Int, channels: Int): Float {
    var peak = 0f
    val n = minOf(samples.size, frames * channels)
    for (i in 0 until n) {
        val a = abs(samples[i])
        if (a > peak) peak = a
    }
    return peak
}

fun sineBlock(
    frames: Int,
    channels: Int,
    sampleRateHz: Int,
    freqHz: Double,
    amplitude: Float = 0.5f,
    phase: Double = 0.0,
): FloatArray {
    val out = FloatArray(frames * channels)
    for (f in 0 until frames) {
        val v = (amplitude * sin(2.0 * Math.PI * freqHz * f / sampleRateHz + phase)).toFloat()
        for (ch in 0 until channels) out[f * channels + ch] = v
    }
    return out
}
