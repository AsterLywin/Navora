package io.github.asterlywin.navora

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import android.content.Context
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Checkbox
import androidx.compose.material3.RadioButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.DrawerState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.asterlywin.navora.core.model.FolderExclusions
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.model.BackupRestoreMode
import io.github.asterlywin.navora.core.model.BackupRestoreOptions
import io.github.asterlywin.navora.core.model.BackupSection
import io.github.asterlywin.navora.core.model.NavoraBackup
import io.github.asterlywin.navora.core.settingsschema.GestureAction
import io.github.asterlywin.navora.core.ui.clearArtworkCache
import io.github.asterlywin.navora.core.ui.GestureFeedback
import io.github.asterlywin.navora.core.ui.CloseDragCallbacks
import io.github.asterlywin.navora.core.ui.HorizontalCloseDragCallbacks
import io.github.asterlywin.navora.core.ui.playerSheet
import io.github.asterlywin.navora.core.ui.NavoraDialog
import io.github.asterlywin.navora.feature.nowplaying.NowPlayingScreen
import io.github.asterlywin.navora.feature.files.FileInfoDialog
import io.github.asterlywin.navora.core.media.LanguagePackDownloader
import io.github.asterlywin.navora.core.media.LanguagePackResult
import io.github.asterlywin.navora.core.settingsschema.AppLanguage
import io.github.asterlywin.navora.core.settingsschema.FileTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.MutableState
import io.github.asterlywin.navora.core.model.GoToCallbacks
import io.github.asterlywin.navora.core.model.ProxyConfig
import io.github.asterlywin.navora.core.ui.PlayerSheetState
import io.github.asterlywin.navora.core.ui.TrackActionCallbacks
import kotlinx.coroutines.CoroutineScope

