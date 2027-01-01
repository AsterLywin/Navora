package io.github.asterlywin.navora.core.media

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.util.Log
import io.github.asterlywin.navora.core.dspmath.LoudnessAnalyzer
import io.github.asterlywin.navora.core.dspmath.LoudnessResult
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/**
 * On-the-fly ReplayGain analysis (audit 12): decodes a local file with
 * MediaCodec (bounded: at most [MAX_ANALYZE_MS] of audio, one track at
 * a time from the caller), estimates loudness with [LoudnessAnalyzer],
 * and caches the result on disk keyed by URI + size + duration so a
 * track is only ever decoded once. Tag values always win: callers only
 * analyze tracks whose ReplayGain tags are missing, and the database
 * write refuses to overwrite a tag value.
 *
 * The estimate is ReplayGain-2.0-style (-18 LUFS reference, K-weighted
 * gated loudness), close enough to sit beside tagged gains; it is not
 * written back into the user's file.
 *
 * Playback-stability item 4: decoding runs on a dedicated
 * low-priority thread (background scheduling class, minimum Java
 * priority, one analysis at a time), and the caller defers the
 * decode itself to charging/idle windows — [cachedResult] is the
 * cheap path that may run any time.
 */
class ReplayGainAnalyzer(context: Context) {

    private val appContext = context.applicationContext
    private val cacheDir = File(appContext.cacheDir, "replaygain-analysis")

    /**
     * The cached result for this file, or null when it was never
     * analyzed. A small file read only — no decoding — so callers
     * may apply it immediately even mid-playback, and defer only
     * the decode (see [analyze]) to a charging/idle window.
     */
    suspend fun cachedResult(
        uri: Uri,
        sizeBytes: Long,
        durationMs: Long,
    ): LoudnessResult? = withContext(analysisDispatcher) {
        readCache(cacheKey(uri, sizeBytes, durationMs))
    }

