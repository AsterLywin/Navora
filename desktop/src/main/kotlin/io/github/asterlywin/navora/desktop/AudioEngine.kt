package io.github.asterlywin.navora.desktop

import io.github.asterlywin.navora.core.dspmath.DspSettings
import javazoom.jl.decoder.Bitstream
import javazoom.jl.decoder.Decoder
import javazoom.jl.decoder.Header
import javazoom.jl.decoder.SampleBuffer
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioInputStream
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.DataLine
import javax.sound.sampled.FloatControl
import javax.sound.sampled.SourceDataLine
import kotlin.concurrent.thread

/** What the desktop player needs from a decoder; faked in tests. */
interface AudioEngine {
    var onEnded: (() -> Unit)?
    var onError: ((key: String, detail: String) -> Unit)?
    var onPosition: ((positionMs: Long, durationMs: Long) -> Unit)?

    fun load(file: File, startMs: Long = 0L)
    fun play()
    fun pause()
    fun stop()
    fun seekTo(positionMs: Long)
    fun setVolume(percent: Int)
    val isPlaying: Boolean
    val positionMs: Long
    val durationMs: Long

    // Batch B additions, defaulted so fakes/older callers keep compiling.
    /** Live ICY StreamTitle for radio; null for files. */
    var onStreamTitle: ((String) -> Unit)?
        get() = null
        set(_) {}

    /** Applies shared DSP settings (EQ/RG/limiter/…/speed/pitch/crossfade). */
    fun applyDsp(settings: DspSettings) {}

    /** Per-track ReplayGain tag values for the next/current track. */
    fun setTrackReplayGain(
        trackGainDb: Float?,
        albumGainDb: Float?,
        trackPeak: Float?,
        albumPeak: Float?,
    ) {}

    /** Equal-power output fade (crossfade in/out). */
    fun setFade(from: Float, to: Float, durationMs: Long) {}

    /** HTTP(S) stream (radio MP3 or WebDAV file); [extHint] decides decode. */
    fun loadStream(
        url: String,
        extHint: String,
        headers: Map<String, String> = emptyMap(),
        icy: Boolean = false,
    ) {}
}

/**
 * Pure-JVM playback: MP3 via JLayer (LGPL-2.1), WAV/AIFF/AU via Java Sound,
 * radio/WebDAV MP3 over HTTP with ICY titles. Decoded PCM runs through
 * [DspChain] (shared dsp-math) before the line. No native library is loaded
 * by Navora itself, so this runs on the Core 2 Duo target. Unsupported
 * formats are refused before any decoding attempt.
 */
class JavaSoundEngine : AudioEngine {

    override var onEnded: (() -> Unit)? = null
    override var onError: ((key: String, detail: String) -> Unit)? = null
    override var onPosition: ((positionMs: Long, durationMs: Long) -> Unit)? = null
    override var onStreamTitle: ((String) -> Unit)? = null

    val dsp = DspChain()

    @Volatile private var worker: Thread? = null
    @Volatile private var generation = 0
    @Volatile private var paused = false
    @Volatile private var currentFile: File? = null
    @Volatile private var currentStream: StreamRequest? = null
    @Volatile private var line: SourceDataLine? = null
    @Volatile private var volumePercent = 80
    @Volatile private var fadeRequest: Triple<Float, Float, Long>? = null
    @Volatile private var lastSampleRate: Int = 44_100

    private data class StreamRequest(
        val url: String,
        val extHint: String,
        val headers: Map<String, String>,
        val icy: Boolean,
    )

    @Volatile override var positionMs: Long = 0L
        private set
    @Volatile private var lastPositionPublishMs: Long = 0L

    /** Position callbacks are throttled: MP3 frames land every ~26 ms and
     *  each one used to copy the whole PlaybackState into the UI flow. */
    private fun publishPosition() {
        val now = System.currentTimeMillis()
        if (now - lastPositionPublishMs < 250L) return
        lastPositionPublishMs = now
        onPosition?.invoke(positionMs, durationMs)
    }
    @Volatile override var durationMs: Long = 0L
        private set
    override val isPlaying: Boolean get() = worker != null && !paused

    override fun applyDsp(settings: DspSettings) = dsp.configure(settings)

    override fun setTrackReplayGain(
        trackGainDb: Float?,
        albumGainDb: Float?,
        trackPeak: Float?,
        albumPeak: Float?,
    ) = dsp.setTrackReplayGain(trackGainDb, albumGainDb, trackPeak, albumPeak)

