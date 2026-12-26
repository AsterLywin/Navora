package io.github.asterlywin.navora.core.ui

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.TrackSource
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import kotlin.math.abs
import kotlin.math.sin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Real waveform peaks for the seek bar (gap item 8). A local file is
 * decoded off the main thread with MediaExtractor/MediaCodec, reduced to
 * [BUCKET_COUNT] peak buckets, and cached in memory and on disk keyed by
 * uri + size + mtime, so reopening now-playing is instant.
 *
 * Batch E (audit item 17): a finite HTTP(S) stream / network file (a
 * podcast episode, a WebDAV file played over HTTP) is decoded the same
 * way through MediaExtractor's HTTP source — window-sampled on long
 * files, wall-clock budgeted, and cached by uri + duration + size, so
 * the partial decode happens once. Two honest limits: a live radio
 * stream (unknown duration) has no whole-track shape to decode and
 * opening a second connection could break single-connection servers, so
 * it keeps the seeded shape; and `navora-net://` locators need the
 * player's credential resolution, which core/ui must not reach into, so
 * SMB/FTP files keep the seeded shape until the player exposes a
 * resolved byte source.
 *
 * The shape on screen must never deform (Aster phone report, twice):
 * while real peaks decode, the bar is a neutral FLAT line — progress
 * and seeking still work, but no fake shape is shown that would have
 * to morph into the real one. Real peaks replace the flat line exactly
 * once, with no interpolation. A decode failure stays flat. Only
 * sources known up front to have no decodable shape (live radio,
 * navora-net) show the seeded shape, and it never swaps.
 *
 * Work is capped three ways: tracks longer than [FULL_DECODE_MAX_MS] are
 * sampled in short windows at each bucket instead of decoded whole, the
 * processed-frame budget strides over samples on long tracks, and a
 * wall-clock budget aborts a pathological decode. Cancellation (track
 * change) is checked between codec buffers.
 */
/** What the seek bar may draw; see the file doc for the no-deform rule. */
sealed interface WaveformPeaksState {
    /** Real peaks are decoding: draw the neutral flat bar. */
    data object Loading : WaveformPeaksState

    /** Real decoded peaks; drawn as-is, never interpolated into. */
    data class Ready(val peaks: FloatArray) : WaveformPeaksState

    /**
     * No real peaks will land. [stableSeeded] true only when that was
     * known before any decode (live radio / navora-net): the seeded
     * shape is then final. A failed decode keeps the flat bar instead
     * of swapping flat -> fake shape.
     */
    data class Unavailable(val stableSeeded: Boolean) : WaveformPeaksState
}

object WaveformPeaks {
    const val BUCKET_COUNT = 160

    /** Uniform bar height while loading / after a failed decode. */
    const val FLAT_AMP = 0.12f

    /** True when [track] can yield real peaks (local or finite HTTP). */
    fun isDecodable(track: Track): Boolean {
        if (isRemoteDecodable(track.uri, track.source, track.durationMs)) return true
        val lower = track.uri.lowercase()
        return lower.startsWith("content://") || lower.startsWith("file://")
    }

    /**
     * First-frame state for [track]. [cachedPeaks] (already decoded or
     * prefetched) wins immediately: Ready with no flat frame and no
     * transition.
     */
    fun initialState(track: Track, cachedPeaks: FloatArray? = null): WaveformPeaksState =
        when {
            cachedPeaks != null && cachedPeaks.isNotEmpty() ->
                WaveformPeaksState.Ready(cachedPeaks)
            isDecodable(track) -> WaveformPeaksState.Loading
            else -> WaveformPeaksState.Unavailable(stableSeeded = true)
        }

    /**
     * Bar heights for [state] in the zoom window. Pure and total: the
     * only shape change a viewer can ever see is flat -> real (once),
     * because Loading and failed-decode bars are uniform by construction.
     */
    fun barAmps(
        state: WaveformPeaksState,
        seed: Long,
        barCount: Int,
        windowStart: Float,
        windowEnd: Float,
    ): FloatArray {
        if (barCount <= 0) return FloatArray(0)
        return when (state) {
            WaveformPeaksState.Loading -> FloatArray(barCount) { FLAT_AMP }
            is WaveformPeaksState.Ready -> {
                val real = state.peaks.takeIf { it.isNotEmpty() }
                    ?: return FloatArray(barCount) { FLAT_AMP }
                val down = WaveformZoom.windowPeaks(real, windowStart, windowEnd, barCount)
                FloatArray(down.size) { (0.08f + 0.92f * down[it]).coerceIn(0.08f, 1f) }
            }
            is WaveformPeaksState.Unavailable -> if (state.stableSeeded) {
                val full = seededPeaks(seed, BUCKET_COUNT)
                WaveformZoom.windowPeaks(full, windowStart, windowEnd, barCount)
            } else {
                FloatArray(barCount) { FLAT_AMP }
            }
        }
    }

