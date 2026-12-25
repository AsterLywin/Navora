package io.github.asterlywin.navora.sources.local

import io.github.asterlywin.navora.core.database.LibraryRepository
import io.github.asterlywin.navora.core.media.MediaStoreScanner
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.sources.api.MusicSource
import io.github.asterlywin.navora.sources.api.SourceCapabilities
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The device library as a [MusicSource]: MediaStore scan into Room, tracks observed
 * from Room. Folder include/exclude is applied by the UI layer from settings, so
 * excluded folders stay scanned and can be re-included instantly.
 */
class LocalMusicSource(
    private val scanner: MediaStoreScanner,
    private val repository: LibraryRepository,
    /** W5 skip-short-tracks: read live at scan time; 0 = keep everything. */
    private val skipShortTracksSeconds: () -> Int = { 0 },
) : MusicSource {

    override val id: String = "local"
    override val capabilities: SourceCapabilities = SourceCapabilities(canScan = true)

    override fun tracks(): Flow<List<Track>> = repository.observeTracks()

    // Initial scan, ContentObserver rescans and the manual rescan button can
    // all fire at once; overlapping scans racing the same tables are how a
    // library gets wiped or the database locked. Serialize them.
    private val refreshMutex = Mutex()

    override suspend fun refresh(): Result<Int> = refreshMutex.withLock {
        try {
            val scanned = scanner.scan()
            // Unknown duration (0) is kept: only a known-short track is skipped.
            val skipMs = skipShortTracksSeconds().coerceAtLeast(0) * 1_000L
            val kept = if (skipMs == 0L) {
                scanned
            } else {
                scanned.filter { it.durationMs <= 0L || it.durationMs >= skipMs }
            }
            repository.applyScan(kept)
            Result.success(kept.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Library scan failed", e)
            Result.failure(e)
        }
    }

    private companion object {
        const val TAG = "LocalMusicSource"
    }
}