    override fun setFade(from: Float, to: Float, durationMs: Long) {
        fadeRequest = Triple(from, to, durationMs)
        dsp.setFade(from, to, durationMs, lastSampleRate)
    }

    @Synchronized
    override fun load(file: File, startMs: Long) {
        stopLocked()
        val ext = Formats.extensionOf(file)
        when (val verdict = Formats.desktopVerdict(ext)) {
            is Formats.Verdict.Refused -> {
                onError?.invoke(verdict.key, verdict.extension)
                return
            }
            Formats.Verdict.Playable -> Unit
        }
        if (!file.isFile) {
            onError?.invoke("format_playback_failed", file.name)
            return
        }
        currentFile = file
        currentStream = null
        durationMs = probeDurationMs(file, ext)
        startWorker(startMs.coerceAtLeast(0L))
    }

    @Synchronized
    override fun loadStream(
        url: String,
        extHint: String,
        headers: Map<String, String>,
        icy: Boolean,
    ) {
        stopLocked()
        val ext = extHint.lowercase().ifBlank { "mp3" }
        when (val verdict = Formats.desktopVerdict(ext)) {
            is Formats.Verdict.Refused -> {
                onError?.invoke(verdict.key, verdict.extension)
                return
            }
            Formats.Verdict.Playable -> Unit
        }
        // Only MP3 streams are decodable incrementally; WAV/AIFF/AU over
        // HTTP would need the whole body for Java Sound — refused honestly
        // for radio, allowed for WebDAV via the same MP3-only rule.
        if (ext != "mp3") {
            onError?.invoke("format_desktop_unsupported", ext)
            return
        }
        currentFile = null
        currentStream = StreamRequest(url, ext, headers, icy)
        durationMs = 0L // live stream: unknown, never faked
        startWorker(0L)
    }

    @Synchronized
    override fun play() {
        if (worker == null) {
            if (currentFile == null && currentStream == null) return
            startWorker(positionMs)
        } else {
            paused = false
        }
        line?.start()
    }

    @Synchronized
    override fun pause() {
        paused = true
        line?.stop()
    }

    @Synchronized
    override fun stop() = stopLocked()

    @Synchronized
    override fun seekTo(positionMs: Long) {
        if (currentStream != null) return // live stream: no seek, honest no-op
        if (currentFile == null) return
        val wasPaused = paused
        stopLocked(keepSource = true)
        startWorker(positionMs.coerceAtLeast(0L))
        paused = wasPaused
        if (wasPaused) line?.stop()
    }

    override fun setVolume(percent: Int) {
        volumePercent = percent.coerceIn(0, 100)
        applyVolume(line)
    }

    private fun applyVolume(target: SourceDataLine?) {
        val control = runCatching {
            target?.getControl(FloatControl.Type.MASTER_GAIN) as? FloatControl
        }.getOrNull() ?: return
        val fraction = volumePercent / 100f
        val db = if (fraction <= 0f) control.minimum
        else (20 * kotlin.math.log10(fraction.toDouble())).toFloat()
        control.value = db.coerceIn(control.minimum, control.maximum)
    }

    private fun stopLocked(keepSource: Boolean = false) {
        generation++
        worker?.interrupt()
        worker = null
        runCatching { line?.stop(); line?.flush(); line?.close() }
        line = null
        paused = false
        if (!keepSource) {
            currentFile = null
            currentStream = null
            positionMs = 0L
            fadeRequest = null
            dsp.clearFade()
        }
    }

    private fun startWorker(startMs: Long) {
        val gen = ++generation
        paused = false
        positionMs = startMs
        val file = currentFile
        val stream = currentStream
        worker = thread(name = "navora-audio", isDaemon = true) {
            try {
                when {
                    stream != null -> playMp3Stream(stream, gen)
                    file != null && Formats.extensionOf(file) == "mp3" ->
                        BufferedInputStream(FileInputStream(file)).use { input ->
                            playMp3(input, startMs, gen, file.name)
                        }
                    file != null -> playJavaSound(file, startMs, gen)
                }
                if (gen == generation) {
                    worker = null
                    onEnded?.invoke()
                }
            } catch (e: InterruptedException) {
                // stop/seek: generation already moved on
            } catch (e: Exception) {
                if (gen == generation) {
                    worker = null
                    onError?.invoke(
                        "format_playback_failed",
                        e.message ?: file?.name ?: stream?.url ?: "",
                    )
                }
            }
        }
    }

