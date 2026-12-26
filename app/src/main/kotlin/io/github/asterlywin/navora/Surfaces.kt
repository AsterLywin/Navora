package io.github.asterlywin.navora

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.content.res.ColorStateList
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.RemoteViewsService
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log
import android.util.Size
import android.view.View
import android.widget.RemoteViews
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import io.github.asterlywin.navora.core.model.BackupWidgetConfig
import io.github.asterlywin.navora.core.settingsschema.AccentColor
import io.github.asterlywin.navora.core.settingsschema.ThemeMode
import io.github.asterlywin.navora.core.ui.MaskDiscEmblem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import io.github.asterlywin.navora.player.api.PlaybackBus
import io.github.asterlywin.navora.player.service.PlaybackService
import java.util.concurrent.Executors
import kotlin.concurrent.thread

/**
 * Phase 5 system surfaces: home-screen widget (+ configuration), quick
 * settings Tile. Both read the latest playback snapshot and send commands
 * straight to [PlaybackService] as foreground-service intents, so a click
 * still works after process death (a throwaway in-process controller lost
 * the command when the service was not already running). An empty queue, a
 * deleted track or a dead process are normal states, never crashes.
 *
 * Widget (W1/AIMP expansion + batch E): one size-aware provider with
 * seven explicit styles — compact, standard, large, cover-only,
 * text-only, large-cover+controls and a queue list (RemoteViews
 * collection). Resizing below a style's floor degrades the painted
 * layout via [WidgetLogic.layoutKind] instead of clipping; the chosen
 * style itself is never rewritten. Per-widget background/text/accent
 * colors are customizable in the config activity (accent defaults to
 * the theme accent mirrored by NavoraTheme); a reset restores defaults.
 * Progress repaints on the service's surface-update broadcast and,
 * while playing only, on a 15s in-process ticker ([WidgetProgressTicker])
 * that stops the moment playback pauses or no progress widget exists —
 * `updatePeriodMillis` stays 0, so a paused/dead widget never wakes.
 */

/**
 * Route a widget/Tile command to the playback service. Widget and Tile
 * clicks are user interactions, so starting a foreground service from them
 * is allowed even when the process was dead; the service restores its
 * persisted queue and applies the command.
 */
private fun sendPlaybackCommand(context: Context, command: String) {
    val intent = Intent(context, PlaybackService::class.java).apply {
        action = PlaybackService.ACTION_COMMAND
        putExtra(PlaybackService.EXTRA_COMMAND, command)
    }
    ContextCompat.startForegroundService(context, intent)
}

/** Pure widget decisions, unit-tested without a widget host. */
object WidgetLogic {

    enum class Kind {
        COMPACT, STANDARD, LARGE, COVER_ONLY, TEXT_ONLY, LARGE_COVER, QUEUE,
    }

    /** Style string -> kind; unknown/legacy values are the standard style. */
    fun kindForStyle(style: String): Kind = when (style) {
        WidgetPrefs.STYLE_COMPACT -> Kind.COMPACT
        WidgetPrefs.STYLE_LARGE -> Kind.LARGE
        WidgetPrefs.STYLE_COVER_ONLY -> Kind.COVER_ONLY
        WidgetPrefs.STYLE_TEXT_ONLY -> Kind.TEXT_ONLY
        WidgetPrefs.STYLE_LARGE_COVER -> Kind.LARGE_COVER
        WidgetPrefs.STYLE_QUEUE -> Kind.QUEUE
        else -> Kind.STANDARD
    }

    /** Kinds that paint a progress bar (and thus join the ticker). */
    fun hasProgress(kind: Kind): Boolean =
        kind == Kind.LARGE || kind == Kind.TEXT_ONLY || kind == Kind.LARGE_COVER

    fun layoutRes(kind: Kind): Int = when (kind) {
        Kind.COMPACT -> R.layout.widget_compact
        Kind.STANDARD -> R.layout.widget_full
        Kind.LARGE -> R.layout.widget_large
        Kind.COVER_ONLY -> R.layout.widget_cover_only
        Kind.TEXT_ONLY -> R.layout.widget_text_only
        Kind.LARGE_COVER -> R.layout.widget_large_cover
        Kind.QUEUE -> R.layout.widget_queue
    }

    /** A stored custom color; 0 means "theme/default". */
    fun isCustomColor(argb: Int): Boolean = argb != 0

    /**
     * Accent to paint: the user's custom accent wins, then the theme
     * accent mirrored by NavoraTheme, then 0 = keep layout defaults
     * (mask-eye red progress, red pause).
     */
    fun effectiveAccent(customArgb: Int, themeArgb: Int): Int =
        if (customArgb != 0) customArgb else themeArgb

    /**
     * Layout for an explicit [style] at a host-reported size in dp.
     * Unknown size (0, e.g. preview or a host that reports nothing) trusts
     * the style. A known size below the style's floor degrades one step at
     * a time; a bigger size never upgrades past the chosen style.
     */
    fun layoutKind(style: String, widthDp: Int, heightDp: Int): Kind {
        val chosen = kindForStyle(style)
        if (widthDp <= 0 || heightDp <= 0) return chosen
        // Transport + title need ~190dp; below that only compact (or the
        // cover, which scales to any box) fits.
        if (widthDp < 190 && chosen != Kind.COVER_ONLY) return Kind.COMPACT
        // Tall styles need room for their second block; degrade one step.
        if (heightDp < 110) {
            return when (chosen) {
                Kind.LARGE, Kind.LARGE_COVER, Kind.QUEUE, Kind.TEXT_ONLY ->
                    Kind.STANDARD
                else -> chosen
            }
        }
        return chosen
    }

    /**
     * Position to paint: the snapshot plus the time elapsed since it was
     * saved while playing, clamped to the track. A paused or dead-process
     * snapshot never advances.
     */
    fun effectivePositionMs(
        positionMs: Long,
        durationMs: Long,
        playing: Boolean,
        savedAtMs: Long,
        nowMs: Long,
    ): Long {
        var position = positionMs.coerceAtLeast(0L)
        if (playing && savedAtMs > 0L && nowMs > savedAtMs) {
            position += nowMs - savedAtMs
        }
        if (durationMs > 0L) position = position.coerceAtMost(durationMs)
        return position
    }

    /** ProgressBar value on a 0..1000 scale; unknown duration paints empty. */
    fun progressPermille(positionMs: Long, durationMs: Long): Int {
        if (durationMs <= 0L) return 0
        return ((positionMs.coerceIn(0L, durationMs) * 1000L) / durationMs).toInt()
    }

    /** `m:ss`, or `h:mm:ss` past an hour. Always Latin digits (LTR row). */
    fun formatTime(ms: Long): String {
        val totalSeconds = (ms.coerceAtLeast(0L) / 1000L)
        val seconds = totalSeconds % 60L
        val minutes = (totalSeconds / 60L) % 60L
        val hours = totalSeconds / 3600L
        return if (hours > 0L) {
            "%d:%02d:%02d".format(hours, minutes, seconds)
        } else {
            "%d:%02d".format(minutes, seconds)
        }
    }

    /** `3 / 12` queue label, or null when there is no queue to report. */
    fun queueLabel(queueIndex: Int, queueCount: Int): String? =
        if (queueCount > 0 && queueIndex in 0 until queueCount) {
            "${queueIndex + 1} / $queueCount"
        } else {
            null
        }

    /** Background drawable for an opacity level (100/75/50/25). */
    fun backgroundRes(opacityPercent: Int): Int = when {
        opacityPercent >= 100 -> R.drawable.widget_background
        opacityPercent >= 75 -> R.drawable.widget_background_75
        opacityPercent >= 50 -> R.drawable.widget_background_50
        else -> R.drawable.widget_background_25
    }
}

/**
 * Widget color decisions (AIMP config model): background / main /
 * secondary, each an ARGB int where 0 = identity default and alpha is
 * honoured (a fully transparent pick keeps its RGB, e.g. 0x00C7CDD6,
 * so it never collides with the 0 sentinel). Pure and unit-tested;
 * the auto palette is extracted from cover pixels here, no Bitmap or
 * Android color APIs, so JVM tests drive it directly.
 */
object WidgetColorLogic {

    /** Identity defaults: deep black, porcelain, mask-eye red. */
    const val DEFAULT_BACKGROUND: Int = 0xFF050607.toInt()
    const val DEFAULT_MAIN: Int = 0xFFF2F3F5.toInt()
    const val DEFAULT_SECONDARY: Int = 0xFFE11D2E.toInt()
    const val DEFAULT_SECONDARY_TEXT: Int = 0xFF9AA3AD.toInt()

    data class Colors(val background: Int, val main: Int, val secondary: Int)

    /** Resolved paint colors; null = keep the layout/theme default. */
    data class Effective(
        val background: Int?,
        val main: Int?,
        val secondary: Int?,
    )

    fun alphaOf(argb: Int): Int = (argb ushr 24) and 0xFF

    fun withAlpha(argb: Int, alpha: Int): Int =
        (alpha.coerceIn(0, 255) shl 24) or (argb and 0x00FFFFFF)

    /** Fully transparent version of a color (RGB kept, see class doc). */
    fun transparent(argb: Int): Int =
        withAlpha(if (argb and 0x00FFFFFF == 0) DEFAULT_MAIN else argb, 0)

    fun isTransparent(argb: Int): Boolean = argb != 0 && alphaOf(argb) == 0

    /**
     * What to paint: an auto palette (when enabled and a cover was
     * readable) wins over the manual picks; a manual 0 keeps the
     * layout/theme default for that slot.
     */
    fun resolve(
        background: Int,
        main: Int,
        secondary: Int,
        auto: Colors?,
    ): Effective = if (auto != null) {
        Effective(auto.background, auto.main, auto.secondary)
    } else {
        Effective(
            background = background.takeIf { it != 0 },
            main = main.takeIf { it != 0 },
            secondary = secondary.takeIf { it != 0 },
        )
    }

    /** Preview colors: defaults filled in, opacity applied to a default bg. */
    fun previewColors(
        background: Int,
        main: Int,
        secondary: Int,
        opacityPercent: Int,
        auto: Colors?,
    ): Colors {
        if (auto != null) return auto
        return Colors(
            background = if (background != 0) {
                background
            } else {
                withAlpha(
                    DEFAULT_BACKGROUND,
                    (opacityPercent.coerceIn(0, 100) * 255) / 100,
                )
            },
            main = if (main != 0) main else DEFAULT_MAIN,
            secondary = if (secondary != 0) secondary else DEFAULT_SECONDARY,
        )
    }

