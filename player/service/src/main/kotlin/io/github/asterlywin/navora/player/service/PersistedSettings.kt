package io.github.asterlywin.navora.player.service

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.asterlywin.navora.core.settingsschema.NavoraSettings
import io.github.asterlywin.navora.player.api.ControlBus
import io.github.asterlywin.navora.player.api.DspBus
import io.github.asterlywin.navora.player.api.StreamBus
import io.github.asterlywin.navora.player.api.toControlSettings
import io.github.asterlywin.navora.player.api.toStreamSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The one DataStore delegate for settings. It lives in this module —
 * not in :app — because the playback service must read persisted
 * settings on a cold start (widget/headset/Android Auto in a fresh
 * process, audit item 1) and :app depends on this module, not the
 * reverse. Two delegates for the same file in one process throw, so
 * the app's SettingsStore uses [dataStore] here too.
 */
private val Context.navoraSettingsDataStore by preferencesDataStore(
    name = "navora_settings",
)

/**
 * Process-wide persisted-settings load + mirror, shared by the
 * service (cold start) and the app's SettingsStore (live edits).
 *
 * Whoever gets there first loads from disk; every publish mirrors
 * into the DSP/control/stream buses through the single mapping in
 * player:api, so the service behaves identically whether an Activity
 * ever opened. [loaded] is the gate cold decisions wait on
 * (resume-on-start, Auto visibility, headset actions, external-file
 * play-immediately): before it flips, bus values are defaults and
 * must not decide anything user-visible.
 */
object PersistedSettings {

    private const val TAG = "PersistedSettings"
    private const val LOAD_TIMEOUT_MS = 3_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _settings = MutableStateFlow<NavoraSettings?>(null)
    /** Latest known settings; null until the first load/publish. */
    val settings: StateFlow<NavoraSettings?> = _settings

    private val _loaded = MutableStateFlow(false)
    /** True once persisted settings (or honest defaults) are in. */
    val loaded: StateFlow<Boolean> = _loaded

    @Volatile
    private var loadStarted = false

    /** The shared DataStore; the app's SettingsStore writes through it. */
    fun dataStore(context: Context): DataStore<Preferences> =
        context.applicationContext.navoraSettingsDataStore

    /**
     * Start the one disk load if nobody has. Safe to call from the
     * service's onCreate, the Activity, and every cold entry point.
     * A corrupted file yields defaults, never a crash loop, and the
     * gate still opens so nothing waits forever.
     */
    fun ensureLoaded(context: Context) {
        if (loadStarted || _loaded.value) return
        synchronized(this) {
            if (loadStarted || _loaded.value) return
            loadStarted = true
        }
        val appContext = context.applicationContext
        scope.launch {
            val prefs = runCatching { dataStore(appContext).data.first() }
                .onFailure {
                    Log.e(TAG, "Reading settings failed, using defaults", it)
                }
                .getOrNull()
            val map = prefs?.asMap()?.entries
                ?.mapNotNull { (key, value) ->
                    (value as? String)?.let { key.name to it }
                }
                ?.toMap()
                ?: emptyMap()
            // A live publish (user already editing in the Activity)
            // is fresher than this disk snapshot; never overwrite it.
            if (!_loaded.value) {
                publish(NavoraSettings.fromMap(map), markLoaded = true)
            }
        }
    }

    /**
     * Wait (bounded) for the persisted load. Returns the settings,
     * or null on timeout — callers then proceed with bus defaults
     * rather than hanging a widget press or an Auto browse forever.
     */
    suspend fun awaitLoaded(
        context: Context,
        timeoutMs: Long = LOAD_TIMEOUT_MS,
    ): NavoraSettings? {
        ensureLoaded(context)
        if (_loaded.value) return _settings.value
        return withTimeoutOrNull(timeoutMs) {
            loaded.first { it }
            _settings.value
        }
    }

    /**
     * Publish settings and mirror them into the buses. The app's
     * SettingsStore calls this on every change; [markLoaded] is true
     * only when the value is known to include the persisted state
     * (a pre-load edit against defaults must not open the gate).
     */
    fun publish(settings: NavoraSettings, markLoaded: Boolean) {
        _settings.value = settings
        DspBus.settings.value = settings.dsp
        ControlBus.settings.value = settings.toControlSettings()
        StreamBus.settings.value = settings.toStreamSettings()
        if (markLoaded) _loaded.value = true
    }

    /**
     * Write changed keys and remove [deletions] (the SettingsStore's
     * coalesced persist). Deletions are how a cleared nullable
     * setting leaves the disk: it is absent from the settings map,
     * so without an explicit remove the old value would resurrect
     * on the next load.
     */
    suspend fun writeChangedKeys(
        context: Context,
        changed: Map<String, String>,
        deletions: Set<String> = emptySet(),
    ) {
        if (changed.isEmpty() && deletions.isEmpty()) return
        dataStore(context).edit { prefs ->
            deletions.forEach { key ->
                prefs.remove(stringPreferencesKey(key))
            }
            changed.forEach { (key, value) ->
                prefs[stringPreferencesKey(key)] = value
            }
        }
    }
}

/**
 * Lets the service close the app on idle auto-close (audit item 13)
 * without depending on :app: MainActivity registers a finish action
 * while it exists; the service invokes it if present and always
 * stops itself. Null (no Activity) is a normal state.
 */
object AppFinisher {
    @Volatile
    var finishActivity: (() -> Unit)? = null
}
