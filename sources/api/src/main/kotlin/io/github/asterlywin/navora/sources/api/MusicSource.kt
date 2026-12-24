package io.github.asterlywin.navora.sources.api

import io.github.asterlywin.navora.core.model.Track
import kotlinx.coroutines.flow.Flow

/** What a source can do. Phase 1 has one local source; network/radio arrive in phase 6. */
data class SourceCapabilities(
    val canScan: Boolean = false,
    val canBrowseFolders: Boolean = false,
    val isNetwork: Boolean = false,
)

/**
 * Contract for a music source (local storage now; SAF folders phase 4, SMB/WebDAV/FTP
 * and radio phase 6). The abstraction follows Podium's sources/api idea (GPL-3.0,
 * credited in NOTICE), kept lighter because Navora has no online catalogue to reconcile.
 */
interface MusicSource {
    val id: String
    val capabilities: SourceCapabilities

    /** All tracks this source currently offers. Emits again when the source changes. */
    fun tracks(): Flow<List<Track>>

    /** Re-read the source (rescan). */
    suspend fun refresh(): Result<Int>
}
