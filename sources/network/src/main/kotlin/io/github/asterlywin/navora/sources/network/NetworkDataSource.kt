package io.github.asterlywin.navora.sources.network

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import java.io.IOException

/**
 * Media3 data source for `navora-net://` locators. Resolves the source
 * config and its Keystore-backed password at open time, then streams from
 * SMB/WebDAV/FTP with seek (Range / REST / SMB offset reads). Credentials
 * never appear in the URI, the queue or the database.
 */
@UnstableApi
class NetworkDataSource(
    private val store: NetworkSourceStore,
    private val timeoutMs: () -> Int,
    private val userAgent: () -> String = { "Navora" },
    private val proxy: () -> Pair<io.github.asterlywin.navora.core.model.ProxyConfig, String?> =
        { io.github.asterlywin.navora.core.model.ProxyConfig() to null },
) : BaseDataSource(/* isNetwork = */ true) {

    private var opened: OpenedStream? = null
    private var remaining: Long = C.LENGTH_UNSET.toLong()
    private var uri: Uri? = null
    private var skipRemaining: Long = 0L

    override fun open(dataSpec: DataSpec): Long {
        opened?.close()
        opened = null
        val (sourceId, path) = NetworkUri.parse(dataSpec.uri.toString())
            ?: throw IOException("Invalid network locator")
        val config = store.sourceById(sourceId)
            ?: throw IOException("Network source was removed")
        // Read at open time: UA/proxy setting changes apply to the next
        // stream (or reconnect) without restarting the service.
        val (proxyConfig, proxyPassword) = proxy()
        val client = networkClient(
            config, store.passwordFor(sourceId), timeoutMs(),
            userAgent(), proxyConfig, proxyPassword,
        )
        val stream = try {
            client.openStream(path, dataSpec.position)
        } catch (e: NetworkException) {
            throw IOException("Network open failed: ${e.kind}", e)
        } catch (e: Exception) {
            // Media3's loader only handles IOException; a raw
            // IllegalArgumentException from a hostile host/path crashed it.
            throw IOException("Network open failed", e)
        }
        opened = stream
        uri = dataSpec.uri
        // A server that ignored the offset (HTTP 200 instead of 206) sends
        // from byte 0; skip forward so playback starts at the seek point.
        skipRemaining = if (stream.offsetHonoured) 0L else dataSpec.position
        remaining = when {
            dataSpec.length != C.LENGTH_UNSET.toLong() -> dataSpec.length
            stream.length > 0 -> (stream.length - dataSpec.position).coerceAtLeast(0L)
            else -> C.LENGTH_UNSET.toLong()
        }
        transferInitializing(dataSpec)
        transferStarted(dataSpec)
        return remaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        val stream = opened?.stream ?: throw IOException("Data source not open")
        while (skipRemaining > 0) {
            val skipped = stream.skip(skipRemaining)
            if (skipped <= 0) {
                if (stream.read() < 0) return C.RESULT_END_OF_INPUT
                skipRemaining--
            } else {
                skipRemaining -= skipped
            }
        }
        val toRead = if (remaining == C.LENGTH_UNSET.toLong()) {
            length
        } else {
            minOf(length.toLong(), remaining).toInt()
        }
        val read = try {
            stream.read(buffer, offset, toRead)
        } catch (e: NetworkException) {
            throw IOException("Network read failed: ${e.kind}", e)
        }
        if (read > 0) {
            if (remaining != C.LENGTH_UNSET.toLong()) remaining -= read
            bytesTransferred(read)
            return read
        }
        if (read == 0) {
            // A stream returning 0 for a non-empty read would spin the
            // loader; fall back to a single-byte read.
            val single = stream.read()
            if (single < 0) return C.RESULT_END_OF_INPUT
            buffer[offset] = single.toByte()
            if (remaining != C.LENGTH_UNSET.toLong()) remaining -= 1
            bytesTransferred(1)
            return 1
        }
        return read
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        val wasOpen = opened != null
        opened?.close()
        opened = null
        uri = null
        remaining = C.LENGTH_UNSET.toLong()
        skipRemaining = 0L
        if (wasOpen) transferEnded()
    }

    class Factory(
        private val store: NetworkSourceStore,
        private val timeoutMs: () -> Int,
        private val userAgent: () -> String = { "Navora" },
        private val proxy: () -> Pair<
            io.github.asterlywin.navora.core.model.ProxyConfig, String?,
            > = { io.github.asterlywin.navora.core.model.ProxyConfig() to null },
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource =
            NetworkDataSource(store, timeoutMs, userAgent, proxy)
    }
}
