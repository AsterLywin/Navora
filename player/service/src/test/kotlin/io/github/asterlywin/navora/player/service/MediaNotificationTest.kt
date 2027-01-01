@file:OptIn(UnstableApi::class)

package io.github.asterlywin.navora.player.service

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.test.core.app.ApplicationProvider
import io.github.asterlywin.navora.core.settingsschema.NotificationButton
import io.github.asterlywin.navora.player.api.ControlCommand
import io.github.asterlywin.navora.player.api.RepeatMode
import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Media notification: button composition, content text, the own
 * foreground notification's fields, the shared artwork cache, the surface
 * broadcast signature, and fa/en string parity.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MediaNotificationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    /** The prev/play/next trio Media3's default provider builds. */
    private fun defaultBaseButtons(showPause: Boolean = true): List<CommandButton> = listOf(
        CommandButton.Builder(CommandButton.ICON_PREVIOUS)
            .setPlayerCommand(Player.COMMAND_SEEK_TO_PREVIOUS)
            .setDisplayName("Previous")
            .build(),
        CommandButton.Builder(
            if (showPause) CommandButton.ICON_PAUSE else CommandButton.ICON_PLAY,
        )
            .setPlayerCommand(Player.COMMAND_PLAY_PAUSE)
            .setDisplayName(if (showPause) "Pause" else "Play")
            .build(),
        CommandButton.Builder(CommandButton.ICON_NEXT)
            .setPlayerCommand(Player.COMMAND_SEEK_TO_NEXT)
            .setDisplayName("Next")
            .build(),
    )

    @Test
    fun `media buttons are favorite prev play next stop`() {
        val buttons = navoraMediaButtons(
            base = defaultBaseButtons(),
            favorite = false,
            favoriteLabel = "Add to favorites",
            stopLabel = "Stop",
        )
        assertEquals(5, buttons.size)
        // Favorite first, stop last, both custom session commands.
        assertEquals(
            PlaybackService.COMMAND_PREFIX + ControlCommand.TOGGLE_FAVORITE.name,
            buttons[0].sessionCommand?.customAction,
        )
        assertEquals(
            PlaybackService.COMMAND_PREFIX + ControlCommand.STOP.name,
            buttons[4].sessionCommand?.customAction,
        )
        assertEquals(CommandButton.ICON_STOP, buttons[4].icon)
        // Prev/play/next keep their player commands and compact slots.
        assertEquals(Player.COMMAND_SEEK_TO_PREVIOUS, buttons[1].playerCommand)
        assertEquals(Player.COMMAND_PLAY_PAUSE, buttons[2].playerCommand)
        assertEquals(Player.COMMAND_SEEK_TO_NEXT, buttons[3].playerCommand)
        assertEquals(CommandButton.SLOT_BACK, buttons[1].slots.get(0))
        assertEquals(CommandButton.SLOT_CENTRAL, buttons[2].slots.get(0))
        assertEquals(CommandButton.SLOT_FORWARD, buttons[3].slots.get(0))
        // Favorite/stop must not steal a compact slot.
        assertEquals(CommandButton.SLOT_BACK_SECONDARY, buttons[0].slots.get(0))
        assertEquals(CommandButton.SLOT_FORWARD_SECONDARY, buttons[4].slots.get(0))
    }

    @Test
    fun `favorite heart reflects state`() {
        val unfavorite = navoraMediaButtons(defaultBaseButtons(), false, "Add", "Stop")
        assertEquals(CommandButton.ICON_HEART_UNFILLED, unfavorite[0].icon)
        assertEquals("Add", unfavorite[0].displayName.toString())
        val favorite = navoraMediaButtons(defaultBaseButtons(), true, "Remove", "Stop")
        assertEquals(CommandButton.ICON_HEART_FILLED, favorite[0].icon)
        assertEquals("Remove", favorite[0].displayName.toString())
    }

    @Test
    fun `media buttons honour the selected set and state icons`() {
        val all = navoraMediaButtons(
            base = defaultBaseButtons(),
            favorite = true,
            favoriteLabel = "Remove",
            stopLabel = "Stop",
            buttons = NotificationButton.entries.toSet(),
            shuffleOn = true,
            repeat = RepeatMode.ONE,
            shuffleLabel = "Shuffle",
            repeatLabel = "Repeat",
        )
        // Favorite + shuffle before transport, stop + repeat after.
        assertEquals(7, all.size)
        assertEquals(
            PlaybackService.COMMAND_PREFIX +
                ControlCommand.TOGGLE_FAVORITE.name,
            all[0].sessionCommand?.customAction,
        )
        assertEquals(
            PlaybackService.COMMAND_PREFIX +
                ControlCommand.TOGGLE_SHUFFLE.name,
            all[1].sessionCommand?.customAction,
        )
        assertEquals(CommandButton.ICON_SHUFFLE_ON, all[1].icon)
        assertEquals("Shuffle", all[1].displayName.toString())
        assertEquals(Player.COMMAND_SEEK_TO_PREVIOUS, all[2].playerCommand)
        assertEquals(
            PlaybackService.COMMAND_PREFIX + ControlCommand.STOP.name,
            all[5].sessionCommand?.customAction,
        )
        assertEquals(
            PlaybackService.COMMAND_PREFIX +
                ControlCommand.CYCLE_REPEAT.name,
            all[6].sessionCommand?.customAction,
        )
        assertEquals(CommandButton.ICON_REPEAT_ONE, all[6].icon)
        // Empty set = bare transport; off states use the off icons.
        assertEquals(
            3,
            navoraMediaButtons(
                defaultBaseButtons(), false, "Add", "Stop",
                buttons = emptySet(),
            ).size,
        )
        val off = navoraMediaButtons(
            defaultBaseButtons(), false, "Add", "Stop",
            buttons = setOf(
                NotificationButton.SHUFFLE, NotificationButton.REPEAT,
            ),
            shuffleLabel = "Shuffle",
            repeatLabel = "Repeat",
        )
        assertEquals(CommandButton.ICON_SHUFFLE_OFF, off[0].icon)
        assertEquals(CommandButton.ICON_REPEAT_OFF, off[4].icon)
    }

    @Test
    fun `own notification carries the mirrored accent color`() {
        context.getSharedPreferences("navora_widget", Context.MODE_PRIVATE)
            .edit().putInt("theme_accent_argb", 0xFF336699.toInt()).apply()
        val notification = buildOwnMediaNotification(
            context = context,
            channelId = "navora_playback_command",
            title = "Song",
            text = "Artist",
            largeIcon = null,
            isPlaying = true,
            sessionToken = null,
            contentIntent = null,
            deleteIntent = pendingIntent(301),
            previousIntent = pendingIntent(302),
            toggleIntent = pendingIntent(303),
            nextIntent = pendingIntent(304),
        )
        assertEquals(0xFF336699.toInt(), notification.color)
        assertEquals(0xFF336699.toInt(), mirroredAccentArgb(context))
    }

    @Test
    fun `provider uses the shared channel and notification id`() {
        val provider = NavoraMediaNotificationProvider(
            context = context,
            notificationId = 0x4E56,
            channelId = "navora_playback_command",
            isCurrentFavorite = { false },
        )
        val channel = provider.getNotificationChannelInfo()
        assertEquals("navora_playback_command", channel.id)
        assertEquals(
            context.getString(R.string.notification_channel_playback),
            channel.name,
        )
    }

    @Test
    fun `content title and text`() {
        assertEquals("Song", notificationContentTitle("Song", "Navora"))
        assertEquals("Navora", notificationContentTitle(null, "Navora"))
        assertEquals("Navora", notificationContentTitle("  ", "Navora"))
        assertEquals("Artist — Album", notificationContentText("Artist", "Album"))
        assertEquals("Artist", notificationContentText("Artist", null))
        assertEquals("Album", notificationContentText("", "Album"))
        assertEquals("", notificationContentText(null, null))
    }

    private fun pendingIntent(requestCode: Int): PendingIntent =
        PendingIntent.getService(
            context,
            requestCode,
            Intent(context, PlaybackService::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    @Test
    fun `own notification is a full media notification`() {
        val notification = buildOwnMediaNotification(
            context = context,
            channelId = "navora_playback_command",
            title = "دارمت",
            text = "دمونز — آلبوم یک",
            largeIcon = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888),
            isPlaying = false,
            sessionToken = null,
            contentIntent = pendingIntent(100),
            deleteIntent = pendingIntent(101),
            previousIntent = pendingIntent(102),
            toggleIntent = pendingIntent(103),
            nextIntent = pendingIntent(104),
        )
        assertEquals("navora_playback_command", notification.channelId)
        assertEquals(
            "دارمت",
            notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString(),
        )
        assertEquals(
            "دمونز — آلبوم یک",
            notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString(),
        )
        assertNotNull(notification.contentIntent)
        // Dismiss (delete intent = STOP) is wired and reachable while paused.
        assertNotNull(notification.deleteIntent)
        assertEquals(
            0,
            notification.flags and Notification.FLAG_ONGOING_EVENT,
        )
        // MediaStyle template + prev/play/next actions.
        assertEquals(
            "android.app.Notification\$MediaStyle",
            notification.extras.getString(Notification.EXTRA_TEMPLATE),
        )
        assertEquals(3, notification.actions.size)
        assertEquals(
            context.getString(R.string.notification_previous),
            notification.actions[0].title.toString(),
        )
        assertEquals(
            context.getString(R.string.notification_play),
            notification.actions[1].title.toString(),
        )
        assertEquals(
            context.getString(R.string.notification_next),
            notification.actions[2].title.toString(),
        )
        assertTrue(notification.actions.all { it.actionIntent != null })
    }

    @Test
    fun `own notification is ongoing with pause while playing`() {
        val notification = buildOwnMediaNotification(
            context = context,
            channelId = "navora_playback_command",
            title = "Song",
            text = "Artist",
            largeIcon = null,
            isPlaying = true,
            sessionToken = null,
            contentIntent = null,
            deleteIntent = pendingIntent(201),
            previousIntent = pendingIntent(202),
            toggleIntent = pendingIntent(203),
            nextIntent = pendingIntent(204),
        )
        assertNotEquals(
            0,
            notification.flags and Notification.FLAG_ONGOING_EVENT,
        )
        assertEquals(
            context.getString(R.string.notification_pause),
            notification.actions[1].title.toString(),
        )
    }

    @Test
    fun `artwork cache file name matches the app scheme`() {
        val uri = "content://media/external/audio/media/42"
        val bytes = byteArrayOf(1, 2, 3, 4, 5)
        val expected = "cover-" + (uri.hashCode().toLong() and 0xFFFF_FFFFL) +
            "-" + bytes.size + "-" + bytes.contentHashCode() + "-1600.jpg"
        assertEquals(expected, ArtworkCache.cacheFileName(uri, bytes))
        assertEquals(
            ArtworkCache.keyPrefix(uri),
            ArtworkCache.prefixOf(expected),
        )
        assertNull(ArtworkCache.prefixOf("cover-123-4-5-800.jpg"))
        assertNull(ArtworkCache.prefixOf("other-123-4-5-1600.jpg"))
    }

    @Test
    fun `artwork cache lookup picks newest cover for the track only`() {
        val dir = tempFolder.newFolder("artwork")
        val uri = "content://media/external/audio/media/7"
        val prefix = ArtworkCache.keyPrefix(uri)
        val older = File(dir, prefix + "100-111-1600.jpg").apply {
            writeBytes(byteArrayOf(1))
            setLastModified(1_000L)
        }
        val newer = File(dir, prefix + "200--222-1600.jpg").apply {
            writeBytes(byteArrayOf(2))
            setLastModified(2_000L)
        }
        // Another track's cover, an empty interrupted write, and junk.
        File(dir, "cover-999-100-111-1600.jpg").writeBytes(byteArrayOf(3))
        File(dir, prefix + "300-333-1600.jpg").writeBytes(ByteArray(0))
        File(dir, "notes.txt").writeBytes(byteArrayOf(4))

        assertEquals(newer, ArtworkCache.findCached(dir, uri))
        assertNotEquals(older, ArtworkCache.findCached(dir, uri))
        assertNull(
            ArtworkCache.findCached(dir, "content://media/external/audio/media/8"),
        )
    }

    @Test
    fun `artwork cache write downsamples to 1600 jpeg`() {
        val dir = tempFolder.newFolder("artwork-write")
        val source = Bitmap.createBitmap(3200, 1600, Bitmap.Config.ARGB_8888)
        val bytes = ByteArrayOutputStream().use { out ->
            source.compress(Bitmap.CompressFormat.JPEG, 95, out)
            out.toByteArray()
        }
        val uri = "content://media/external/audio/media/9"
        val file = ArtworkCache.writeCacheFile(dir, bytes, uri)
        assertNotNull(file)
        assertEquals(ArtworkCache.cacheFileName(uri, bytes), file!!.name)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        assertTrue(bounds.outWidth in 1..1600)
        assertTrue(bounds.outHeight in 1..1600)
        // And the notification decode caps at 512.
        val icon = ArtworkCache.decodeDownsampled(file, 512)
        assertNotNull(icon)
        assertTrue(maxOf(icon!!.width, icon.height) <= 512)
    }

    @Test
    fun `corrupt cover verdict is remembered per file version`() {
        val dir = tempFolder.newFolder("artwork-none")
        val uri = "content://media/external/audio/media/42"
        // Same marker name the app UI writes, keyed by file size:
        // a tag edit (new size) must miss and re-extract.
        assertEquals(
            ArtworkCache.keyPrefix(uri) + "1234-1600.none",
            ArtworkCache.noneMarkerName(uri, 1234L),
        )
        assertEquals(false, ArtworkCache.hasKnownNone(dir, uri, 1234L))
        // First recording logs once; repeats are silent no-ops.
        assertTrue(ArtworkCache.markKnownNone(dir, uri, 1234L))
        assertEquals(false, ArtworkCache.markKnownNone(dir, uri, 1234L))
        assertTrue(ArtworkCache.hasKnownNone(dir, uri, 1234L))
        assertEquals(false, ArtworkCache.hasKnownNone(dir, uri, 5678L))
        // Extraction short-circuits on the marker: no retriever pass.
        val cacheDir = ArtworkCache.dir(context)
        ArtworkCache.markKnownNone(cacheDir, uri, 1234L)
        assertNull(ArtworkCache.extractEmbeddedArtwork(context, uri, 1234L))
    }

    @Test
    fun `failed notification decode is remembered until reload`() {
        val uri = "content://media/external/audio/albumart/999"
        assertEquals(false, ArtworkCache.isDecodeKnownFailed(uri))
        assertTrue(ArtworkCache.markDecodeFailed(uri))
        assertEquals(false, ArtworkCache.markDecodeFailed(uri))
        assertTrue(ArtworkCache.isDecodeKnownFailed(uri))
    }

    @Test
    fun `only local track uris get embedded artwork extraction`() {
        assertTrue(ArtworkCache.isLocalTrackUri("content://media/1"))
        assertTrue(ArtworkCache.isLocalTrackUri("file:///sdcard/a.mp3"))
        assertTrue(ArtworkCache.isLocalTrackUri("/sdcard/a.mp3"))
        assertEquals(false, ArtworkCache.isLocalTrackUri("https://radio.example/stream"))
        assertEquals(false, ArtworkCache.isLocalTrackUri("navora-net://smb/share/a.mp3"))
    }

    @Test
    fun `surface signature tracks widget state but not position`() {
        fun signature(
            shuffle: Boolean = false,
            repeat: RepeatMode = RepeatMode.OFF,
            favorite: Boolean = false,
            queueIndex: Int = 0,
            queueCount: Int = 3,
        ) = PlaybackService.surfaceSignature(
            shownTitle = "Song",
            playing = true,
            artist = "Artist",
            album = "Album",
            artworkUri = "content://art/1",
            hasTrack = true,
            shuffle = shuffle,
            repeat = repeat,
            favorite = favorite,
            queueIndex = queueIndex,
            queueCount = queueCount,
        )
        val base = signature()
        assertEquals(base, signature())
        assertNotEquals(base, signature(shuffle = true))
        assertNotEquals(base, signature(repeat = RepeatMode.ALL))
        assertNotEquals(base, signature(favorite = true))
        assertNotEquals(base, signature(queueIndex = 1))
        assertNotEquals(base, signature(queueCount = 4))
    }

    @Test
    fun `surface broadcast extras have stable names`() {
        assertEquals("album", PlaybackService.EXTRA_ALBUM)
        assertEquals("shuffle", PlaybackService.EXTRA_SHUFFLE)
        assertEquals("repeat", PlaybackService.EXTRA_REPEAT)
        assertEquals("favorite", PlaybackService.EXTRA_FAVORITE)
        assertEquals("position_ms", PlaybackService.EXTRA_POSITION_MS)
        assertEquals("duration_ms", PlaybackService.EXTRA_DURATION_MS)
        assertEquals("queue_index", PlaybackService.EXTRA_QUEUE_INDEX)
        assertEquals("queue_count", PlaybackService.EXTRA_QUEUE_COUNT)
    }

    @Test
    fun `service registers its session so Media3 can post the notification`() {
        // 0.5.0 regression: the session was built but never added via
        // addSession(), so MediaNotificationManager never saw it and
        // playback ran with no notification / no foreground promotion.
        val controller = Robolectric.buildService(PlaybackService::class.java)
        val service = controller.create().get()
        try {
            assertEquals(1, service.sessions.size)
            assertTrue(service.isSessionAdded(service.sessions.single()))
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `fa and en strings have the same keys`() {
        fun keys(path: String): Set<String> {
            val file = File(path)
            assertTrue("missing $path (cwd=${File(".").absolutePath})", file.isFile)
            return Regex("""<string name="([^"]+)"""")
                .findAll(file.readText())
                .map { it.groupValues[1] }
                .toSet()
        }
        val en = keys("src/main/res/values/strings.xml")
        val fa = keys("src/main/res/values-fa/strings.xml")
        assertEquals(en, fa)
        assertTrue(en.contains("notification_channel_playback"))
    }
}