    private fun awaitWhilePaused(gen: Int) {
        while (paused && gen == generation) Thread.sleep(40)
        if (gen != generation) throw InterruptedException()
    }

    private fun openLine(format: AudioFormat, gen: Int): SourceDataLine {
        val info = DataLine.Info(SourceDataLine::class.java, format)
        val opened = AudioSystem.getLine(info) as SourceDataLine
        opened.open(format)
        applyVolume(opened)
        // Generation-checked publish: a worker superseded by stop/seek
        // while opening used to install its line over the new worker's,
        // leaking the old line (still audible) and orphaning the new one.
        synchronized(this) {
            if (gen != generation) {
                runCatching { opened.close() }
                throw InterruptedException()
            }
            line = opened
        }
        lastSampleRate = format.sampleRate.toInt().coerceAtLeast(1)
        // A fade requested before the line existed starts now, at the
        // real sample rate.
        fadeRequest?.let { (from, to, ms) -> dsp.setFade(from, to, ms, lastSampleRate) }
        if (!paused) opened.start()
        return opened
    }

    /**
     * Writes one decoded block through the DSP chain to the line.
     * [samples] interleaved float; returns output frames written.
     */
    private fun writeBlock(
        out: SourceDataLine,
        samples: FloatArray,
        frames: Int,
        channels: Int,
        sampleRateHz: Int,
        byteBuffer: ByteArray,
    ) {
        val processed = dsp.process(samples, frames, channels, sampleRateHz)
        writeFloats(out, processed, channels, byteBuffer)
    }

    private fun writeFloats(
        out: SourceDataLine,
        samples: FloatArray,
        channels: Int,
        byteBuffer: ByteArray,
    ) {
        var offset = 0
        while (offset < samples.size) {
            val chunk = minOf(samples.size - offset, byteBuffer.size / 2)
            for (i in 0 until chunk) {
                val s = (samples[offset + i].coerceIn(-1f, 1f) * 32767f).toInt()
                byteBuffer[i * 2] = (s and 0xFF).toByte()
                byteBuffer[i * 2 + 1] = ((s shr 8) and 0xFF).toByte()
            }
            out.write(byteBuffer, 0, chunk * 2)
            offset += chunk
        }
    }

