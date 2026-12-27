package io.github.asterlywin.navora

import android.content.Context
import android.util.Log
import io.github.asterlywin.navora.core.settingsschema.NavoraSettings
import io.github.asterlywin.navora.core.settingsschema.diffSettings
import io.github.asterlywin.navora.player.service.PersistedSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Keys to write between two flat settings maps (pure, tested).
 * Deletions — a cleared nullable setting, absent from the next map —
 * are not representable here; persist paths use [diffSettings] so a
 * cleared value is removed from disk instead of resurrecting.
 */
internal fun changedSettingKeys(
    previous: Map<String, String>,
    next: Map<String, String>,
): Map<String, String> = diffSettings(previous, next).writes

/**
 * Settings whose loss to a fast process kill would change behaviour
 * the user just chose (start/auto-close/Auto visibility/headset/
 * shake/crossfade/language). These persist on a short debounce;
 * slider-drag values keep the longer coalescing window.
 */
internal fun isCriticalSettingKey(key: String): Boolean = key in CRITICAL_SETTING_KEYS

private val CRITICAL_SETTING_KEYS = setOf(
    NavoraSettings.KEY_LANGUAGE,
    NavoraSettings.KEY_LANGUAGE_PACK,
    NavoraSettings.KEY_RESUME,
    NavoraSettings.KEY_START_ACTION,
    NavoraSettings.KEY_AUTO_CLOSE_IDLE_MINUTES,
    NavoraSettings.KEY_SHOW_LIBRARY_IN_AUTO,
    NavoraSettings.KEY_SHOW_FAVORITES_IN_AUTO,
    NavoraSettings.KEY_SHOW_FOLDERS_IN_AUTO,
    NavoraSettings.KEY_HEADSET_SINGLE,
    NavoraSettings.KEY_HEADSET_DOUBLE,
    NavoraSettings.KEY_HEADSET_TRIPLE,
    NavoraSettings.KEY_SHAKE_ENABLED,
    NavoraSettings.KEY_MANUAL_CROSSFADE_ENABLED,
    NavoraSettings.KEY_IMPORT_PLAY_IMMEDIATELY,
    NavoraSettings.KEY_AUTO_BOOKMARK,
    NavoraSettings.KEY_SMART_SHUFFLE,
    // Library view choices: a fast kill right after picking a sort /
    // filter / card layout must not eat the choice («حفظ نمیشن»).
    NavoraSettings.KEY_LIBRARY_SORT,
    NavoraSettings.KEY_LIBRARY_SORT_ASC,
    NavoraSettings.KEY_LIBRARY_TAB_SORTS,
    NavoraSettings.KEY_LIBRARY_FILTER,
    NavoraSettings.KEY_LIBRARY_LAYOUT,
    NavoraSettings.KEY_LIBRARY_TAB_LAYOUTS,
    NavoraSettings.KEY_LIBRARY_GRID_COLUMNS,
    NavoraSettings.KEY_LIBRARY_GROUPING_OFF,
    NavoraSettings.KEY_PINNED_FOLDERS,
)

/** Debounce before a coalesced persist, by what changed (pure, tested). */
internal fun persistDebounceMs(changedKeys: Set<String>): Long =
    if (changedKeys.any { isCriticalSettingKey(it) }) {
        CRITICAL_PERSIST_DEBOUNCE_MS
    } else {
        PERSIST_DEBOUNCE_MS
    }

internal const val PERSIST_DEBOUNCE_MS = 300L
internal const val CRITICAL_PERSIST_DEBOUNCE_MS = 50L

/**
 * Persists [NavoraSettings] in DataStore as the schema's flat string
 * map, and mirrors it into the playback buses through
 * [PersistedSettings.publish] — the same mirror the service's cold
 * load uses, so warm and cold behaviour cannot drift apart. The
 * DataStore delegate itself lives in player:service (the service
 * reads it cold; two delegates for one file would throw). Language
 * is also mirrored to plain preferences so the activity can apply
 * it before first draw.
 *
 * Writes are coalesced: a slider drag fires update() per tick, and
 * writing the whole map per tick was pure churn — in-memory state
 * and the buses still update immediately, only the disk write waits
 * for the value to settle ([persistDebounceMs]: short for critical
 * keys, longer for drags) and then writes just the changed keys.
 * [flush] forces the pending write out; the Activity calls it on
 * pause/stop so a fast kill cannot eat the last change (audit
 * item 21). No-op updates are dropped entirely.
 */
