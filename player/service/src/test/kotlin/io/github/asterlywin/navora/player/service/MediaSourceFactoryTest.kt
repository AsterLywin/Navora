@file:OptIn(UnstableApi::class)

package io.github.asterlywin.navora.player.service

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * HLS routing (item 4): .m3u8 / HLS-MIME items must build an
 * [HlsMediaSource] over the shared data-source factory; progressive
 * streams keep the default source. No network is touched: creating a
 * media source does not open it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MediaSourceFactoryTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun factory() = NavoraMediaSourceFactory(
        context,
        DefaultDataSource.Factory(context),
    )

    private fun item(uri: String, mimeType: String? = null): MediaItem =
        MediaItem.Builder()
            .setUri(uri)
            .apply { mimeType?.let { setMimeType(it) } }
            .build()

    @Test
    fun `m3u8 radio url builds an hls media source`() {
        val source = factory().createMediaSource(
            item("https://radio.example/live.m3u8?token=abc"),
        )
        assertTrue(source is HlsMediaSource)
    }

    @Test
    fun `hls mime type builds an hls media source without extension`() {
        val source = factory().createMediaSource(
            item(
                "https://radio.example/live",
                "application/vnd.apple.mpegurl",
            ),
        )
        assertTrue(source is HlsMediaSource)
    }

    @Test
    fun `progressive stream does not build an hls media source`() {
        val source = factory().createMediaSource(
            item("https://radio.example/stream.mp3"),
        )
        assertFalse(source is HlsMediaSource)
    }

    @Test
    fun `supported types include hls`() {
        assertTrue(factory().supportedTypes.contains(C.CONTENT_TYPE_HLS))
    }

    @Test
    fun `detection agrees with the factory choice`() {
        assertTrue(
            NavoraMediaSourceFactory.isHls(
                item("https://radio.example/live.m3u8"),
            ),
        )
        assertFalse(
            NavoraMediaSourceFactory.isHls(
                item("https://radio.example/stations.m3u"),
            ),
        )
        assertFalse(
            NavoraMediaSourceFactory.isHls(
                item("https://radio.example/stream.mp3", "audio/mpeg"),
            ),
        )
    }
}