    /** Above this, decode one short window per bucket, not the whole file. */
    const val FULL_DECODE_MAX_MS = 15 * 60_000L

    /** Frames actually inspected; longer tracks stride over the rest. */
    const val MAX_PROCESSED_FRAMES = 12_000_000L

    /** Hard wall-clock cap for one decode attempt. */
    const val DECODE_BUDGET_MS = 30_000L

    const val MEMORY_CACHE_MAX = 24
    const val DISK_CACHE_MAX_FILES = 96

    /** Remote decode gets a shorter leash: it spends the user's data. */
    const val REMOTE_DECODE_BUDGET_MS = 20_000L

    /**
     * Whether [uri]/[source]/[durationMs] can yield real peaks remotely:
     * HTTP(S) with a known finite duration. Pure, unit-tested.
     */
    fun isRemoteDecodable(uri: String, source: TrackSource, durationMs: Long): Boolean {
        if (durationMs <= 0L) return false
        val lower = uri.lowercase()
        return lower.startsWith("http://") || lower.startsWith("https://")
    }

    private const val CACHE_VERSION: Byte = 1

    /**
     * Stable cache key for one file version: same uri with a different
     * size or mtime (replaced file) is a different key, never stale peaks.
     */
    fun cacheKey(uri: String, sizeBytes: Long, lastModifiedMs: Long): String {
        val raw = "$uri|$sizeBytes|$lastModifiedMs"
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(raw.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    /** Deterministic placeholder shape (the pre-existing seeded bars). */
    fun seededPeaks(seed: Long, count: Int): FloatArray {
        if (count <= 0) return FloatArray(0)
        return FloatArray(count) { i ->
            val h1 = frac(sin((seed % 997L).toFloat() * 12.9898f + i * 78.233f) * 43758.5453f)
            val h2 = frac(sin(i * 0.35f + (seed % 89L).toFloat()) * 0.5f + 0.5f)
            (0.18f + 0.82f * (h1 * 0.65f + h2 * 0.35f)).coerceIn(0.08f, 1f)
        }
    }

    /**
     * Peak per bucket from interleaved float PCM in -1..1. Buckets split
     * the frame range evenly; a bucket with no frames stays 0. Result is
     * normalized so the loudest bucket is 1 (a quiet master still shows
     * its shape); silence returns all zeros.
     */
    fun peaksFromPcm(
        samples: FloatArray,
        channels: Int,
        bucketCount: Int = BUCKET_COUNT,
    ): FloatArray {
        val acc = PeakAccumulator(bucketCount)
        val safeChannels = channels.coerceAtLeast(1)
        val frames = samples.size / safeChannels
        if (frames == 0 || bucketCount <= 0) return FloatArray(bucketCount.coerceAtLeast(0))
        for (frame in 0 until frames) {
            var peak = 0f
            val base = frame * safeChannels
            for (ch in 0 until safeChannels) {
                val v = abs(samples[base + ch])
                if (v.isFinite() && v > peak) peak = v
            }
            acc.add(peak, frame.toDouble() / frames)
        }
        return acc.normalized()
    }

    /** Max-pool [peaks] down (or repeat up) to exactly [count] bars. */
    fun downsample(peaks: FloatArray, count: Int): FloatArray {
        if (count <= 0) return FloatArray(0)
        if (peaks.isEmpty()) return FloatArray(count)
        if (peaks.size == count) return peaks.copyOf()
        return FloatArray(count) { i ->
            val start = i * peaks.size / count
            val end = maxOf(start + 1, (i + 1) * peaks.size / count)
            var peak = 0f
            for (j in start until minOf(end, peaks.size)) {
                if (peaks[j] > peak) peak = peaks[j]
            }
            peak.coerceIn(0f, 1f)
        }
    }

    /** Disk-cache encoding: version byte + one 0..255 byte per bucket. */
    fun encode(peaks: FloatArray): ByteArray {
        val out = ByteArray(1 + peaks.size)
        out[0] = CACHE_VERSION
        peaks.forEachIndexed { i, peak ->
            out[i + 1] = (peak.coerceIn(0f, 1f) * 255f).toInt().toByte()
        }
        return out
    }

    /** Inverse of [encode]; null on any malformed/short/foreign content. */
    fun decode(bytes: ByteArray, expectedBuckets: Int = BUCKET_COUNT): FloatArray? {
        if (bytes.size != 1 + expectedBuckets || bytes[0] != CACHE_VERSION) return null
        return FloatArray(expectedBuckets) { i ->
            (bytes[i + 1].toInt() and 0xFF) / 255f
        }
    }

    private fun frac(value: Float): Float = value - kotlin.math.floor(value)
}

/** Accumulates per-frame peaks into time buckets by track fraction. */
class PeakAccumulator(private val bucketCount: Int = WaveformPeaks.BUCKET_COUNT) {
    private val buckets = FloatArray(bucketCount.coerceAtLeast(0))
    var framesSeen: Long = 0
        private set

    fun add(peak: Float, fraction: Double) {
        if (buckets.isEmpty() || !peak.isFinite()) return
        val index = (fraction.coerceIn(0.0, 0.999999) * buckets.size).toInt()
        val value = peak.coerceIn(0f, 1f)
        if (value > buckets[index]) buckets[index] = value
        framesSeen++
    }

    /** Buckets scaled so the loudest is 1; all-zero stays all-zero. */
    fun normalized(): FloatArray {
        val max = buckets.maxOrNull() ?: 0f
        if (max <= 0f) return buckets.copyOf()
        return FloatArray(buckets.size) { buckets[it] / max }
    }

    val hasSignal: Boolean get() = buckets.any { it > 0f }
}

private val memoryCache = object : LinkedHashMap<String, FloatArray>(
    16, 0.75f, true,
) {
    override fun removeEldestEntry(
        eldest: MutableMap.MutableEntry<String, FloatArray>,
    ): Boolean = size > WaveformPeaks.MEMORY_CACHE_MAX
}

/**
 * Synchronous identity -> peaks index, so a track whose peaks were
 * already decoded (or prefetched) draws the real shape on the FIRST
 * frame — no flat flash, no transition. Identity includes the CUE
 * segment: two segments of one file have different shapes.
 */
private val memoryCacheByIdentity = object : LinkedHashMap<String, FloatArray>(
    16, 0.75f, true,
) {
    override fun removeEldestEntry(
        eldest: MutableMap.MutableEntry<String, FloatArray>,
    ): Boolean = size > WaveformPeaks.MEMORY_CACHE_MAX
}

private fun peaksIdentity(track: Track): String =
    if (track.cueEndMs > track.cueStartMs || track.cueStartMs > 0L) {
        "${track.uri}#cue${track.cueStartMs}-${track.cueEndMs}"
    } else {
        track.uri
    }

private fun rememberPeaks(track: Track, key: String, peaks: FloatArray) {
    synchronized(memoryCache) {
        memoryCache[key] = peaks
        memoryCacheByIdentity[peaksIdentity(track)] = peaks
    }
}

/** Already-decoded peaks for [track], synchronously; null = not cached. */
fun cachedWaveformPeaks(track: Track): FloatArray? =
    synchronized(memoryCache) { memoryCacheByIdentity[peaksIdentity(track)] }

/**
 * Peak state for [track]. Cached peaks are Ready on the first frame;
 * otherwise a decodable track is Loading (flat bar) until the real
 * peaks land exactly once, and a source with no decodable shape is
 * Unavailable(stableSeeded) from the start. Re-keyed on track identity,
 * so a track change cancels the in-flight decode and never shows the
 * previous track's shape.
 */
@Composable
fun rememberWaveformPeaks(track: Track): WaveformPeaksState {
    val context = LocalContext.current
    var state by remember(track.id, track.uri, track.cueStartMs, track.cueEndMs) {
        mutableStateOf(
            WaveformPeaks.initialState(track, cachedWaveformPeaks(track)),
        )
    }
    LaunchedEffect(track.id, track.uri, track.cueStartMs, track.cueEndMs) {
        if (state !is WaveformPeaksState.Loading) return@LaunchedEffect
        val peaks = loadWaveformPeaks(context.applicationContext, track)
        state = peaks?.let { WaveformPeaksState.Ready(it) }
            ?: WaveformPeaksState.Unavailable(stableSeeded = false)
    }
    return state
}

/**
 * Decode/cache [track]'s peaks ahead of time (the next queue track),
 * so advancing to it draws the real shape immediately instead of the
 * flat loading bar. No-op for undecodable sources; failures are
 * swallowed by [loadWaveformPeaks] as usual.
 */
suspend fun prefetchWaveformPeaks(context: Context, track: Track) {
    if (!WaveformPeaks.isDecodable(track)) return
    if (cachedWaveformPeaks(track) != null) return
    loadWaveformPeaks(context.applicationContext, track)
}

/** Loads (cache-first) or decodes peaks; null = unavailable/failed. */
suspend fun loadWaveformPeaks(context: Context, track: Track): FloatArray? {
    val uri = runCatching { Uri.parse(track.uri) }.getOrNull() ?: return null
    val remote = WaveformPeaks.isRemoteDecodable(track.uri, track.source, track.durationMs)
    if (!remote && uri.scheme != "content" && uri.scheme != "file") return null
    return withContext(Dispatchers.IO) {
        try {
            val (sizeBytes, modifiedMs) = if (remote) {
                // No mtime over HTTP; duration+size identify the episode.
                track.sizeBytes to track.durationMs
            } else {
                fileVersion(context, uri, track.sizeBytes)
            }
            // Identity (not bare uri) so CUE segments cache separately.
            val key = WaveformPeaks.cacheKey(peaksIdentity(track), sizeBytes, modifiedMs)
            synchronized(memoryCache) { memoryCache[key] }?.let { hit ->
                rememberPeaks(track, key, hit)
                return@withContext hit
            }
            val cacheFile = File(File(context.cacheDir, "waveform-peaks"), "$key.bin")
            readDiskCache(cacheFile)?.let { cached ->
                rememberPeaks(track, key, cached)
                return@withContext cached
            }
            val decoded = decodePeaks(context, uri, track, remote)
                ?: return@withContext null
            rememberPeaks(track, key, decoded)
            writeDiskCache(cacheFile, decoded)
            decoded
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Waveform peaks unavailable for ${track.title}", error)
            null
        }
    }
}

private fun fileVersion(context: Context, uri: Uri, fallbackSize: Long): Pair<Long, Long> {
    if (uri.scheme == "file") {
        val file = File(uri.path ?: return fallbackSize to 0L)
        return (if (file.length() > 0) file.length() else fallbackSize) to
            file.lastModified()
    }
    var size = fallbackSize
    var modified = 0L
    runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.SIZE, DocumentsContract.Document.COLUMN_LAST_MODIFIED),
            null, null, null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                    val value = cursor.getLong(sizeIdx)
                    if (value > 0) size = value
                }
                val modIdx = cursor.getColumnIndex(
                    DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                )
                if (modIdx >= 0 && !cursor.isNull(modIdx)) {
                    modified = cursor.getLong(modIdx)
                }
            }
        }
    }
    return size to modified
}

