package io.github.asterlywin.navora.sources.network

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.TrackSource
import java.io.ByteArrayInputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Credential storage and the add-source -> browse -> play flow with a fake
 * client, Robolectric end to end.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NetworkStoreFlowTest {

    /** Test cipher standing in for the Android Keystore cipher. */
    private class XorCipher : SecretCipher {
        override fun encrypt(plain: ByteArray): ByteArray =
            ByteArray(plain.size) { (plain[it].toInt() xor 0x5A).toByte() }

        override fun decrypt(cipher: ByteArray): ByteArray =
            ByteArray(cipher.size) { (cipher[it].toInt() xor 0x5A).toByte() }
    }

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test
    fun `password is stored encrypted only and deleted with the source`() {
        val credentials = CredentialStore(context, XorCipher())
        val store = NetworkSourceStore(context, credentials)
        val config = NetworkSourceConfig(
            id = "nas1", name = "NAS", kind = NetworkKind.SMB,
            host = "192.168.1.10", username = "matin", basePath = "Music",
        )
        store.upsertSource(config, "my-secret-password")

        val rawPrefs = context.getSharedPreferences("navora_network_credentials", Context.MODE_PRIVATE)
            .all.values.joinToString()
        assertFalse(rawPrefs.contains("my-secret-password"))
        val rawConfig = context.getSharedPreferences("navora_network", Context.MODE_PRIVATE)
            .all.values.joinToString()
        assertFalse(rawConfig.contains("my-secret-password"))
        assertEquals("my-secret-password", store.passwordFor("nas1"))
        assertTrue(store.hasPassword("nas1"))

        // Editing without typing a password keeps the saved one.
        store.upsertSource(config.copy(name = "NAS 2"), null)
        assertEquals("my-secret-password", store.passwordFor("nas1"))

        store.removeSource("nas1")
        assertNull(store.passwordFor("nas1"))
        assertTrue(store.sources.value.none { it.id == "nas1" })
    }

    @Test
    fun `add source browse and play produces a credential free queue track`() = runBlocking {
        val store = NetworkSourceStore(context, CredentialStore(context, XorCipher()))
        val config = NetworkSourceConfig(
            id = "dav-flow", name = "DAV", kind = NetworkKind.WEBDAV,
            host = "dav.example.com", username = "matin", basePath = "music", useTls = true,
        )
        store.upsertSource(config, "topsecret")

        val saved = store.sourceById("dav-flow")!!
        val fakeClient = object : NetworkClient {
            override val config: NetworkSourceConfig = saved
            override suspend fun list(path: String): Result<List<NetworkEntry>> = Result.success(listOf(
                NetworkEntry("Rock", "Rock", true),
                NetworkEntry("Song One.mp3", "Song One.mp3", false, 1000L),
            ))

            override fun openStream(path: String, offset: Long): OpenedStream =
                OpenedStream(ByteArrayInputStream(ByteArray(10)), 10L)
        }

        val entries = fakeClient.list("").getOrThrow()
        val audio = entries.filter { it.isAudio }
        val queue: List<Track> = audio.map { it.toTrack(saved) }
        assertEquals(1, queue.size)
        assertEquals(TrackSource.NETWORK, queue[0].source)
        assertFalse(queue[0].uri.contains("topsecret"))
        assertFalse(queue[0].uri.contains("matin"))
        assertEquals("dav-flow" to "Song One.mp3", NetworkUri.parse(queue[0].uri))

        // Radio: add, dedupe on import, play track.
        store.upsertStation(RadioStation("st1", "رادیو", "https://example.com/live.mp3"))
        val added = store.importStations(
            listOf(
                "رادیو" to "https://example.com/live.mp3",
                "دوم" to "https://example.com/two.mp3",
            ),
        )
        assertEquals(1, added)
        val station = store.stations.value.first { it.id == "st1" }
        val radioTrack = station.toTrack()
        assertEquals(TrackSource.RADIO, radioTrack.source)
        assertEquals("https://example.com/live.mp3", radioTrack.uri)
        store.removeStation("st1")
        store.removeSource("dav-flow")
    }
}
