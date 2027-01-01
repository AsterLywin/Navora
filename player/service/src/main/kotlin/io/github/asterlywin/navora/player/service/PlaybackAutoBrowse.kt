@file:OptIn(UnstableApi::class)

package io.github.asterlywin.navora.player.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioManager
import android.net.Uri
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.PowerManager
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Rating
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.extractor.metadata.icy.IcyInfo
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionCommands
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import io.github.asterlywin.navora.core.database.LibraryRepository
import io.github.asterlywin.navora.core.domain.PlaybackStatsPolicy
import io.github.asterlywin.navora.core.database.NavoraDatabase
import io.github.asterlywin.navora.core.dspmath.CrossfadeRules
import io.github.asterlywin.navora.core.dspmath.DspSettings
import io.github.asterlywin.navora.core.dspmath.ReplayGainMath
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.settingsschema.AppearanceLogic
import io.github.asterlywin.navora.core.settingsschema.ButtonAction
import io.github.asterlywin.navora.core.settingsschema.NotificationButton
import io.github.asterlywin.navora.player.api.AbRepeatState
import io.github.asterlywin.navora.player.api.AutoCloseLogic
import io.github.asterlywin.navora.player.api.nextAbRepeat
import io.github.asterlywin.navora.player.api.BitPerfectState
import io.github.asterlywin.navora.player.api.ControlBus
import io.github.asterlywin.navora.player.api.ControlCommand
import io.github.asterlywin.navora.player.api.CrossfadeChoice
import io.github.asterlywin.navora.player.api.DspBus
import io.github.asterlywin.navora.player.api.HeadsetKeyLogic
import io.github.asterlywin.navora.player.api.HeadsetPressLogic
import io.github.asterlywin.navora.player.api.PauseBetweenLogic
import io.github.asterlywin.navora.player.api.PreviousLogic
import io.github.asterlywin.navora.player.api.ShakeDetector
import io.github.asterlywin.navora.player.api.ShakeGuard
import io.github.asterlywin.navora.player.api.StartActionLogic
import io.github.asterlywin.navora.player.api.headsetPressWindowMs
import io.github.asterlywin.navora.player.api.PlayPauseFade
import io.github.asterlywin.navora.player.api.PlaybackBus
import io.github.asterlywin.navora.player.api.PlaybackErrorPolicy
import io.github.asterlywin.navora.player.api.PlaybackState
import io.github.asterlywin.navora.player.api.QueueManager
import io.github.asterlywin.navora.player.api.rewriteRestorePlan
import io.github.asterlywin.navora.player.api.StreamBus
import io.github.asterlywin.navora.player.api.TickerPolicy
import io.github.asterlywin.navora.sources.network.CredentialStore
import io.github.asterlywin.navora.sources.network.HlsStream
import io.github.asterlywin.navora.sources.network.NetworkDataSource
import io.github.asterlywin.navora.sources.network.NetworkSourceStore
import io.github.asterlywin.navora.sources.network.ProxyStore
import io.github.asterlywin.navora.sources.network.StreamDataSourceFactory
import io.github.asterlywin.navora.sources.network.ReconnectPolicy
import io.github.asterlywin.navora.player.api.RepeatMode
import io.github.asterlywin.navora.player.api.SleepEvent
import io.github.asterlywin.navora.player.api.SleepTimerLogic
import io.github.asterlywin.navora.player.api.SleepTimerPlan
import io.github.asterlywin.navora.player.api.SleepTimerState
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull


/** Artwork cache, media items, Android Auto browse tree and library callback. Extracted from PlaybackService; behavior unchanged. */
internal fun PlaybackService.cachedArtworkFile(trackUri: String): java.io.File? {
    val dir = ArtworkCache.dir(this)
    val modified = runCatching { dir.lastModified() }.getOrDefault(-1L)
    if (modified != artworkIndexDirModified) {
        artworkIndexDirModified = modified
        artworkIndex = runCatching { dir.listFiles() }.getOrNull()
            ?.let { ArtworkCache.buildIndex(it.asList()) }
            ?: emptyMap()
    }
    return artworkIndex[ArtworkCache.keyPrefix(trackUri)]
}

/**
 * Make sure the current track's embedded cover reaches the shared
 * cache: MediaStore's albumart thumbnail is what the notification
 * would otherwise show. Extraction is async IO, attempted once per
 * track URI per service run, and only for local files.
 */