private fun readDiskCache(file: File): FloatArray? = runCatching {
    if (!file.isFile || file.length() > 4096) return null
    WaveformPeaks.decode(file.readBytes())
}.getOrNull()

private fun writeDiskCache(file: File, peaks: FloatArray) {
    runCatching {
        val dir = file.parentFile ?: return
        dir.mkdirs()
        val tmp = File(dir, file.name + ".tmp")
        tmp.writeBytes(WaveformPeaks.encode(peaks))
        if (!tmp.renameTo(file)) {
            tmp.delete()
            return
        }
        // Bounded cache: drop oldest beyond the cap.
        val files = dir.listFiles { f -> f.name.endsWith(".bin") }
            ?.sortedBy { it.lastModified() } ?: return
        files.dropLast(WaveformPeaks.DISK_CACHE_MAX_FILES).forEach { it.delete() }
    }
}

private suspend fun decodePeaks(
    context: Context,
    uri: Uri,
    track: Track,
    remote: Boolean = false,
): FloatArray? {
    val extractor = MediaExtractor()
    var codec: MediaCodec? = null
    try {
        when {
            remote -> extractor.setDataSource(track.uri, emptyMap())
            uri.scheme == "file" -> extractor.setDataSource(uri.path ?: return null)
            else -> extractor.setDataSource(context, uri, null)
        }
        var trackIndex = -1
        var format: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
            val candidate = extractor.getTrackFormat(i)
            val mime = candidate.getString(MediaFormat.KEY_MIME) ?: continue
            if (mime.startsWith("audio/")) {
                trackIndex = i
                format = candidate
                break
            }
        }
        val audioFormat = format ?: return null
        extractor.selectTrack(trackIndex)
        val mime = audioFormat.getString(MediaFormat.KEY_MIME) ?: return null
        val fileDurationUs = if (audioFormat.containsKey(MediaFormat.KEY_DURATION)) {
            audioFormat.getLong(MediaFormat.KEY_DURATION)
        } else {
            0L
        }
        // CUE segment: peaks cover the segment, not the whole file.
        val segmentStartUs = track.cueStartMs.coerceAtLeast(0L) * 1_000L
        val segmentEndUs = when {
            track.cueEndMs > track.cueStartMs -> track.cueEndMs * 1_000L
            fileDurationUs > segmentStartUs -> fileDurationUs
            track.durationMs > 0 -> segmentStartUs + track.durationMs * 1_000L
            else -> return null
        }
        if (segmentEndUs <= segmentStartUs) return null
        val sampleRate = if (audioFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
            audioFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        } else {
            44_100
        }.coerceAtLeast(1)
        val totalFrames = (segmentEndUs - segmentStartUs) / 1_000_000.0 * sampleRate
        val stride = maxOf(
            1L,
            (totalFrames / WaveformPeaks.MAX_PROCESSED_FRAMES).toLong(),
        )

        codec = MediaCodec.createDecoderByType(mime)
        codec.configure(audioFormat, null, null, 0)
        codec.start()

        val accumulator = PeakAccumulator()
        val deadlineMs = System.currentTimeMillis() + if (remote) {
            WaveformPeaks.REMOTE_DECODE_BUDGET_MS
        } else {
            WaveformPeaks.DECODE_BUDGET_MS
        }
        val segmentMs = (segmentEndUs - segmentStartUs) / 1_000L
        // Remote files are always window-sampled past a few minutes: a
        // full progressive decode would download the whole episode just
        // to draw bars. Windows use range seeks where the server allows.
        val fullDecodeMaxMs = if (remote) {
            REMOTE_FULL_DECODE_MAX_MS
        } else {
            WaveformPeaks.FULL_DECODE_MAX_MS
        }
        if (segmentMs <= fullDecodeMaxMs) {
            if (segmentStartUs > 0) {
                extractor.seekTo(segmentStartUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            }
            decodeRange(
                extractor, codec, accumulator,
                segmentStartUs, segmentEndUs, stride, deadlineMs,
            ) ?: return null
        } else {
            // Long file (audiobook/DJ set): one short window per bucket.
            val bucketUs = (segmentEndUs - segmentStartUs) / WaveformPeaks.BUCKET_COUNT
            val windowUs = minOf(bucketUs, WINDOW_MAX_US)
            for (bucket in 0 until WaveformPeaks.BUCKET_COUNT) {
                currentCoroutineContext().ensureActive()
                if (System.currentTimeMillis() > deadlineMs) return null
                val startUs = segmentStartUs + bucket * bucketUs
                extractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                codec.flush()
                decodeRange(
                    extractor, codec, accumulator,
                    segmentStartUs, segmentEndUs, stride = 1L, deadlineMs,
                    stopAfterUs = startUs + windowUs,
                ) ?: return null
            }
        }
        if (!accumulator.hasSignal) return null
        return accumulator.normalized()
    } finally {
        runCatching { codec?.stop() }
        runCatching { codec?.release() }
        runCatching { extractor.release() }
    }
}