    /**
     * Palette from cover pixels: background = the cover's average
     * color darkened to a deep tone, main = porcelain (the background
     * is always dark), secondary = the most saturated hue bucket's
     * average, lifted until it reads on the background. Gray covers
     * fall back to silver. Null when no opaque pixel exists.
     */
    fun fromPixels(pixels: IntArray): Colors? {
        var count = 0
        var sumR = 0L; var sumG = 0L; var sumB = 0L
        // 12 hue buckets for the vibrant pick.
        val bucketCount = IntArray(12)
        val bucketR = LongArray(12); val bucketG = LongArray(12)
        val bucketB = LongArray(12)
        val bucketSat = DoubleArray(12)
        for (pixel in pixels) {
            if (alphaOf(pixel) < 128) continue
            val r = (pixel shr 16) and 0xFF
            val g = (pixel shr 8) and 0xFF
            val b = pixel and 0xFF
            count++
            sumR += r; sumG += g; sumB += b
            val max = maxOf(r, g, b)
            val min = minOf(r, g, b)
            if (max == 0) continue
            val saturation = (max - min).toDouble() / max
            if (saturation < 0.25 || max < 40) continue
            val hue = hueDegrees(r, g, b, max, min)
            val bucket = ((hue / 30f).toInt()).coerceIn(0, 11)
            bucketCount[bucket]++
            bucketR[bucket] += r; bucketG[bucket] += g; bucketB[bucket] += b
            bucketSat[bucket] += saturation
        }
        if (count == 0) return null
        val avgR = (sumR / count).toInt()
        val avgG = (sumG / count).toInt()
        val avgB = (sumB / count).toInt()
        val background = darkenTo(avgR, avgG, avgB, maxLuminance = 0.16)
        var bestBucket = -1
        var bestScore = 0.0
        for (bucket in 0 until 12) {
            if (bucketCount[bucket] == 0) continue
            val score = bucketSat[bucket] *
                kotlin.math.sqrt(bucketCount[bucket].toDouble())
            if (score > bestScore) {
                bestScore = score
                bestBucket = bucket
            }
        }
        val secondary = if (bestBucket >= 0) {
            val n = bucketCount[bestBucket]
            liftTo(
                (bucketR[bestBucket] / n).toInt(),
                (bucketG[bestBucket] / n).toInt(),
                (bucketB[bestBucket] / n).toInt(),
                minLuminance = 0.32,
            )
        } else {
            0xFFC7CDD6.toInt()
        }
        return Colors(
            background = background,
            main = DEFAULT_MAIN,
            secondary = secondary,
        )
    }

    private fun hueDegrees(r: Int, g: Int, b: Int, max: Int, min: Int): Float {
        val delta = (max - min).toFloat()
        if (delta == 0f) return 0f
        val hue = when (max) {
            r -> 60f * (((g - b) / delta) % 6f)
            g -> 60f * ((b - r) / delta + 2f)
            else -> 60f * ((r - g) / delta + 4f)
        }
        return if (hue < 0f) hue + 360f else hue
    }

    private fun luminance(r: Int, g: Int, b: Int): Double =
        (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255.0

    private fun darkenTo(r: Int, g: Int, b: Int, maxLuminance: Double): Int {
        val lum = luminance(r, g, b)
        val scale = if (lum > maxLuminance) maxLuminance / lum else 1.0
        // Keep a floor so a black cover still reads as a surface.
        val floor = 0x0A
        return argb(
            maxOf(floor, (r * scale).toInt()),
            maxOf(floor, (g * scale).toInt()),
            maxOf(floor, (b * scale).toInt()),
        )
    }

    private fun liftTo(r: Int, g: Int, b: Int, minLuminance: Double): Int {
        var cr = r; var cg = g; var cb = b
        var guard = 0
        while (luminance(cr, cg, cb) < minLuminance && guard < 24) {
            cr += (255 - cr) / 4 + 1
            cg += (255 - cg) / 4 + 1
            cb += (255 - cb) / 4 + 1
            guard++
        }
        return argb(cr.coerceAtMost(255), cg.coerceAtMost(255), cb.coerceAtMost(255))
    }

    private fun argb(r: Int, g: Int, b: Int): Int =
        (0xFF shl 24) or (r.coerceIn(0, 255) shl 16) or
            (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)
}

object WidgetPrefs {
    private const val PREFS = "navora_widget"

    /** Standard style; the stored value predates the three-style split. */
    const val STYLE_FULL = "full"
    const val STYLE_COMPACT = "compact"
    const val STYLE_LARGE = "large"
    const val STYLE_COVER_ONLY = "cover_only"
    const val STYLE_TEXT_ONLY = "text_only"
    const val STYLE_LARGE_COVER = "large_cover"
    const val STYLE_QUEUE = "queue"

    /** All seven styles in config-activity order. */
    val STYLES = listOf(
        STYLE_COMPACT, STYLE_FULL, STYLE_LARGE, STYLE_COVER_ONLY,
        STYLE_TEXT_ONLY, STYLE_LARGE_COVER, STYLE_QUEUE,
    )

    /** Swatch palette for color customization; 0 = theme/default. */
    val COLOR_PALETTE = listOf(
        0,
        0xFF050607.toInt(), 0xFF1B1C1E.toInt(), 0xFF0D1524.toInt(),
        0xFF1A0B0F.toInt(), 0xFFFFFFFF.toInt(), 0xFFC7CDD6.toInt(),
        0xFFE11D2E.toInt(), 0xFFFB8C00.toInt(), 0xFF43A047.toInt(),
        0xFF1E88E5.toInt(), 0xFF8E24AA.toInt(), 0xFFD81B60.toInt(),
    )

    /** Opacity levels offered by the configuration activity. */
    val OPACITY_LEVELS = listOf(100, 75, 50, 25)

    // Per-widget values fall back to the restored default config (backup
    // migration: widget ids do not transfer between installs, so a widget
    // added after a restore still gets the backed-up look), then to the
    // built-in defaults.
    fun style(context: Context, widgetId: Int): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return prefs.getString("style_$widgetId", null)
            ?: prefs.getString("default_style", null)
            ?: STYLE_FULL
    }