internal fun PlaybackService.ensureArtworkCached(track: Track?) {
    if (track == null) return
    if (!ArtworkCache.isLocalTrackUri(track.uri)) return
    if (cachedArtworkFile(track.uri) != null) return
    // Persistent negative cache: this file version's cover is
    // already known missing/corrupt — no retriever, no decode.
    if (ArtworkCache.hasKnownNone(
            ArtworkCache.dir(this), track.uri, track.sizeBytes,
        )
    ) {
        return
    }
    if (!artworkExtractionAttempted.add(track.uri + "|" + track.sizeBytes)) return
    artworkExtractionJob?.cancel()
    val service = this
    artworkExtractionJob = scope.launch {
        val file = withContext(Dispatchers.IO) {
            ArtworkCache.extractEmbeddedArtwork(
                service, track.uri, track.sizeBytes,
            )
        } ?: return@launch
        // The directory changed; drop the stale index.
        artworkIndexDirModified = -1L
        if (queueManager.current?.uri != track.uri) return@launch
        // Point the live media item at the full-resolution cover.
        // Media3's bitmap cache is keyed by artwork URI, so a plain
        // notification update would keep serving the thumbnail.
        runCatching {
            val index = player.currentMediaItemIndex
            val item = player.currentMediaItem
            if (item != null && index in 0 until player.mediaItemCount &&
                item.mediaId == track.id.toString()
            ) {
                player.replaceMediaItem(
                    index,
                    item.buildUpon()
                        .setMediaMetadata(
                            item.mediaMetadata.buildUpon()
                                .setArtworkUri(Uri.fromFile(file))
                                .build(),
                        )
                        .build(),
                )
            }
        }.onFailure { Log.e(PlaybackService.TAG, "Artwork media item update failed", it) }
        runCatching { triggerNotificationUpdate() }
            .onFailure { Log.e(PlaybackService.TAG, "Notification update failed", it) }
    }
}

internal fun Track.toMediaItem(service: PlaybackService): MediaItem =
    MediaItem.Builder()
        .setMediaId(id.toString())
        .setUri(Uri.parse(uri))
        .apply {
            // Tag HLS even when the stored track has no MIME type
            // (persisted queues, URL imports), so the media-source
            // factory routes it to HlsMediaSource.
            val mime = mimeType
                ?: HlsStream.MIME_TYPE.takeIf { HlsStream.isHls(uri) }
            mime?.let { setMimeType(it) }
        }
        .apply {
            // CUE track: play only its segment of the album file.
            if (cueStartMs > 0 || cueEndMs > cueStartMs) {
                setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(cueStartMs.coerceAtLeast(0L))
                        .apply {
                            if (cueEndMs > cueStartMs) setEndPositionMs(cueEndMs)
                        }
                        .build(),
                )
            }
        }
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artistDisplay)
                .setAlbumTitle(album)
                .setAlbumArtist(albumArtist)
                // Prefer the full-resolution cached cover over the
                // MediaStore albumart thumbnail in artworkUri.
                .setArtworkUri(
                    service.cachedArtworkFile(uri)?.let { Uri.fromFile(it) }
                        ?: artworkUri?.let { Uri.parse(it) },
                )
                .setUserRating(userRatingOf(rating))
                .build(),
        )
        .build()

// Android Auto / media library -------------------------------------------

internal fun PlaybackService.autoTitles(): AutoBrowse.Titles = AutoBrowse.Titles(
    songs = getString(R.string.auto_songs),
    albums = getString(R.string.auto_albums),
    artists = getString(R.string.auto_artists),
    playlists = getString(R.string.auto_playlists),
    favorites = getString(R.string.auto_favorites),
    appName = getString(R.string.auto_app_name),
    folders = getString(R.string.auto_folders),
)

internal fun PlaybackService.autoVisibility(): AutoBrowse.Visibility {
    val settings = ControlBus.settings.value.sanitized()
    return AutoBrowse.Visibility(
        showLibrary = settings.showLibraryInAuto,
        showFavorites = settings.showFavoritesInAuto,
        showFolders = settings.showFoldersInAuto,
    )
}

