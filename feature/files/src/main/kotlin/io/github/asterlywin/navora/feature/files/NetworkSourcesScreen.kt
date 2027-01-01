package io.github.asterlywin.navora.feature.files

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.asterlywin.navora.core.database.LibraryRepository
import io.github.asterlywin.navora.core.model.ProxyConfig
import io.github.asterlywin.navora.core.model.ScanRules
import io.github.asterlywin.navora.core.model.Track
import io.github.asterlywin.navora.core.ui.MaskDiscEmblem
import io.github.asterlywin.navora.core.ui.NavoraDialog
import io.github.asterlywin.navora.player.api.PlaybackController
import io.github.asterlywin.navora.sources.network.NetworkClient
import io.github.asterlywin.navora.sources.network.NetworkEntry
import io.github.asterlywin.navora.sources.network.NetworkErrorKind
import io.github.asterlywin.navora.sources.network.NetworkException
import io.github.asterlywin.navora.sources.network.NetworkKind
import io.github.asterlywin.navora.sources.network.NetworkSourceConfig
import io.github.asterlywin.navora.sources.network.NetworkSourceStore
import io.github.asterlywin.navora.sources.network.RadioStation
import io.github.asterlywin.navora.core.media.AudioTagCodec
import io.github.asterlywin.navora.sources.network.HlsStream
import io.github.asterlywin.navora.sources.network.fetchRadioPlaylist
import io.github.asterlywin.navora.sources.network.probeHls
import io.github.asterlywin.navora.sources.network.networkClient
import io.github.asterlywin.navora.sources.network.toTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** fa/en text for a network failure kind, captured for async callbacks. */
@Composable
internal fun networkErrorTexts(): Map<NetworkErrorKind, String> = mapOf(
    NetworkErrorKind.AUTH to stringResource(R.string.network_error_auth),
    NetworkErrorKind.TIMEOUT to stringResource(R.string.network_error_timeout),
    NetworkErrorKind.UNREACHABLE to stringResource(R.string.network_error_unreachable),
    NetworkErrorKind.NOT_FOUND to stringResource(R.string.network_error_not_found),
    NetworkErrorKind.TLS to stringResource(R.string.network_error_tls),
    NetworkErrorKind.PROTOCOL to stringResource(R.string.network_error_protocol),
    NetworkErrorKind.INVALID to stringResource(R.string.network_error_invalid),
    NetworkErrorKind.UNKNOWN to stringResource(R.string.network_error_unknown),
)

internal fun errorKindOf(error: Throwable): NetworkErrorKind =
    (error as? NetworkException)?.kind ?: NetworkErrorKind.UNKNOWN