    fun showArtwork(context: Context, widgetId: Int): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return when {
            prefs.contains("artwork_$widgetId") ->
                prefs.getBoolean("artwork_$widgetId", true)
            prefs.contains("default_artwork") ->
                prefs.getBoolean("default_artwork", true)
            else -> true
        }
    }

    fun opacityPercent(context: Context, widgetId: Int): Int {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return when {
            prefs.contains("opacity_$widgetId") ->
                prefs.getInt("opacity_$widgetId", 100)
            prefs.contains("default_opacity") ->
                prefs.getInt("default_opacity", 100)
            else -> 100
        }
    }

    fun showQueueInfo(context: Context, widgetId: Int): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return when {
            prefs.contains("queue_info_$widgetId") ->
                prefs.getBoolean("queue_info_$widgetId", true)
            prefs.contains("default_queue_info") ->
                prefs.getBoolean("default_queue_info", true)
            else -> true
        }
    }

    /**
     * Custom colors (ARGB); 0 = theme/default. Per widget, falling
     * back to the restored default config's colors (backup migration)
     * like style/artwork/opacity above.
     */
    fun backgroundColor(context: Context, widgetId: Int): Int =
        customColor(context, widgetId, "bg_color", "default_bg_color")

    fun textColor(context: Context, widgetId: Int): Int =
        customColor(context, widgetId, "text_color", "default_text_color")

    fun accentColor(context: Context, widgetId: Int): Int =
        customColor(
            context, widgetId, "accent_color", "default_accent_color",
        )

    private fun customColor(
        context: Context,
        widgetId: Int,
        keyPrefix: String,
        defaultKey: String,
    ): Int {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return when {
            prefs.contains("${keyPrefix}_$widgetId") ->
                prefs.getInt("${keyPrefix}_$widgetId", 0)
            prefs.contains(defaultKey) -> prefs.getInt(defaultKey, 0)
            else -> 0
        }
    }

    /** Always leave the album-cover space empty (AIMP checkbox). */
    fun emptyCover(context: Context, widgetId: Int): Boolean =
        booleanPref(context, widgetId, "empty_cover", "default_empty_cover")

    /** Auto-adjust widget colors from the album cover (AIMP checkbox). */
    fun autoColor(context: Context, widgetId: Int): Boolean =
        booleanPref(context, widgetId, "auto_color", "default_auto_color")

    private fun booleanPref(
        context: Context,
        widgetId: Int,
        keyPrefix: String,
        defaultKey: String,
    ): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return when {
            prefs.contains("${keyPrefix}_$widgetId") ->
                prefs.getBoolean("${keyPrefix}_$widgetId", false)
            prefs.contains(defaultKey) -> prefs.getBoolean(defaultKey, false)
            else -> false
        }
    }

    /** Theme accent mirrored by NavoraTheme on every app composition. */
    fun themeAccentColor(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getInt("theme_accent_argb", 0)

    /** Reset one widget's configuration to the built-in defaults. */
    fun reset(context: Context, widgetId: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove("style_$widgetId").remove("artwork_$widgetId")
            .remove("opacity_$widgetId").remove("queue_info_$widgetId")
            .remove("bg_color_$widgetId").remove("text_color_$widgetId")
            .remove("accent_color_$widgetId")
            .remove("empty_cover_$widgetId").remove("auto_color_$widgetId")
            .commit()
    }

    // Queue rows for the queue-list widget. The surface-update broadcast
    // carries only index/count, so titles are snapshotted from the live
    // bus whenever the service is alive (receiver), capped and flattened
    // (newlines in titles cannot break the row format).
    fun saveQueueTitles(context: Context, titles: List<String>, artists: List<String>) {
        fun clean(values: List<String>): String =
            values.take(50).joinToString("\n") { it.replace('\n', ' ').take(200) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("queue_titles", clean(titles))
            .putString("queue_artists", clean(artists))
            .apply()
    }

    fun queueTitles(context: Context): List<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString("queue_titles", null)
            ?.split("\n")?.filter { it.isNotEmpty() } ?: emptyList()

    fun queueArtists(context: Context): List<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString("queue_artists", null)
            ?.split("\n") ?: emptyList()

    private fun configOf(
        context: Context,
        widgetId: Int,
    ): BackupWidgetConfig = BackupWidgetConfig(
        style = style(context, widgetId),
        showArtwork = showArtwork(context, widgetId),
        opacityPercent = opacityPercent(context, widgetId),
        showQueueInfo = showQueueInfo(context, widgetId),
        backgroundColorArgb = backgroundColor(context, widgetId),
        textColorArgb = textColor(context, widgetId),
        accentColorArgb = accentColor(context, widgetId),
        emptyCover = emptyCover(context, widgetId),
        autoColor = autoColor(context, widgetId),
    )

    /**
     * Backup export: one config per placed widget (id order). With no
     * widget placed, the restored default (if any) is exported so it is
     * not lost on the next migration.
     */
    fun exportConfigs(context: Context): List<BackupWidgetConfig> {
        val ids = runCatching {
            AppWidgetManager.getInstance(context).getAppWidgetIds(
                ComponentName(context, NavoraWidgetProvider::class.java),
            ).sorted()
        }.getOrDefault(emptyList())
        if (ids.isNotEmpty()) return ids.map { configOf(context, it) }
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return if (prefs.contains("default_style")) {
            listOf(configOf(context, INVALID_ID))
        } else {
            emptyList()
        }
    }

    /**
     * Backup restore: configs land on the widgets that exist here, in id
     * order (extra widgets get the last config, extra configs are kept
     * only as the default). The first config always becomes the default
     * for widgets added later. Returns how many widgets were configured.
     */
    fun restoreConfigs(
        context: Context,
        configs: List<BackupWidgetConfig>,
    ): Int {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        val first = configs.firstOrNull()
        if (first == null) {
                editor.remove("default_style").remove("default_artwork")
                .remove("default_opacity").remove("default_queue_info")
                .remove("default_bg_color").remove("default_text_color")
                .remove("default_accent_color")
                .remove("default_empty_cover").remove("default_auto_color")
        } else {
            editor.putString("default_style", first.style)
                .putBoolean("default_artwork", first.showArtwork)
                .putInt("default_opacity", first.opacityPercent)
                .putBoolean("default_queue_info", first.showQueueInfo)
                .putInt("default_bg_color", first.backgroundColorArgb)
                .putInt("default_text_color", first.textColorArgb)
                .putInt("default_accent_color", first.accentColorArgb)
                .putBoolean("default_empty_cover", first.emptyCover)
                .putBoolean("default_auto_color", first.autoColor)
        }
        editor.commit()
        val ids = runCatching {
            AppWidgetManager.getInstance(context).getAppWidgetIds(
                ComponentName(context, NavoraWidgetProvider::class.java),
            ).sorted()
        }.getOrDefault(emptyList())
        ids.forEachIndexed { index, widgetId ->
            val config = configs.getOrNull(index) ?: configs.lastOrNull()
                ?: return@forEachIndexed
            save(
                context, widgetId, config.style, config.showArtwork,
                opacityPercent = config.opacityPercent,
                showQueueInfo = config.showQueueInfo,
                backgroundColor = config.backgroundColorArgb,
                textColor = config.textColorArgb,
                accentColor = config.accentColorArgb,
                emptyCover = config.emptyCover,
                autoColor = config.autoColor,
            )
        }
        if (ids.isNotEmpty()) NavoraWidgetProvider.refreshAll(context)
        return ids.size
    }

    private const val INVALID_ID = -1

    fun save(
        context: Context,
        widgetId: Int,
        style: String,
        artwork: Boolean,
        opacityPercent: Int = 100,
        showQueueInfo: Boolean = true,
        backgroundColor: Int = 0,
        textColor: Int = 0,
        accentColor: Int = 0,
        emptyCover: Boolean = false,
        autoColor: Boolean = false,
    ) {
        // commit(), not apply(): the config activity finishes right after
        // saving and the widget host may repaint (or the process may die)
        // before an async apply() reaches disk.
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("style_$widgetId", style)
            .putBoolean("artwork_$widgetId", artwork)
            .putInt("opacity_$widgetId", opacityPercent)
            .putBoolean("queue_info_$widgetId", showQueueInfo)
            .putInt("bg_color_$widgetId", backgroundColor)
            .putInt("text_color_$widgetId", textColor)
            .putInt("accent_color_$widgetId", accentColor)
            .putBoolean("empty_cover_$widgetId", emptyCover)
            .putBoolean("auto_color_$widgetId", autoColor)
            .commit()
    }

    fun remove(context: Context, widgetId: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove("style_$widgetId").remove("artwork_$widgetId")
            .remove("opacity_$widgetId").remove("queue_info_$widgetId")
            .remove("bg_color_$widgetId").remove("text_color_$widgetId")
            .remove("accent_color_$widgetId")
            .remove("empty_cover_$widgetId").remove("auto_color_$widgetId")
            .apply()
    }

    /** Last shown state, so a fresh process still paints the right thing. */
    fun saveLastState(
        context: Context,
        title: String,
        artist: String,
        artwork: String?,
        playing: Boolean,
        hasTrack: Boolean,
        album: String = "",
        streamTitle: String? = null,
        shuffle: Boolean = false,
        repeat: String = "OFF",
        favorite: Boolean = false,
        positionMs: Long = 0L,
        durationMs: Long = 0L,
        queueIndex: Int = -1,
        queueCount: Int = 0,
        savedAtMs: Long = System.currentTimeMillis(),
    ) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("last_title", title)
            .putString("last_artist", artist)
            .putString("last_artwork", artwork)
            .putBoolean("last_playing", playing)
            .putBoolean("last_has_track", hasTrack)
            .putString("last_album", album)
            .putString("last_stream_title", streamTitle)
            .putBoolean("last_shuffle", shuffle)
            .putString("last_repeat", repeat)
            .putBoolean("last_favorite", favorite)
            .putLong("last_position_ms", positionMs)
            .putLong("last_duration_ms", durationMs)
            .putInt("last_queue_index", queueIndex)
            .putInt("last_queue_count", queueCount)
            .putLong("last_saved_at_ms", savedAtMs)
            .apply()
    }

    data class LastState(
        val title: String,
        val artist: String,
        val artwork: String?,
        val playing: Boolean,
        val hasTrack: Boolean,
        val album: String = "",
        val streamTitle: String? = null,
        val shuffle: Boolean = false,
        val repeat: String = "OFF",
        val favorite: Boolean = false,
        val positionMs: Long = 0L,
        val durationMs: Long = 0L,
        val queueIndex: Int = -1,
        val queueCount: Int = 0,
        val savedAtMs: Long = 0L,
    )

    fun lastState(context: Context): LastState {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        // The in-process bus is only trustworthy while the service that
        // feeds it is alive. After process death the bus holds its default
        // (or a stale snapshot), so a non-null track there proves nothing;
        // the persisted last state is the truth then.
        if (PlaybackService.instance.value != null) {
            val live = PlaybackBus.state.value
            return LastState(
                title = live.currentTrack?.title.orEmpty(),
                artist = live.currentTrack?.artistDisplay.orEmpty(),
                artwork = live.currentTrack?.artworkUri,
                playing = live.isPlaying,
                hasTrack = live.currentTrack != null,
                album = live.currentTrack?.album.orEmpty(),
                streamTitle = live.streamTitle,
                shuffle = live.shuffle,
                repeat = live.repeat.name,
                favorite = live.currentTrack?.isFavorite == true,
                positionMs = live.positionMs,
                durationMs = live.durationMs,
                queueIndex = live.currentIndex,
                queueCount = live.queue.size,
                savedAtMs = System.currentTimeMillis(),
            )
        }
        return LastState(
            title = prefs.getString("last_title", "").orEmpty(),
            artist = prefs.getString("last_artist", "").orEmpty(),
            artwork = prefs.getString("last_artwork", null),
            playing = false, // a dead process is not playing
            hasTrack = prefs.getBoolean("last_has_track", false),
            album = prefs.getString("last_album", "").orEmpty(),
            streamTitle = prefs.getString("last_stream_title", null),
            shuffle = prefs.getBoolean("last_shuffle", false),
            repeat = prefs.getString("last_repeat", "OFF") ?: "OFF",
            favorite = prefs.getBoolean("last_favorite", false),
            positionMs = prefs.getLong("last_position_ms", 0L),
            durationMs = prefs.getLong("last_duration_ms", 0L),
            queueIndex = prefs.getInt("last_queue_index", -1),
            queueCount = prefs.getInt("last_queue_count", 0),
            savedAtMs = prefs.getLong("last_saved_at_ms", 0L),
        )
    }
}

/**
 * The exported widget provider: only APPWIDGET_UPDATE (plus the lifecycle
 * actions AppWidgetProvider dispatches itself). Click and surface-update
 * broadcasts go to the non-exported [NavoraWidgetActionReceiver], so other
 * apps cannot drive playback through the widget.
 */
