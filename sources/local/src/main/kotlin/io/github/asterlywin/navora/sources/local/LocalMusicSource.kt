package io.github.asterlywin.navora.sources.local

import io.github.asterlywin.navora.core.database.LibraryRepository
import io.github.asterlywin.navora.core.media.MediaStoreScanner
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.sources.api.MusicSource
import io.github.asterlywin.navora.sources.api.SourceCapabilities
import kotlinx.coroutines.flow.Flow

/**
 * The device library as a [MusicSource]: MediaStore scan into Room, tracks observed
 * from Room. Folder include/exclude is applied by the UI layer from settings, so
 * excluded folders stay scanned and can be re-included instantly.
 */
class LocalMusicSource(
    private val scanner: MediaStoreScanner,
    private val repository: LibraryRepository,
) : MusicSource {

    override val id: String = "local"
    override val capabilities: SourceCapabilities = SourceCapabilities(canScan = true)

    override fun tracks(): Flow<List<Track>> = repository.observeTracks()

    override suspend fun refresh(): Result<Int> = runCatching {
        val scanned = scanner.scan()
        repository.applyScan(scanned)
        scanned.size
    }
}
