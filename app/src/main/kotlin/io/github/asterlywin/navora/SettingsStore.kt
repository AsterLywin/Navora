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
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private val Context.dataStore by preferencesDataStore(name = "navora_settings")

/** Keys whose value differs between two flat settings maps (pure, tested). */
internal fun changedSettingKeys(
    previous: Map<String, String>,
    next: Map<String, String>,
): Map<String, String> = next.filter { (key, value) -> previous[key] != value }

/**
 * Persists [NavoraSettings] in DataStore as the schema's flat string map, and mirrors
 * DSP values into [DspBus] so the playback service reshapes audio live. Language is
 * also mirrored to plain preferences so the activity can apply it before first draw.
 *
 * Writes are coalesced: a slider drag fires update() per tick, and writing
 * the whole map to DataStore (plus a SharedPreferences edit) per tick was
 * pure churn — in-memory state and the buses still update immediately, only
 * the disk write waits [PERSIST_DEBOUNCE_MS] for the value to settle and
 * then writes just the changed keys. No-op updates (a stepped slider
 * reporting the same value) are dropped entirely.
 */
class SettingsStore(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val _settings = MutableStateFlow(NavoraSettings())
    val settings: StateFlow<NavoraSettings> = _settings

    private var loaded = false
    // Transforms applied before the initial load finished; replayed on top
    // of the loaded settings instead of being overwritten by them.
    private val pendingTransforms = mutableListOf<(NavoraSettings) -> NavoraSettings>()
    private var lastPersistedMap: Map<String, String> = emptyMap()
    private var persistJob: Job? = null
    private var lastLanguageName: String? = null

    init {
        scope.launch {
            // A corrupted DataStore file throws IOException here; defaults
            // beat a crash loop on every launch.
            val prefs = runCatching { context.dataStore.data.first() }
                .onFailure { Log.e(TAG, "Reading settings failed, using defaults", it) }
                .getOrNull()
            val map = prefs?.asMap()?.entries
                ?.mapNotNull { (key, value) -> (value as? String)?.let { key.name to it } }
                ?.toMap()
                ?: emptyMap()
            var initial = NavoraSettings.fromMap(map)
            lastPersistedMap = initial.toMap()
            loaded = true
            if (pendingTransforms.isEmpty()) {
                apply(initial, persist = false)
            } else {
                // The user changed something against the defaults before
                // the load landed; replay those transforms on the real
                // settings so neither side is lost.
                pendingTransforms.forEach { initial = it(initial) }
                pendingTransforms.clear()
                apply(initial, persist = true)
            }
        }
    }

    fun update(transform: (NavoraSettings) -> NavoraSettings) {
        if (!loaded) pendingTransforms += transform
        val next = transform(_settings.value)
        // Stepped sliders repeat the same value many ticks in a row; an
        // equal settings object must not re-emit, re-mirror or re-persist.
        if (next == _settings.value) return
        apply(next, persist = true)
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
            resumeOnStart = settings.resumeOnStart,
            sleepTimerMinutes = settings.sleepTimerMinutes,
            playPauseFadeMs = settings.playPauseFadeMs,
            headsetSinglePress = settings.headsetSinglePress,
            headsetDoublePress = settings.headsetDoublePress,
            headsetTriplePress = settings.headsetTriplePress,
        ).sanitized()
        StreamBus.settings.value = StreamSettings(
            bufferSeconds = settings.streamBufferSeconds,
            reconnect = settings.streamReconnect,
            reconnectAttempts = settings.streamReconnectAttempts,
            networkTimeoutSeconds = settings.networkTimeoutSeconds,
            userAgent = settings.userAgent.headerValue(),
        ).sanitized()
        // Bootstrap language mirror: only when it actually changed, not on
        // every slider tick.
        if (settings.language.name != lastLanguageName) {
            lastLanguageName = settings.language.name
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_LANGUAGE, settings.language.name)
                .apply()
        }
        if (persist) schedulePersist(settings)
    }

    private fun schedulePersist(settings: NavoraSettings) {
        persistJob?.cancel()
        persistJob = scope.launch(Dispatchers.IO) {
            delay(PERSIST_DEBOUNCE_MS)
            val map = settings.toMap()
            val changed = changedSettingKeys(lastPersistedMap, map)
            if (changed.isEmpty()) return@launch
            runCatching {
                context.dataStore.edit { prefs ->
                    changed.forEach { (key, value) ->
                        prefs[stringPreferencesKey(key)] = value
                    }
                }
            }.onSuccess {
                lastPersistedMap = map
            }.onFailure { Log.e(TAG, "Saving settings failed", it) }
        }
    }

    companion object {
        private const val TAG = "SettingsStore"
        private const val PERSIST_DEBOUNCE_MS = 300L
        const val PREFS_NAME = "navora_bootstrap"
        const val KEY_LANGUAGE = "language"
    }
}