class NavoraWidgetProvider : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == AppWidgetManager.ACTION_APPWIDGET_UPDATE) {
            // Painting decodes artwork; keep it off the main thread and
            // hold the broadcast open with goAsync() until it is done.
            val pending = runCatching { goAsync() }.getOrNull()
            if (pending != null) {
                thread(name = "navora-widget-update") {
                    try {
                        super.onReceive(context, intent)
                    } finally {
                        pending.finish()
                    }
                }
                return
            }
        }
        super.onReceive(context, intent)
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        // Runs on the goAsync() thread from onReceive, never the main thread.
        appWidgetIds.forEach { id -> updateWidget(context, appWidgetManager, id) }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        // Resize: repaint off-thread; updateWidget re-reads the options and
        // degrades/upgrades the layout for the new size.
        updateWidgetAsync(context, appWidgetId)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        appWidgetIds.forEach { WidgetPrefs.remove(context, it) }
    }

    companion object {
        private const val TAG = "NavoraWidget"
        const val ACTION_TOGGLE = NavoraWidgetActionReceiver.ACTION_TOGGLE
        const val ACTION_NEXT = NavoraWidgetActionReceiver.ACTION_NEXT
        const val ACTION_PREVIOUS = NavoraWidgetActionReceiver.ACTION_PREVIOUS

        /** Single background thread for every widget repaint (artwork decode). */
        private val refreshExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "navora-widget-refresh").apply { isDaemon = true }
        }

        /** Last decoded cover, keyed by artwork URI (largest decode). */
        @Volatile
        private var cachedArtwork: Pair<String, Bitmap>? = null
        private val artworkLock = Any()

        /** Repaint every widget on the background executor. */
        fun refreshAll(context: Context) {
            val appContext = context.applicationContext
            refreshExecutor.execute { refreshAllBlocking(appContext) }
        }

        /** Repaint one widget on the background executor. */
        fun updateWidgetAsync(context: Context, widgetId: Int) {
            val appContext = context.applicationContext
            refreshExecutor.execute {
                updateWidget(appContext, AppWidgetManager.getInstance(appContext), widgetId)
            }
        }

        /** Repaint every widget on the calling thread (already background). */
        fun refreshAllBlocking(context: Context) {
            runCatching {
                val manager = AppWidgetManager.getInstance(context)
                val ids = manager.getAppWidgetIds(
                    ComponentName(context, NavoraWidgetProvider::class.java),
                )
                ids.forEach { updateWidget(context, manager, it) }
                val queueIds = ids.filter {
                    WidgetLogic.kindForStyle(WidgetPrefs.style(context, it)) ==
                        WidgetLogic.Kind.QUEUE
                }
                if (queueIds.isNotEmpty()) {
                    manager.notifyAppWidgetViewDataChanged(
                        queueIds.toIntArray(), R.id.widget_queue_list,
                    )
                }
            }.onFailure { Log.e(TAG, "Widget refresh failed", it) }
        }

        /**
         * Paint one widget. Decodes artwork in-process, so callers must be
         * off the main thread (onUpdate's goAsync thread, the refresh
         * executor, or the action receiver's goAsync thread).
         */
        fun updateWidget(context: Context, manager: AppWidgetManager, widgetId: Int) {
            runCatching {
                val state = WidgetPrefs.lastState(context)
                val options = runCatching {
                    manager.getAppWidgetOptions(widgetId)
                }.getOrNull()
                val kind = WidgetLogic.layoutKind(
                    style = WidgetPrefs.style(context, widgetId),
                    widthDp = options?.getInt(
                        AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0,
                    ) ?: 0,
                    heightDp = options?.getInt(
                        AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0,
                    ) ?: 0,
                )
                val views = RemoteViews(
                    context.packageName,
                    WidgetLogic.layoutRes(kind),
                )
                // AIMP color model: background / main / secondary,
                // alpha honoured; the auto palette (extracted from
                // the current cover) wins over the manual picks.
                val autoColors = if (WidgetPrefs.autoColor(context, widgetId)) {
                    autoPalette(context, state)
                } else {
                    null
                }
                val effective = WidgetColorLogic.resolve(
                    background = WidgetPrefs.backgroundColor(context, widgetId),
                    main = WidgetPrefs.textColor(context, widgetId),
                    secondary = WidgetPrefs.accentColor(context, widgetId),
                    auto = autoColors,
                )
                val customBg = effective.background
                if (customBg != null) {
                    if (Build.VERSION.SDK_INT >= 31) {
                        // Tint the white rounded shape so the chosen
                        // color (and its alpha) keeps the corners.
                        views.setInt(
                            R.id.widget_root,
                            "setBackgroundResource",
                            R.drawable.widget_background_tintable,
                        )
                        views.setColorStateList(
                            R.id.widget_root,
                            "setBackgroundTintList",
                            ColorStateList.valueOf(customBg),
                        )
                    } else {
                        // Pre-31 RemoteViews cannot tint a shape
                        // drawable reliably; flat color it is.
                        views.setInt(
                            R.id.widget_root, "setBackgroundColor", customBg,
                        )
                    }
                } else {
                    views.setInt(
                        R.id.widget_root,
                        "setBackgroundResource",
                        WidgetLogic.backgroundRes(
                            WidgetPrefs.opacityPercent(context, widgetId),
                        ),
                    )
                }
                paintCustomColors(views, kind, effective)
                views.setTextViewText(
                    R.id.widget_title,
                    state.title.ifBlank { context.getString(R.string.widget_empty_title) },
                )
                // Red pause while playing: the one accent on the widget.
                views.setImageViewResource(
                    R.id.widget_play_pause,
                    if (state.playing) {
                        R.drawable.ic_widget_pause_on
                    } else {
                        R.drawable.ic_widget_play
                    },
                )
                views.setContentDescription(
                    R.id.widget_play_pause,
                    context.getString(
                        if (state.playing) R.string.widget_pause else R.string.widget_play,
                    ),
                )
                views.setOnClickPendingIntent(
                    R.id.widget_play_pause,
                    actionIntent(context, ACTION_TOGGLE, 1),
                )
                views.setOnClickPendingIntent(
                    R.id.widget_next,
                    actionIntent(context, ACTION_NEXT, 2),
                )
                views.setOnClickPendingIntent(
                    R.id.widget_previous,
                    actionIntent(context, ACTION_PREVIOUS, 3),
                )
                when (kind) {
                    WidgetLogic.Kind.COMPACT -> paintFavorite(context, views, state, effective)
                    WidgetLogic.Kind.STANDARD -> {
                        paintArtist(context, views, state)
                        paintArtwork(context, views, state, widgetId, sizePx = 192, effective = effective)
                    }
                    WidgetLogic.Kind.LARGE -> {
                        paintArtist(context, views, state)
                        paintArtwork(context, views, state, widgetId, sizePx = 320, effective = effective)
                        paintLarge(context, views, state, widgetId, effective)
                    }
                    WidgetLogic.Kind.COVER_ONLY ->
                        paintArtwork(context, views, state, widgetId, sizePx = 512, effective = effective)
                    WidgetLogic.Kind.TEXT_ONLY -> {
                        paintArtist(context, views, state)
                        paintAlbum(context, views, state)
                        paintProgress(context, views, state, widgetId, effective)
                        paintFavorite(context, views, state, effective)
                    }
                    WidgetLogic.Kind.LARGE_COVER -> {
                        paintArtist(context, views, state)
                        paintArtwork(context, views, state, widgetId, sizePx = 512, effective = effective)
                        paintProgress(context, views, state, widgetId, effective)
                        paintStateButtons(context, views, state, effective)
                    }
                    WidgetLogic.Kind.QUEUE -> {
                        paintArtist(context, views, state)
                        paintArtwork(context, views, state, widgetId, sizePx = 192, effective = effective)
                        paintQueue(context, views, widgetId)
                    }
                }
                val openApp = PendingIntent.getActivity(
                    context,
                    4,
                    Intent(context, MainActivity::class.java).apply {
                        putExtra(MainActivity.EXTRA_SHORTCUT, MainActivity.SHORTCUT_NOW_PLAYING)
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                views.setOnClickPendingIntent(R.id.widget_root, openApp)
                manager.updateAppWidget(widgetId, views)
            }.onFailure { Log.e(TAG, "Widget update failed", it) }
        }

        private fun paintArtist(
            context: Context,
            views: RemoteViews,
            state: WidgetPrefs.LastState,
        ) {
            views.setTextViewText(
                R.id.widget_artist,
                state.artist.ifBlank { context.getString(R.string.widget_empty_artist) },
            )
        }

        private fun paintArtwork(
            context: Context,
            views: RemoteViews,
            state: WidgetPrefs.LastState,
            widgetId: Int,
            sizePx: Int,
            effective: WidgetColorLogic.Effective,
        ) {
            if (!WidgetPrefs.showArtwork(context, widgetId)) {
                // AIMP-style hide-cover: the text column takes the space.
                views.setViewVisibility(R.id.widget_artwork, View.GONE)
                return
            }
            views.setViewVisibility(R.id.widget_artwork, View.VISIBLE)
            if (WidgetPrefs.emptyCover(context, widgetId)) {
                // Always leave the cover space empty: the box keeps
                // its size, painted with a faint secondary wash.
                views.setImageViewResource(
                    R.id.widget_artwork, android.R.color.transparent,
                )
                val wash = WidgetColorLogic.withAlpha(
                    effective.secondary
                        ?: WidgetColorLogic.DEFAULT_SECONDARY,
                    0x2E,
                )
                views.setInt(R.id.widget_artwork, "setBackgroundColor", wash)
                return
            }
            val artwork = state.artwork
            val bitmap = if (!artwork.isNullOrBlank()) {
                decodeArtwork(context, artwork, sizePx)
            } else {
                null
            }
            if (bitmap != null) {
                // The launcher process cannot read a MediaStore
                // albumart URI (no grant for it), so the cover is
                // decoded here and shipped as a bitmap.
                views.setImageViewBitmap(R.id.widget_artwork, bitmap)
            } else {
                views.setImageViewResource(
                    R.id.widget_artwork,
                    R.drawable.ic_launcher_foreground,
                )
            }
        }

        private fun paintFavorite(
            context: Context,
            views: RemoteViews,
            state: WidgetPrefs.LastState,
            effective: WidgetColorLogic.Effective,
        ) {
            if (state.favorite && effective.secondary != null) {
                views.setInt(
                    R.id.widget_favorite, "setColorFilter", effective.secondary,
                )
            } else if (!state.favorite && effective.main != null) {
                views.setInt(
                    R.id.widget_favorite, "setColorFilter", effective.main,
                )
            }
            views.setImageViewResource(
                R.id.widget_favorite,
                if (state.favorite) {
                    R.drawable.ic_widget_favorite_on
                } else {
                    R.drawable.ic_widget_favorite
                },
            )
            views.setContentDescription(
                R.id.widget_favorite,
                context.getString(
                    if (state.favorite) {
                        R.string.widget_favorite_remove
                    } else {
                        R.string.widget_favorite_add
                    },
                ),
            )
            views.setOnClickPendingIntent(
                R.id.widget_favorite,
                actionIntent(context, NavoraWidgetActionReceiver.ACTION_FAVORITE, 7),
            )
        }

        /** Large-only rows: album, queue, progress snapshot, state buttons. */
        private fun paintLarge(
            context: Context,
            views: RemoteViews,
            state: WidgetPrefs.LastState,
            widgetId: Int,
            effective: WidgetColorLogic.Effective,
        ) {
            val albumLine = state.album.ifBlank { state.streamTitle.orEmpty() }
            views.setTextViewText(R.id.widget_album, albumLine)
            views.setViewVisibility(
                R.id.widget_album,
                if (albumLine.isBlank()) View.GONE else View.VISIBLE,
            )
            val queueLabel = WidgetLogic.queueLabel(state.queueIndex, state.queueCount)
            val showQueue = WidgetPrefs.showQueueInfo(context, widgetId) &&
                queueLabel != null
            views.setTextViewText(R.id.widget_queue_info, queueLabel.orEmpty())
            views.setViewVisibility(
                R.id.widget_queue_info,
                if (showQueue) View.VISIBLE else View.GONE,
            )
            paintProgress(context, views, state, widgetId, effective)
            paintStateButtons(context, views, state, effective)
            // RemoteViews cannot drag-seek; step buttons instead (the step
            // size is the user's seek-step setting in the service).
            views.setOnClickPendingIntent(
                R.id.widget_seek_back,
                actionIntent(context, NavoraWidgetActionReceiver.ACTION_SEEK_BACKWARD, 8),
            )
            views.setOnClickPendingIntent(
                R.id.widget_seek_forward,
                actionIntent(context, NavoraWidgetActionReceiver.ACTION_SEEK_FORWARD, 9),
            )
        }

        /**
         * Progress bar + times. Position is snapshot + elapsed while
         * playing; the 15s ticker repaints it while playing (see
         * [WidgetProgressTicker]), so it advances without a host period.
         */
        private fun paintProgress(
            context: Context,
            views: RemoteViews,
            state: WidgetPrefs.LastState,
            widgetId: Int,
            effective: WidgetColorLogic.Effective,
        ) {
            val position = WidgetLogic.effectivePositionMs(
                positionMs = state.positionMs,
                durationMs = state.durationMs,
                playing = state.playing,
                savedAtMs = state.savedAtMs,
                nowMs = System.currentTimeMillis(),
            )
            views.setProgressBar(
                R.id.widget_progress,
                1000,
                WidgetLogic.progressPermille(position, state.durationMs),
                false,
            )
            views.setTextViewText(
                R.id.widget_position,
                WidgetLogic.formatTime(position),
            )
            views.setTextViewText(
                R.id.widget_duration,
                WidgetLogic.formatTime(state.durationMs),
            )
            val accent = effective.secondary
                ?: WidgetPrefs.themeAccentColor(context)
            if (accent != 0 && Build.VERSION.SDK_INT >= 31) {
                views.setColorStateList(
                    R.id.widget_progress,
                    "setProgressTintList",
                    ColorStateList.valueOf(accent),
                )
            }
        }

        /** Shuffle/repeat/favorite state buttons (large + large-cover). */
        private fun paintStateButtons(
            context: Context,
            views: RemoteViews,
            state: WidgetPrefs.LastState,
            effective: WidgetColorLogic.Effective,
        ) {
            if (state.shuffle && effective.secondary != null) {
                views.setInt(
                    R.id.widget_shuffle, "setColorFilter", effective.secondary,
                )
            }
            if (state.repeat != "OFF" && effective.secondary != null) {
                views.setInt(
                    R.id.widget_repeat, "setColorFilter", effective.secondary,
                )
            }
            views.setImageViewResource(
                R.id.widget_shuffle,
                if (state.shuffle) {
                    R.drawable.ic_widget_shuffle_on
                } else {
                    R.drawable.ic_widget_shuffle
                },
            )
            views.setContentDescription(
                R.id.widget_shuffle,
                context.getString(
                    if (state.shuffle) {
                        R.string.widget_shuffle_on
                    } else {
                        R.string.widget_shuffle_off
                    },
                ),
            )
            views.setOnClickPendingIntent(
                R.id.widget_shuffle,
                actionIntent(context, NavoraWidgetActionReceiver.ACTION_SHUFFLE, 5),
            )
            views.setImageViewResource(
                R.id.widget_repeat,
                when (state.repeat) {
                    "ONE" -> R.drawable.ic_widget_repeat_one
                    "ALL" -> R.drawable.ic_widget_repeat_on
                    else -> R.drawable.ic_widget_repeat
                },
            )
            views.setContentDescription(
                R.id.widget_repeat,
                context.getString(
                    when (state.repeat) {
                        "ONE" -> R.string.widget_repeat_one
                        "ALL" -> R.string.widget_repeat_all
                        else -> R.string.widget_repeat_off
                    },
                ),
            )
            views.setOnClickPendingIntent(
                R.id.widget_repeat,
                actionIntent(context, NavoraWidgetActionReceiver.ACTION_REPEAT, 6),
            )
            paintFavorite(context, views, state, effective)
        }

        private fun paintAlbum(
            context: Context,
            views: RemoteViews,
            state: WidgetPrefs.LastState,
        ) {
            val albumLine = state.album.ifBlank { state.streamTitle.orEmpty() }
            views.setTextViewText(R.id.widget_album, albumLine)
            views.setViewVisibility(
                R.id.widget_album,
                if (albumLine.isBlank()) View.GONE else View.VISIBLE,
            )
        }

        /** Queue collection adapter; rows come from [WidgetQueueService]. */
        private fun paintQueue(context: Context, views: RemoteViews, widgetId: Int) {
            val intent = Intent(context, WidgetQueueService::class.java).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                // Unique data uri so each widget gets its own factory.
                data = Uri.parse("navora-widget://queue/$widgetId")
            }
            views.setRemoteAdapter(R.id.widget_queue_list, intent)
            views.setEmptyView(R.id.widget_queue_list, R.id.widget_queue_empty)
        }

        /**
         * Main/secondary colors. Main paints the text (secondary text
         * at reduced alpha) and the prev/next icons; secondary paints
         * play/pause (progress/favorite/state buttons are tinted in
         * their own painters). Null slots keep the layout defaults.
         */
        private fun paintCustomColors(
            views: RemoteViews,
            kind: WidgetLogic.Kind,
            effective: WidgetColorLogic.Effective,
        ) {
            val main = effective.main
            if (main != null) {
                val dimmed = WidgetColorLogic.withAlpha(
                    main,
                    (WidgetColorLogic.alphaOf(main) * 0.72f).toInt(),
                )
                views.setTextColor(R.id.widget_title, main)
                if (kind != WidgetLogic.Kind.COMPACT &&
                    kind != WidgetLogic.Kind.COVER_ONLY
                ) {
                    views.setTextColor(R.id.widget_artist, dimmed)
                }
                if (kind == WidgetLogic.Kind.LARGE ||
                    kind == WidgetLogic.Kind.TEXT_ONLY
                ) {
                    views.setTextColor(R.id.widget_album, dimmed)
                }
                if (WidgetLogic.hasProgress(kind)) {
                    views.setTextColor(R.id.widget_position, dimmed)
                    views.setTextColor(R.id.widget_duration, dimmed)
                }
                if (kind == WidgetLogic.Kind.LARGE) {
                    views.setTextColor(R.id.widget_queue_info, dimmed)
                }
                if (kind == WidgetLogic.Kind.QUEUE) {
                    views.setTextColor(R.id.widget_queue_empty, dimmed)
                }
                views.setInt(R.id.widget_previous, "setColorFilter", main)
                views.setInt(R.id.widget_next, "setColorFilter", main)
                if (kind == WidgetLogic.Kind.LARGE) {
                    views.setInt(R.id.widget_seek_back, "setColorFilter", main)
                    views.setInt(
                        R.id.widget_seek_forward, "setColorFilter", main,
                    )
                }
            }
            val secondary = effective.secondary
            if (secondary != null) {
                views.setInt(
                    R.id.widget_play_pause, "setColorFilter", secondary,
                )
            }
        }

        /** Last auto palette, keyed by artwork URI. */
        @Volatile
        private var cachedPalette: Pair<String, WidgetColorLogic.Colors>? =
            null

        /**
         * Auto palette from the current cover: decode small, sample
         * pixels, extract. Cached per artwork URI so the progress
         * ticker does not re-extract every repaint.
         */
        private fun autoPalette(
            context: Context,
            state: WidgetPrefs.LastState,
        ): WidgetColorLogic.Colors? {
            val artwork = state.artwork?.takeIf { it.isNotBlank() }
                ?: return null
            cachedPalette?.let { (uri, colors) ->
                if (uri == artwork) return colors
            }
            val bitmap = decodeArtwork(context, artwork, sizePx = 96)
                ?: return null
            val scaled = if (bitmap.width > 48 || bitmap.height > 48) {
                runCatching {
                    Bitmap.createScaledBitmap(bitmap, 48, 48, true)
                }.getOrNull() ?: bitmap
            } else {
                bitmap
            }
            val pixels = IntArray(scaled.width * scaled.height)
            runCatching {
                scaled.getPixels(
                    pixels, 0, scaled.width, 0, 0, scaled.width, scaled.height,
                )
            }.onFailure {
                Log.e(TAG, "Widget palette pixel read failed", it)
                return null
            }
            val colors = WidgetColorLogic.fromPixels(pixels) ?: return null
            cachedPalette = artwork to colors
            return colors
        }

        private fun actionIntent(context: Context, action: String, requestCode: Int): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                requestCode,
                Intent(context, NavoraWidgetActionReceiver::class.java).setAction(action),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

        /**
         * Decode a cover at widget size in this process. Returns null on
         * any failure (deleted album, unreadable URI) so the caller paints
         * the placeholder drawable instead.
         */
        private fun decodeArtwork(context: Context, artworkUri: String, sizePx: Int): Bitmap? {
            cachedArtwork?.let { (uri, bitmap) ->
                if (uri == artworkUri && bitmap.width >= sizePx) {
                    return if (bitmap.width > sizePx * 2) {
                        runCatching {
                            Bitmap.createScaledBitmap(
                                bitmap, sizePx, sizePx, true,
                            )
                        }.getOrNull() ?: bitmap
                    } else {
                        bitmap
                    }
                }
            }
            synchronized(artworkLock) {
                cachedArtwork?.let { (uri, bitmap) ->
                    if (uri == artworkUri && bitmap.width >= sizePx) {
                        return bitmap
                    }
                }
                val uri = runCatching { Uri.parse(artworkUri) }.getOrNull() ?: return null
                val bitmap = runCatching {
                    if (Build.VERSION.SDK_INT >= 29) {
                        context.contentResolver.loadThumbnail(uri, Size(sizePx, sizePx), null)
                    } else {
                        decodeSampled(context, uri, sizePx)
                    }
                }.getOrNull() ?: runCatching {
                    // loadThumbnail only serves MediaStore items; embedded
                    // or file artwork still decodes from the stream.
                    decodeSampled(context, uri, sizePx)
                }.getOrNull()
                if (bitmap != null) {
                    val existing = cachedArtwork
                    if (existing == null || existing.first != artworkUri ||
                        bitmap.width > existing.second.width
                    ) {
                        cachedArtwork = artworkUri to bitmap
                    }
                }
                return bitmap
            }
        }

        /** Bounds-then-sample decode, for pre-29 and non-MediaStore URIs. */
        private fun decodeSampled(context: Context, uri: Uri, sizePx: Int): Bitmap? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            } ?: return null
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (
                bounds.outWidth / (sample * 2) >= sizePx &&
                bounds.outHeight / (sample * 2) >= sizePx
            ) {
                sample *= 2
            }
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            return context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, options)
            }
        }
    }
}