private var snapshotCache: Triple<
    List<Track>,
    List<io.github.asterlywin.navora.core.model.Playlist>,
    Map<Long, List<Track>>,
    >? = null
private var snapshotCacheAtMs: Long = 0L

internal suspend fun PlaybackService.librarySnapshot(): Triple<
    List<Track>,
    List<io.github.asterlywin.navora.core.model.Playlist>,
    Map<Long, List<Track>>,
    > {
    // Three queries total, however many playlists exist (was
    // 2 + 2-per-playlist on every Auto browse/item call). A short TTL
    // cache absorbs the root -> children -> item burst Android Auto
    // fires per screen, which remapped the whole library each time.
    val now = android.os.SystemClock.elapsedRealtime()
    snapshotCache?.let { cached ->
        if (now - snapshotCacheAtMs < PlaybackService.SNAPSHOT_TTL_MS) return cached
    }
    val fresh = withContext(Dispatchers.IO) {
        runCatching { repository.libraryWithPlaylistsOnce() }
            .getOrDefault(Triple(emptyList(), emptyList(), emptyMap()))
    }
    snapshotCache = fresh
    snapshotCacheAtMs = now
    return fresh
}

internal fun <T> PlaybackService.future(block: suspend () -> T): ListenableFuture<T> {
    val future = com.google.common.util.concurrent.SettableFuture.create<T>()
    scope.launch {
        runCatching { block() }
            .onSuccess { future.set(it) }
            .onFailure { future.setException(it) }
    }
    return future
}

internal fun AutoNode.toMediaItem(): MediaItem {
    val mediaType = when (kind) {
        AutoNode.Kind.ROOT -> MediaMetadata.MEDIA_TYPE_FOLDER_MIXED
        AutoNode.Kind.SONGS -> MediaMetadata.MEDIA_TYPE_FOLDER_MIXED
        AutoNode.Kind.ALBUMS -> MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS
        AutoNode.Kind.ARTISTS -> MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS
        AutoNode.Kind.PLAYLISTS -> MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS
        AutoNode.Kind.FAVORITES -> MediaMetadata.MEDIA_TYPE_PLAYLIST
        AutoNode.Kind.FOLDERS -> MediaMetadata.MEDIA_TYPE_FOLDER_MIXED
        AutoNode.Kind.FOLDER -> MediaMetadata.MEDIA_TYPE_FOLDER_MIXED
        AutoNode.Kind.ALBUM -> MediaMetadata.MEDIA_TYPE_ALBUM
        AutoNode.Kind.ARTIST -> MediaMetadata.MEDIA_TYPE_ARTIST
        AutoNode.Kind.PLAYLIST -> MediaMetadata.MEDIA_TYPE_PLAYLIST
        AutoNode.Kind.TRACK -> MediaMetadata.MEDIA_TYPE_MUSIC
    }
    val builder = MediaItem.Builder()
        .setMediaId(mediaId)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setSubtitle(subtitle.ifBlank { null })
                .setArtist(track?.artistDisplay ?: subtitle.ifBlank { null })
                .setAlbumTitle(track?.album)
                .setArtworkUri(artworkUri?.let { runCatching { Uri.parse(it) }.getOrNull() })
                .setIsBrowsable(isBrowsable)
                .setIsPlayable(isPlayable)
                .setMediaType(mediaType)
                .apply {
                    track?.let { setUserRating(userRatingOf(it.rating)) }
                }
                .build(),
        )
    track?.let { builder.setUri(Uri.parse(it.uri)) }
    return builder.build()
}

/**
 * Map session media items back to tracks: by mediaId (plain id from our
 * own items, "track:<id>" from Auto browse) against the repository, the
 * persisted queue and the live queue; unknown items become a minimal
 * track built from their metadata/uri instead of being dropped.
 */
