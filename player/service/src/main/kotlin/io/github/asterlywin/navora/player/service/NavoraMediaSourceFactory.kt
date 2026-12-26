@file:OptIn(UnstableApi::class)

package io.github.asterlywin.navora.player.service

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import io.github.asterlywin.navora.core.media.NavoraExtractorsFactory
import io.github.asterlywin.navora.sources.network.HlsStream

/**
 * Media-source routing: HLS items (.m3u8 path or HLS MIME type, see
 * [HlsStream]) go through [HlsMediaSource], everything else keeps
 * [DefaultMediaSourceFactory] with [NavoraExtractorsFactory] — the
 * Media3 defaults plus Navora's AIFF extractor (Media3 has none, so
 * scanned AIFF files used to fail at playback). Both share the caller's
 * data-source
 * factory, so HLS playlists and segments travel the exact same
 * OkHttp User-Agent/proxy path (and navora-net:// resolution) as
 * progressive radio/network streams — no second HTTP stack.
 *
 * Explicit routing instead of relying on DefaultMediaSourceFactory's
 * reflective HLS lookup: the choice is deterministic and testable.
 */
@UnstableApi
internal class NavoraMediaSourceFactory(
    context: Context,
    dataSourceFactory: DataSource.Factory,
) : MediaSource.Factory {

    private val progressive: DefaultMediaSourceFactory =
        DefaultMediaSourceFactory(context, NavoraExtractorsFactory)
            .setDataSourceFactory(dataSourceFactory)

    private val hls: HlsMediaSource.Factory =
        HlsMediaSource.Factory(dataSourceFactory)

    override fun createMediaSource(mediaItem: MediaItem): MediaSource =
        if (isHls(mediaItem)) {
            hls.createMediaSource(mediaItem)
        } else {
            progressive.createMediaSource(mediaItem)
        }

    override fun getSupportedTypes(): IntArray =
        (progressive.supportedTypes.toList() + C.CONTENT_TYPE_HLS)
            .distinct()
            .toIntArray()

    override fun setDrmSessionManagerProvider(
        drmSessionManagerProvider: DrmSessionManagerProvider,
    ): MediaSource.Factory {
        progressive.setDrmSessionManagerProvider(drmSessionManagerProvider)
        hls.setDrmSessionManagerProvider(drmSessionManagerProvider)
        return this
    }

    override fun setLoadErrorHandlingPolicy(
        loadErrorHandlingPolicy: LoadErrorHandlingPolicy,
    ): MediaSource.Factory {
        progressive.setLoadErrorHandlingPolicy(loadErrorHandlingPolicy)
        hls.setLoadErrorHandlingPolicy(loadErrorHandlingPolicy)
        return this
    }

    companion object {
        /** True when [mediaItem] must play through the HLS source. */
        fun isHls(mediaItem: MediaItem): Boolean {
            val local = mediaItem.localConfiguration ?: return false
            return HlsStream.isHls(local.uri.toString(), local.mimeType)
        }
    }
}
