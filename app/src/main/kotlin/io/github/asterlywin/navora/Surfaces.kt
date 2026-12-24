package io.github.asterlywin.navora

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.asterlywin.navora.player.api.PlaybackBus
import io.github.asterlywin.navora.player.service.PlaybackService
import io.github.asterlywin.navora.player.service.ServicePlaybackController

/**
 * Phase 5 system surfaces: home-screen widget (+ configuration), quick
 * settings Tile. Both read the latest playback snapshot and send commands
 * through the same controller the UI uses; an empty queue, a deleted track
 * or a dead process are normal states, never crashes.
 */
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
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("style_$widgetId", style)
            .putBoolean("artwork_$widgetId", artwork)
            .apply()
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
        // The in-process bus is fresher when the service is alive.
        val live = PlaybackBus.state.value
        if (live.currentTrack != null || PlaybackService.instance.value != null) {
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

class NavoraWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        appWidgetIds.forEach { id -> updateWidget(context, appWidgetManager, id) }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        appWidgetIds.forEach { WidgetPrefs.remove(context, it) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        runCatching {
            when (intent.action) {
                ACTION_TOGGLE -> controller(context).togglePlayPause()
                ACTION_NEXT -> controller(context).next()
                ACTION_PREVIOUS -> controller(context).previous()
                PlaybackService.ACTION_SURFACE_UPDATE -> {
                    WidgetPrefs.saveLastState(
                        context,
                        title = intent.getStringExtra(PlaybackService.EXTRA_TITLE).orEmpty(),
                        artist = intent.getStringExtra(PlaybackService.EXTRA_ARTIST).orEmpty(),
                        artwork = intent.getStringExtra(PlaybackService.EXTRA_ARTWORK),
                        playing = intent.getBooleanExtra(PlaybackService.EXTRA_PLAYING, false),
                        hasTrack = intent.getBooleanExtra(PlaybackService.EXTRA_HAS_TRACK, false),
                    )
                    refreshAll(context)
                    TileService.requestListeningState(
                        context,
                        ComponentName(context, NavoraTileService::class.java),
                    )
                }
            }
        }.onFailure { Log.e(TAG, "Widget action failed", it) }
    }

    private fun controller(context: Context): ServicePlaybackController =
        ServicePlaybackController(context.applicationContext)

    companion object {
        private const val TAG = "NavoraWidget"
        const val ACTION_TOGGLE = "io.github.asterlywin.navora.action.WIDGET_TOGGLE"
        const val ACTION_NEXT = "io.github.asterlywin.navora.action.WIDGET_NEXT"
        const val ACTION_PREVIOUS = "io.github.asterlywin.navora.action.WIDGET_PREVIOUS"

        fun refreshAll(context: Context) {
            runCatching {
                val manager = AppWidgetManager.getInstance(context)
                val ids = manager.getAppWidgetIds(
                    ComponentName(context, NavoraWidgetProvider::class.java),
                )
                ids.forEach { updateWidget(context, manager, it) }
            }.onFailure { Log.e(TAG, "Widget refresh failed", it) }
        }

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
                    if (WidgetPrefs.showArtwork(context, widgetId) && !artwork.isNullOrBlank()) {
                        runCatching {
                            views.setImageViewUri(R.id.widget_artwork, Uri.parse(artwork))
                        }.onFailure {
                            views.setImageViewResource(R.id.widget_artwork, R.mipmap.ic_launcher)
                        }
                    } else {
                        views.setImageViewResource(R.id.widget_artwork, R.mipmap.ic_launcher)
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
                Intent(context, NavoraWidgetProvider::class.java).setAction(action),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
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
                    var style by remember {
                        mutableStateOf(WidgetPrefs.style(this, widgetId))
                    }
                    var artwork by remember {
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
                                NavoraWidgetProvider.updateWidget(
                                    this@WidgetConfigActivity,
                                    AppWidgetManager.getInstance(this@WidgetConfigActivity),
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
            ServicePlaybackController(applicationContext).togglePlayPause()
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
