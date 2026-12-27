package io.github.asterlywin.navora.sources.local

import io.github.asterlywin.navora.core.database.LibraryRepository
import io.github.asterlywin.navora.core.media.IncrementalScan
import io.github.asterlywin.navora.core.media.MediaStoreScanner
import io.github.asterlywin.navora.core.model.ScanRules
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.TrackSource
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
    /** W5 hidden folders: read live at scan time. */
    private val showHiddenFolders: () -> Boolean = { true },
) : MusicSource {

    override val id: String = "local"
    override val capabilities: SourceCapabilities = SourceCapabilities(canScan = true)

    override fun tracks(): Flow<List<Track>> = repository.observeTracks()

    // Initial scan, ContentObserver rescans and the manual rescan button can
    // all fire at once; overlapping scans racing the same tables are how a
    // library gets wiped or the database locked. Serialize them.
    private val refreshMutex = Mutex()

    override suspend fun refresh(): Result<Int> = refresh(forceArtworkReload = false)

    /**
     * Rescan; [forceArtworkReload] re-extracts every embedded cover
     * instead of trusting the incremental artwork cache (the refresh
     * sheet's "reload album artwork" also reaches the scanner through
     * ArtworkReloadSignal, so this is for explicit callers).
     */
    suspend fun refresh(forceArtworkReload: Boolean): Result<Int> =
        refreshMutex.withLock {
            try {
                val showHidden = showHiddenFolders()
                // Incremental rescan: unchanged files (size+mtime match
                // the stored row) are not re-opened for ReplayGain tags.
                // One all-tracks DB read replaces one file open per track
                // on every cold start; if it fails, probe everything as
                // before rather than failing the scan.
                val known = try {
                    IncrementalScan.knownByUri(
                        repository.allTracksOnce()
                            .filter { it.source == TrackSource.MEDIASTORE },
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Known-track lookup failed, full probe", e)
                    emptyMap()
                }
                val scanned = scanner.scan(
                    forceArtworkReload = forceArtworkReload,
                    showHiddenFolders = showHidden,
                    known = known,
                )
                // Unknown duration (0) is kept: only a known-short track
                // is skipped. Hidden was already applied in the scanner;
                // ScanRules re-checks so the rule lives in one place.
                val kept = ScanRules.filterScanned(
                    scanned,
                    showHiddenFolders = showHidden,
                    skipShortTracksSeconds = skipShortTracksSeconds(),
                )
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