@Composable
internal fun NavoraPlayerSheetOverlay(
    container: AppContainer,
    settings: io.github.asterlywin.navora.core.settingsschema.NavoraSettings,
    context: Context,
    scope: CoroutineScope,
    nowPlayingOpen: Boolean,
    playerSheet: PlayerSheetState,
    drawerState: DrawerState,
    goToCallbacks: GoToCallbacks,
    trackActions: TrackActionCallbacks,
    closePlayerAnimated: () -> Unit,
    navigate: (Destination) -> Unit,
    openFavorites: () -> Unit,
    openManager: (String) -> Unit,
    gestureAction: (GestureAction) -> Unit,
    volumeSteps: (Int) -> Unit,
    tempoSteps: (Int) -> Unit,
    sheetCloseDrag: CloseDragCallbacks,
    sheetHorizontalCloseDrag: HorizontalCloseDragCallbacks,
    gestureFeedbackState: MutableState<GestureFeedback?>,
    infoTrackState: MutableState<Track?>,
) {
    var gestureFeedback by gestureFeedbackState
    var infoTrack by infoTrackState
    // Player sheet over the whole shell: dragging it down reveals
    // the library, top bar and mini-player already in place behind
    // it (mock-approved close animation). Transform is graphicsLayer
    // only; insets pad the content, background covers the full sheet.
    if (nowPlayingOpen) {
        Box(Modifier.fillMaxSize().playerSheet(playerSheet)) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Box(
                    Modifier.fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding(),
                ) {
                    NowPlayingScreen(
                    controller = container.controller,
                    onToggleFavorite = { track ->
                        scope.launch {
                            runCatching {
                                container.repository.setFavorite(track.id, !track.isFavorite)
                            }.onSuccess {
                                // Flip the heart/menu/widget now, not on
                                // the next queue reload.
                                container.controller.onTrackFavoriteChanged(
                                    track.id, !track.isFavorite,
                                )
                            }.onFailure { Log.e("NavoraApp", "Favorite toggle failed", it) }
                        }
                    },
                    onOpenEqualizer = { navigate(Destination.SOUND) },
                    repository = container.repository,
                    onSmartShuffleChanged = { enabled ->
                        container.settingsStore.update { it.copy(smartShuffle = enabled) }
                    },
                    lyricsLoader = { track ->
                        container.lyricsLoader.load(track, settings.preferSidecarLyrics)
                    },
                    fullArtworkLoader = { track ->
                        fullArtworkUri(context, container, track)
                    },
                    showLyrics = settings.showLyrics,
                    onOpenFileInfo = { infoTrack = it },
                    onlineLyricsFetcher = { track ->
                        container.onlineLyrics.fetch(track)
                    },
                    onlineLyricsAccept = { track, candidate ->
                        container.onlineLyrics.accept(track, candidate)
                    },
                    onlineLyricsAuto = settings.onlineLyricsAuto,
                    tagEditor = container.tagEditor,
                    lyricsSidecarWriter = container.lyricsSidecarWriter,
                    trackActions = trackActions,
                    wordByWordLyrics = settings.wordByWordLyrics,
                    speed = settings.speed,
                    onSpeedChange = { newSpeed ->
                        container.settingsStore.update { it.copy(speed = newSpeed) }
                    },
                    gesturesEnabled = settings.gesturesEnabled,
                    gestureActions = settings.gestureActions,
                    onGestureAction = { gestureAction(it) },
                    onVolumeSteps = { volumeSteps(it) },
                    onTempoSteps = { tempoSteps(it) },
                    gestureFeedback = gestureFeedback,
                    onGestureFeedback = { gestureFeedback = it },
                    seekStepSeconds = settings.seekStepSeconds,
                    dspSettings = settings.dsp,
                    onDspSettingsChange = { dsp ->
                        container.settingsStore.update { it.withDsp(dsp) }
                    },
                    onOpenDrawer = { scope.launch { drawerState.open() } },
                    onGoToAlbum = { track -> goToCallbacks.onGoToAlbum(track) },
                    onGoToPlaylist = { openManager("QUEUE") },
                    onClosePlayer = { closePlayerAnimated() },
                    onOpenLibrary = { navigate(Destination.LIBRARY) },
                    onOpenFavorites = openFavorites,
                    onShuffleAll = {
                        scope.launch {
                            val tracks = FolderExclusions.filterVisible(
                                withContext(Dispatchers.IO) {
                                    try {
                                        container.repository.allTracksOnce()
                                    } catch (error: Exception) {
                                        Log.e(
                                            "NavoraApp",
                                            "Load tracks failed",
                                            error,
                                        )
                                        emptyList()
                                    }
                                },
                                settings.excludedFolders,
                            )
                            if (tracks.isNotEmpty()) {
                                container.controller.playQueue(
                                    tracks, 0, 0L, shuffle = true,
                                )
                            }
                        }
                    },
                    closeDrag = sheetCloseDrag,
                    horizontalCloseDrag = sheetHorizontalCloseDrag,
                    sheetState = playerSheet,
                    )
                    }
                }
        }
    }
}