/**
 * Feeds the extractor into the codec until EOS, [segmentEndUs], or
 * [stopAfterUs] (window mode). Returns Unit on a completed range, null
 * when the wall-clock budget ran out. Cancellation propagates.
 */
private suspend fun decodeRange(
    extractor: MediaExtractor,
    codec: MediaCodec,
    accumulator: PeakAccumulator,
    segmentStartUs: Long,
    segmentEndUs: Long,
    stride: Long,
    deadlineMs: Long,
    stopAfterUs: Long = Long.MAX_VALUE,
): Unit? {
    val info = MediaCodec.BufferInfo()
    var inputDone = false
    var outputDone = false
    var buffers = 0
    var channels = 2
    var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT
    while (!outputDone) {
        if (++buffers % 32 == 0) {
            currentCoroutineContext().ensureActive()
            if (System.currentTimeMillis() > deadlineMs) return null
        }
        if (!inputDone) {
            val inputIndex = codec.dequeueInputBuffer(TIMEOUT_US)
            if (inputIndex >= 0) {
                val input = codec.getInputBuffer(inputIndex)
                val sampleTimeUs = extractor.sampleTime
                val size = if (input == null || sampleTimeUs < 0 ||
                    sampleTimeUs > minOf(segmentEndUs, stopAfterUs)
                ) {
                    -1
                } else {
                    extractor.readSampleData(input, 0)
                }
                if (size < 0) {
                    codec.queueInputBuffer(
                        inputIndex, 0, 0, 0,
                        MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                    )
                    inputDone = true
                } else {
                    codec.queueInputBuffer(inputIndex, 0, size, sampleTimeUs, 0)
                    extractor.advance()
                }
            }
        }
        when (val outputIndex = codec.dequeueOutputBuffer(info, TIMEOUT_US)) {
            MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                val outFormat = codec.outputFormat
                if (outFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                    channels = outFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        .coerceAtLeast(1)
                }
                if (outFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                    pcmEncoding = outFormat.getInteger(MediaFormat.KEY_PCM_ENCODING)
                }
            }
            MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
            else -> if (outputIndex >= 0) {
                val output = codec.getOutputBuffer(outputIndex)
                if (output != null && info.size > 0 &&
                    info.presentationTimeUs in segmentStartUs..segmentEndUs
                ) {
                    accumulateBuffer(
                        output, info, channels, pcmEncoding, stride,
                        segmentStartUs, segmentEndUs, accumulator,
                    )
                }
                codec.releaseOutputBuffer(outputIndex, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                    outputDone = true
                }
            }
        }
    }
    return Unit
}