internal suspend fun PlaybackService.resolveTracks(items: List<MediaItem>): List<Track> {
    if (items.isEmpty()) return emptyList()
    fun idOf(item: MediaItem): Long? =
        item.mediaId.toLongOrNull() ?: AutoBrowse.trackIdOf(item.mediaId)
    val ids = items.mapNotNull { idOf(it) }
    val fromRepository = runCatching { repository.tracksByIds(ids) }
        .getOrDefault(emptyMap())
    val fromLive = queueManager.queue.associateBy { it.id }
    // The persisted queue is a full DB read; only pay it when an id is
    // in neither the library nor the live queue.
    val fromPersisted = if (ids.any { it !in fromRepository && it !in fromLive }) {
        runCatching { repository.loadQueue() }.getOrNull()
            ?.tracks?.associateBy { it.id }.orEmpty()
    } else {
        emptyMap()
    }
    return items.mapNotNull { item ->
        val id = idOf(item)
        val known = id?.let {
            fromRepository[it] ?: fromPersisted[it] ?: fromLive[it]
        }
        if (known != null) return@mapNotNull known
        val uri = item.localConfiguration?.uri?.toString()
            ?: return@mapNotNull null
        val metadata = item.mediaMetadata
        Track(
            // Stable negative id for unknown items: never collides with
            // a library id, same uri maps to the same placeholder.
            id = id ?: -(uri.hashCode().toLong() and 0x7fff_ffffL) - 1L,
            title = metadata.title?.toString()?.takeIf { it.isNotBlank() }
                ?: uri.substringAfterLast('/').substringBefore('?')
                    .ifBlank { uri },
            artist = metadata.artist?.toString().orEmpty(),
            album = metadata.albumTitle?.toString().orEmpty(),
            albumArtist = metadata.albumArtist?.toString()
                ?: metadata.artist?.toString().orEmpty(),
            uri = uri,
            artworkUri = metadata.artworkUri?.toString(),
            mimeType = item.localConfiguration?.mimeType,
        )
    }
}

/**
 * Session-set queues (Auto, resumption, external controllers) must land
 * in QueueManager BEFORE anything persists, or the next persist would
 * write the stale/empty manager over the real queue.
 */
internal suspend fun PlaybackService.syncQueueFromMediaItems(
    items: List<MediaItem>,
    startIndex: Int,
    startPositionMs: Long,
): List<Track> {
    val tracks = resolveTracks(items)
    if (tracks.isEmpty()) return tracks
    restoreGate.supersede()
    queueGeneration++
    val repeat = queueManager.repeat
    queueManager.setQueue(
        tracks,
        startIndex.coerceIn(0, tracks.lastIndex),
    )
    queueManager.repeat = repeat
    persistQueue(positionOverrideMs = startPositionMs)
    return tracks
}

