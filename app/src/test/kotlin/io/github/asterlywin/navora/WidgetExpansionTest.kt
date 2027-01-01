package io.github.asterlywin.navora

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.test.core.app.ApplicationProvider
import io.github.asterlywin.navora.player.api.PlaybackBus
import io.github.asterlywin.navora.player.api.PlaybackState
import io.github.asterlywin.navora.player.service.PlaybackService
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * W1 widget expansion vs the reference player: three styles with size-aware degradation,
 * extended persisted state, progress snapshot math, per-widget config
 * (transparency + queue info), and fa/en string parity for widget strings.
 */
@RunWith(RobolectricTestRunner::class)
class WidgetExpansionTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `layout selection trusts style and degrades on resize floors`() {
        // Unknown size (preview / silent host): the explicit style wins.
        assertEquals(
            WidgetLogic.Kind.LARGE,
            WidgetLogic.layoutKind(WidgetPrefs.STYLE_LARGE, 0, 0),
        )
        assertEquals(
            WidgetLogic.Kind.STANDARD,
            WidgetLogic.layoutKind(WidgetPrefs.STYLE_FULL, 0, 0),
        )
        assertEquals(
            WidgetLogic.Kind.COMPACT,
            WidgetLogic.layoutKind(WidgetPrefs.STYLE_COMPACT, 0, 0),
        )
        // Roomy sizes keep the chosen style; bigger never upgrades.
        assertEquals(
            WidgetLogic.Kind.LARGE,
            WidgetLogic.layoutKind(WidgetPrefs.STYLE_LARGE, 320, 180),
        )
        assertEquals(
            WidgetLogic.Kind.COMPACT,
            WidgetLogic.layoutKind(WidgetPrefs.STYLE_COMPACT, 400, 260),
        )
        // Large squeezed to one row degrades to standard, narrow to compact.
        assertEquals(
            WidgetLogic.Kind.STANDARD,
            WidgetLogic.layoutKind(WidgetPrefs.STYLE_LARGE, 320, 72),
        )
        assertEquals(
            WidgetLogic.Kind.COMPACT,
            WidgetLogic.layoutKind(WidgetPrefs.STYLE_LARGE, 150, 180),
        )
        assertEquals(
            WidgetLogic.Kind.COMPACT,
            WidgetLogic.layoutKind(WidgetPrefs.STYLE_FULL, 150, 72),
        )
        // Unknown stored style falls back to standard, never crashes.
        assertEquals(
            WidgetLogic.Kind.STANDARD,
            WidgetLogic.layoutKind("bogus", 320, 180),
        )
    }

    @Test
    fun `progress snapshot advances only while playing and clamps`() {
        // Playing: snapshot + elapsed since save.
        assertEquals(
            65_000L,
            WidgetLogic.effectivePositionMs(
                positionMs = 60_000L, durationMs = 200_000L,
                playing = true, savedAtMs = 1_000L, nowMs = 6_000L,
            ),
        )
        // Paused / dead process: frozen snapshot.
        assertEquals(
            60_000L,
            WidgetLogic.effectivePositionMs(
                positionMs = 60_000L, durationMs = 200_000L,
                playing = false, savedAtMs = 1_000L, nowMs = 999_000L,
            ),
        )
        // Never past the end, never negative.
        assertEquals(
            200_000L,
            WidgetLogic.effectivePositionMs(
                positionMs = 199_000L, durationMs = 200_000L,
                playing = true, savedAtMs = 1_000L, nowMs = 999_000L,
            ),
        )
        assertEquals(0L, WidgetLogic.effectivePositionMs(-5L, 0L, false, 0L, 0L))
        // Live snapshot back-dating: a position sampled 5s ago (the
        // background publish cadence) interpolates to the real
        // position instead of lagging by the staleness.
        assertEquals(
            95_000L,
            WidgetLogic.snapshotSavedAtMs(
                nowMs = 100_000L,
                positionSampledAtUptimeMs = 50_000L,
                nowUptimeMs = 55_000L,
            ),
        )
        assertEquals(
            65_000L,
            WidgetLogic.effectivePositionMs(
                positionMs = 60_000L, durationMs = 200_000L,
                playing = true,
                savedAtMs = WidgetLogic.snapshotSavedAtMs(
                    nowMs = 100_000L,
                    positionSampledAtUptimeMs = 50_000L,
                    nowUptimeMs = 55_000L,
                ),
                nowMs = 100_000L,
            ),
        )
        // Unknown sample stamp: stamp now, never the future.
        assertEquals(
            100_000L,
            WidgetLogic.snapshotSavedAtMs(100_000L, 0L, 55_000L),
        )
        assertEquals(
            100_000L,
            WidgetLogic.snapshotSavedAtMs(100_000L, 60_000L, 55_000L),
        )
        assertEquals(500, WidgetLogic.progressPermille(100_000L, 200_000L))
        assertEquals(0, WidgetLogic.progressPermille(100_000L, 0L))
        assertEquals(1000, WidgetLogic.progressPermille(300_000L, 200_000L))
        assertEquals("0:00", WidgetLogic.formatTime(0L))
        assertEquals("3:25", WidgetLogic.formatTime(205_000L))
        assertEquals("1:02:03", WidgetLogic.formatTime(3_723_000L))
        assertEquals("3 / 12", WidgetLogic.queueLabel(2, 12))
        assertNull(WidgetLogic.queueLabel(-1, 0))
        assertNull(WidgetLogic.queueLabel(12, 12))
    }

    @Test
    fun `transparency levels map to distinct backgrounds`() {
        val res = WidgetPrefs.OPACITY_LEVELS.map { WidgetLogic.backgroundRes(it) }
        assertEquals(4, res.toSet().size)
        assertEquals(R.drawable.widget_background, WidgetLogic.backgroundRes(100))
        assertEquals(R.drawable.widget_background_25, WidgetLogic.backgroundRes(10))
    }

    @Test
    fun `extended per-widget config round trips and deletes`() {
        WidgetPrefs.save(
            context, 21, WidgetPrefs.STYLE_LARGE, artwork = false,
            opacityPercent = 50, showQueueInfo = false,
        )
        assertEquals(WidgetPrefs.STYLE_LARGE, WidgetPrefs.style(context, 21))
        assertFalse(WidgetPrefs.showArtwork(context, 21))
        assertEquals(50, WidgetPrefs.opacityPercent(context, 21))
        assertFalse(WidgetPrefs.showQueueInfo(context, 21))
        // Defaults for a fresh widget: standard, artwork, opaque, queue on.
        assertEquals(WidgetPrefs.STYLE_FULL, WidgetPrefs.style(context, 22))
        assertTrue(WidgetPrefs.showArtwork(context, 22))
        assertEquals(100, WidgetPrefs.opacityPercent(context, 22))
        assertTrue(WidgetPrefs.showQueueInfo(context, 22))

        NavoraWidgetProvider().onDeleted(context, intArrayOf(21))
        assertEquals(WidgetPrefs.STYLE_FULL, WidgetPrefs.style(context, 21))
        assertEquals(100, WidgetPrefs.opacityPercent(context, 21))
        assertTrue(WidgetPrefs.showQueueInfo(context, 21))
    }

    @Test
    fun `extended last state round trips through surface broadcast`() {
        PlaybackService.instance.value = null
        PlaybackBus.state.value = PlaybackState()
        NavoraWidgetActionReceiver().onReceive(
            context,
            Intent(PlaybackService.ACTION_SURFACE_UPDATE).apply {
                putExtra(PlaybackService.EXTRA_TITLE, "آهنگ")
                putExtra(PlaybackService.EXTRA_ARTIST, "خواننده")
                putExtra(PlaybackService.EXTRA_ALBUM, "آلبوم")
                putExtra(PlaybackService.EXTRA_PLAYING, true)
                putExtra(PlaybackService.EXTRA_HAS_TRACK, true)
                putExtra(PlaybackService.EXTRA_SHUFFLE, true)
                putExtra(PlaybackService.EXTRA_REPEAT, "ONE")
                putExtra(PlaybackService.EXTRA_FAVORITE, true)
                putExtra(PlaybackService.EXTRA_POSITION_MS, 61_000L)
                putExtra(PlaybackService.EXTRA_DURATION_MS, 200_000L)
                putExtra(PlaybackService.EXTRA_QUEUE_INDEX, 2)
                putExtra(PlaybackService.EXTRA_QUEUE_COUNT, 12)
            },
        )
        val state = WidgetPrefs.lastState(context)
        assertEquals("آلبوم", state.album)
        assertTrue(state.shuffle)
        assertEquals("ONE", state.repeat)
        assertTrue(state.favorite)
        assertEquals(61_000L, state.positionMs)
        assertEquals(200_000L, state.durationMs)
        assertEquals(2, state.queueIndex)
        assertEquals(12, state.queueCount)
        assertTrue(state.savedAtMs > 0L)
        // Dead process: persisted playing=true must not paint as playing.
        assertFalse(state.playing)
    }

    @Test
    fun `all three layouts inflate and paint without a host`() {
        val layouts = listOf(
            R.layout.widget_compact, R.layout.widget_full, R.layout.widget_large,
        )
        layouts.forEach { layout ->
            val root = RemoteViews(context.packageName, layout)
                .apply(context, FrameLayout(context))
            assertNotNull(root.findViewById<View>(R.id.widget_root))
            assertNotNull(root.findViewById<View>(R.id.widget_title))
            assertNotNull(root.findViewById<View>(R.id.widget_play_pause))
            assertNotNull(root.findViewById<View>(R.id.widget_previous))
            assertNotNull(root.findViewById<View>(R.id.widget_next))
        }
        val large = RemoteViews(context.packageName, R.layout.widget_large)
            .apply(context, FrameLayout(context))
        listOf(
            R.id.widget_artwork, R.id.widget_artist, R.id.widget_album,
            R.id.widget_queue_info, R.id.widget_progress, R.id.widget_position,
            R.id.widget_duration, R.id.widget_shuffle, R.id.widget_repeat,
            R.id.widget_favorite, R.id.widget_seek_back, R.id.widget_seek_forward,
        ).forEach { id -> assertNotNull(large.findViewById<View>(id)) }

        // Painting each style for an unknown widget id is a safe no-op.
        val manager = AppWidgetManager.getInstance(context)
        listOf(
            WidgetPrefs.STYLE_COMPACT, WidgetPrefs.STYLE_FULL, WidgetPrefs.STYLE_LARGE,
        ).forEachIndexed { index, style ->
            WidgetPrefs.save(
                context, 31 + index, style, artwork = true,
                opacityPercent = 75, showQueueInfo = true,
            )
            NavoraWidgetProvider.updateWidget(context, manager, 31 + index)
        }
    }

    @Test
    fun `widget strings exist in both fa and en`() {
        fun keys(vararg candidates: String): Set<String> {
            val file = candidates.map(::File).firstOrNull { it.isFile }
            assertNotNull("strings.xml not found: ${candidates.toList()}", file)
            return Regex("""name="(widget_[^"]+)"""")
                .findAll(file!!.readText())
                .map { it.groupValues[1] }
                .toSet()
        }
        val en = keys(
            "src/main/res/values/strings.xml",
            "app/src/main/res/values/strings.xml",
        )
        val fa = keys(
            "src/main/res/values-fa/strings.xml",
            "app/src/main/res/values-fa/strings.xml",
        )
        assertTrue(en.isNotEmpty())
        assertEquals(en, fa)
        // The new state/config strings are part of the parity set.
        assertTrue("widget_config_large" in en)
        assertTrue("widget_repeat_one" in en)
        assertNotEquals(
            context.getString(R.string.widget_shuffle_on),
            context.getString(R.string.widget_shuffle_off),
        )
    }
}