private fun accumulateBuffer(
    buffer: ByteBuffer,
    info: MediaCodec.BufferInfo,
    channels: Int,
    pcmEncoding: Int,
    stride: Long,
    segmentStartUs: Long,
    segmentEndUs: Long,
    accumulator: PeakAccumulator,
) {
    val bytesPerSample = when (pcmEncoding) {
        AudioFormat.ENCODING_PCM_FLOAT -> 4
        AudioFormat.ENCODING_PCM_8BIT -> 1
        else -> 2
    }
    val frameBytes = bytesPerSample * channels
    if (frameBytes <= 0) return
    val frames = info.size / frameBytes
    if (frames <= 0) return
    // Absolute gets below index from the buffer start, so frame offsets
    // must include info.offset (position/limit do not affect them).
    val view = buffer.duplicate().apply { order(ByteOrder.nativeOrder()) }
    val spanUs = (segmentEndUs - segmentStartUs).toDouble().coerceAtLeast(1.0)
    // Every frame in the buffer shares its pts fraction; a codec buffer
    // is far shorter than a bucket, so this never shifts a peak across
    // a bucket boundary in practice.
    val fraction = (info.presentationTimeUs - segmentStartUs) / spanUs
    var frame = 0L
    while (frame < frames) {
        val base = info.offset + (frame * frameBytes).toInt()
        var peak = 0f
        for (ch in 0 until channels) {
            val offset = base + ch * bytesPerSample
            val value = when (pcmEncoding) {
                AudioFormat.ENCODING_PCM_FLOAT ->
                    abs(view.getFloat(offset))
                AudioFormat.ENCODING_PCM_8BIT ->
                    abs((view.get(offset).toInt() and 0xFF) - 128) / 128f
                else -> abs(view.getShort(offset).toInt()) / 32768f
            }
            if (value.isFinite() && value > peak) peak = value
        }
        accumulator.add(peak, fraction)
        frame += stride
    }
}

private const val TIMEOUT_US = 10_000L
private const val REMOTE_FULL_DECODE_MAX_MS = 3 * 60_000L
private const val WINDOW_MAX_US = 250_000L
private const val TAG = "WaveformPeaks"