/** Internet radio: stations, add by URL, import m3u/pls playlist URL. */
@Composable
fun RadioContent(
    store: NetworkSourceStore,
    controller: PlaybackController,
    timeoutMs: Int,
    showMessage: (String) -> Unit,
    userAgent: String = "Navora",
    proxyProvider: () -> Pair<ProxyConfig, String?> = { ProxyConfig() to null },
) {
    val stations by store.stations.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val errorTexts = networkErrorTexts()
    val invalidUrlText = stringResource(R.string.radio_invalid_url)
    val importDoneText = stringResource(R.string.radio_import_done, 0)
    val importEmptyText = stringResource(R.string.radio_import_empty)
    val hlsDetectedText = stringResource(R.string.radio_hls_detected)
    var addOpen by rememberSaveable(key = "navora.files.NetworkSourcesScreen.addOpen") { mutableStateOf(false) }
    var importOpen by rememberSaveable { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { addOpen = true }) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.radio_add_station))
            }
            Button(onClick = { importOpen = true }, enabled = !importing) {
                Text(stringResource(R.string.radio_import_playlist))
            }
            if (importing) CircularProgressIndicator(Modifier.size(20.dp))
        }
        Spacer(Modifier.size(12.dp))
        if (stations.isEmpty()) {
            Column(
                Modifier.fillMaxWidth().padding(top = 48.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                MaskDiscEmblem(Modifier.size(96.dp))
                Spacer(Modifier.size(16.dp))
                Text(
                    text = stringResource(R.string.radio_empty),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(stations, key = { it.id }) { station ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp))
                        .clickable { controller.playQueue(listOf(station.toTrack()), 0) }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.Radio, contentDescription = null)
                    Spacer(Modifier.size(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = station.name,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = station.url,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = {
                        controller.playQueue(listOf(station.toTrack()), 0)
                    }) {
                        Icon(
                            Icons.Filled.PlayArrow,
                            contentDescription = stringResource(R.string.files_play_folder),
                        )
                    }
                    IconButton(onClick = { store.removeStation(station.id) }) {
                        Icon(
                            Icons.Filled.Delete,
                            contentDescription = stringResource(R.string.radio_delete_station),
                        )
                    }
                }
            }
        }
    }

    if (addOpen) {
        var name by rememberSaveable(key = "navora.files.NetworkSourcesScreen.name") { mutableStateOf("") }
        var url by rememberSaveable(key = "navora.files.NetworkSourcesScreen.url") { mutableStateOf("") }
        NavoraDialog(
    onDismiss = { addOpen = false },
    title = stringResource(R.string.radio_add_station),
    confirmText = stringResource(R.string.network_save),
    onConfirm = {
                        if (!RadioStation.isStreamUrl(url)) {
                            showMessage(invalidUrlText)
                        } else {
                            val station = RadioStation(
                                NetworkSourceStore.newId(), name, url,
                            )
                            store.upsertStation(station)
                            addOpen = false
                            // Extensionless stream: probe once for HLS
                            // (audit 20) and tag the station if it is one.
                            if (HlsStream.needsSniff(url)) {
                                scope.launch {
                                    val (proxyConfig, proxyPassword) =
                                        proxyProvider()
                                    if (probeHls(
                                            url, timeoutMs, userAgent,
                                            proxyConfig, proxyPassword,
                                        )
                                    ) {
                                        store.upsertStation(
                                            station.copy(
                                                mimeType = HlsStream.MIME_TYPE,
                                            ),
                                        )
                                        showMessage(hlsDetectedText)
                                    }
                                }
                            }
                        }
                    },
    dismissText = stringResource(R.string.network_cancel),
    onDismissButton = { addOpen = false },
) {
Column {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(stringResource(R.string.radio_station_name)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.size(8.dp))
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text(stringResource(R.string.radio_station_url)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
}
    }

    if (importOpen) {
        var url by rememberSaveable(key = "navora.files.NetworkSourcesScreen.url2") { mutableStateOf("") }
        NavoraDialog(
    onDismiss = { importOpen = false },
    title = stringResource(R.string.radio_import_playlist),
    confirmText = stringResource(R.string.network_save),
    onConfirm = {
                        importOpen = false
                        importing = true
                        scope.launch {
                            val (proxyConfig, proxyPassword) = proxyProvider()
                            fetchRadioPlaylist(
                                url, timeoutMs, userAgent, proxyConfig, proxyPassword,
                            )
                                .onSuccess { imported ->
                                    // Probe extensionless entries for HLS,
                                    // bounded to the first 32 (audit 20).
                                    val withMime = coroutineScope {
                                        imported.mapIndexed { index, (name, url) ->
                                            async {
                                                val mime = if (
                                                    index < 32 &&
                                                    HlsStream.needsSniff(url) &&
                                                    probeHls(
                                                        url, timeoutMs,
                                                        userAgent, proxyConfig,
                                                        proxyPassword,
                                                    )
                                                ) {
                                                    HlsStream.MIME_TYPE
                                                } else {
                                                    null
                                                }
                                                Triple(name, url, mime)
                                            }
                                        }.awaitAll()
                                    }
                                    val added = store
                                        .importStationsWithMime(withMime)
                                    showMessage(
                                        if (added > 0) {
                                            importDoneText.format(added)
                                        } else {
                                            importEmptyText
                                        },
                                    )
                                }
                                .onFailure { error ->
                                    showMessage(
                                        errorTexts[errorKindOf(error)]
                                            ?: errorTexts.getValue(NetworkErrorKind.UNKNOWN),
                                    )
                                }
                            importing = false
                        }
                    },
    dismissText = stringResource(R.string.network_cancel),
    onDismissButton = { importOpen = false },
) {
OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text(stringResource(R.string.radio_playlist_url)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
}
    }
}

private data class NetBrowseLevel(val path: String, val title: String)

/** SMB/WebDAV/FTP sources: add/edit/test, browse like a local folder, play, scan. */
@Composable
fun NetworkContent(
    store: NetworkSourceStore,
    controller: PlaybackController,
    repository: LibraryRepository,
    timeoutMs: Int,
    showMessage: (String) -> Unit,
    showHiddenFolders: Boolean = true,
    /** W5 skip-short for scan-into-library; durations are unknown here. */
    skipShortTracksSeconds: Int = 0,
    userAgent: String = "Navora",
    proxyProvider: () -> Pair<ProxyConfig, String?> = { ProxyConfig() to null },
    clientFactory: (NetworkSourceConfig, String?) -> NetworkClient =
        { config, password ->
            val (proxyConfig, proxyPassword) = proxyProvider()
            networkClient(
                config, password, timeoutMs, userAgent, proxyConfig, proxyPassword,
            )
        },
) {
    val sources by store.sources.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val errorTexts = networkErrorTexts()
    val testOkText = stringResource(R.string.network_test_ok)
    val scanDoneText = stringResource(R.string.network_scan_done, 0)
    // By id + saveable: rotation keeps the browse position/form, the
    // config shown is the live one, and a deleted source closes cleanly.
    var formSourceId by rememberSaveable(key = "navora.files.NetworkSourcesScreen.formSourceId") { mutableStateOf<String?>(null) }
    var formOpen by rememberSaveable(key = "navora.files.NetworkSourcesScreen.formOpen") { mutableStateOf(false) }
    var browsingId by rememberSaveable(key = "navora.files.NetworkSourcesScreen.browsingId") { mutableStateOf<String?>(null) }
    var stack by rememberSaveable(key = "navora.files.NetworkSourcesScreen.stack",
        stateSaver = listSaver<List<NetBrowseLevel>, String>(
            save = { levels -> levels.flatMap { listOf(it.path, it.title) } },
            restore = { flat ->
                flat.chunked(2).mapNotNull { parts ->
                    if (parts.size < 2) null else NetBrowseLevel(parts[0], parts[1])
                }
            },
        ),
    ) { mutableStateOf<List<NetBrowseLevel>>(emptyList()) }
    val browsing = sources.firstOrNull { it.id == browsingId }
    val formSource = sources.firstOrNull { it.id == formSourceId }
    var entries by remember { mutableStateOf<List<NetworkEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }

    fun clientFor(config: NetworkSourceConfig): NetworkClient =
        clientFactory(config, store.passwordFor(config.id))

    val visibleEntries = remember(entries, showHiddenFolders) {
        if (showHiddenFolders) entries
        else entries.filterNot { it.name.startsWith(".") }
    }

    val level = stack.lastOrNull()
    LaunchedEffect(browsing, level) {
        val config = browsing ?: return@LaunchedEffect
        loading = true
        clientFor(config).list(level?.path ?: "")
            .onSuccess { entries = it }
            .onFailure { error ->
                entries = emptyList()
                showMessage(
                    errorTexts[errorKindOf(error)]
                        ?: errorTexts.getValue(NetworkErrorKind.UNKNOWN),
                )
            }
        loading = false
    }

    Column(Modifier.fillMaxSize()) {
        if (browsing == null) {
            Button(onClick = {
                formSourceId = null
                formOpen = true
            }) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.network_add_source))
            }
            Spacer(Modifier.size(12.dp))
            if (sources.isEmpty()) {
                Column(
                    Modifier.fillMaxWidth().padding(top = 48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    MaskDiscEmblem(Modifier.size(96.dp))
                    Spacer(Modifier.size(16.dp))
                    Text(
                        text = stringResource(R.string.network_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            LazyColumn(Modifier.fillMaxSize()) {
                items(sources, key = { it.id }) { source ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.outline,
                                RoundedCornerShape(6.dp),
                            )
                            .clickable {
                                browsingId = source.id
                                stack = emptyList()
                                entries = emptyList()
                            }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.Cloud, contentDescription = null)
                        Spacer(Modifier.size(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = source.name,
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${source.kind.name} · ${source.host}:${source.port}" +
                                    if (source.basePath.isNotEmpty()) {
                                        " · ${source.basePath}"
                                    } else {
                                        ""
                                    },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = {
                            formSourceId = source.id
                            formOpen = true
                        }) {
                            Icon(
                                Icons.Filled.Edit,
                                contentDescription = stringResource(
                                    R.string.network_edit_source,
                                ),
                            )
                        }
                        IconButton(onClick = { store.removeSource(source.id) }) {
                            Icon(
                                Icons.Filled.Delete,
                                contentDescription = stringResource(
                                    R.string.network_delete_source,
                                ),
                            )
                        }
                    }
                }
            }
        } else {
            val config = browsing!!
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = {
                    if (stack.isEmpty()) browsingId = null else stack = stack.dropLast(1)
                }) {
                    Icon(
                        Icons.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.files_back),
                    )
                }
                Text(
                    text = level?.title ?: config.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (scanning) {
                    CircularProgressIndicator(Modifier.size(20.dp))
                } else {
                    IconButton(onClick = {
                        scanning = true
                        scope.launch {
                            val client = clientFor(config)
                            val walk = client.walkAudio(level?.path ?: "")
                            walk.onFailure { error ->
                                showMessage(
                                    errorTexts[errorKindOf(error)]
                                        ?: errorTexts.getValue(
                                            NetworkErrorKind.UNKNOWN,
                                        ),
                                )
                            }
                            walk.onSuccess { found ->
                                scope.launch {
                                    // Network track tags (audit 20):
                                    // fetch each file head (bounded)
                                    // and parse real tags instead of
                                    // filename-only rows.
                                    val enriched = enrichNetworkTracks(
                                        client, config, found,
                                    )
                                    // Same hidden/skip-short rules as the
                                    // local scans. Network durations are
                                    // unknown, so skip-short keeps them
                                    // (only known-short tracks are dropped).
                                    val kept = enriched
                                        .filter { track ->
                                            showHiddenFolders ||
                                                !ScanRules.isHiddenPath(
                                                    track.folderPath + "/" +
                                                        track.fileName,
                                                )
                                        }
                                        .filter { track ->
                                            ScanRules.keepScanned(
                                                track,
                                                showHiddenFolders = true,
                                                skipShortTracksSeconds =
                                                    skipShortTracksSeconds,
                                            )
                                        }
                                    kept.forEach { track ->
                                        runCatching {
                                            repository.upsertExternal(track)
                                        }
                                    }
                                    showMessage(scanDoneText.format(kept.size))
                                    scanning = false
                                }
                            }
                            if (walk.isFailure) scanning = false
                        }
                    }) {
                        Icon(
                            Icons.Filled.Refresh,
                            contentDescription = stringResource(
                                R.string.network_scan_library,
                            ),
                        )
                    }
                }
                IconButton(onClick = {
                    val audio = visibleEntries.filter { it.isAudio }
                    if (audio.isNotEmpty()) {
                        controller.playQueue(audio.map { it.toTrack(config) }, 0)
                    }
                }) {
                    Icon(
                        Icons.Filled.PlayArrow,
                        contentDescription = stringResource(R.string.files_play_folder),
                    )
                }
            }
            Spacer(Modifier.size(8.dp))
            when {
                loading -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                    CircularProgressIndicator()
                }
                visibleEntries.isEmpty() -> Text(
                    text = stringResource(R.string.files_empty_folder),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    items(visibleEntries, key = { it.path }) { entry ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    when {
                                        entry.isDirectory ->
                                            stack = stack + NetBrowseLevel(entry.path, entry.name)
                                        entry.isAudio -> {
                                            val audio = visibleEntries.filter { it.isAudio }
                                            val index = audio.indexOf(entry).coerceAtLeast(0)
                                            controller.playQueue(
                                                audio.map { it.toTrack(config) },
                                                index,
                                            )
                                        }
                                    }
                                }
                                .padding(vertical = 10.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                if (entry.isDirectory) {
                                    Icons.Filled.Folder
                                } else {
                                    Icons.Filled.AudioFile
                                },
                                contentDescription = null,
                                tint = if (entry.isAudio || entry.isDirectory) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                            Spacer(Modifier.size(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = entry.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (!entry.isDirectory && entry.sizeBytes > 0) {
                                    Text(
                                        text = formatSize(entry.sizeBytes),
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                        ),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (formOpen) {
        SourceFormDialog(
            initial = formSource,
            hasSavedPassword = formSource?.let { store.hasPassword(it.id) } == true,
            onDismiss = { formOpen = false },
            onSave = { config, password ->
                store.upsertSource(config, password)
                formOpen = false
                // browsing derives from the live list by id, so the
                // edited config is picked up without a snapshot swap.
            },
            onTest = { config, password ->
                scope.launch {
                    val effectivePassword = password ?: store.passwordFor(config.id)
                    clientFactory(config, effectivePassword).test()
                        .onSuccess { showMessage(testOkText) }
                        .onFailure { error ->
                            showMessage(
                                errorTexts[errorKindOf(error)]
                                    ?: errorTexts.getValue(NetworkErrorKind.UNKNOWN),
                            )
                        }
                }
            },
            onListShares = { config, password, onResult ->
                scope.launch {
                    val effectivePassword = password
                        ?: store.passwordFor(config.id)
                    onResult(
                        clientFactory(config, effectivePassword)
                            .listShares(),
                    )
                }
            },
            showMessage = showMessage,
        )
    }
}

@Composable
private fun SourceFormDialog(
    initial: NetworkSourceConfig?,
    hasSavedPassword: Boolean,
    onDismiss: () -> Unit,
    onSave: (NetworkSourceConfig, String?) -> Unit,
    onTest: (NetworkSourceConfig, String?) -> Unit,
    onListShares: (
        NetworkSourceConfig, String?, (Result<List<String>>) -> Unit,
    ) -> Unit = { _, _, _ -> },
    showMessage: (String) -> Unit,
) {
    var kindName by rememberSaveable(initial?.id, key = "navora.files.NetworkSourcesScreen.kindName:${initial?.id}") {
        mutableStateOf((initial?.kind ?: NetworkKind.SMB).name)
    }
    val kind = NetworkKind.entries.firstOrNull { it.name == kindName }
        ?: NetworkKind.SMB
    var name by rememberSaveable(initial?.id, key = "navora.files.NetworkSourcesScreen.name2:${initial?.id}") { mutableStateOf(initial?.name ?: "") }
    var host by rememberSaveable(initial?.id, key = "navora.files.NetworkSourcesScreen.host:${initial?.id}") { mutableStateOf(initial?.host ?: "") }
    var port by rememberSaveable(initial?.id, key = "navora.files.NetworkSourcesScreen.port:${initial?.id}") {
        mutableStateOf((initial?.port ?: NetworkKind.SMB.defaultPort).toString())
    }
    var username by rememberSaveable(initial?.id, key = "navora.files.NetworkSourcesScreen.username:${initial?.id}") {
        mutableStateOf(initial?.username ?: "")
    }
    // Password stays plain remember: never written to saved state.
    var password by remember { mutableStateOf("") }
    var basePath by rememberSaveable(initial?.id, key = "navora.files.NetworkSourcesScreen.basePath:${initial?.id}") {
        mutableStateOf(initial?.basePath ?: "")
    }
    var useTls by rememberSaveable(initial?.id, key = "navora.files.NetworkSourcesScreen.useTls:${initial?.id}") {
        mutableStateOf(initial?.useTls ?: false)
    }
    val invalidText = stringResource(R.string.network_invalid_source)

    fun buildConfig(): NetworkSourceConfig? {
        val parsedPort = port.toIntOrNull() ?: return null
        val config = NetworkSourceConfig(
            id = initial?.id ?: NetworkSourceStore.newId(),
            name = name,
            kind = kind,
            host = host,
            port = parsedPort,
            username = username,
            basePath = basePath,
            useTls = useTls && kind != NetworkKind.SMB,
        ).sanitized()
        return config.takeIf { it.isValid }
    }

    NavoraDialog(
    onDismiss = onDismiss,
    title = stringResource(
                        if (initial == null) {
                            R.string.network_add_source
                        } else {
                            R.string.network_edit_source
                        },
                    ),
    extraActions = {
    TextButton(onClick = {
                        val config = buildConfig()
                        if (config == null) {
                            showMessage(invalidText)
                        } else {
                            onTest(config, password.takeIf { it.isNotEmpty() })
                        }
                    }) { Text(stringResource(R.string.network_test)) }
    },
    confirmText = stringResource(R.string.network_save),
    onConfirm = {
                        val config = buildConfig()
                        if (config == null) {
                            showMessage(invalidText)
                        } else {
                            onSave(config, password.takeIf { it.isNotEmpty() })
                        }
                    },
    dismissText = stringResource(R.string.network_cancel),
    onDismissButton = onDismiss,
) {
Column(
                Modifier
                    .heightIn(
                        max = minOf(
                            520.dp,
                            (LocalConfiguration.current.screenHeightDp * 0.62f).dp,
                        ),
                    )
                    .verticalScroll(rememberScrollState()),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NetworkKind.entries.forEach { option ->
                        FilterChip(
                            selected = kind == option,
                            onClick = {
                                kindName = option.name
                                if (initial == null) {
                                    port = (if (useTls) {
                                        option.defaultTlsPort
                                    } else {
                                        option.defaultPort
                                    }).toString()
                                }
                            },
                            label = { Text(option.name) },
                        )
                    }
                }
                Spacer(Modifier.size(8.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.network_source_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.size(8.dp))
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text(stringResource(R.string.network_host)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.size(8.dp))
                OutlinedTextField(
                    value = port,
                    onValueChange = { port = it.filter { c -> c.isDigit() }.take(5) },
                    label = { Text(stringResource(R.string.network_port)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.size(8.dp))
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text(stringResource(R.string.network_username)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.size(8.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = {
                        Text(
                            stringResource(
                                if (hasSavedPassword) {
                                    R.string.network_password_keep
                                } else {
                                    R.string.network_password
                                },
                            ),
                        )
                    },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.size(8.dp))
                OutlinedTextField(
                    value = basePath,
                    onValueChange = { basePath = it },
                    label = { Text(stringResource(R.string.network_base_path)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (kind == NetworkKind.SMB) {
                    Text(
                        text = stringResource(R.string.network_base_path_smb_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    SmbDiscoveryRow(
                        onHostPicked = { host = it },
                        onListShares = {
                            val config = buildConfig()
                            if (config == null) {
                                showMessage(invalidText)
                                null
                            } else {
                                config to password.takeIf { it.isNotEmpty() }
                            }
                        },
                        listShares = onListShares,
                        onSharePicked = { basePath = it },
                        showMessage = showMessage,
                    )
                }
                if (kind != NetworkKind.SMB) {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.network_use_tls),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Switch(
                            checked = useTls,
                            onCheckedChange = { enabled ->
                                useTls = enabled
                                if (initial == null && kind == NetworkKind.WEBDAV) {
                                    port = (if (enabled) {
                                        kind.defaultTlsPort
                                    } else {
                                        kind.defaultPort
                                    }).toString()
                                }
                            },
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.network_credentials_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
}
}

/**
 * Network track tags (audit 20): fetches the head of each file
 * (384 KB cap, first 500 files, 4 at a time) and parses real tags.
 * Failures and files past the bound keep filename-only tracks. MP4
 * files with the moov atom at the end may not parse from the head.
 */
private suspend fun enrichNetworkTracks(
    client: NetworkClient,
    config: NetworkSourceConfig,
    entries: List<NetworkEntry>,
): List<Track> = coroutineScope {
    val semaphore = Semaphore(4)
    entries.mapIndexed { index, entry ->
        async {
            val base = entry.toTrack(config)
            if (index >= 500) return@async base
            semaphore.withPermit {
                withContext(Dispatchers.IO) {
                    runCatching {
                        val opened = client.openStream(entry.path, 0)
                        val head = opened.stream.use { stream ->
                            val buffer = ByteArray(384 * 1024)
                            var read = 0
                            while (read < buffer.size) {
                                val n = stream.read(
                                    buffer, read, buffer.size - read,
                                )
                                if (n < 0) break
                                read += n
                            }
                            buffer.copyOf(read)
                        }
                        val tags = AudioTagCodec.read(head, entry.name)
                        base.copy(
                            title = tags.title.ifBlank { base.title },
                            artist = tags.artist,
                            album = tags.album,
                            albumArtist = tags.albumArtist
                                .ifBlank { tags.artist },
                            genre = tags.genre.ifBlank { null },
                            year = tags.year,
                            trackNumber = tags.trackNumber,
                            discNumber = tags.discNumber,
                            durationMs = if (tags.durationMs > 0) {
                                tags.durationMs
                            } else {
                                base.durationMs
                            },
                        )
                    }.getOrDefault(base)
                }
            }
        }
    }.awaitAll()
}

/** SMB server discovery (mDNS _smb._tcp) + share listing (audit 20). */
@Composable
private fun SmbDiscoveryRow(
    onHostPicked: (String) -> Unit,
    onListShares: () -> Pair<NetworkSourceConfig, String?>?,
    listShares: (
        NetworkSourceConfig, String?, (Result<List<String>>) -> Unit,
    ) -> Unit,
    onSharePicked: (String) -> Unit,
    showMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var hosts by remember { mutableStateOf<List<String>>(emptyList()) }
    var shares by remember { mutableStateOf<List<String>>(emptyList()) }
    val noHostsText = stringResource(R.string.network_discover_none)
    val noSharesText = stringResource(R.string.network_shares_none)
    val sharesFailedText = stringResource(R.string.network_shares_failed)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(
            enabled = !busy,
            onClick = {
                busy = true
                scope.launch {
                    hosts = discoverSmbHosts(context)
                    if (hosts.isEmpty()) showMessage(noHostsText)
                    busy = false
                }
            },
        ) { Text(stringResource(R.string.network_discover_hosts)) }
        TextButton(
            enabled = !busy,
            onClick = {
                val request = onListShares() ?: return@TextButton
                busy = true
                listShares(request.first, request.second) { result ->
                    busy = false
                    result.onSuccess { found ->
                        shares = found
                        if (found.isEmpty()) showMessage(noSharesText)
                    }.onFailure { showMessage(sharesFailedText) }
                }
            },
        ) { Text(stringResource(R.string.network_list_shares)) }
        if (busy) CircularProgressIndicator(Modifier.size(20.dp))
    }
    hosts.forEach { found ->
        TextButton(onClick = { onHostPicked(found) }) { Text(found) }
    }
    shares.forEach { share ->
        TextButton(onClick = { onSharePicked(share) }) { Text(share) }
    }
}

/**
 * mDNS discovery of SMB servers (_smb._tcp), 4-second bound. Returns
 * host addresses/names; empty when nothing answers (common on filtered
 * networks) — manual host entry stays available.
 */
private suspend fun discoverSmbHosts(context: Context): List<String> {
    val nsd = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
        ?: return emptyList()
    val wifi = context.applicationContext
        .getSystemService(Context.WIFI_SERVICE) as? WifiManager
    val lock = wifi?.createMulticastLock("navora-smb-discovery")
        ?.apply { setReferenceCounted(false) }
    val found = linkedSetOf<String>()
    try {
        runCatching { lock?.acquire() }
        withTimeoutOrNull(4_000) {
            suspendCancellableCoroutine<Unit> { continuation ->
                val listener = object : NsdManager.DiscoveryListener {
                    override fun onDiscoveryStarted(serviceType: String) = Unit
                    override fun onServiceFound(info: NsdServiceInfo) {
                        resolveSmbHost(nsd, info) { host ->
                            if (host != null) synchronized(found) {
                                found.add(host)
                            }
                        }
                    }
                    override fun onServiceLost(info: NsdServiceInfo) = Unit
                    override fun onDiscoveryStopped(serviceType: String) {
                        if (continuation.isActive) continuation.resume(Unit)
                    }
                    override fun onStartDiscoveryFailed(
                        serviceType: String, errorCode: Int,
                    ) {
                        if (continuation.isActive) continuation.resume(Unit)
                    }
                    override fun onStopDiscoveryFailed(
                        serviceType: String, errorCode: Int,
                    ) = Unit
                }
                continuation.invokeOnCancellation {
                    runCatching { nsd.stopServiceDiscovery(listener) }
                }
                runCatching {
                    nsd.discoverServices(
                        "_smb._tcp", NsdManager.PROTOCOL_DNS_SD, listener,
                    )
                }.onFailure {
                    if (continuation.isActive) continuation.resume(Unit)
                }
                // Stop after the window so the timeout returns hosts.
                Thread {
                    Thread.sleep(3_500)
                    runCatching { nsd.stopServiceDiscovery(listener) }
                }.start()
            }
        }
    } finally {
        runCatching { if (lock?.isHeld == true) lock.release() }
    }
    return synchronized(found) { found.toList() }
}

private fun resolveSmbHost(
    nsd: NsdManager,
    info: NsdServiceInfo,
    onResolved: (String?) -> Unit,
) {
    val callback = object : NsdManager.ResolveListener {
        override fun onResolveFailed(
            serviceInfo: NsdServiceInfo, errorCode: Int,
        ) = onResolved(null)

        override fun onServiceResolved(resolved: NsdServiceInfo) {
            val address = if (Build.VERSION.SDK_INT >= 34) {
                resolved.hostAddresses.firstOrNull()
            } else {
                @Suppress("DEPRECATION") resolved.host
            }
            onResolved(
                address?.hostAddress ?: resolved.serviceName,
            )
        }
    }
    runCatching { nsd.resolveService(info, callback) }
        .onFailure { onResolved(null) }
}
