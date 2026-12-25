package io.github.asterlywin.navora.sources.network

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.UUID

/**
 * Network source configs and radio stations, in their own preferences file.
 * Kept out of [io.github.asterlywin.navora.core.settingsschema.NavoraSettings]
 * on purpose: settings are exported in backups, and hosts/usernames (let
 * alone passwords, which live in [CredentialStore]) must not be.
 */
class NetworkSourceStore(
    context: Context,
    private val credentials: CredentialStore,
) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _sources = MutableStateFlow(
        NetworkStoreCodec.decodeSources(prefs.getString(KEY_SOURCES, null)),
    )
    val sources: StateFlow<List<NetworkSourceConfig>> = _sources

    private val _stations = MutableStateFlow(
        NetworkStoreCodec.decodeStations(prefs.getString(KEY_STATIONS, null)),
    )
    val stations: StateFlow<List<RadioStation>> = _stations

    fun sourceById(id: String): NetworkSourceConfig? =
        _sources.value.firstOrNull { it.id == id }

    fun passwordFor(sourceId: String): String? = credentials.get(sourceId)

    fun hasPassword(sourceId: String): Boolean = credentials.has(sourceId)

    /**
     * Adds or updates a source. [password] null keeps the saved one (edit
     * form left blank); empty string clears it.
     */
    fun upsertSource(config: NetworkSourceConfig, password: String?) {
        val clean = config.sanitized()
        if (!clean.isValid) return
        val current = _sources.value
        _sources.value = if (current.any { it.id == clean.id }) {
            current.map { if (it.id == clean.id) clean else it }
        } else {
            (current + clean).take(NetworkStoreCodec.MAX_SOURCES)
        }
        persistSources()
        if (password != null) credentials.put(clean.id, password)
    }

    fun removeSource(id: String) {
        _sources.value = _sources.value.filterNot { it.id == id }
        persistSources()
        credentials.remove(id)
    }

    fun upsertStation(station: RadioStation) {
        val clean = station.sanitized()
        if (!clean.isValid) return
        val current = _stations.value
        _stations.value = if (current.any { it.id == clean.id }) {
            current.map { if (it.id == clean.id) clean else it }
        } else {
            (current + clean).take(NetworkStoreCodec.MAX_STATIONS)
        }
        persistStations()
    }

    /** Adds imported stations, skipping URLs that already exist. Returns how many were added. */
    fun importStations(imported: List<Pair<String, String>>): Int {
        val known = _stations.value.map { it.url }.toMutableSet()
        var added = 0
        for ((name, url) in imported) {
            if (!known.add(url)) continue
            upsertStation(RadioStation(newId(), name, url))
            added++
        }
        return added
    }

    fun removeStation(id: String) {
        _stations.value = _stations.value.filterNot { it.id == id }
        persistStations()
    }

    private fun persistSources() {
        prefs.edit()
            .putString(KEY_SOURCES, NetworkStoreCodec.encodeSources(_sources.value))
            .apply()
    }

    private fun persistStations() {
        prefs.edit()
            .putString(KEY_STATIONS, NetworkStoreCodec.encodeStations(_stations.value))
            .apply()
    }

    companion object {
        const val PREFS_NAME = "navora_network"
        private const val KEY_SOURCES = "sources"
        private const val KEY_STATIONS = "stations"

        fun newId(): String = UUID.randomUUID().toString()
    }
}