/**
 * Non-exported receiver for widget clicks and the service's surface-update
 * broadcast. The service broadcast is package-targeted, so it still
 * delivers here even though other apps cannot reach this receiver.
 */
class NavoraWidgetActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        runCatching {
            when (intent.action) {
                ACTION_TOGGLE -> sendPlaybackCommand(context, "TOGGLE")
                ACTION_NEXT -> sendPlaybackCommand(context, "NEXT")
                ACTION_PREVIOUS -> sendPlaybackCommand(context, "PREVIOUS")
                ACTION_SHUFFLE -> sendPlaybackCommand(context, "TOGGLE_SHUFFLE")
                ACTION_REPEAT -> sendPlaybackCommand(context, "CYCLE_REPEAT")
                ACTION_FAVORITE -> sendPlaybackCommand(context, "TOGGLE_FAVORITE")
                ACTION_SEEK_BACKWARD -> sendPlaybackCommand(context, "SEEK_BACKWARD")
                ACTION_SEEK_FORWARD -> sendPlaybackCommand(context, "SEEK_FORWARD")
                PlaybackService.ACTION_SURFACE_UPDATE -> {
                    // Persist synchronously (cheap), repaint off-thread.
                    WidgetPrefs.saveLastState(
                        context,
                        title = intent.getStringExtra(PlaybackService.EXTRA_TITLE).orEmpty(),
                        artist = intent.getStringExtra(PlaybackService.EXTRA_ARTIST).orEmpty(),
                        artwork = intent.getStringExtra(PlaybackService.EXTRA_ARTWORK),
                        playing = intent.getBooleanExtra(PlaybackService.EXTRA_PLAYING, false),
                        hasTrack = intent.getBooleanExtra(PlaybackService.EXTRA_HAS_TRACK, false),
                        album = intent.getStringExtra(PlaybackService.EXTRA_ALBUM).orEmpty(),
                        streamTitle = intent.getStringExtra(
                            PlaybackService.EXTRA_STREAM_TITLE,
                        ),
                        shuffle = intent.getBooleanExtra(PlaybackService.EXTRA_SHUFFLE, false),
                        repeat = intent.getStringExtra(PlaybackService.EXTRA_REPEAT) ?: "OFF",
                        favorite = intent.getBooleanExtra(
                            PlaybackService.EXTRA_FAVORITE, false,
                        ),
                        positionMs = intent.getLongExtra(
                            PlaybackService.EXTRA_POSITION_MS, 0L,
                        ),
                        durationMs = intent.getLongExtra(
                            PlaybackService.EXTRA_DURATION_MS, 0L,
                        ),
                        queueIndex = intent.getIntExtra(
                            PlaybackService.EXTRA_QUEUE_INDEX, -1,
                        ),
                        queueCount = intent.getIntExtra(
                            PlaybackService.EXTRA_QUEUE_COUNT, 0,
                        ),
                    )
                    // Snapshot queue rows while the service (and its bus)
                    // is alive; the broadcast itself carries no titles.
                    if (PlaybackService.instance.value != null) {
                        val queue = PlaybackBus.state.value.queue
                        WidgetPrefs.saveQueueTitles(
                            context,
                            queue.map { it.title },
                            queue.map { it.artistDisplay },
                        )
                    }
                    // Progress ticker: only while playing (battery bound).
                    val playingNow = intent.getBooleanExtra(
                        PlaybackService.EXTRA_PLAYING, false,
                    )
                    if (playingNow) {
                        WidgetProgressTicker.start(context)
                    } else {
                        WidgetProgressTicker.stop()
                    }
                    TileService.requestListeningState(
                        context,
                        ComponentName(context, NavoraTileService::class.java),
                    )
                    TileService.requestListeningState(
                        context,
                        ComponentName(context, NavoraNextTileService::class.java),
                    )
                    TileService.requestListeningState(
                        context,
                        ComponentName(context, NavoraPreviousTileService::class.java),
                    )
                    val pending = runCatching { goAsync() }.getOrNull()
                    if (pending != null) {
                        val appContext = context.applicationContext
                        thread(name = "navora-widget-surface") {
                            try {
                                NavoraWidgetProvider.refreshAllBlocking(appContext)
                            } finally {
                                pending.finish()
                            }
                        }
                    } else {
                        NavoraWidgetProvider.refreshAll(context)
                    }
                }
            }
        }.onFailure { Log.e(TAG, "Widget action failed", it) }
    }

    companion object {
        private const val TAG = "NavoraWidget"
        const val ACTION_TOGGLE = "io.github.asterlywin.navora.action.WIDGET_TOGGLE"
        const val ACTION_NEXT = "io.github.asterlywin.navora.action.WIDGET_NEXT"
        const val ACTION_PREVIOUS = "io.github.asterlywin.navora.action.WIDGET_PREVIOUS"
        const val ACTION_SHUFFLE = "io.github.asterlywin.navora.action.WIDGET_SHUFFLE"
        const val ACTION_REPEAT = "io.github.asterlywin.navora.action.WIDGET_REPEAT"
        const val ACTION_FAVORITE = "io.github.asterlywin.navora.action.WIDGET_FAVORITE"
        const val ACTION_SEEK_BACKWARD =
            "io.github.asterlywin.navora.action.WIDGET_SEEK_BACKWARD"
        const val ACTION_SEEK_FORWARD =
            "io.github.asterlywin.navora.action.WIDGET_SEEK_FORWARD"
    }
}

