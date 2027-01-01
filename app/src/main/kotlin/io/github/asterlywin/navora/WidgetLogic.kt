package io.github.asterlywin.navora

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.service.quicksettings.Tile
import android.widget.RemoteViews
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import io.github.asterlywin.navora.core.model.BackupWidgetConfig
import io.github.asterlywin.navora.player.api.PlaybackBus
import io.github.asterlywin.navora.player.service.PlaybackService

/**
 * Phase 5 system surfaces: home-screen widget (+ configuration), quick
 * settings Tile. Both read the latest playback snapshot and send commands
 * straight to [PlaybackService] as foreground-service intents, so a click
 * still works after process death (a throwaway in-process controller lost
 * the command when the service was not already running). An empty queue, a
 * deleted track or a dead process are normal states, never crashes.
 *
 * Widget (W1/the reference player expansion + batch E): one size-aware provider with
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
internal fun sendPlaybackCommand(context: Context, command: String) {
    val intent = Intent(context, PlaybackService::class.java).apply {
        action = PlaybackService.ACTION_COMMAND
        putExtra(PlaybackService.EXTRA_COMMAND, command)
    }
    // Tile clicks only: widget buttons use a getForegroundService
    // PendingIntent straight to the service (see WidgetProvider), so a
    // cold click never trampolines through a broadcast receiver, which
    // Android 12+/MIUI can refuse with
    // ForegroundServiceStartNotAllowedException.
    runCatching { ContextCompat.startForegroundService(context, intent) }
        .onFailure {
            android.util.Log.e("NavoraWidget", "Tile command $command failed", it)
        }
}

/**
 * Cold-safe widget command intent: foreground-service PendingIntent
 * straight to [PlaybackService] (see WidgetProvider.actionIntent).
 */