    private fun playMp3Stream(request: StreamRequest, gen: Int) {
        val resolved = Streams.resolvePlaylistUrl(request.url, request.headers)
        if (gen != generation) throw InterruptedException()
        val connection = Streams.open(resolved, request.headers, icy = request.icy)
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            val contentType = connection.contentType?.lowercase().orEmpty()
            if (contentType.contains("aac") || contentType.contains("ogg") ||
                contentType.contains("opus")
            ) {
                onError?.invoke(
                    "format_desktop_unsupported",
                    contentType.substringAfter('/').substringBefore(';'),
                )
                return
            }
            val metaInt = connection.getHeaderField("icy-metaint")?.toIntOrNull() ?: 0
            val raw: InputStream = BufferedInputStream(connection.inputStream, 64 * 1024)
            val body: InputStream = if (request.icy && metaInt > 0) {
                IcyInputStream(raw, metaInt) { title ->
                    if (gen == generation) onStreamTitle?.invoke(title)
                }
            } else {
                raw
            }
            body.use { playMp3(it, 0L, gen, resolved) }
        } finally {
            connection.disconnect()
        }
    }

    private fun playMp3(input: InputStream, startMs: Long, gen: Int, label: String) {
        val bitstream = Bitstream(input)
        val decoder = Decoder()
        var header: Header? = bitstream.readFrame()
        if (header == null) throw IllegalStateException(label)
        val sampleRate = header.frequency()
        val channels = if (header.mode() == Header.SINGLE_CHANNEL) 1 else 2
        val format = AudioFormat(sampleRate.toFloat(), 16, channels, true, false)
        val out = openLine(format, gen)
        val frameMs = header.ms_per_frame().toDouble()
        var framesToSkip = if (frameMs > 0) (startMs / frameMs).toLong() else 0L
        var playedMs = startMs.toDouble()
        val bytes = ByteArray(8192)
        while (header != null && gen == generation) {
            awaitWhilePaused(gen)
            if (framesToSkip > 0) {
                framesToSkip--
                bitstream.closeFrame()
                header = bitstream.readFrame()
                continue
            }
            val buffer = decoder.decodeFrame(header, bitstream) as? SampleBuffer
            bitstream.closeFrame()
            if (buffer != null && buffer.bufferLength > 0) {
                val count = buffer.bufferLength
                val frames = count / channels
                val floats = FloatArray(frames * channels)
                for (i in floats.indices) {
                    floats[i] = buffer.buffer[i] / 32768f
                }
                writeBlock(out, floats, frames, channels, sampleRate, bytes)
                playedMs += frameMs
                positionMs = playedMs.toLong()
                publishPosition()
            }
            header = bitstream.readFrame()
        }
        if (gen == generation) {
            val tail = dsp.flush(channels, sampleRate)
            if (tail.isNotEmpty()) writeFloats(out, tail, channels, bytes)
            out.drain()
        }
    }

    private fun playJavaSound(file: File, startMs: Long, gen: Int) {
        val raw: AudioInputStream = AudioSystem.getAudioInputStream(file)
        val base = raw.format
        // NOT_SPECIFIED (-1) channels/rate from a hostile header made
        // AudioFormat throw and leaked the raw stream.
        val channels = base.channels
        val sampleRate = base.sampleRate
        if (channels !in 1..8 || !sampleRate.isFinite() ||
            sampleRate !in 1_000f..384_000f
        ) {
            runCatching { raw.close() }
            throw IllegalStateException(file.name)
        }
        val pcm = AudioFormat(
            AudioFormat.Encoding.PCM_SIGNED,
            sampleRate, 16, channels,
            channels * 2, sampleRate, false,
        )
        val stream = try {
            if (base.encoding == AudioFormat.Encoding.PCM_SIGNED &&
                base.sampleSizeInBits == 16 && base.isBigEndian == pcm.isBigEndian
            ) raw else AudioSystem.getAudioInputStream(pcm, raw)
        } catch (e: Exception) {
            runCatching { raw.close() }
            throw e
        }
        stream.use {
            val out = openLine(pcm, gen)
            val bytesPerSecond = (pcm.sampleRate * pcm.frameSize).toLong()
            var toSkip = bytesPerSecond * startMs / 1000
            toSkip -= toSkip % pcm.frameSize
            while (toSkip > 0) {
                val skipped = it.skip(toSkip)
                if (skipped <= 0) break
                toSkip -= skipped
            }
            val buffer = ByteArray(16 * 1024)
            val bytes = ByteArray(8192)
            var playedBytes = bytesPerSecond * startMs / 1000
            while (gen == generation) {
                awaitWhilePaused(gen)
                val read = it.read(buffer)
                if (read < 0) break
                val frames = read / pcm.frameSize
                if (frames > 0) {
                    val floats = FloatArray(frames * channels)
                    for (i in floats.indices) {
                        val lo = buffer[i * 2].toInt() and 0xFF
                        val hi = buffer[i * 2 + 1].toInt()
                        floats[i] = ((hi shl 8) or lo) / 32768f
                    }
                    writeBlock(out, floats, frames, channels, sampleRate.toInt(), bytes)
                }
                playedBytes += read
                if (bytesPerSecond > 0) {
                    positionMs = playedBytes * 1000 / bytesPerSecond
                    publishPosition()
                }
            }
            if (gen == generation) {
                val tail = dsp.flush(channels, sampleRate.toInt())
                if (tail.isNotEmpty()) writeFloats(out, tail, channels, bytes)
                out.drain()
            }
        }
    }

    /** Best-effort duration from headers; 0 = unknown, never a guess as fact. */
    fun probeDurationMs(file: File, ext: String = Formats.extensionOf(file)): Long {
        val fromHeader = TagReader.probeDurationMs(file)
        if (fromHeader > 0) return fromHeader
        return runCatching {
            when (ext) {
                "mp3" -> BufferedInputStream(FileInputStream(file)).use { input ->
                    val header = Bitstream(input).readFrame() ?: return@use 0L
                    // Clamp: length().toInt() overflowed negative past 2 GiB.
                    val totalFrames = header.max_number_of_frames(
                        file.length().coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
                    )
                    (totalFrames * header.ms_per_frame()).toLong()
                }
                else -> AudioSystem.getAudioInputStream(file).use { stream ->
                    val format = stream.format
                    if (format.frameRate > 0 && stream.frameLength > 0) {
                        (stream.frameLength * 1000 / format.frameRate).toLong()
                    } else 0L
                }
            }
        }.getOrDefault(0L)
    }
}