/**
 * Battery-bounded widget progress ticker (batch E): while playback is
 * playing AND at least one placed widget paints progress, repaint every
 * [TICK_MS] from this process (the playback service keeps it alive).
 * Pausing, an empty widget set, or process death stops it — there is no
 * alarm and no host update period, so a paused widget never wakes the
 * device. Started/stopped by the surface-update broadcast.
 */
object WidgetProgressTicker {
    const val TICK_MS = 15_000L

    // Lazy: referencing the pure shouldTick gate (unit tests, no Looper)
    // must not initialise a Handler.
    private var handlerOrNull: Handler? = null
    private val handler: Handler
        get() = handlerOrNull ?: Handler(Looper.getMainLooper()).also { handlerOrNull = it }
    private var appContext: Context? = null
    private var running = false

    private val tick = object : Runnable {
        override fun run() {
            val context = appContext ?: return stop()
            if (!shouldTick(context)) return stop()
            NavoraWidgetProvider.refreshAll(context)
            handler.postDelayed(this, TICK_MS)
        }
    }

    /** Pure gate, unit-tested: tick only while playing with a progress widget. */
    fun shouldTick(playing: Boolean, styles: List<String>): Boolean =
        playing && styles.any {
            WidgetLogic.hasProgress(WidgetLogic.kindForStyle(it))
        }

    private fun shouldTick(context: Context): Boolean {
        if (!WidgetPrefs.lastState(context).playing) return false
        val ids = runCatching {
            AppWidgetManager.getInstance(context).getAppWidgetIds(
                ComponentName(context, NavoraWidgetProvider::class.java),
            )
        }.getOrDefault(IntArray(0))
        return shouldTick(
            playing = true,
            styles = ids.map { WidgetPrefs.style(context, it) },
        )
    }

    fun start(context: Context) {
        appContext = context.applicationContext
        if (running) return
        if (!shouldTick(context.applicationContext)) return
        running = true
        handler.postDelayed(tick, TICK_MS)
    }

    fun stop() {
        running = false
        handlerOrNull?.removeCallbacks(tick)
    }
}

/**
 * RemoteViews collection service for the queue-list widget. Rows are the
 * queue snapshot in [WidgetPrefs] (titles/artists + current index from
 * the last state); display-only because the player exposes no
 * queue-jump command yet.
 */
class WidgetQueueService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory =
        QueueFactory(
            applicationContext,
            intent.getIntExtra(
                AppWidgetManager.EXTRA_APPWIDGET_ID,
                AppWidgetManager.INVALID_APPWIDGET_ID,
            ),
        )

    private class QueueFactory(
        private val context: Context,
        private val widgetId: Int,
    ) : RemoteViewsFactory {
        private var titles: List<String> = emptyList()
        private var artists: List<String> = emptyList()
        private var currentIndex: Int = -1

        override fun onCreate() = reload()
        override fun onDataSetChanged() = reload()
        override fun onDestroy() = Unit

        private fun reload() {
            titles = WidgetPrefs.queueTitles(context)
            artists = WidgetPrefs.queueArtists(context)
            currentIndex = WidgetPrefs.lastState(context).queueIndex
        }

        override fun getCount(): Int = titles.size

        override fun getViewAt(position: Int): RemoteViews {
            val views = RemoteViews(
                context.packageName, R.layout.widget_queue_item,
            )
            val current = position == currentIndex
            views.setTextViewText(
                R.id.widget_queue_index,
                if (current) "▶" else "${position + 1}",
            )
            views.setTextViewText(
                R.id.widget_queue_title,
                titles.getOrElse(position) { "" },
            )
            views.setTextViewText(
                R.id.widget_queue_artist,
                artists.getOrElse(position) { "" },
            )
            val secondary = WidgetPrefs.accentColor(context, widgetId)
                .takeIf { it != 0 } ?: WidgetColorLogic.DEFAULT_SECONDARY
            val main = WidgetPrefs.textColor(context, widgetId)
                .takeIf { it != 0 }
            if (current) {
                views.setTextColor(R.id.widget_queue_title, secondary)
                views.setTextColor(R.id.widget_queue_index, secondary)
            } else if (main != null) {
                views.setTextColor(R.id.widget_queue_title, main)
                views.setTextColor(
                    R.id.widget_queue_artist,
                    WidgetColorLogic.withAlpha(
                        main,
                        (WidgetColorLogic.alphaOf(main) * 0.72f).toInt(),
                    ),
                )
            }
            return views
        }

        override fun getLoadingView(): RemoteViews? = null
        override fun getViewTypeCount(): Int = 1
        override fun getItemId(position: Int): Long = position.toLong()
        override fun hasStableIds(): Boolean = true
    }
}

/** Draft widget configuration edited by [WidgetConfigScreen]. */
data class WidgetConfigDraft(
    val style: String = WidgetPrefs.STYLE_FULL,
    val artwork: Boolean = true,
    val opacityPercent: Int = 100,
    val queueInfo: Boolean = true,
    val backgroundColor: Int = 0,
    val mainColor: Int = 0,
    val secondaryColor: Int = 0,
    val emptyCover: Boolean = false,
    val autoColor: Boolean = false,
)

/**
 * Widget configuration, per widget, AIMP-ease layout: a live preview
 * card on top, the resize hint banner, background/main/secondary
 * color pickers (alpha included), the empty-cover and
 * auto-color-from-cover checkboxes, then the seven styles and the
 * remaining per-widget options, with reset/confirm pinned at the
 * bottom. Every change repaints the preview immediately.
 */
class WidgetConfigActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val widgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        setResult(RESULT_CANCELED)
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        val lastState = WidgetPrefs.lastState(this)
        setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                Surface(
                    Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    var draft by rememberSaveable(
                        stateSaver = androidx.compose.runtime.saveable.listSaver(
                            save = { d: WidgetConfigDraft ->
                                listOf(
                                    d.style, d.artwork, d.opacityPercent,
                                    d.queueInfo, d.backgroundColor, d.mainColor,
                                    d.secondaryColor, d.emptyCover, d.autoColor,
                                )
                            },
                            restore = { values ->
                                WidgetConfigDraft(
                                    style = values[0] as String,
                                    artwork = values[1] as Boolean,
                                    opacityPercent = values[2] as Int,
                                    queueInfo = values[3] as Boolean,
                                    backgroundColor = values[4] as Int,
                                    mainColor = values[5] as Int,
                                    secondaryColor = values[6] as Int,
                                    emptyCover = values[7] as Boolean,
                                    autoColor = values[8] as Boolean,
                                )
                            },
                        ),
                    ) {
                        mutableStateOf(
                            WidgetConfigDraft(
                                style = WidgetPrefs.style(this, widgetId),
                                artwork = WidgetPrefs.showArtwork(this, widgetId),
                                opacityPercent = WidgetPrefs.opacityPercent(
                                    this, widgetId,
                                ),
                                queueInfo = WidgetPrefs.showQueueInfo(
                                    this, widgetId,
                                ),
                                backgroundColor = WidgetPrefs.backgroundColor(
                                    this, widgetId,
                                ),
                                mainColor = WidgetPrefs.textColor(this, widgetId),
                                secondaryColor = WidgetPrefs.accentColor(
                                    this, widgetId,
                                ),
                                emptyCover = WidgetPrefs.emptyCover(
                                    this, widgetId,
                                ),
                                autoColor = WidgetPrefs.autoColor(this, widgetId),
                            ),
                        )
                    }
                    // Current cover for the preview + auto palette.
                    var coverBitmap by remember { mutableStateOf<Bitmap?>(null) }
                    LaunchedEffect(lastState.artwork) {
                        coverBitmap = withContext(Dispatchers.IO) {
                            decodeConfigCover(lastState.artwork)
                        }
                    }
                    WidgetConfigScreen(
                        draft = draft,
                        onDraftChange = { draft = it },
                        title = lastState.title,
                        artist = lastState.artist,
                        album = lastState.album,
                        playing = lastState.playing,
                        favorite = lastState.favorite,
                        coverBitmap = coverBitmap,
                        onReset = {
                            WidgetPrefs.reset(this@WidgetConfigActivity, widgetId)
                            draft = WidgetConfigDraft()
                            NavoraWidgetProvider.updateWidgetAsync(
                                this@WidgetConfigActivity,
                                widgetId,
                            )
                        },
                        onConfirm = {
                            WidgetPrefs.save(
                                this@WidgetConfigActivity,
                                widgetId,
                                draft.style,
                                draft.artwork,
                                opacityPercent = draft.opacityPercent,
                                showQueueInfo = draft.queueInfo,
                                backgroundColor = draft.backgroundColor,
                                textColor = draft.mainColor,
                                accentColor = draft.secondaryColor,
                                emptyCover = draft.emptyCover,
                                autoColor = draft.autoColor,
                            )
                            NavoraWidgetProvider.updateWidgetAsync(
                                this@WidgetConfigActivity,
                                widgetId,
                            )
                            setResult(
                                RESULT_OK,
                                Intent().putExtra(
                                    AppWidgetManager.EXTRA_APPWIDGET_ID,
                                    widgetId,
                                ),
                            )
                            finish()
                        },
                    )
                }
            }
        }
    }

    /** Small cover decode for the preview; null on any failure. */
    private fun decodeConfigCover(artworkUri: String?): Bitmap? {
        val uri = artworkUri?.takeIf { it.isNotBlank() }
            ?.let { runCatching { Uri.parse(it) }.getOrNull() } ?: return null
        return runCatching {
            if (Build.VERSION.SDK_INT >= 29) {
                contentResolver.loadThumbnail(uri, Size(256, 256), null)
            } else {
                contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it)
                }
            }
        }.getOrNull() ?: runCatching {
            contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it)
            }
        }.getOrNull()
    }
}

@Composable
fun WidgetConfigScreen(
    draft: WidgetConfigDraft,
    onDraftChange: (WidgetConfigDraft) -> Unit,
    title: String = "",
    artist: String = "",
    album: String = "",
    playing: Boolean = false,
    favorite: Boolean = false,
    coverBitmap: Bitmap? = null,
    onReset: () -> Unit = {},
    onConfirm: () -> Unit = {},
) {
    // Which color slot the picker panel edits: 0 bg, 1 main, 2 secondary.
    var pickerSlot by rememberSaveable { mutableIntStateOf(-1) }
    val autoColors = remember(draft.autoColor, coverBitmap) {
        if (draft.autoColor && coverBitmap != null) {
            val scaled = if (coverBitmap.width > 48 || coverBitmap.height > 48) {
                runCatching {
                    Bitmap.createScaledBitmap(coverBitmap, 48, 48, true)
                }.getOrNull() ?: coverBitmap
            } else {
                coverBitmap
            }
            val pixels = IntArray(scaled.width * scaled.height)
            runCatching {
                scaled.getPixels(
                    pixels, 0, scaled.width, 0, 0, scaled.width, scaled.height,
                )
                WidgetColorLogic.fromPixels(pixels)
            }.getOrNull()
        } else {
            null
        }
    }
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp),
        ) {
            Text(
                text = stringResource(R.string.widget_config_title),
                style = MaterialTheme.typography.titleLarge,
            )
            Spacer(Modifier.size(14.dp))
            WidgetPreviewCard(
                draft = draft,
                autoColors = autoColors,
                title = title,
                artist = artist,
                album = album,
                playing = playing,
                favorite = favorite,
                coverBitmap = coverBitmap,
            )
            Spacer(Modifier.size(14.dp))
            // Resize hint banner (AIMP info strip).
            Row(
                Modifier.fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(1.dp, MaterialTheme.colorScheme.outline)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Filled.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp),
                )
                Spacer(Modifier.size(12.dp))
                Text(
                    text = stringResource(R.string.widget_config_resize_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.size(18.dp))
            // Three color pickers, physical order like the reference:
            // background / main / secondary.
            CompositionLocalProvider(
                LocalLayoutDirection provides LayoutDirection.Ltr,
            ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                WidgetColorSwatch(
                    labelRes = R.string.widget_config_color_background,
                    color = draft.backgroundColor,
                    defaultColor = WidgetColorLogic.DEFAULT_BACKGROUND,
                    selected = pickerSlot == 0,
                    onClick = { pickerSlot = if (pickerSlot == 0) -1 else 0 },
                )
                WidgetColorSwatch(
                    labelRes = R.string.widget_config_color_main,
                    color = draft.mainColor,
                    defaultColor = WidgetColorLogic.DEFAULT_MAIN,
                    selected = pickerSlot == 1,
                    onClick = { pickerSlot = if (pickerSlot == 1) -1 else 1 },
                )
                WidgetColorSwatch(
                    labelRes = R.string.widget_config_color_secondary,
                    color = draft.secondaryColor,
                    defaultColor = WidgetColorLogic.DEFAULT_SECONDARY,
                    selected = pickerSlot == 2,
                    onClick = { pickerSlot = if (pickerSlot == 2) -1 else 2 },
                )
            }
            }
            if (pickerSlot in 0..2) {
                Spacer(Modifier.size(12.dp))
                val slotColor = when (pickerSlot) {
                    0 -> draft.backgroundColor
                    1 -> draft.mainColor
                    else -> draft.secondaryColor
                }
                val slotDefault = when (pickerSlot) {
                    0 -> WidgetColorLogic.DEFAULT_BACKGROUND
                    1 -> WidgetColorLogic.DEFAULT_MAIN
                    else -> WidgetColorLogic.DEFAULT_SECONDARY
                }
                WidgetColorPickerPanel(
                    color = slotColor,
                    defaultColor = slotDefault,
                    onColorChange = { picked ->
                        onDraftChange(
                            when (pickerSlot) {
                                0 -> draft.copy(backgroundColor = picked)
                                1 -> draft.copy(mainColor = picked)
                                else -> draft.copy(secondaryColor = picked)
                            },
                        )
                    },
                )
            }
            Spacer(Modifier.size(14.dp))
            WidgetCheckboxRow(
                labelRes = R.string.widget_config_empty_cover,
                checked = draft.emptyCover,
            ) { onDraftChange(draft.copy(emptyCover = it)) }
            WidgetCheckboxRow(
                labelRes = R.string.widget_config_auto_color,
                checked = draft.autoColor,
            ) { onDraftChange(draft.copy(autoColor = it)) }
            Spacer(Modifier.size(20.dp))
            Text(
                text = stringResource(R.string.widget_config_more_options),
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.size(8.dp))
            listOf(
                WidgetPrefs.STYLE_COMPACT to R.string.widget_config_compact,
                WidgetPrefs.STYLE_FULL to R.string.widget_config_full,
                WidgetPrefs.STYLE_LARGE to R.string.widget_config_large,
                WidgetPrefs.STYLE_COVER_ONLY to
                    R.string.widget_config_cover_only,
                WidgetPrefs.STYLE_TEXT_ONLY to
                    R.string.widget_config_text_only,
                WidgetPrefs.STYLE_LARGE_COVER to
                    R.string.widget_config_large_cover,
                WidgetPrefs.STYLE_QUEUE to R.string.widget_config_queue,
            ).forEach { (value, labelRes) ->
                Row(
                    Modifier.fillMaxWidth()
                        .clickable { onDraftChange(draft.copy(style = value)) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = draft.style == value,
                        onClick = { onDraftChange(draft.copy(style = value)) },
                    )
                    Text(stringResource(labelRes))
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.widget_config_artwork),
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = draft.artwork,
                    onCheckedChange = { onDraftChange(draft.copy(artwork = it)) },
                )
            }
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.widget_config_queue_info),
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = draft.queueInfo,
                    onCheckedChange = {
                        onDraftChange(draft.copy(queueInfo = it))
                    },
                )
            }
            Spacer(Modifier.size(12.dp))
            Text(
                text = stringResource(R.string.widget_config_transparency),
                style = MaterialTheme.typography.titleMedium,
            )
            WidgetPrefs.OPACITY_LEVELS.forEach { level ->
                Row(
                    Modifier.fillMaxWidth()
                        .clickable {
                            onDraftChange(draft.copy(opacityPercent = level))
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = draft.opacityPercent == level,
                        onClick = {
                            onDraftChange(draft.copy(opacityPercent = level))
                        },
                    )
                    Text(
                        stringResource(
                            when (level) {
                                100 -> R.string.widget_config_opacity_opaque
                                75 -> R.string.widget_config_opacity_75
                                50 -> R.string.widget_config_opacity_50
                                else -> R.string.widget_config_opacity_25
                            },
                        ),
                    )
                }
            }
            Spacer(Modifier.size(16.dp))
        }
        // Reset / confirm pinned at the bottom, like the reference.
        Row(
            Modifier.fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, MaterialTheme.colorScheme.outline)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            OutlinedButton(onClick = onReset, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.widget_config_reset))
            }
            Button(onClick = onConfirm, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.widget_config_confirm))
            }
        }
    }
}

