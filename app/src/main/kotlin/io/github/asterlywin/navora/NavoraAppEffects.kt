package io.github.asterlywin.navora

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.compose.foundation.layout.size
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import io.github.asterlywin.navora.core.domain.PlaybackStatsPolicy
import io.github.asterlywin.navora.core.dspmath.GenreEq
import io.github.asterlywin.navora.core.dspmath.ReplayGainMode
import io.github.asterlywin.navora.core.media.ReplayGainAnalyzer
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.FolderExclusions
import io.github.asterlywin.navora.core.model.ScanRules
import io.github.asterlywin.navora.core.model.TrackSource
import io.github.asterlywin.navora.feature.playlists.ResumeOrigin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.MutableState
import kotlinx.coroutines.CoroutineScope

@Composable
internal fun NavoraExternalUrisEffect(
    container: AppContainer,
    context: Context,
    resources: android.content.res.Resources,
    scope: CoroutineScope,
    snackbar: SnackbarHostState,
    externalUris: List<Uri>,
    onExternalConsumed: () -> Unit,
    settings: io.github.asterlywin.navora.core.settingsschema.NavoraSettings,
    openPlayer: () -> Unit,
    navigate: (Destination) -> Unit,
) {
    // Files opened/shared from a file manager: one audio file, several
    // (SEND_MULTIPLE, queued in sender order), and/or playlist files
    // (m3u/m3u8/xspf, imported as a playlist and queued). Explicit opens
    // always play when importPlayImmediately is on; skip-short only
    // keeps known-short files out of the library, never out of the queue
    // the user just asked for.
    LaunchedEffect(externalUris) {
        if (externalUris.isEmpty()) return@LaunchedEffect
        val uris = externalUris
        onExternalConsumed()
        // Cold open from a file manager: importPlayImmediately (and
        // skip-short below) must be the persisted values, not the
        // pre-load defaults. Bounded so a broken store cannot hang
        // the open forever.
        kotlinx.coroutines.withTimeoutOrNull(3_000L) {
            container.settingsStore.loaded.first { it }
        }
        val loadedSettings = container.settingsStore.settings.value
        try {
            val queue = mutableListOf<Track>()
            var importedPlaylistTracks = 0
            var addedToLibrary = 0
            for (uri in uris) {
                if (isPlaylistUri(context, uri)) {
                    val imported = withContext(Dispatchers.IO) {
                        importExternalPlaylist(context, uri, container)
                    }
                    if (imported != null) {
                        queue += imported
                        importedPlaylistTracks += imported.size
                    }
                } else {
                    val track = withContext(Dispatchers.IO) {
                        externalTrack(context, uri, container)
                    } ?: continue
                    if (ScanRules.keepScanned(
                            track,
                            showHiddenFolders = true,
                            skipShortTracksSeconds =
                                settings.skipShortTracksSeconds,
                        )
                    ) {
                        container.repository.upsertExternal(track)
                        addedToLibrary++
                    }
                    queue += track
                }
            }
            when {
                queue.isEmpty() -> scope.launch {
                    snackbar.showSnackbar(
                        resources.getString(R.string.external_open_failed),
                    )
                }
                loadedSettings.importPlayImmediately -> {
                    container.controller.playQueue(queue, 0)
                    openPlayer()
                    if (importedPlaylistTracks > 0) {
                        scope.launch {
                            snackbar.showSnackbar(
                                resources.getString(
                                    R.string.external_playlist_imported,
                                    importedPlaylistTracks,
                                ),
                            )
                        }
                    }
                }
                else -> {
                    // W5: add to the library and show it, without playing.
                    navigate(Destination.LIBRARY)
                    scope.launch {
                        snackbar.showSnackbar(
                            if (importedPlaylistTracks > 0) {
                                resources.getString(
                                    R.string.external_playlist_imported,
                                    importedPlaylistTracks,
                                )
                            } else {
                                resources.getString(
                                    R.string.external_added_to_library,
                                )
                            },
                        )
                    }
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("NavoraApp", "Opening external files failed", e)
        }
    }
}

@Composable
internal fun NavoraShortcutEffect(
    container: AppContainer,
    settings: io.github.asterlywin.navora.core.settingsschema.NavoraSettings,
    hasPermission: Boolean,
    shortcut: String?,
    openPlayer: () -> Unit,
    onShortcutConsumed: () -> Unit,
) {
    // Launcher shortcuts (phase 5).
    LaunchedEffect(shortcut, hasPermission) {
        val action = shortcut ?: return@LaunchedEffect
        if (!hasPermission && action != MainActivity.SHORTCUT_NOW_PLAYING) {
            return@LaunchedEffect
        }
        onShortcutConsumed()
        // Per-playlist launcher shortcut (audit 18).
        if (action.startsWith("playlist:")) {
            val playlistId = action.removePrefix("playlist:")
                .toLongOrNull()
            if (playlistId != null) {
                val (tracks, shuffle) = withContext(Dispatchers.IO) {
                    val loaded = runCatching {
                        container.repository.playlistTracksOnce(playlistId)
                    }.onFailure {
                        Log.e("NavoraApp", "Playlist shortcut failed", it)
                    }.getOrDefault(emptyList())
                    // Per-playlist shuffle (v7) applies to shortcuts too.
                    val flag = runCatching {
                        container.repository.playlistsOnce()
                            .firstOrNull { it.id == playlistId }?.shuffle
                    }.getOrNull() ?: false
                    loaded to flag
                }
                if (tracks.isNotEmpty()) {
                    container.controller.playQueue(tracks, 0, 0L, shuffle)
                    openPlayer()
                }
            }
            return@LaunchedEffect
        }
        when (action) {
            MainActivity.SHORTCUT_RESUME -> container.controller.play()
            MainActivity.SHORTCUT_NOW_PLAYING -> openPlayer()
            MainActivity.SHORTCUT_SHUFFLE_ALL -> {
                val tracks = FolderExclusions.filterVisible(
                    withContext(Dispatchers.IO) {
                        runCatching { container.repository.allTracksOnce() }
                            .onFailure {
                                Log.e("NavoraApp", "Load tracks failed", it)
                            }
                            .getOrDefault(emptyList())
                    },
                    settings.excludedFolders,
                )
                if (tracks.isNotEmpty()) {
                    container.controller.playQueue(tracks, 0, 0L, shuffle = true)
                    openPlayer()
                }
            }
            MainActivity.SHORTCUT_FAVORITES -> {
                val tracks = withContext(Dispatchers.IO) {
                    runCatching { container.repository.allTracksOnce() }
                        .onFailure { Log.e("NavoraApp", "Load tracks failed", it) }
                        .getOrDefault(emptyList())
                }.filter {
                    it.isFavorite &&
                        !FolderExclusions.isExcluded(it, settings.excludedFolders)
                }
                if (tracks.isNotEmpty()) {
                    container.controller.playQueue(tracks, 0)
                    openPlayer()
                }
            }
        }
    }
}

@Composable
internal fun NavoraPlaybackObserversEffect(
    container: AppContainer,
    context: Context,
    scope: CoroutineScope,
) {
    // Audit 12/18/19 observers: EQ auto-by-genre, ReplayGain on-the-fly
    // analysis, and Last.fm scrobble intents. One collector; settings
    // are read live so toggles apply without restarting it.
    LaunchedEffect(Unit) {
        val analyzer = ReplayGainAnalyzer(context)
        var lastTrackKey: String? = null
        var analysisJob: kotlinx.coroutines.Job? = null
        var scrobbleKey: String? = null
        var listenedMs = 0L
        var lastPositionMs = -1L
        var lastSampledAtMs = 0L
        var scrobbled = false
        container.controller.state.collect { state ->
            val track = state.currentTrack
            val current = container.settingsStore.settings.value
            if (track == null) {
                lastTrackKey = null
                scrobbleKey = null
                lastPositionMs = -1L
                lastSampledAtMs = 0L
                return@collect
            }
            val trackKey = track.id.toString() + ":" + state.currentIndex
            if (trackKey != lastTrackKey) {
                lastTrackKey = trackKey
                // EQ auto-by-genre: unknown genre keeps the preset.
                if (current.dsp.eqAutoByGenre) {
                    val preset = GenreEq.presetFor(track.genre)
                    if (preset != null &&
                        preset != current.dsp.equalizer.preset
                    ) {
                        container.settingsStore.update { settings ->
                            settings.withDsp(
                                settings.dsp.copy(
                                    equalizer = settings.dsp.equalizer
                                        .withPreset(preset)
                                        .copy(enabled = true),
                                ),
                            )
                        }
                    }
                }
                // ReplayGain analysis: local untagged file, mode on,
                // one at a time; the persisted gain is handed to the
                // service, which applies it live to the current track
                // and refreshes queued copies.
                //
                // Item 4: a cached result applies at once, but the
                // decode itself (the playing file decoded a second
                // time, up to ten minutes of audio) waits for a
                // charging or idle/not-playing window instead of
                // starting with the track. A track change cancels
                // the wait, as it cancelled the decode before; the
                // settings are re-checked after the wait, so turning
                // analysis off while it waits still stops it.
                analysisJob?.cancel()
                val local = track.source == TrackSource.MEDIASTORE ||
                    track.source == TrackSource.SAF ||
                    track.source == TrackSource.EXTERNAL
                if (local && current.dsp.replayGainAnalyze &&
                    current.dsp.replayGainMode != ReplayGainMode.OFF &&
                    track.replayGainTrackDb == null &&
                    track.replayGainAlbumDb == null
                ) {
                    val uri = Uri.parse(track.uri)
                    val trackId = track.id
                    analysisJob = scope.launch {
                        suspend fun applyResult(
                            result: io.github.asterlywin.navora.core.dspmath.LoudnessResult,
                        ) {
                            val persisted = runCatching {
                                container.repository.setAnalyzedReplayGain(
                                    trackId,
                                    result.gainDb,
                                    result.peak,
                                )
                            }.onFailure {
                                Log.e(
                                    "NavoraApp",
                                    "RG analysis persist failed", it,
                                )
                            }.isSuccess
                            if (persisted) {
                                container.controller.onAnalyzedReplayGain(
                                    trackId,
                                    result.gainDb,
                                    result.peak,
                                )
                            }
                        }
                        val cached = runCatching {
                            analyzer.cachedResult(
                                uri, track.sizeBytes, track.durationMs,
                            )
                        }.getOrNull()
                        if (cached != null) {
                            applyResult(cached)
                            return@launch
                        }
                        while (true) {
                            val playback = container.controller.state.value
                            if (BackgroundWorkPolicy.replayGainMayRun(
                                    charging = BackgroundWorkPolicy
                                        .isCharging(context),
                                    playWhenReady = playback.playWhenReady,
                                    isBuffering = playback.isBuffering,
                                )
                            ) {
                                break
                            }
                            kotlinx.coroutines.delay(
                                BackgroundWorkPolicy.ANALYSIS_DEFER_POLL_MS,
                            )
                        }
                        val settingsNow =
                            container.settingsStore.settings.value
                        if (!settingsNow.dsp.replayGainAnalyze ||
                            settingsNow.dsp.replayGainMode ==
                            ReplayGainMode.OFF ||
                            container.controller.state.value
                                .currentTrack?.id != trackId
                        ) {
                            return@launch
                        }
                        val result = try {
                            analyzer.analyze(
                                uri, track.sizeBytes, track.durationMs,
                            )
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.e("NavoraApp", "RG analysis failed", e)
                            null
                        }
                        if (result != null) applyResult(result)
                    }
                }
                if (current.scrobbleEnabled) {
                    sendScrobbleIntent(
                        context, track, state.durationMs,
                        state.positionMs, playing = true,
                        scrobble = false,
                    )
                }
            }
            // Scrobble accumulation: position deltas while playing,
            // seeks/pauses do not count. The publish cadence drops
            // to ~5s with no foreground UI, so a delta counts when
            // it matches the time between the two samples (a seek
            // moves the position by more than the elapsed time);
            // unknown sample times keep the old tight cap.
            if (trackKey != scrobbleKey) {
                scrobbleKey = trackKey
                listenedMs = 0L
                scrobbled = false
                lastPositionMs = state.positionMs
                lastSampledAtMs = state.positionSampledAtUptimeMs
            } else {
                val delta = state.positionMs - lastPositionMs
                val sampledElapsedMs =
                    state.positionSampledAtUptimeMs - lastSampledAtMs
                val maxDeltaMs = if (sampledElapsedMs > 0L) {
                    sampledElapsedMs + 1_500L
                } else {
                    2_500L
                }
                if (state.isPlaying && delta in 1..maxDeltaMs) {
                    listenedMs += delta
                }
                lastPositionMs = state.positionMs
                lastSampledAtMs = state.positionSampledAtUptimeMs
                if (!scrobbled && current.scrobbleEnabled &&
                    PlaybackStatsPolicy.countsAsPlay(
                        listenedMs,
                        if (state.durationMs > 0) {
                            state.durationMs
                        } else {
                            track.durationMs
                        },
                        completed = false,
                        thresholdSeconds =
                            current.playCountThresholdSeconds,
                    )
                ) {
                    scrobbled = true
                    sendScrobbleIntent(
                        context, track, state.durationMs,
                        state.positionMs, playing = state.isPlaying,
                        scrobble = true,
                    )
                }
            }
        }
    }
}

@Composable
internal fun NavoraVoiceSearchEffect(
    container: AppContainer,
    settings: io.github.asterlywin.navora.core.settingsschema.NavoraSettings,
    hasPermission: Boolean,
    voiceQuery: String?,
    openPlayer: () -> Unit,
    onVoiceQueryConsumed: () -> Unit,
) {
    // Voice search: play the best library matches for the spoken query.
    // Excluded folders are respected, like the library view.
    LaunchedEffect(voiceQuery, hasPermission) {
        val query = voiceQuery ?: return@LaunchedEffect
        if (!hasPermission) return@LaunchedEffect
        onVoiceQueryConsumed()
        val tracks = FolderExclusions.filterVisible(
            withContext(Dispatchers.IO) {
                runCatching { container.repository.allTracksOnce() }
                    .onFailure { Log.e("NavoraApp", "Load tracks failed", it) }
                    .getOrDefault(emptyList())
            },
            settings.excludedFolders,
        )
        val words = query.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val matches = if (words.isEmpty()) {
            tracks
        } else {
            tracks.filter { track ->
                val haystack = "${track.title} ${track.artistDisplay} ${track.album}"
                    .lowercase()
                words.all { it in haystack }
            }
        }
        if (matches.isNotEmpty()) {
            container.controller.playQueue(matches, 0)
            openPlayer()
        }
    }
}

@Composable
internal fun NavoraLanguagePackRecoveryEffect(
    container: AppContainer,
    context: Context,
    resources: android.content.res.Resources,
    showMessage: (String) -> Unit,
) {
    // Language-pack safe recovery: attachBaseContext flags a
    // corrupt/incompatible selected pack instead of crash-looping
    // on it. Surface it once, remove the damaged pack, and clear
    // the selection so the built-in language stays. Also covers a
    // pack that went bad while selected without a restart flag.
    LaunchedEffect(Unit) {
        container.settingsStore.loaded.first { it }
        val prefs = context.getSharedPreferences(
            SettingsStore.PREFS_NAME,
            android.content.Context.MODE_PRIVATE,
        )
        val flagged = prefs.getString(
            SettingsStore.KEY_PACK_RECOVERY,
            null,
        )
        val selected = container.settingsStore.settings.value
            .languagePackCode
        val badCode = flagged ?: selected.takeIf { code ->
            code.isNotBlank() && withContext(Dispatchers.IO) {
                LanguagePackFiles.loadSelected(context, code) == null
            }
        }
        if (badCode.isNullOrBlank()) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            LanguagePackFiles.store(context).delete(badCode)
        }
        if (selected == badCode) {
            container.settingsStore.update {
                it.copy(languagePackCode = "")
            }
        }
        prefs.edit().remove(SettingsStore.KEY_PACK_RECOVERY).apply()
        showMessage(
            resources.getString(R.string.language_pack_recovered),
        )
    }
}

@Composable
internal fun NavoraPlaylistResumeEffect(
    container: AppContainer,
    playlistResumeOriginState: MutableState<ResumeOrigin?>,
) {
    var playlistResumeOrigin by playlistResumeOriginState
    LaunchedEffect(playlistResumeOrigin) {
        val origin = playlistResumeOrigin ?: return@LaunchedEffect
        // Identity precomputed once per origin: the state collector
        // below runs on every 500 ms position tick, so per-tick work
        // must be O(1) — no id mapping, no sorting. The queue list
        // reference only changes on a structural queue change
        // (QueueManager replaces it), so stillOurs is rechecked only
        // then; shuffled matching is by id multiset, unshuffled by
        // exact id order.
        val originIdCounts: Map<Long, Int>? = if (origin.shuffled) {
            origin.queueTrackIds.groupingBy { it }.eachCount()
        } else {
            null
        }
        // First occurrence wins, matching the old indexOf lookup.
        val shuffledPlaylistIndex: Map<Long, Int> = if (origin.shuffled) {
            buildMap {
                origin.queueTrackIds.forEachIndexed { index, trackId ->
                    putIfAbsent(trackId, origin.playlistIndices.getOrElse(index) { -1 })
                }
            }
        } else {
            emptyMap()
        }
        var lastQueueRef: List<Track>? = null
        var lastStillOurs = false
        var lastTrackId: Long? = null
        var lastIndex = -1
        var lastPosition = -1L
        var wasPlaying = false
        container.controller.state.collect { state ->
            val track = state.currentTrack ?: return@collect
            if (state.queue !== lastQueueRef) {
                lastQueueRef = state.queue
                lastStillOurs = if (originIdCounts != null) {
                    state.queue.size == origin.queueTrackIds.size &&
                        state.queue.groupingBy { it.id }.eachCount() ==
                        originIdCounts
                } else {
                    state.queue.size == origin.queueTrackIds.size &&
                        state.queue.indices.all {
                            state.queue[it].id == origin.queueTrackIds[it]
                        }
                }
            }
            if (!lastStillOurs) {
                if (playlistResumeOrigin == origin) playlistResumeOrigin = null
                return@collect
            }
            val playlistIndex = if (origin.shuffled) {
                shuffledPlaylistIndex[track.id]?.takeIf { it >= 0 }
            } else {
                origin.playlistIndices.getOrNull(state.currentIndex)
            } ?: return@collect
            val changed = track.id != lastTrackId ||
                playlistIndex != lastIndex ||
                kotlin.math.abs(state.positionMs - lastPosition) >= 5_000L ||
                (wasPlaying && !state.playWhenReady &&
                    state.positionMs != lastPosition)
            if (changed) {
                lastTrackId = track.id
                lastIndex = playlistIndex
                lastPosition = state.positionMs
                runCatching {
                    container.repository.savePlaylistResume(
                        origin.playlistId, track.id,
                        state.positionMs, playlistIndex,
                    )
                }
            }
            wasPlaying = state.playWhenReady
        }
    }
}