    /**
     * Cached or freshly analyzed loudness for [uri], or null when the
     * file cannot be decoded / is silence / is not local. [sizeBytes]
     * and [durationMs] are part of the cache key: a replaced file with
     * the same URI re-analyzes instead of reusing a stale gain.
     * Decoding: call only in a charging/idle window (item 4).
     */
    suspend fun analyze(
        uri: Uri,
        sizeBytes: Long,
        durationMs: Long,
    ): LoudnessResult? = withContext(analysisDispatcher) {
        val key = cacheKey(uri, sizeBytes, durationMs)
        readCache(key)?.let { return@withContext it }
        val result = try {
            decodeAndMeasure(uri)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "ReplayGain analysis failed for $uri", e)
            null
        }
        if (result != null) writeCache(key, result)
        result
    }

    private suspend fun decodeAndMeasure(uri: Uri): LoudnessResult? {
        // Belt and braces with the dispatcher's thread priority:
        // the Android scheduling class is what the kernel sees.
        runCatching {
            android.os.Process.setThreadPriority(
                android.os.Process.THREAD_PRIORITY_BACKGROUND,
            )
        }
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(appContext, uri, null)
            var trackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val candidate = extractor.getTrackFormat(i)
                val mime = candidate.getString(MediaFormat.KEY_MIME)
                if (mime != null && mime.startsWith("audio/")) {
                    trackIndex = i
                    format = candidate
                    break
                }
            }
            val inputFormat = format ?: return null
            val mime = inputFormat.getString(MediaFormat.KEY_MIME)
                ?: return null
            extractor.selectTrack(trackIndex)
            val decoder = MediaCodec.createDecoderByType(mime)
            codec = decoder
            decoder.configure(inputFormat, null, null, 0)
            decoder.start()

            val info = MediaCodec.BufferInfo()
            var analyzer: LoudnessAnalyzer? = null
            var channels = 2
            var sampleRate = 44_100
            var pcmEncoding = android.media.AudioFormat.ENCODING_PCM_16BIT
            var inputDone = false
            var outputDone = false
            var analyzedMs = 0L
            val floatScratch = FloatArray(16_384)

            while (!outputDone) {
                coroutineContext.ensureActive()
                if (!inputDone) {
                    val inputIndex = decoder.dequeueInputBuffer(TIMEOUT_US)
                    if (inputIndex >= 0) {
                        val buffer = decoder.getInputBuffer(inputIndex)
                        val size = if (buffer == null) {
                            -1
                        } else {
                            extractor.readSampleData(buffer, 0)
                        }
                        if (size < 0) {
                            decoder.queueInputBuffer(
                                inputIndex, 0, 0, 0,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                            )
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(
                                inputIndex, 0, size,
                                extractor.sampleTime.coerceAtLeast(0), 0,
                            )
                            extractor.advance()
                        }
                    }
                }
                val outputIndex = decoder.dequeueOutputBuffer(info, TIMEOUT_US)
                when {
                    outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFormat = decoder.outputFormat
                        sampleRate = outFormat.getInteger(
                            MediaFormat.KEY_SAMPLE_RATE,
                        )
                        channels = outFormat.getInteger(
                            MediaFormat.KEY_CHANNEL_COUNT,
                        ).coerceIn(1, 8)
                        pcmEncoding = if (
                            outFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)
                        ) {
                            outFormat.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        } else {
                            android.media.AudioFormat.ENCODING_PCM_16BIT
                        }
                        analyzer = LoudnessAnalyzer(sampleRate, channels)
                    }
                    outputIndex >= 0 -> {
                        val buffer = decoder.getOutputBuffer(outputIndex)
                        if (buffer != null && info.size > 0) {
                            if (analyzer == null) {
                                analyzer = LoudnessAnalyzer(
                                    sampleRate, channels,
                                )
                            }
                            buffer.position(info.offset)
                            buffer.limit(info.offset + info.size)
                            feedPcm(
                                buffer, pcmEncoding, channels,
                                analyzer, floatScratch,
                            )
                            val frames = when (pcmEncoding) {
                                android.media.AudioFormat.ENCODING_PCM_FLOAT ->
                                    info.size / 4 / channels
                                android.media.AudioFormat.ENCODING_PCM_8BIT ->
                                    info.size / channels
                                else -> info.size / 2 / channels
                            }
                            if (sampleRate > 0) {
                                analyzedMs += frames * 1_000L / sampleRate
                            }
                        }
                        decoder.releaseOutputBuffer(outputIndex, false)
                        if (info.flags and
                            MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                        ) {
                            outputDone = true
                        }
                        // Bounded: a long audiobook chapter is not
                        // decoded end to end for a gain estimate.
                        if (analyzedMs >= MAX_ANALYZE_MS) outputDone = true
                    }
                }
            }
            return analyzer?.result()
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    /** Converts one PCM buffer (16-bit / float / 8-bit) to floats. */
    private fun feedPcm(
        buffer: ByteBuffer,
        pcmEncoding: Int,
        channels: Int,
        analyzer: LoudnessAnalyzer,
        scratch: FloatArray,
    ) {
        buffer.order(ByteOrder.nativeOrder())
        when (pcmEncoding) {
            android.media.AudioFormat.ENCODING_PCM_FLOAT -> {
                val floats = buffer.asFloatBuffer()
                var remaining = floats.remaining()
                while (remaining > 0) {
                    val chunk = minOf(remaining, scratch.size)
                    floats.get(scratch, 0, chunk)
                    analyzer.accept(scratch, 0, chunk)
                    remaining -= chunk
                }
            }
            android.media.AudioFormat.ENCODING_PCM_8BIT -> {
                var remaining = buffer.remaining()
                while (remaining > 0) {
                    val chunk = minOf(remaining, scratch.size)
                    for (i in 0 until chunk) {
                        scratch[i] = ((buffer.get().toInt() and 0xFF) - 128) /
                            128f
                    }
                    analyzer.accept(scratch, 0, chunk)
                    remaining -= chunk
                }
            }
            else -> {
                val shorts = buffer.asShortBuffer()
                var remaining = shorts.remaining()
                while (remaining > 0) {
                    val chunk = minOf(remaining, scratch.size)
                    for (i in 0 until chunk) {
                        scratch[i] = shorts.get() / 32_768f
                    }
                    analyzer.accept(scratch, 0, chunk)
                    remaining -= chunk
                }
            }
        }
        // channels is implicit in the interleaving; referenced to keep
        // the bound obvious at the call site.
        require(channels in 1..8)
    }

    private fun cacheKey(uri: Uri, sizeBytes: Long, durationMs: Long): String {
        val raw = "$uri|$sizeBytes|$durationMs"
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(raw.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun readCache(key: String): LoudnessResult? = try {
        val file = File(cacheDir, key)
        if (!file.isFile) {
            null
        } else {
            val parts = file.readText().trim().split(",")
            if (parts.size != 4) {
                null
            } else {
                LoudnessResult(
                    gainDb = parts[0].toFloat(),
                    peak = parts[1].toFloat(),
                    loudnessLufs = parts[2].toFloat(),
                    analyzedSeconds = parts[3].toDouble(),
                ).takeIf {
                    it.gainDb.isFinite() && it.peak.isFinite()
                }
            }
        }
    } catch (e: Exception) {
        null
    }

    private fun writeCache(key: String, result: LoudnessResult) {
        try {
            cacheDir.mkdirs()
            // Bounded cache: prune oldest beyond the cap.
            val files = cacheDir.listFiles().orEmpty()
            if (files.size >= MAX_CACHE_FILES) {
                files.sortedBy { it.lastModified() }
                    .take(files.size - MAX_CACHE_FILES + 1)
                    .forEach { it.delete() }
            }
            File(cacheDir, key).writeText(
                "${result.gainDb},${result.peak}," +
                    "${result.loudnessLufs},${result.analyzedSeconds}",
            )
        } catch (e: Exception) {
            Log.w(TAG, "ReplayGain cache write failed", e)
        }
    }

    companion object {
        private const val TAG = "ReplayGainAnalyzer"
        private const val TIMEOUT_US = 10_000L

        /** Decode at most 10 minutes for one gain estimate. */
        const val MAX_ANALYZE_MS = 10L * 60 * 1_000
        const val MAX_CACHE_FILES = 2_000

        /**
         * One low-priority thread for every analysis: decoding a
         * file for a gain estimate must never outrank the player,
         * and two analyses never decode at once. Daemon, so it
         * cannot keep the process alive.
         */
        private val analysisDispatcher = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "navora-replaygain").apply {
                priority = Thread.MIN_PRIORITY
                isDaemon = true
            }
        }.asCoroutineDispatcher()
    }
}