internal fun widgetCommandPendingIntent(
    context: Context,
    command: String,
    requestCode: Int,
): android.app.PendingIntent = android.app.PendingIntent.getForegroundService(
    context,
    requestCode,
    Intent(context, PlaybackService::class.java).apply {
        action = PlaybackService.ACTION_COMMAND
        putExtra(PlaybackService.EXTRA_COMMAND, command)
    },
    android.app.PendingIntent.FLAG_UPDATE_CURRENT or
        android.app.PendingIntent.FLAG_IMMUTABLE,
)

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


    /**
     * Canonical structure of one widget kind: the single source both
     * the RemoteViews layouts and the config preview render from, so
     * preview and painted widget can never drift apart. Physical order
     * is left-to-right in every language (root layoutDirection=ltr):
     * artwork, title/artist, transport prev/play/next, favorite last.
     * Button sizes are uniform: side 44dp, play 52dp (compact 40/48
     * where the box is smallest).
     */
    data class Spec(
        val artwork: Boolean,
        val coverDp: Int,
        val artist: Boolean,
        val album: Boolean,
        val queueInfo: Boolean,
        val progress: Boolean,
        val shuffle: Boolean,
        val repeat: Boolean,
        val favorite: Boolean,
        val seekButtons: Boolean,
        val queueList: Boolean,
        /** Transport on its own row below; false = right of the title. */
        val transportBelow: Boolean,
        val sideButtonDp: Int,
        val playButtonDp: Int,
    )

    fun spec(kind: Kind): Spec = when (kind) {
        Kind.COMPACT -> Spec(
            artwork = false, coverDp = 0, artist = false, album = false,
            queueInfo = false, progress = false, shuffle = false,
            repeat = false, favorite = true, seekButtons = false,
            queueList = false, transportBelow = false,
            sideButtonDp = 40, playButtonDp = 48,
        )
        Kind.STANDARD -> Spec(
            artwork = true, coverDp = 56, artist = true, album = false,
            queueInfo = false, progress = false, shuffle = false,
            repeat = false, favorite = false, seekButtons = false,
            queueList = false, transportBelow = false,
            sideButtonDp = 44, playButtonDp = 52,
        )
        Kind.LARGE -> Spec(
            artwork = true, coverDp = 84, artist = true, album = true,
            queueInfo = true, progress = true, shuffle = true,
            repeat = true, favorite = true, seekButtons = true,
            queueList = false, transportBelow = true,
            sideButtonDp = 44, playButtonDp = 52,
        )
        Kind.COVER_ONLY -> Spec(
            artwork = true, coverDp = 0, artist = false, album = false,
            queueInfo = false, progress = false, shuffle = false,
            repeat = false, favorite = false, seekButtons = false,
            queueList = false, transportBelow = true,
            sideButtonDp = 44, playButtonDp = 52,
        )
        Kind.TEXT_ONLY -> Spec(
            artwork = false, coverDp = 0, artist = true, album = true,
            queueInfo = false, progress = true, shuffle = false,
            repeat = false, favorite = true, seekButtons = false,
            queueList = false, transportBelow = true,
            sideButtonDp = 44, playButtonDp = 52,
        )
        Kind.LARGE_COVER -> Spec(
            artwork = true, coverDp = 0, artist = true, album = false,
            queueInfo = false, progress = true, shuffle = true,
            repeat = true, favorite = true, seekButtons = false,
            queueList = false, transportBelow = true,
            sideButtonDp = 44, playButtonDp = 52,
        )
        Kind.QUEUE -> Spec(
            artwork = true, coverDp = 48, artist = true, album = false,
            queueInfo = false, progress = false, shuffle = false,
            repeat = false, favorite = false, seekButtons = false,
            queueList = true, transportBelow = false,
            sideButtonDp = 44, playButtonDp = 52,
        )
    }

    /**
     * Reconcile the persisted snapshot with the live player for one
     * paint: live state wins while the service is alive; a dead
     * service is never "playing" (keep the last track so play resumes
     * it); a live-but-still-restoring service with no track yet keeps
     * the snapshot's track info instead of blanking the widget.
     */
    fun reconcile(
        snapshot: WidgetPrefs.LastState,
        live: WidgetPrefs.LastState?,
    ): WidgetPrefs.LastState = when {
        live == null -> snapshot.copy(playing = false)
        !live.hasTrack && snapshot.hasTrack ->
            snapshot.copy(playing = false)
        else -> live
    }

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
     * Wall-clock time a live snapshot's position was sampled, from the
     * state's uptime sample stamp. The service publishes the position
     * only every ~5s with no foreground UI, so stamping the snapshot
     * "now" would make [effectivePositionMs] under-report by up to
     * that staleness; back-dating by the sample age keeps the widget
     * exact at any publish cadence. Unknown stamp (0) = now.
     */
    fun snapshotSavedAtMs(
        nowMs: Long,
        positionSampledAtUptimeMs: Long,
        nowUptimeMs: Long,
    ): Long {
        if (positionSampledAtUptimeMs <= 0L) return nowMs
        val ageMs = (nowUptimeMs - positionSampledAtUptimeMs)
            .coerceAtLeast(0L)
        return nowMs - ageMs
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
 * Widget color decisions (the reference player config model): background / main /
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

    /** Always leave the album-cover space empty (the reference player checkbox). */
    fun emptyCover(context: Context, widgetId: Int): Boolean =
        booleanPref(context, widgetId, "empty_cover", "default_empty_cover")

    /** Auto-adjust widget colors from the album cover (the reference player checkbox). */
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
        val snapshot = LastState(
            title = prefs.getString("last_title", "").orEmpty(),
            artist = prefs.getString("last_artist", "").orEmpty(),
            artwork = prefs.getString("last_artwork", null),
            playing = prefs.getBoolean("last_playing", false),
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
        // The in-process bus is only trustworthy while the service that
        // feeds it is alive; reconcile() decides snapshot vs live.
        val live = if (PlaybackService.instance.value != null) {
            val state = PlaybackBus.state.value
            LastState(
                title = state.currentTrack?.title.orEmpty(),
                artist = state.currentTrack?.artistDisplay.orEmpty(),
                artwork = state.currentTrack?.artworkUri,
                playing = state.isPlaying,
                hasTrack = state.currentTrack != null,
                album = state.currentTrack?.album.orEmpty(),
                streamTitle = state.streamTitle,
                shuffle = state.shuffle,
                repeat = state.repeat.name,
                favorite = state.currentTrack?.isFavorite == true,
                positionMs = state.positionMs,
                durationMs = state.durationMs,
                queueIndex = state.currentIndex,
                queueCount = state.queue.size,
                savedAtMs = WidgetLogic.snapshotSavedAtMs(
                    nowMs = System.currentTimeMillis(),
                    positionSampledAtUptimeMs =
                        state.positionSampledAtUptimeMs,
                    nowUptimeMs = android.os.SystemClock.uptimeMillis(),
                ),
            )
        } else {
            null
        }
        return WidgetLogic.reconcile(snapshot, live)
    }
}
