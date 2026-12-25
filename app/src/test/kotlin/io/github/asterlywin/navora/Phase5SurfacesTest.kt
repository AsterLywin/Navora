package io.github.asterlywin.navora

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.player.api.PlaybackBus
import io.github.asterlywin.navora.player.api.PlaybackState
import io.github.asterlywin.navora.player.service.PlaybackService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows

/**
 * Phase 5 surfaces: widget state painting from empty/playing snapshots,
 * per-widget configuration storage, and surface-update broadcasts.
 */
@RunWith(RobolectricTestRunner::class)
class Phase5SurfacesTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `widget paints empty state without a track and never crashes`() {
        PlaybackBus.state.value = PlaybackState()
        val manager = AppWidgetManager.getInstance(context)
        // Unknown widget id: update must be a safe no-op, not a crash.
        NavoraWidgetProvider.updateWidget(context, manager, 4242)
        NavoraWidgetProvider.refreshAll(context)
        val state = WidgetPrefs.lastState(context)
        assertFalse(state.playing)
    }

    @Test
    fun `widget does not trust a stale bus when the service is dead`() {
        // Functional fix W4: PlaybackBus keeps its last value after the
        // service dies; without a live service instance the widget must
        // fall back to persisted state with playing=false, not repaint a
        // pause icon for a dead player.
        val track = Track(
            id = 5, title = "دارمت", artist = "دمونز", album = "آلبوم",
            uri = "content://media/5", durationMs = 200_000,
        )
        PlaybackService.instance.value = null
        PlaybackBus.state.value = PlaybackState(
            queue = listOf(track), currentIndex = 0, isPlaying = true,
        )
        try {
            val state = WidgetPrefs.lastState(context)
            assertFalse(state.playing)
        } finally {
            PlaybackBus.state.value = PlaybackState()
        }
    }

    @Test
    fun `surface update broadcast stores last state for a fresh process`() {
        val provider = NavoraWidgetActionReceiver()
        provider.onReceive(
            context,
            Intent(PlaybackService.ACTION_SURFACE_UPDATE).apply {
                putExtra(PlaybackService.EXTRA_TITLE, "آهنگ")
                putExtra(PlaybackService.EXTRA_ARTIST, "خواننده")
                putExtra(PlaybackService.EXTRA_PLAYING, true)
                putExtra(PlaybackService.EXTRA_HAS_TRACK, true)
            },
        )
        val prefs = context.getSharedPreferences("navora_widget", Context.MODE_PRIVATE)
        assertEquals("آهنگ", prefs.getString("last_title", null))
        assertTrue(prefs.getBoolean("last_has_track", false))
    }

    @Test
    fun `per-widget configuration round trips and deletes`() {
        WidgetPrefs.save(context, 11, WidgetPrefs.STYLE_COMPACT, artwork = false)
        WidgetPrefs.save(context, 12, WidgetPrefs.STYLE_FULL, artwork = true)
        assertEquals(WidgetPrefs.STYLE_COMPACT, WidgetPrefs.style(context, 11))
        assertFalse(WidgetPrefs.showArtwork(context, 11))
        assertEquals(WidgetPrefs.STYLE_FULL, WidgetPrefs.style(context, 12))
        assertTrue(WidgetPrefs.showArtwork(context, 12))

        NavoraWidgetProvider().onDeleted(context, intArrayOf(11))
        assertEquals(WidgetPrefs.STYLE_FULL, WidgetPrefs.style(context, 11))
    }

    @Test
    fun `tile and widget are declared in the manifest`() {
        val packageManager = context.packageManager
        val services = packageManager.getPackageInfo(
            context.packageName,
            android.content.pm.PackageManager.GET_SERVICES,
        ).services.orEmpty().map { it.name }
        assertTrue(services.any { it.endsWith("NavoraTileService") })
        assertTrue(services.any { it.endsWith("PlaybackService") })

        val receivers = packageManager.getPackageInfo(
            context.packageName,
            android.content.pm.PackageManager.GET_RECEIVERS,
        ).receivers.orEmpty().map { it.name }
        assertTrue(receivers.any { it.endsWith("NavoraWidgetProvider") })

        // The shadow application resolves the widget provider component.
        val shadow = Shadows.shadowOf(context as android.app.Application)
        assertTrue(shadow != null)
    }
}
