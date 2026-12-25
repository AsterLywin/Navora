package io.github.asterlywin.navora

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.asterlywin.navora.core.settingsschema.NavoraSettings
import io.github.asterlywin.navora.player.api.ControlBus
import io.github.asterlywin.navora.player.api.ControlSettings
import io.github.asterlywin.navora.player.api.DspBus
import io.github.asterlywin.navora.player.api.StreamBus
import io.github.asterlywin.navora.player.api.StreamSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private val Context.dataStore by preferencesDataStore(name = "navora_settings")

/**
 * Persists [NavoraSettings] in DataStore as the schema's flat string map, and mirrors
 * DSP values into [DspBus] so the playback service reshapes audio live. Language is
 * also mirrored to plain preferences so the activity can apply it before first draw.
 */
class SettingsStore(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val _settings = MutableStateFlow(NavoraSettings())
    val settings: StateFlow<NavoraSettings> = _settings

    init {
        scope.launch {
            // A corrupted DataStore file throws IOException here; defaults
            // beat a crash loop on every launch.
            val prefs = runCatching { context.dataStore.data.first() }
                .onFailure { Log.e(TAG, "Reading settings failed, using defaults", it) }
                .getOrNull() ?: return@launch
            val map = prefs.asMap().entries
                .mapNotNull { (key, value) -> (value as? String)?.let { key.name to it } }
                .toMap()
            apply(NavoraSettings.fromMap(map), persist = false)
        }
    }

    fun update(transform: (NavoraSettings) -> NavoraSettings) {
        apply(transform(_settings.value), persist = true)
    }

    private fun apply(settings: NavoraSettings, persist: Boolean) {
        _settings.value = settings
        DspBus.settings.value = settings.dsp
        ControlBus.settings.value = ControlSettings(
            resumeOnHeadsetConnect = settings.resumeOnHeadsetConnect,
            pauseOnHeadsetDisconnect = settings.pauseOnHeadsetDisconnect,
            resumeOnBluetoothConnect = settings.resumeOnBluetoothConnect,
            pauseOnBluetoothDisconnect = settings.pauseOnBluetoothDisconnect,
            headsetDoublePressNext = settings.headsetDoublePressNext,
            seekStepSeconds = settings.seekStepSeconds,
            pauseOnMute = settings.pauseOnMute,
            playOnUnmute = settings.playOnUnmute,
            headsetTriplePressPrev = settings.headsetTriplePressPrev,
            jumpBackAfterLongPause = settings.jumpBackAfterLongPause,
            autoBookmarkThresholdSeconds = settings.autoBookmarkThresholdSeconds,
            autoCloseIdleMinutes = settings.autoCloseIdleMinutes,
            showLibraryInAuto = settings.showLibraryInAuto,
            showFavoritesInAuto = settings.showFavoritesInAuto,
            showFoldersInAuto = settings.showFoldersInAuto,
        ).sanitized()
        StreamBus.settings.value = StreamSettings(
            bufferSeconds = settings.streamBufferSeconds,
            reconnect = settings.streamReconnect,
            reconnectAttempts = settings.streamReconnectAttempts,
            networkTimeoutSeconds = settings.networkTimeoutSeconds,
        ).sanitized()
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LANGUAGE, settings.language.name)
            .apply()
        if (persist) {
            val map = settings.toMap()
            scope.launch {
                runCatching {
                    context.dataStore.edit { prefs ->
                        map.forEach { (key, value) -> prefs[stringPreferencesKey(key)] = value }
                    }
                }.onFailure { Log.e(TAG, "Saving settings failed", it) }
            }
        }
    }

    companion object {
        private const val TAG = "SettingsStore"
        const val PREFS_NAME = "navora_bootstrap"
        const val KEY_LANGUAGE = "language"
    }
}