@Composable
internal fun NavoraLanguagePromptDialog(
    container: AppContainer,
    context: Context,
    resources: android.content.res.Resources,
    scope: CoroutineScope,
    onLanguageChanged: () -> Unit,
    languagePromptCodeState: MutableState<String?>,
    languagePromptBusyState: MutableState<Boolean>,
    languagePromptMessageState: MutableState<String?>,
) {
    var languagePromptCode by languagePromptCodeState
    var languagePromptBusy by languagePromptBusyState
    var languagePromptMessage by languagePromptMessageState
    languagePromptCode?.let { code ->
        val nativeName = remember(code) {
            java.util.Locale(code).getDisplayLanguage(
                java.util.Locale(code),
            ).replaceFirstChar { it.titlecase(java.util.Locale(code)) }
        }
        fun dismissPrompt() {
            container.settingsStore.update {
                it.copy(
                    dismissedLanguagePrompts =
                        it.dismissedLanguagePrompts + code,
                )
            }
            languagePromptCode = null
            languagePromptMessage = null
        }
        NavoraDialog(
            onDismiss = { if (!languagePromptBusy) dismissPrompt() },
            title = stringResource(R.string.language_prompt_title),
            confirmText = if (languagePromptMessage == null) {
                stringResource(R.string.language_prompt_download, nativeName)
            } else {
                null
            },
            onConfirm = {
                            languagePromptBusy = true
                            scope.launch {
                                val downloader = LanguagePackDownloader(
                                    LanguagePackFiles.store(context),
                                )
                                val index = downloader.fetchIndex()
                                val entry = (index as?
                                    LanguagePackResult.Ok)
                                    ?.value?.firstOrNull { it.code == code }
                                when {
                                    entry != null -> {
                                        val installed = downloader
                                            .downloadAndInstall(entry)
                                        languagePromptBusy = false
                                        if (installed is
                                            LanguagePackResult.Ok
                                        ) {
                                            container.settingsStore
                                                .update {
                                                    it.copy(
                                                        languagePackCode =
                                                            code,
                                                    )
                                                }
                                            languagePromptCode = null
                                            onLanguageChanged()
                                        } else {
                                            languagePromptMessage =
                                                resources.getString(
                                                    R.string
                                                        .language_prompt_failed,
                                                )
                                        }
                                    }
                                    index is LanguagePackResult.Ok -> {
                                        languagePromptBusy = false
                                        languagePromptMessage =
                                            resources.getString(
                                                R.string
                                                    .language_prompt_not_available,
                                                nativeName,
                                            )
                                    }
                                    else -> {
                                        languagePromptBusy = false
                                        languagePromptMessage =
                                            resources.getString(
                                                R.string
                                                    .language_prompt_failed,
                                            )
                                    }
                                }
                            }
                        },
            confirmEnabled = !languagePromptBusy,
            dismissText = stringResource(R.string.language_prompt_english),
            onDismissButton = {
                if (!languagePromptBusy) {
                        if (languagePromptMessage == null) {
                            container.settingsStore.update {
                                it.copy(language = AppLanguage.ENGLISH)
                            }
                            languagePromptCode = null
                            onLanguageChanged()
                        } else {
                            dismissPrompt()
                        }
                }
            },
        ) {
                Column {
                    Text(
                        languagePromptMessage ?: stringResource(
                            R.string.language_prompt_body, nativeName,
                        ),
                    )
                    if (languagePromptBusy) {
                        Spacer(Modifier.size(12.dp))
                        CircularProgressIndicator(Modifier.size(20.dp))
                    }
                }
        }
    }
}

