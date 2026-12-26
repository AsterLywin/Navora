package io.github.asterlywin.navora

import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import io.github.asterlywin.navora.player.service.PlaybackService
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/**
 * Items 5+6: drawer never trapped/restored open; widget cold command,
 * state reconciliation, canonical layout/spec parity.
 */
@RunWith(RobolectricTestRunner::class)
class DrawerWidgetFixTest {

    @Test
    fun `open drawer is always closable over every layer`() {
        for (nowPlaying in listOf(false, true)) {
            for (manager in listOf(false, true)) {
                assertTrue(
                    drawerGesturesEnabled(
                        drawerOpen = true,
                        nowPlayingOpen = nowPlaying,
                        managerOpen = manager,
                    ),
                )
            }
        }
    }

    @Test
    fun `opening gestures blocked under player and managers`() {
        assertTrue(drawerGesturesEnabled(false, false, false))
        assertFalse(drawerGesturesEnabled(false, true, false))
        assertFalse(drawerGesturesEnabled(false, false, true))
        assertFalse(drawerGesturesEnabled(false, true, true))
    }

    @Test
    fun `cold widget command is foreground-service intent to service`() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val pending = widgetCommandPendingIntent(context, "TOGGLE", 1)
        val shadow = shadowOf(pending)
        assertTrue(shadow.isForegroundService)
        assertFalse(shadow.isBroadcast)
        val intent: Intent = shadow.savedIntent
        assertEquals(PlaybackService.ACTION_COMMAND, intent.action)
        assertEquals("TOGGLE", intent.getStringExtra(PlaybackService.EXTRA_COMMAND))
        assertEquals(
            PlaybackService::class.java.name,
            intent.component?.className,
        )
    }

    @Test
    fun `stale snapshot with dead service paints play not pause`() {
        val snapshot = WidgetPrefs.LastState(
            title = "Song", artist = "Artist", artwork = null,
            playing = true, hasTrack = true,
        )
        val reconciled = WidgetLogic.reconcile(snapshot, live = null)
        assertFalse(reconciled.playing)
        assertEquals("Song", reconciled.title)
        assertTrue(reconciled.hasTrack)
    }

    @Test
    fun `live state wins over snapshot`() {
        val snapshot = WidgetPrefs.LastState(
            title = "Old", artist = "A", artwork = null,
            playing = true, hasTrack = true,
        )
        val live = WidgetPrefs.LastState(
            title = "New", artist = "B", artwork = null,
            playing = false, hasTrack = true, favorite = true,
        )
        assertEquals(live, WidgetLogic.reconcile(snapshot, live))
    }

    @Test
    fun `live restoring without track keeps snapshot track paused`() {
        val snapshot = WidgetPrefs.LastState(
            title = "Song", artist = "A", artwork = null,
            playing = true, hasTrack = true,
        )
        val live = WidgetPrefs.LastState(
            title = "", artist = "", artwork = null,
            playing = false, hasTrack = false,
        )
        val reconciled = WidgetLogic.reconcile(snapshot, live)
        assertEquals("Song", reconciled.title)
        assertFalse(reconciled.playing)
    }

    private fun layoutXml(kind: WidgetLogic.Kind): String {
        val name = when (kind) {
            WidgetLogic.Kind.COMPACT -> "widget_compact"
            WidgetLogic.Kind.STANDARD -> "widget_full"
            WidgetLogic.Kind.LARGE -> "widget_large"
            WidgetLogic.Kind.COVER_ONLY -> "widget_cover_only"
            WidgetLogic.Kind.TEXT_ONLY -> "widget_text_only"
            WidgetLogic.Kind.LARGE_COVER -> "widget_large_cover"
            WidgetLogic.Kind.QUEUE -> "widget_queue"
        }
        val candidates = listOf(
            File("src/main/res/layout/$name.xml"),
            File("app/src/main/res/layout/$name.xml"),
        )
        return candidates.first { it.exists() }.readText()
    }

    @Test
    fun `every layout is direction pinned with canonical order`() {
        for (kind in WidgetLogic.Kind.entries) {
            val xml = layoutXml(kind)
            val rootStart = maxOf(
                xml.indexOf("<LinearLayout"), xml.indexOf("<FrameLayout"),
            )
            val root = xml.substring(rootStart).substringBefore(">")
            assertTrue("$kind root not LTR-pinned", "layoutDirection=\"ltr\"" in root)
            val prev = xml.indexOf("widget_previous")
            val play = xml.indexOf("widget_play_pause")
            val next = xml.indexOf("widget_next")
            assertTrue("$kind transport order", prev in 0 until play && play < next)
        }
    }

    @Test
    fun `layout buttons match canonical spec per kind`() {
        for (kind in WidgetLogic.Kind.entries) {
            val xml = layoutXml(kind)
            val spec = WidgetLogic.spec(kind)
            assertEquals("$kind favorite", spec.favorite, "widget_favorite" in xml)
            assertEquals("$kind shuffle", spec.shuffle, "widget_shuffle" in xml)
            assertEquals("$kind repeat", spec.repeat, "widget_repeat" in xml)
            assertEquals("$kind seek", spec.seekButtons, "widget_seek_back" in xml)
            assertEquals("$kind progress", spec.progress, "widget_progress" in xml)
            assertEquals("$kind queue", spec.queueList, "widget_queue_list" in xml)
            assertEquals("$kind artwork", spec.artwork, "widget_artwork" in xml)
        }
    }
}
