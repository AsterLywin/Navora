package io.github.asterlywin.navora.desktop

import javazoom.jl.decoder.Bitstream
import javazoom.jl.decoder.Decoder
import javazoom.jl.decoder.Header
import javazoom.jl.decoder.SampleBuffer
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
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
}

/**
 * Pure-JVM playback: MP3 via JLayer (LGPL-2.1), WAV/AIFF/AU via Java Sound.
 * No native library is loaded by Navora itself, so this runs on the Core 2
 * Duo target. Unsupported formats are refused before any decoding attempt.
 */
class JavaSoundEngine : AudioEngine {

    override var onEnded: (() -> Unit)? = null
    override var onError: ((key: String, detail: String) -> Unit)? = null
    override var onPosition: ((positionMs: Long, durationMs: Long) -> Unit)? = null

    @Volatile private var worker: Thread? = null
    @Volatile private var generation = 0
    @Volatile private var paused = false
    @Volatile private var currentFile: File? = null
    @Volatile private var line: SourceDataLine? = null
    @Volatile private var volumePercent = 80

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
        durationMs = probeDurationMs(file, ext)
        startWorker(file, startMs.coerceAtLeast(0L))
    }

    @Synchronized
    override fun play() {
        val file = currentFile ?: return
        if (worker == null) startWorker(file, positionMs) else paused = false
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
        val file = currentFile ?: return
        val wasPaused = paused
        stopLocked(keepFile = true)
        startWorker(file, positionMs.coerceAtLeast(0L))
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

    private fun stopLocked(keepFile: Boolean = false) {
        generation++
        worker?.interrupt()
        worker = null
        runCatching { line?.stop(); line?.flush(); line?.close() }
        line = null
        paused = false
        if (!keepFile) {
            currentFile = null
            positionMs = 0L
        }
    }

    private fun startWorker(file: File, startMs: Long) {
        val gen = ++generation
        paused = false
        positionMs = startMs
        worker = thread(name = "navora-audio", isDaemon = true) {
            try {
                when (Formats.extensionOf(file)) {
                    "mp3" -> playMp3(file, startMs, gen)
                    else -> playJavaSound(file, startMs, gen)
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
                    onError?.invoke("format_playback_failed", e.message ?: file.name)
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
        if (!paused) opened.start()
        return opened
    }

    private fun playMp3(file: File, startMs: Long, gen: Int) {
        BufferedInputStream(FileInputStream(file)).use { input ->
            val bitstream = Bitstream(input)
            val decoder = Decoder()
            var header: Header? = bitstream.readFrame()
            if (header == null) throw IllegalStateException(file.name)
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
                if (buffer != null) {
                    val samples = buffer.buffer
                    val count = buffer.bufferLength
                    var offset = 0
                    while (offset < count) {
                        val chunk = minOf(count - offset, bytes.size / 2)
                        for (i in 0 until chunk) {
                            val s = samples[offset + i].toInt()
                            bytes[i * 2] = (s and 0xFF).toByte()
                            bytes[i * 2 + 1] = ((s shr 8) and 0xFF).toByte()
                        }
                        out.write(bytes, 0, chunk * 2)
                        offset += chunk
                    }
                    playedMs += frameMs
                    positionMs = playedMs.toLong()
                    publishPosition()
                }
                header = bitstream.readFrame()
            }
            if (gen == generation) out.drain()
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
            var playedBytes = bytesPerSecond * startMs / 1000
            while (gen == generation) {
                awaitWhilePaused(gen)
                val read = it.read(buffer)
                if (read < 0) break
                out.write(buffer, 0, read)
                playedBytes += read
                if (bytesPerSecond > 0) {
                    positionMs = playedBytes * 1000 / bytesPerSecond
                    publishPosition()
                }
            }
            if (gen == generation) out.drain()
        }
    }

    /** Best-effort duration; 0 = unknown, never a guess presented as fact. */
    fun probeDurationMs(file: File, ext: String = Formats.extensionOf(file)): Long =
        runCatching {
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