@Composable
internal fun NavoraRestoreDialog(
    container: AppContainer,
    settings: io.github.asterlywin.navora.core.settingsschema.NavoraSettings,
    context: Context,
    resources: android.content.res.Resources,
    scope: CoroutineScope,
    showMessage: (String) -> Unit,
    onLanguageChanged: () -> Unit,
    pendingRestoreState: MutableState<NavoraBackup?>,
    installedThemesState: MutableState<List<FileTheme>>,
    proxyConfigState: MutableState<ProxyConfig>,
    proxyHasPasswordState: MutableState<Boolean>,
) {
    var pendingRestore by pendingRestoreState
    var installedThemes by installedThemesState
    var proxyConfig by proxyConfigState
    var proxyHasPassword by proxyHasPasswordState
    pendingRestore?.let { backup ->
        // Selective merge restore (audit 9): choose sections and
        // merge-vs-replace; defaults are the historic full replace.
        val available = BackupRestoreOptions.availableSections(backup)
        var selectedSections by remember(backup.createdAtMs) {
            mutableStateOf(available.toSet())
        }
        var mergeMode by remember(backup.createdAtMs) {
            mutableStateOf(false)
        }
        NavoraDialog(
    onDismiss = { pendingRestore = null },
    title = stringResource(R.string.restore_confirm_title),
    confirmText = stringResource(R.string.restore_confirm_action),
    onConfirm = {
                            val options = BackupRestoreOptions(
                                sections = selectedSections,
                                mode = if (mergeMode) {
                                    BackupRestoreMode.MERGE
                                } else {
                                    BackupRestoreMode.REPLACE
                                },
                            )
                            pendingRestore = null
                            scope.launch {
                                // Database first (one transaction), then the
                                // migration sections (themes before settings,
                                // so the active file theme resolves), settings
                                // last: a database failure leaves data untouched.
                                val result = withContext(Dispatchers.IO) {
                                    runCatching {
                                        val report = container.repository
                                            .restoreBackupData(backup, options)
                                        val applied = BackupMigration.apply(
                                            context, backup,
                                            container.networkStore,
                                            container.themeStore,
                                            container.proxyStore,
                                            options,
                                        )
                                        report to applied
                                    }
                                }
                                result.onSuccess { (report, applied) ->
                                    val applySettings = options.includes(
                                        BackupSection.SETTINGS,
                                    )
                                    val restoredSettings =
                                        io.github.asterlywin.navora.core.settingsschema
                                            .NavoraSettings.fromMap(backup.settings)
                                    val languageChanged = applySettings &&
                                        restoredSettings.language != settings.language
                                    if (applySettings) {
                                        container.settingsStore.update {
                                            restoredSettings
                                        }
                                    }
                                    proxyConfig = container.proxyStore.current()
                                    proxyHasPassword = container.proxyStore.hasPassword()
                                    scope.launch {
                                        installedThemes = withContext(Dispatchers.IO) {
                                            container.themeStore.list()
                                        }
                                    }
                                    val message = buildString {
                                        append(
                                            resources.getString(
                                                R.string.restore_done,
                                                report.playlistsRestored,
                                                report.bookmarksRestored,
                                            ),
                                        )
                                        if (report.playlistsMerged > 0) {
                                            append('\n').append(
                                                resources.getString(
                                                    R.string.restore_merged_note,
                                                    report.playlistsMerged,
                                                ),
                                            )
                                        }
                                        if (applied.sourcesNeedingPassword > 0) {
                                            append('\n').append(
                                                resources.getString(
                                                    R.string.restore_passwords_needed,
                                                    applied.sourcesNeedingPassword,
                                                ),
                                            )
                                        }
                                        if (applied.proxyNeedsPassword) {
                                            append('\n').append(
                                                resources.getString(
                                                    R.string.restore_proxy_password_needed,
                                                ),
                                            )
                                        }
                                        if (applySettings &&
                                            restoredSettings.safRoots.isNotEmpty()
                                        ) {
                                            append('\n').append(
                                                resources.getString(
                                                    R.string.restore_saf_regrant,
                                                ),
                                            )
                                        }
                                    }
                                    showMessage(message)
                                    if (languageChanged) onLanguageChanged()
                                }.onFailure { error ->
                                    Log.e("NavoraApp", "Restore failed", error)
                                    showMessage(resources.getString(R.string.restore_failed))
                                }
                            }
                        },
    confirmEnabled = selectedSections.isNotEmpty(),
    dismissText = stringResource(R.string.restore_cancel),
    onDismissButton = { pendingRestore = null },
) {
Column(
                    Modifier
                        .heightIn(max = 480.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Text(stringResource(R.string.restore_confirm_body))
                    Spacer(Modifier.size(8.dp))
                    Text(stringResource(R.string.restore_choose_sections))
                    available.forEach { section ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = section in selectedSections,
                                onCheckedChange = { checked ->
                                    selectedSections = if (checked) {
                                        selectedSections + section
                                    } else {
                                        selectedSections - section
                                    }
                                },
                            )
                            Text(
                                text = restoreSectionLabel(backup, section),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                    Spacer(Modifier.size(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(
                            selected = !mergeMode,
                            onClick = { mergeMode = false },
                        )
                        Text(
                            text = stringResource(
                                R.string.restore_mode_replace,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(
                            selected = mergeMode,
                            onClick = { mergeMode = true },
                        )
                        Text(
                            text = stringResource(
                                R.string.restore_mode_merge,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    Spacer(Modifier.size(8.dp))
                    Text(stringResource(R.string.backup_transfer_note))
                }
}
    }
}

@Composable
internal fun NavoraInfoTrackDialog(
    container: AppContainer,
    context: Context,
    resources: android.content.res.Resources,
    scope: CoroutineScope,
    showMessage: (String) -> Unit,
    infoTrackState: MutableState<Track?>,
) {
    var infoTrack by infoTrackState
    infoTrack?.let { track ->
        FileInfoDialog(
            track = track,
            tagEditor = container.tagEditor,
            controller = container.controller,
            onDismiss = { infoTrack = null },
            onSetGroupArtwork = { forArtist, uriString ->
                scope.launch {
                    val count = runCatching {
                        container.repository.setGroupArtwork(
                            album = track.album,
                            albumArtist = track.albumArtist,
                            artist = track.artistDisplay,
                            uri = uriString,
                            forArtist = forArtist,
                        )
                    }.onFailure {
                        Log.e("NavoraApp", "Group cover failed", it)
                    }.getOrNull()
                    if (count != null) {
                        withContext(Dispatchers.IO) {
                            runCatching { clearArtworkCache(context) }
                        }
                        showMessage(
                            resources.getString(
                                R.string.group_cover_done, count,
                            ),
                        )
                    } else {
                        showMessage(
                            resources.getString(R.string.group_cover_failed),
                        )
                    }
                }
            },
            onEdited = { tags, artworkChanged ->
                scope.launch {
                    val artworkUri = when {
                        !artworkChanged -> track.artworkUri
                        tags.artwork != null -> withContext(Dispatchers.IO) {
                            writeArtworkCacheFile(context, tags.artwork!!, track.uri)
                        }
                        else -> null
                    }
                    val updatedTrack = track.copy(
                        title = tags.title.ifBlank { track.title },
                        artist = tags.artist,
                        album = tags.album,
                        albumArtist = tags.albumArtist.ifBlank { tags.artist },
                        genre = tags.genre.takeIf { it.isNotBlank() },
                        year = tags.year,
                        trackNumber = tags.trackNumber,
                        discNumber = tags.discNumber,
                        artworkUri = artworkUri,
                    )
                    runCatching {
                        container.repository.updateTrackMetadata(updatedTrack)
                    }.onFailure {
                        Log.e("NavoraApp", "Tag edit library update failed", it)
                        showMessage(resources.getString(R.string.tag_edit_update_failed))
                    }
                    // Refresh queue snapshot + live media metadata so
                    // now-playing/mini/notification/widget/queue rows
                    // show the edit now, not the pre-edit snapshot.
                    container.controller.onTrackMetadataChanged(updatedTrack)
                    if (artworkChanged) {
                        withContext(Dispatchers.IO) {
                            runCatching { clearArtworkCache(context) }
                                .onFailure {
                                    Log.e("NavoraApp", "Artwork cache clear failed", it)
                                }
                        }
                    }
                }
            },
        )
    }
}

@Composable
internal fun NavoraAddToPlaylistOverlay(
    container: AppContainer,
    settings: io.github.asterlywin.navora.core.settingsschema.NavoraSettings,
    showMessage: (String) -> Unit,
    addToPlaylistTracksState: MutableState<List<Track>>,
) {
    var addToPlaylistTracks by addToPlaylistTracksState
    if (addToPlaylistTracks.isNotEmpty()) {
        AddToPlaylistDialog(
            container = container,
            tracks = addToPlaylistTracks,
            askPlaylistName = settings.askPlaylistName,
            showMessage = showMessage,
            onDismiss = { addToPlaylistTracks = emptyList() },
        )
    }
}