/**
 * Live preview of the widget as it will paint: cover (or the reserved
 * empty space / emblem), title, artist-album, transport + heart, gear
 * in the corner, over a wallpaper-like backdrop so background alpha
 * is visible. Colors come from the draft (auto palette included).
 */
@Composable
private fun WidgetPreviewCard(
    draft: WidgetConfigDraft,
    autoColors: WidgetColorLogic.Colors?,
    title: String,
    artist: String,
    album: String,
    playing: Boolean,
    favorite: Boolean,
    coverBitmap: Bitmap?,
) {
    val colors = WidgetColorLogic.previewColors(
        background = draft.backgroundColor,
        main = draft.mainColor,
        secondary = draft.secondaryColor,
        opacityPercent = draft.opacityPercent,
        auto = autoColors,
    )
    val bg = Color(colors.background)
    val main = Color(colors.main)
    val secondary = Color(colors.secondary)
    val kind = WidgetLogic.kindForStyle(draft.style)
    val showCover = draft.artwork &&
        kind != WidgetLogic.Kind.COMPACT &&
        kind != WidgetLogic.Kind.TEXT_ONLY
    val bigCover = kind == WidgetLogic.Kind.COVER_ONLY ||
        kind == WidgetLogic.Kind.LARGE_COVER
    Box(
        Modifier.fillMaxWidth()
            .background(
                Brush.linearGradient(
                    listOf(
                        Color(0xFF2A2E33),
                        Color(0xFF101214),
                        Color(0xFF3A0E14),
                    ),
                ),
            )
            .border(1.dp, MaterialTheme.colorScheme.outline)
            .padding(18.dp),
    ) {
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(bg)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            CompositionLocalProvider(
                LocalLayoutDirection provides LayoutDirection.Ltr,
            ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (showCover) {
                    Box(
                        Modifier.size(if (bigCover) 96.dp else 64.dp)
                            .background(
                                secondary.copy(alpha = 0.18f),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        when {
                            draft.emptyCover -> Unit // reserved empty space
                            coverBitmap != null -> Image(
                                bitmap = coverBitmap.asImageBitmap(),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                            else -> MaskDiscEmblem(
                                Modifier.size(if (bigCover) 72.dp else 48.dp),
                            )
                        }
                    }
                    Spacer(Modifier.size(14.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = title.ifBlank {
                            stringResource(R.string.widget_preview_title)
                        },
                        color = main,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (kind != WidgetLogic.Kind.COMPACT &&
                        kind != WidgetLogic.Kind.COVER_ONLY
                    ) {
                        val artistAlbum = listOf(artist, album)
                            .filter { it.isNotBlank() }
                            .joinToString(" - ")
                            .ifBlank {
                                stringResource(
                                    R.string.widget_preview_artist_album,
                                )
                            }
                        Text(
                            text = artistAlbum,
                            color = main.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (draft.queueInfo &&
                        (kind == WidgetLogic.Kind.LARGE ||
                            kind == WidgetLogic.Kind.QUEUE)
                    ) {
                        Text(
                            text = stringResource(
                                R.string.widget_preview_queue,
                            ),
                            color = main.copy(alpha = 0.72f),
                            maxLines = 1,
                        )
                    }
                }
                Icon(
                    Icons.Filled.Settings,
                    contentDescription = null,
                    tint = main.copy(alpha = 0.72f),
                    modifier = Modifier.size(20.dp),
                )
            }
            if (WidgetLogic.hasProgress(kind)) {
                Spacer(Modifier.size(10.dp))
                Box(
                    Modifier.fillMaxWidth().height(4.dp)
                        .background(main.copy(alpha = 0.25f)),
                ) {
                    Box(
                        Modifier.fillMaxWidth(0.35f).height(4.dp)
                            .background(secondary),
                    )
                }
            }
            Spacer(Modifier.size(8.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Filled.SkipPrevious,
                    contentDescription = stringResource(R.string.widget_previous),
                    tint = main,
                    modifier = Modifier.size(34.dp),
                )
                Spacer(Modifier.size(18.dp))
                Box(
                    Modifier.size(52.dp)
                        .clip(CircleShape)
                        .border(2.dp, secondary, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (playing) Icons.Filled.Pause
                        else Icons.Filled.PlayArrow,
                        contentDescription = stringResource(
                            R.string.widget_play_pause,
                        ),
                        tint = secondary,
                        modifier = Modifier.size(32.dp),
                    )
                }
                Spacer(Modifier.size(18.dp))
                Icon(
                    Icons.Filled.SkipNext,
                    contentDescription = stringResource(R.string.widget_next),
                    tint = main,
                    modifier = Modifier.size(34.dp),
                )
                Spacer(Modifier.size(18.dp))
                Icon(
                    if (favorite) Icons.Filled.Favorite
                    else Icons.Filled.FavoriteBorder,
                    contentDescription = stringResource(
                        R.string.widget_favorite_add,
                    ),
                    tint = if (favorite) secondary else main,
                    modifier = Modifier.size(28.dp),
                )
            }
            }
        }
    }
}

/** One big labeled color swatch; checkerboard shows through alpha. */
@Composable
private fun WidgetColorSwatch(
    labelRes: Int,
    color: Int,
    defaultColor: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val label = stringResource(labelRes)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
        )
        Spacer(Modifier.size(8.dp))
        Box(
            Modifier.size(72.dp)
                .border(
                    width = if (selected) 3.dp else 1.dp,
                    color = if (selected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.outline
                    },
                )
                .clickable(onClick = onClick)
                .semantics { contentDescription = label },
        ) {
            Checkerboard(Modifier.fillMaxSize())
            Box(
                Modifier.fillMaxSize()
                    .background(Color(if (color != 0) color else defaultColor)),
            )
        }
    }
}

@Composable
private fun Checkerboard(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val cell = size.minDimension / 6f
        val light = Color(0xFFF2F3F5)
        val dark = Color(0xFF9AA3AD)
        var row = 0
        var y = 0f
        while (y < size.height) {
            var col = 0
            var x = 0f
            while (x < size.width) {
                drawRect(
                    color = if ((row + col) % 2 == 0) light else dark,
                    topLeft = Offset(x, y),
                    size = androidx.compose.ui.geometry.Size(cell, cell),
                )
                x += cell
                col++
            }
            y += cell
            row++
        }
    }
}

/**
 * Picker panel for one color slot: theme/default, transparent, the
 * swatch palette, and an alpha (opacity) slider. Picking a palette
 * color keeps the current alpha unless it was fully transparent.
 */
@Composable
private fun WidgetColorPickerPanel(
    color: Int,
    defaultColor: Int,
    onColorChange: (Int) -> Unit,
) {
    val transparentLabel = stringResource(R.string.widget_config_transparent)
    val effective = if (color != 0) color else defaultColor
    val alphaPercent = (WidgetColorLogic.alphaOf(effective) * 100) / 255
    Column(
        Modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(1.dp, MaterialTheme.colorScheme.outline)
            .padding(14.dp),
    ) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .border(
                        width = if (color == 0) 3.dp else 1.dp,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    .clickable { onColorChange(0) }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                Text(stringResource(R.string.widget_config_color_theme))
            }
            Spacer(Modifier.size(8.dp))
            Box(
                Modifier.size(40.dp)
                    .border(
                        width = if (WidgetColorLogic.isTransparent(color)) {
                            3.dp
                        } else {
                            1.dp
                        },
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    .clickable {
                        onColorChange(WidgetColorLogic.transparent(effective))
                    }
                    .semantics {
                        contentDescription = transparentLabel
                    },
            ) {
                Checkerboard(Modifier.fillMaxSize())
            }
            Spacer(Modifier.size(8.dp))
            WidgetPrefs.COLOR_PALETTE.filter { it != 0 }.forEach { swatch ->
                Box(
                    Modifier.size(40.dp)
                        .background(Color(swatch))
                        .border(
                            width = if (
                                (color and 0x00FFFFFF) ==
                                (swatch and 0x00FFFFFF) && color != 0
                            ) {
                                3.dp
                            } else {
                                1.dp
                            },
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        .clickable {
                            val alpha = WidgetColorLogic.alphaOf(effective)
                            onColorChange(
                                WidgetColorLogic.withAlpha(
                                    swatch,
                                    if (alpha == 0) 255 else alpha,
                                ),
                            )
                        },
                )
                Spacer(Modifier.size(8.dp))
            }
        }
        Spacer(Modifier.size(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(
                    R.string.widget_config_color_opacity,
                    alphaPercent,
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.size(12.dp))
            Slider(
                value = alphaPercent.toFloat(),
                onValueChange = { percent ->
                    onColorChange(
                        WidgetColorLogic.withAlpha(
                            effective,
                            (percent.toInt().coerceIn(0, 100) * 255) / 100,
                        ),
                    )
                },
                valueRange = 0f..100f,
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            text = stringResource(R.string.widget_config_transparent),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun WidgetCheckboxRow(
    labelRes: Int,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/**
 * Quick-settings Tiles (batch E): the main tile toggles playback; the
 * platform gives a tile one click, so next/previous are their own
 * secondary tiles the user can add beside it.
 */
abstract class NavoraBaseTileService : TileService() {

    protected abstract val command: String
    protected abstract val labelRes: Int

    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        runCatching {
            sendPlaybackCommand(applicationContext, command)
        }.onFailure { Log.e(TAG, "Tile $command failed", it) }
        // The service broadcast refreshes us; also paint optimistically.
        refreshTile()
    }

    private fun refreshTile() {
        runCatching {
            val tile = qsTile ?: return
            val state = WidgetPrefs.lastState(this)
            tile.label = getString(labelRes)
            tile.state = if (state.playing) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            if (Build.VERSION.SDK_INT >= 29) {
                tile.subtitle = when {
                    state.title.isNotBlank() -> state.title
                    state.playing -> getString(R.string.tile_subtitle_playing)
                    else -> getString(R.string.tile_subtitle_paused)
                }
            }
            tile.updateTile()
        }.onFailure { Log.e(TAG, "Tile refresh failed", it) }
    }

    private companion object {
        const val TAG = "NavoraTile"
    }
}

class NavoraTileService : NavoraBaseTileService() {
    override val command: String = "TOGGLE"
    override val labelRes: Int = R.string.tile_label
}

class NavoraNextTileService : NavoraBaseTileService() {
    override val command: String = "NEXT"
    override val labelRes: Int = R.string.tile_next_label
}

class NavoraPreviousTileService : NavoraBaseTileService() {
    override val command: String = "PREVIOUS"
    override val labelRes: Int = R.string.tile_previous_label
}
