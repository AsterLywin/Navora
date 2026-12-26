package io.github.asterlywin.navora.sources.network

import android.content.Context
import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.okhttp.OkHttpDataSource
import io.github.asterlywin.navora.core.model.ProxyConfig
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Playback data-source routing:
 * - http/https (radio, stream URLs, HTTP network playback) goes through
 *   OkHttp, so the user's User-Agent setting and proxy actually reach the
 *   stream. Media3's DefaultHttpDataSource has no proxy hook and sent its
 *   own ExoPlayerLib User-Agent, which some radio servers refuse.
 * - `navora-net://` locators go to [NetworkDataSource] (SMB/WebDAV/FTP).
 * - Everything else (file/content/asset/…) keeps Media3's defaults.
 *
 * [userAgent], [proxy] and [timeoutMs] are read at every open, so a
 * settings change applies to the next stream or reconnect live.
 */
@UnstableApi
class StreamDataSourceFactory(
    context: Context,
    private val networkFactory: DataSource.Factory,
    private val userAgent: () -> String,
    private val proxy: () -> Pair<ProxyConfig, String?>,
    private val timeoutMs: () -> Int,
) : DataSource.Factory {

    private val appContext = context.applicationContext

    override fun createDataSource(): DataSource = RoutingDataSource()

    private inner class RoutingDataSource : HttpDataSource {
        private var delegate: DataSource? = null
        private val listeners = mutableListOf<TransferListener>()
        private val requestProperties = mutableMapOf<String, String>()

        override fun addTransferListener(transferListener: TransferListener) {
            listeners += transferListener
            delegate?.addTransferListener(transferListener)
        }

        override fun open(dataSpec: DataSpec): Long {
            delegate?.close()
            val created = when (dataSpec.uri.scheme?.lowercase()) {
                "http", "https" -> httpDataSource()
                NetworkUri.SCHEME -> networkFactory.createDataSource()
                else -> DefaultDataSource.Factory(appContext, networkFactory)
                    .createDataSource()
            }
            listeners.forEach { created.addTransferListener(it) }
            if (created is HttpDataSource) {
                requestProperties.forEach { (name, value) ->
                    created.setRequestProperty(name, value)
                }
            }
            delegate = created
            return created.open(dataSpec)
        }

        private fun httpDataSource(): HttpDataSource {
            val timeout = timeoutMs().coerceIn(3_000, 60_000).toLong()
            val (config, password) = proxy()
            // Derived from the shared base per open: same pool/dispatcher,
            // but the current proxy/timeout/User-Agent settings.
            val client = sharedHttp.newBuilder()
                .applyProxy(config, password)
                .connectTimeout(timeout, TimeUnit.MILLISECONDS)
                .readTimeout(timeout, TimeUnit.MILLISECONDS)
                .build()
            val ua = userAgent().filter { it >= ' ' && it != '\u007F' }
                .trim().take(256).ifBlank { "Navora" }
            return OkHttpDataSource.Factory(client)
                .setUserAgent(ua)
                // Ask Shoutcast/Icecast servers for interleaved titles;
                // the extractor surfaces them as the live stream title.
                .setDefaultRequestProperties(mapOf("Icy-MetaData" to "1"))
                .createDataSource()
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
            delegate?.read(buffer, offset, length)
                ?: throw IOException("Data source not open")

        override fun getUri(): Uri? = delegate?.uri

        override fun getResponseHeaders(): Map<String, List<String>> =
            delegate?.responseHeaders ?: emptyMap()

        override fun getResponseCode(): Int =
            (delegate as? HttpDataSource)?.responseCode ?: -1

        override fun setRequestProperty(name: String, value: String) {
            requestProperties[name] = value
            (delegate as? HttpDataSource)?.setRequestProperty(name, value)
        }

        override fun clearRequestProperty(name: String) {
            requestProperties.remove(name)
            (delegate as? HttpDataSource)?.clearRequestProperty(name)
        }

        override fun clearAllRequestProperties() {
            requestProperties.clear()
            (delegate as? HttpDataSource)?.clearAllRequestProperties()
        }

        override fun close() {
            delegate?.close()
            delegate = null
        }
    }
}