internal fun PlaybackService.createLibraryCallback(): MediaLibraryService.MediaLibrarySession.Callback {
    val service = this
    return object : MediaLibraryService.MediaLibrarySession.Callback {

    override fun onConnect(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
    ): MediaSession.ConnectionResult {
        val commands = SessionCommands.Builder()
            .addSessionCommands(
                MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.commands,
            )
            .apply {
                ControlCommand.entries.forEach { command ->
                    add(SessionCommand(PlaybackService.COMMAND_PREFIX + command.name, Bundle.EMPTY))
                }
            }
            .build()
        return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
            .setAvailableSessionCommands(commands)
            .build()
    }

    override fun onCustomCommand(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        customCommand: SessionCommand,
        args: Bundle,
    ): ListenableFuture<SessionResult> {
        val name = customCommand.customAction.removePrefix(PlaybackService.COMMAND_PREFIX)
        val command = ControlCommand.entries.firstOrNull { it.name == name }
        return if (command == null) {
            Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
        } else {
            runCommand(command)
            Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
    }

    override fun onMediaButtonEvent(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        intent: Intent,
    ): Boolean {
        val event = if (android.os.Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra<KeyEvent>(Intent.EXTRA_KEY_EVENT)
        } ?: return super.onMediaButtonEvent(session, controller, intent)
        if (!PersistedSettings.loaded.value) {
            // Cold press before settings landed: wait for the
            // persisted actions (bounded) instead of deciding
            // from defaults, then handle the same event.
            PersistedSettings.ensureLoaded(applicationContext)
            scope.launch {
                PersistedSettings.awaitLoaded(applicationContext)
                handleMediaKeyEvent(event)
            }
            return true
        }
        return handleMediaKeyEvent(event) ||
            super.onMediaButtonEvent(session, controller, intent)
    }

    /**
     * One media key, decided by [HeadsetKeyLogic]: hook presses
     * count into the selectable single/double/triple gesture
     * (long-press fires the double action once), dedicated
     * Bluetooth/car keys act directly (PLAY plays, PAUSE
     * pauses), repeats/key-up are consumed. Returns false only
     * for keys we do not own.
     */
    private fun handleMediaKeyEvent(event: KeyEvent): Boolean {
        val control = ControlBus.settings.value.sanitized()
        val single = control.headsetSinglePress
        val double = control.headsetDoublePress
        val triple = control.headsetTriplePress
        when (HeadsetKeyLogic.decide(
            keyCode = event.keyCode,
            actionDown = event.action == KeyEvent.ACTION_DOWN,
            repeatCount = event.repeatCount,
            single = single,
            double = double,
            triple = triple,
        )) {
            HeadsetKeyLogic.Decision.PASS_THROUGH -> return false
            HeadsetKeyLogic.Decision.IGNORE -> Unit
            HeadsetKeyLogic.Decision.PLAY -> play()
            HeadsetKeyLogic.Decision.PAUSE -> pause()
            HeadsetKeyLogic.Decision.NEXT -> next()
            HeadsetKeyLogic.Decision.PREVIOUS -> previousTrack()
            HeadsetKeyLogic.Decision.STOP -> stopPlayback()
            HeadsetKeyLogic.Decision.SEEK_FORWARD -> seekForward()
            HeadsetKeyLogic.Decision.SEEK_BACK -> seekBackward()
            HeadsetKeyLogic.Decision.LONG_PRESS -> {
                // The pending single-press gesture is superseded.
                headsetPressJob?.cancel()
                headsetPressCount = 0
                executeButtonAction(double)
            }
            HeadsetKeyLogic.Decision.PRESS_GESTURE -> {
                headsetPressJob?.cancel()
                headsetPressCount++
                if (HeadsetPressLogic.shouldFireImmediately(
                        headsetPressCount, single, double, triple,
                    )
                ) {
                    val count = headsetPressCount
                    headsetPressCount = 0
                    executeButtonAction(
                        HeadsetPressLogic.actionForCount(
                            count, single, double, triple,
                        ),
                    )
                } else {
                    headsetPressJob = scope.launch {
                        delay(headsetPressWindowMs(single, double, triple))
                        val count = headsetPressCount
                        headsetPressCount = 0
                        // Re-read settings at resolve time: the
                        // user may have changed actions mid-window.
                        val latest = ControlBus.settings.value.sanitized()
                        executeButtonAction(
                            HeadsetPressLogic.actionForCount(
                                count,
                                latest.headsetSinglePress,
                                latest.headsetDoublePress,
                                latest.headsetTriplePress,
                            ),
                        )
                    }
                }
            }
        }
        return true
    }

    override fun onSetRating(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        rating: Rating,
    ): ListenableFuture<SessionResult> = handleSessionRating(null, rating)

    override fun onSetRating(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaId: String,
        rating: Rating,
    ): ListenableFuture<SessionResult> = handleSessionRating(mediaId, rating)

    override fun onGetLibraryRoot(
        session: MediaLibraryService.MediaLibrarySession,
        controller: MediaSession.ControllerInfo,
        params: MediaLibraryService.LibraryParams?,
    ): ListenableFuture<LibraryResult<MediaItem>> =
        Futures.immediateFuture(
            LibraryResult.ofItem(AutoBrowse.root(autoTitles()).toMediaItem(), params),
        )

    override fun onGetChildren(
        session: MediaLibraryService.MediaLibrarySession,
        controller: MediaSession.ControllerInfo,
        parentId: String,
        page: Int,
        pageSize: Int,
        params: MediaLibraryService.LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = future {
        PersistedSettings.awaitLoaded(applicationContext)
        val (tracks, playlists, playlistTracks) = librarySnapshot()
        // Grouping/sorting the whole library is CPU work: off Main,
        // and windowed before nodes are built.
        val children = withContext(Dispatchers.Default) {
            AutoBrowse.children(
                parentId, tracks, playlists, playlistTracks, autoTitles(),
                autoVisibility(),
                offset = page.coerceAtLeast(0) * pageSize.coerceAtLeast(1),
                limit = pageSize.coerceAtLeast(1),
            )
        }
        LibraryResult.ofItemList(children.map { it.toMediaItem() }, params)
    }

    override fun onGetItem(
        session: MediaLibraryService.MediaLibrarySession,
        controller: MediaSession.ControllerInfo,
        mediaId: String,
    ): ListenableFuture<LibraryResult<MediaItem>> = future {
        PersistedSettings.awaitLoaded(applicationContext)
        val (tracks, playlists, playlistTracks) = librarySnapshot()
        val node = withContext(Dispatchers.Default) {
            AutoBrowse.item(
                mediaId, tracks, playlists, playlistTracks, autoTitles(),
                autoVisibility(),
            )
        }
        if (node == null) {
            LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        } else {
            LibraryResult.ofItem(node.toMediaItem(), null)
        }
    }

    override fun onSearch(
        session: MediaLibraryService.MediaLibrarySession,
        controller: MediaSession.ControllerInfo,
        query: String,
        params: MediaLibraryService.LibraryParams?,
    ): ListenableFuture<LibraryResult<Void>> {
        lastSearchQuery = query
        scope.launch {
            runCatching { session.notifySearchResultChanged(controller, query, 100, params) }
        }
        return Futures.immediateFuture(LibraryResult.ofVoid(params))
    }

    override fun onGetSearchResult(
        session: MediaLibraryService.MediaLibrarySession,
        controller: MediaSession.ControllerInfo,
        query: String,
        page: Int,
        pageSize: Int,
        params: MediaLibraryService.LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = future {
        PersistedSettings.awaitLoaded(applicationContext)
        val tracks = runCatching { repository.allTracksOnce() }
            .getOrDefault(emptyList())
        val visibility = autoVisibility()
        val results = withContext(Dispatchers.Default) {
            AutoBrowse.search(
                query.ifBlank { lastSearchQuery }, tracks, visibility,
            )
        }
        val paged = results.drop(page.coerceAtLeast(0) * pageSize.coerceAtLeast(1))
            .take(pageSize.coerceAtLeast(1))
        LibraryResult.ofItemList(paged.map { it.toMediaItem() }, params)
    }

    override fun onSetMediaItems(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: List<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = future {
        resolveForPlayback(mediaItems, startIndex, startPositionMs)
    }

    override fun onAddMediaItems(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: List<MediaItem>,
    ): ListenableFuture<List<MediaItem>> = future {
        PersistedSettings.awaitLoaded(applicationContext)
        val (tracks, playlists, playlistTracks) = librarySnapshot()
        val expandedItems = mediaItems.flatMap { item ->
            val expanded = AutoBrowse.expandForPlayback(
                item.mediaId, tracks, playlists, playlistTracks, autoTitles(),
                autoVisibility(),
            )
            when {
                expanded != null -> expanded.first.map { it.toMediaItem(service) }
                // A browse id that does not expand is hidden or
                // stale: drop it instead of resolving it through
                // the explicit-item fallback (audit item 6).
                AutoBrowse.isBrowseId(item.mediaId) -> emptyList()
                else -> listOf(item)
            }
        }
        val added = resolveTracks(expandedItems)
        if (added.isNotEmpty()) {
            restoreGate.supersede()
            // Sync manager (appending to whatever the player already
            // holds) before persisting, preserving shuffle/repeat.
            val base = if (queueManager.queue.isNotEmpty()) {
                queueManager.queue
            } else if (player.mediaItemCount > 0) {
                resolveTracks(
                    (0 until player.mediaItemCount)
                        .map { player.getMediaItemAt(it) },
                )
            } else {
                emptyList()
            }
            val originalBase = if (queueManager.originalQueue.isNotEmpty()) {
                queueManager.originalQueue
            } else {
                base
            }
            queueManager.restore(
                tracks = base + added,
                originalTracks = originalBase + added,
                currentIndex = queueManager.currentIndex
                    .coerceIn(0, (base + added).lastIndex),
                shuffle = queueManager.shuffle,
                repeat = queueManager.repeat,
            )
            persistQueue()
        }
        added.map { it.toMediaItem(service) }
    }

    override fun onPlaybackResumption(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        isForPlayback: Boolean,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = future {
        // Playback resumption after process death (MIUI killing
        // the app in the background is the common case): the
        // system/headset/Bluetooth play press lands here with an
        // empty player, and the saved queue + position are what
        // resume. Reuses the same persisted queue restoreQueue()
        // reads on a plain service start.
        val loadedSettings =
            PersistedSettings.awaitLoaded(applicationContext)
        if (!AutoBrowse.canResume(
                autoVisibility(),
                isForPlayback = isForPlayback,
                controllerPackage = controller.packageName,
            )
        ) {
            throw UnsupportedOperationException(
                "Android Auto categories are hidden",
            )
        }
        val persisted = runCatching { repository.loadQueue() }.getOrNull()
        if (persisted == null || persisted.tracks.isEmpty()) {
            throw UnsupportedOperationException("No queue to resume")
        }
        // Sync the manager with what the session is about to play, so a
        // later persist cannot clear/replace the resumed queue. This
        // supersedes any in-flight restore of the same queue; the
        // heal flag covers stale items from deleted tracks.
        restoreGate.supersede()
        queueGeneration++
        queuePersistHealPending = true
        queueManager.restore(
            tracks = persisted.tracks,
            originalTracks = persisted.originalTracks,
            currentIndex = persisted.currentIndex,
            shuffle = persisted.shuffle,
            repeat = runCatching { RepeatMode.valueOf(persisted.repeat) }
                .getOrDefault(RepeatMode.OFF),
            suspended = persisted.suspended,
        )
        // Same preference order as restoreQueue: the setting
        // wins, the persisted queue value is the fallback.
        queueManager.applySmartShufflePreference(
            loadedSettings?.smartShuffle ?: persisted.smartShuffle,
        )
        // A suspended (or pause-between) queue must not advance
        // on its own: hand the session only the current track,
        // exactly what loadQueueIntoPlayer would load trimmed.
        playerTrimmed = wantsTrim()
        if (isPlayerInitialized()) {
            player.repeatMode = playerRepeatMode()
        }
        val currentIndex =
            persisted.currentIndex.coerceIn(0, persisted.tracks.lastIndex)
        if (playerTrimmed) {
            MediaSession.MediaItemsWithStartPosition(
                listOf(persisted.tracks[currentIndex].toMediaItem(service)),
                0,
                persisted.positionMs.coerceAtLeast(0L),
            )
        } else {
            MediaSession.MediaItemsWithStartPosition(
                persisted.tracks.map { it.toMediaItem(service) },
                currentIndex,
                persisted.positionMs.coerceAtLeast(0L),
            )
        }
    }

    private suspend fun resolveForPlayback(
        mediaItems: List<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): MediaSession.MediaItemsWithStartPosition {
        PersistedSettings.awaitLoaded(applicationContext)
        val (tracks, playlists, playlistTracks) = librarySnapshot()
        val first = mediaItems.getOrNull(startIndex.coerceAtLeast(0))
            ?: mediaItems.firstOrNull()
        // A browsable container or a single track expands to its context;
        // an explicit multi-item queue is honoured as sent.
        if (mediaItems.size == 1 && first != null) {
            AutoBrowse.expandForPlayback(
                first.mediaId, tracks, playlists, playlistTracks, autoTitles(),
                autoVisibility(),
            )?.let { (queue, start) ->
                // Keep our queue manager in sync with what Auto plays,
                // and persist that queue (not the stale previous one).
                restoreGate.supersede()
                queueGeneration++
                val repeat = queueManager.repeat
                queueManager.setQueue(queue, start)
                queueManager.repeat = repeat
                persistQueue(positionOverrideMs = startPositionMs)
                return MediaSession.MediaItemsWithStartPosition(
                    queue.map { it.toMediaItem(service) },
                    start,
                    startPositionMs.coerceAtLeast(0L),
                )
            }
            if (AutoBrowse.isBrowseId(first.mediaId)) {
                // Hidden/stale browse id: play nothing rather
                // than resolving it past the visibility switches.
                return MediaSession.MediaItemsWithStartPosition(
                    emptyList(), 0, 0L,
                )
            }
        }
        // Explicit queue: sync manager from the items (unknown items
        // become minimal tracks, never silently dropped) before persist.
        val resolved = syncQueueFromMediaItems(
            mediaItems,
            startIndex,
            startPositionMs.coerceAtLeast(0L),
        )
        return MediaSession.MediaItemsWithStartPosition(
            resolved.map { it.toMediaItem(service) },
            startIndex.coerceIn(0, maxOf(0, resolved.lastIndex)),
            startPositionMs.coerceAtLeast(0L),
        )
    }
}
}