class SettingsStore(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val _settings = MutableStateFlow(NavoraSettings())
    val settings: StateFlow<NavoraSettings> = _settings

    private val _loaded = MutableStateFlow(false)
    /**
     * True once persisted settings are in. Cold decisions in the
     * Activity (external-file play-immediately) wait on this instead
     * of reading defaults.
     */
    val loaded: StateFlow<Boolean> = _loaded

    private var pendingTransforms = mutableListOf<(NavoraSettings) -> NavoraSettings>()
    private var lastPersistedMap: Map<String, String> = emptyMap()
    private var persistJob: Job? = null
    private val writeMutex = Mutex()
    private var lastLanguageName: String? = null

    init {
        // The service may already be loading (or have loaded) the
        // same file; ensureLoaded is idempotent either way.
        PersistedSettings.ensureLoaded(context)
        scope.launch {
            // A corrupted DataStore file throws IOException here;
            // defaults beat a crash loop on every launch.
            val prefs = runCatching {
                PersistedSettings.dataStore(context).data.first()
            }.onFailure {
                Log.e(TAG, "Reading settings failed, using defaults", it)
            }.getOrNull()
            val map = prefs?.asMap()?.entries
                ?.mapNotNull { (key, value) -> (value as? String)?.let { key.name to it } }
                ?.toMap()
                ?: emptyMap()
            var initial = NavoraSettings.fromMap(map)
            lastPersistedMap = initial.toMap()
            _loaded.value = true
            if (pendingTransforms.isEmpty()) {
                apply(initial, persist = false)
            } else {
                // The user changed something against the defaults
                // before the load landed; replay those transforms on
                // the real settings so neither side is lost.
                pendingTransforms.forEach { initial = it(initial) }
                pendingTransforms = mutableListOf()
                apply(initial, persist = true)
            }
        }
    }

    fun update(transform: (NavoraSettings) -> NavoraSettings) {
        if (!_loaded.value) pendingTransforms += transform
        val next = transform(_settings.value)
        // Stepped sliders repeat the same value many ticks in a row;
        // an equal settings object must not re-emit or re-persist.
        if (next == _settings.value) return
        apply(next, persist = true)
    }

    private fun apply(settings: NavoraSettings, persist: Boolean) {
        _settings.value = settings
        // One mirror for warm and cold paths. A pre-load edit is
        // published for immediacy but does not open the loaded gate:
        // it was computed against defaults.
        PersistedSettings.publish(settings, markLoaded = _loaded.value)
        // Bootstrap language mirror: only when it actually changed.
        // A downloaded pack rides the same key as "pack:<code>" so
        // attachBaseContext can apply it before DataStore loads.
        val bootstrapLanguage = if (settings.languagePackCode.isNotBlank()) {
            "pack:" + settings.languagePackCode
        } else {
            settings.language.name
        }
        if (bootstrapLanguage != lastLanguageName) {
            lastLanguageName = bootstrapLanguage
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_LANGUAGE, bootstrapLanguage)
                .apply()
        }
        if (persist) schedulePersist(settings)
    }

    private fun schedulePersist(settings: NavoraSettings) {
        persistJob?.cancel()
        val changedKeys = diffSettings(lastPersistedMap, settings.toMap()).keys
        persistJob = scope.launch(Dispatchers.IO) {
            delay(persistDebounceMs(changedKeys))
            writeChanged()
        }
    }

    /**
     * Write any pending change to disk now (Activity pause/stop).
     * Fire-and-forget on IO: the write itself is the durability,
     * and blocking the lifecycle callback on DataStore would jank.
     */
    fun flush() {
        if (!_loaded.value) return
        val settings = _settings.value
        if (diffSettings(lastPersistedMap, settings.toMap()).isEmpty) return
        persistJob?.cancel()
        persistJob = scope.launch(Dispatchers.IO) { writeChanged() }
    }

    private suspend fun writeChanged() = writeMutex.withLock {
        // Serialized: flush() and the debounce job can race, and an
        // older changed-keys write landing after a newer one would
        // resurrect stale values on disk.
        // Always write the latest value, never the snapshot that
        // scheduled this job: a newer edit may have landed while
        // the debounce ran, and writing the old map after it would
        // resurrect stale keys.
        val map = _settings.value.toMap()
        val changed = diffSettings(lastPersistedMap, map)
        // A clear-only change (writes empty, deletions non-empty) must
        // still reach disk, or the old value comes back next launch.
        if (changed.isEmpty) return@withLock
        runCatching {
            withContext(Dispatchers.IO) {
                PersistedSettings.writeChangedKeys(
                    context, changed.writes, changed.deletions,
                )
            }
        }.onSuccess {
            lastPersistedMap = map
        }.onFailure { Log.e(TAG, "Saving settings failed", it) }
    }

    companion object {
        private const val TAG = "SettingsStore"
        const val PREFS_NAME = "navora_bootstrap"
        const val KEY_LANGUAGE = "language"

        /**
         * Set by attachBaseContext when the selected pack was
         * corrupt/incompatible and had to be disabled; NavoraApp
         * surfaces it once, removes the pack and clears this.
         */
        const val KEY_PACK_RECOVERY = "language_pack_recovery"
    }
}
