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
import android.os.Build
import android.os.Bundle
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log
import android.util.Size
import android.widget.RemoteViews
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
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

object WidgetPrefs {
    private const val PREFS = "navora_widget"
    const val STYLE_FULL = "full"
    const val STYLE_COMPACT = "compact"

    fun style(context: Context, widgetId: Int): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString("style_$widgetId", STYLE_FULL) ?: STYLE_FULL

    fun showArtwork(context: Context, widgetId: Int): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean("artwork_$widgetId", true)

    fun save(context: Context, widgetId: Int, style: String, artwork: Boolean) {
        // commit(), not apply(): the config activity finishes right after
        // saving and the widget host may repaint (or the process may die)
        // before an async apply() reaches disk.
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("style_$widgetId", style)
            .putBoolean("artwork_$widgetId", artwork)
            .commit()
    }

    fun remove(context: Context, widgetId: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove("style_$widgetId").remove("artwork_$widgetId").apply()
    }

    /** Last shown state, so a fresh process still paints the right thing. */
    fun saveLastState(
        context: Context,
        title: String,
        artist: String,
        artwork: String?,
        playing: Boolean,
        hasTrack: Boolean,
    ) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("last_title", title)
            .putString("last_artist", artist)
            .putString("last_artwork", artwork)
            .putBoolean("last_playing", playing)
            .putBoolean("last_has_track", hasTrack)
            .apply()
    }

    data class LastState(
        val title: String,
        val artist: String,
        val artwork: String?,
        val playing: Boolean,
        val hasTrack: Boolean,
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
            )
        }
        return LastState(
            title = prefs.getString("last_title", "").orEmpty(),
            artist = prefs.getString("last_artist", "").orEmpty(),
            artwork = prefs.getString("last_artwork", null),
            playing = false, // a dead process is not playing
            hasTrack = prefs.getBoolean("last_has_track", false),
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

        /** Last decoded cover, keyed by artwork URI, to skip re-decodes. */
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
                val compact = WidgetPrefs.style(context, widgetId) == WidgetPrefs.STYLE_COMPACT
                val views = RemoteViews(
                    context.packageName,
                    if (compact) R.layout.widget_compact else R.layout.widget_full,
                )
                views.setTextViewText(
                    R.id.widget_title,
                    state.title.ifBlank { context.getString(R.string.widget_empty_title) },
                )
                if (!compact) {
                    views.setTextViewText(
                        R.id.widget_artist,
                        state.artist.ifBlank {
                            context.getString(R.string.widget_empty_artist)
                        },
                    )
                    val artwork = state.artwork
                    val bitmap = if (
                        WidgetPrefs.showArtwork(context, widgetId) && !artwork.isNullOrBlank()
                    ) {
                        decodeArtwork(context, artwork)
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
                views.setImageViewResource(
                    R.id.widget_play_pause,
                    if (state.playing) R.drawable.ic_widget_pause else R.drawable.ic_widget_play,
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
        private fun decodeArtwork(context: Context, artworkUri: String): Bitmap? {
            cachedArtwork?.let { (uri, bitmap) ->
                if (uri == artworkUri) return bitmap
            }
            synchronized(artworkLock) {
                cachedArtwork?.let { (uri, bitmap) ->
                    if (uri == artworkUri) return bitmap
                }
                val uri = runCatching { Uri.parse(artworkUri) }.getOrNull() ?: return null
                val bitmap = runCatching {
                    if (Build.VERSION.SDK_INT >= 29) {
                        context.contentResolver.loadThumbnail(uri, Size(192, 192), null)
                    } else {
                        decodeSampled(context, uri)
                    }
                }.getOrNull() ?: runCatching {
                    // loadThumbnail only serves MediaStore items; embedded
                    // or file artwork still decodes from the stream.
                    decodeSampled(context, uri)
                }.getOrNull()
                if (bitmap != null) cachedArtwork = artworkUri to bitmap
                return bitmap
            }
        }

        /** Bounds-then-sample decode, for pre-29 and non-MediaStore URIs. */
        private fun decodeSampled(context: Context, uri: Uri): Bitmap? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            } ?: return null
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (
                bounds.outWidth / (sample * 2) >= 192 &&
                bounds.outHeight / (sample * 2) >= 192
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
                PlaybackService.ACTION_SURFACE_UPDATE -> {
                    // Persist synchronously (cheap), repaint off-thread.
                    WidgetPrefs.saveLastState(
                        context,
                        title = intent.getStringExtra(PlaybackService.EXTRA_TITLE).orEmpty(),
                        artist = intent.getStringExtra(PlaybackService.EXTRA_ARTIST).orEmpty(),
                        artwork = intent.getStringExtra(PlaybackService.EXTRA_ARTWORK),
                        playing = intent.getBooleanExtra(PlaybackService.EXTRA_PLAYING, false),
                        hasTrack = intent.getBooleanExtra(PlaybackService.EXTRA_HAS_TRACK, false),
                    )
                    TileService.requestListeningState(
                        context,
                        ComponentName(context, NavoraTileService::class.java),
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
    }
}

/** Widget configuration: full/compact style and artwork on/off, per widget. */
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
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    // rememberSaveable: a rotation must not reset the picks.
                    var style by rememberSaveable {
                        mutableStateOf(WidgetPrefs.style(this, widgetId))
                    }
                    var artwork by rememberSaveable {
                        mutableStateOf(WidgetPrefs.showArtwork(this, widgetId))
                    }
                    Column(Modifier.fillMaxSize().padding(24.dp)) {
                        Text(
                            text = stringResource(R.string.widget_config_title),
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Spacer(Modifier.size(16.dp))
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = style == WidgetPrefs.STYLE_FULL,
                                onClick = { style = WidgetPrefs.STYLE_FULL },
                            )
                            Text(stringResource(R.string.widget_config_full))
                        }
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = style == WidgetPrefs.STYLE_COMPACT,
                                onClick = { style = WidgetPrefs.STYLE_COMPACT },
                            )
                            Text(stringResource(R.string.widget_config_compact))
                        }
                        Spacer(Modifier.size(12.dp))
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.widget_config_artwork),
                                modifier = Modifier.weight(1f),
                            )
                            Switch(checked = artwork, onCheckedChange = { artwork = it })
                        }
                        Spacer(Modifier.size(24.dp))
                        Button(
                            onClick = {
                                WidgetPrefs.save(this@WidgetConfigActivity, widgetId, style, artwork)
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
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(R.string.widget_config_done))
                        }
                    }
                }
            }
        }
    }
}

/** Quick-settings Tile: shows playing state, tap toggles playback. */
class NavoraTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        runCatching {
            sendPlaybackCommand(applicationContext, "TOGGLE")
        }.onFailure { Log.e(TAG, "Tile toggle failed", it) }
        // The service broadcast refreshes us; also paint optimistically.
        refreshTile()
    }

    private fun refreshTile() {
        runCatching {
            val tile = qsTile ?: return
            val state = WidgetPrefs.lastState(this)
            tile.label = getString(R.string.tile_label)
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
