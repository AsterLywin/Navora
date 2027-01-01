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
import android.service.quicksettings.TileService
import android.util.Log
import android.util.Size
import android.view.View
import android.widget.RemoteViews
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import io.github.asterlywin.navora.player.api.PlaybackBus
import io.github.asterlywin.navora.player.service.PlaybackService
import java.util.concurrent.Executors
import kotlin.concurrent.thread

/**
 * The exported widget provider: only APPWIDGET_UPDATE (plus the lifecycle
 * actions AppWidgetProvider dispatches itself). Click and surface-update
 * broadcasts go to the non-exported [NavoraWidgetActionReceiver], so other
 * apps cannot drive playback through the widget.
 */
class NavoraWidgetProvider : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED ||
            intent.action == Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            // Fresh process after boot/update: repaint reconciled state
            // (dead player shows play, never a stale pause).
            refreshAll(context)
            return
        }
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

        /**
         * Scaled variants by "uri@sizePx", LRU-bounded. Repaints (the
         * 15 s progress ticker, surface updates) used to re-run
         * createScaledBitmap from the largest decode on every paint
         * of a smaller widget; each size now scales once per cover.
         */
        private val scaledArtworkCache =
            object : LinkedHashMap<String, Bitmap>(8, 0.75f, true) {
                override fun removeEldestEntry(
                    eldest: MutableMap.MutableEntry<String, Bitmap>,
                ): Boolean = size > 12
            }

        /**
         * Artwork URIs whose decode already failed in this process
         * (corrupt embedded JPEG). The 15 s progress ticker must
         * not re-run the failing decode on every repaint; the
         * placeholder paints instead. Cleared on artwork reload.
         */
        private val failedArtworkUris: MutableSet<String> =
            java.util.Collections.synchronizedSet(LinkedHashSet())

        @Volatile
        private var failedClearedForGeneration: Long =
            io.github.asterlywin.navora.core.media.ArtworkReloadSignal
                .currentGeneration()

        internal fun isWidgetArtworkKnownFailed(uri: String): Boolean {
            val generation =
                io.github.asterlywin.navora.core.media.ArtworkReloadSignal
                    .currentGeneration()
            if (generation != failedClearedForGeneration) {
                failedClearedForGeneration = generation
                failedArtworkUris.clear()
                return false
            }
            return uri in failedArtworkUris
        }

        /** Returns true only the first time [uri] is recorded. */
        internal fun markWidgetArtworkFailed(uri: String): Boolean =
            synchronized(failedArtworkUris) {
                if (failedArtworkUris.size >= 512) failedArtworkUris.clear()
                failedArtworkUris.add(uri)
            }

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

        /**
         * Repaint only widgets that paint progress (ticker path):
         * compact/cover/queue widgets show nothing time-based, so
         * repainting them every 15 s is pure RemoteViews churn.
         */
        fun refreshProgressWidgets(context: Context) {
            val appContext = context.applicationContext
            refreshExecutor.execute {
                runCatching {
                    val manager = AppWidgetManager.getInstance(appContext)
                    val ids = manager.getAppWidgetIds(
                        ComponentName(appContext, NavoraWidgetProvider::class.java),
                    )
                    ids.filter {
                        WidgetLogic.hasProgress(
                            WidgetLogic.kindForStyle(
                                WidgetPrefs.style(appContext, it),
                            ),
                        )
                    }.forEach { updateWidget(appContext, manager, it) }
                }.onFailure { Log.e(TAG, "Widget progress refresh failed", it) }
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
                // Reference-player color model: background / main / secondary,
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
                    actionIntent(context, "TOGGLE", 1),
                )
                views.setOnClickPendingIntent(
                    R.id.widget_next,
                    actionIntent(context, "NEXT", 2),
                )
                views.setOnClickPendingIntent(
                    R.id.widget_previous,
                    actionIntent(context, "PREVIOUS", 3),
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
                // classic-style hide-cover: the text column takes the space.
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
                actionIntent(context, "TOGGLE_FAVORITE", 7),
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
                actionIntent(context, "SEEK_BACKWARD", 8),
            )
            views.setOnClickPendingIntent(
                R.id.widget_seek_forward,
                actionIntent(context, "SEEK_FORWARD", 9),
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
                actionIntent(context, "TOGGLE_SHUFFLE", 5),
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
                actionIntent(context, "CYCLE_REPEAT", 6),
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

        /**
         * Cold-safe command intent: a foreground-service PendingIntent
         * straight to [PlaybackService], so a click after process
         * death starts the service directly. The old broadcast-
         * receiver trampoline could be refused on Android 12+/MIUI
         * (ForegroundServiceStartNotAllowedException, swallowed) and
         * the click did nothing. Distinct request code per command.
         */
        private fun actionIntent(context: Context, command: String, requestCode: Int): PendingIntent =
            widgetCommandPendingIntent(context, command, requestCode)

        /**
         * Decode a cover at widget size in this process. Returns null on
         * any failure (deleted album, unreadable URI) so the caller paints
         * the placeholder drawable instead.
         */
        private fun decodeArtwork(context: Context, artworkUri: String, sizePx: Int): Bitmap? {
            if (isWidgetArtworkKnownFailed(artworkUri)) return null
            val scaledKey = "$artworkUri@$sizePx"
            synchronized(artworkLock) {
                scaledArtworkCache[scaledKey]?.let { return it }
            }
            cachedArtwork?.let { (uri, bitmap) ->
                if (uri == artworkUri && bitmap.width >= sizePx) {
                    return scaledVariant(scaledKey, bitmap, sizePx)
                }
            }
            synchronized(artworkLock) {
                scaledArtworkCache[scaledKey]?.let { return it }
                cachedArtwork?.let { (uri, bitmap) ->
                    if (uri == artworkUri && bitmap.width >= sizePx) {
                        return scaledVariantLocked(scaledKey, bitmap, sizePx)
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
                    scaledArtworkCache[scaledKey] = bitmap
                } else if (markWidgetArtworkFailed(artworkUri)) {
                    Log.w(
                        TAG,
                        "Widget artwork undecodable; placeholder from now on",
                    )
                }
                return bitmap
            }
        }

        /**
         * [bitmap] at [sizePx], scaled once and cached under
         * [scaledKey]. A source within 2x of the target ships as-is
         * (RemoteViews scales it); larger sources scale down once.
         */
        private fun scaledVariant(
            scaledKey: String,
            bitmap: Bitmap,
            sizePx: Int,
        ): Bitmap = synchronized(artworkLock) {
            scaledVariantLocked(scaledKey, bitmap, sizePx)
        }

        /** [scaledVariant] with [artworkLock] already held. */
        private fun scaledVariantLocked(
            scaledKey: String,
            bitmap: Bitmap,
            sizePx: Int,
        ): Bitmap {
            scaledArtworkCache[scaledKey]?.let { return it }
            val variant = if (bitmap.width > sizePx * 2) {
                runCatching {
                    Bitmap.createScaledBitmap(bitmap, sizePx, sizePx, true)
                }.getOrNull() ?: bitmap
            } else {
                bitmap
            }
            scaledArtworkCache[scaledKey] = variant
            return variant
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
                        // The prefs snapshot keeps 50 rows; slice
                        // before mapping so a huge queue is not mapped
                        // whole on every surface broadcast.
                        val queue = PlaybackBus.state.value.queue.take(50)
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
            NavoraWidgetProvider.refreshProgressWidgets(context)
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

