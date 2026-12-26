package io.github.asterlywin.navora

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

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
