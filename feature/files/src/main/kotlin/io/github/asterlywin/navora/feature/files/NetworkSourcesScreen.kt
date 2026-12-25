package io.github.asterlywin.navora.feature.files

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
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.asterlywin.navora.core.database.LibraryRepository
import io.github.asterlywin.navora.core.ui.MaskDiscEmblem
import io.github.asterlywin.navora.player.api.PlaybackController
import io.github.asterlywin.navora.sources.network.NetworkClient
import io.github.asterlywin.navora.sources.network.NetworkEntry
import io.github.asterlywin.navora.sources.network.NetworkErrorKind
import io.github.asterlywin.navora.sources.network.NetworkException
import io.github.asterlywin.navora.sources.network.NetworkKind
import io.github.asterlywin.navora.sources.network.NetworkSourceConfig
import io.github.asterlywin.navora.sources.network.NetworkSourceStore
import io.github.asterlywin.navora.sources.network.RadioStation
import io.github.asterlywin.navora.sources.network.fetchRadioPlaylist
import io.github.asterlywin.navora.sources.network.networkClient
import io.github.asterlywin.navora.sources.network.toTrack
import kotlinx.coroutines.launch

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
) {
    val stations by store.stations.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val errorTexts = networkErrorTexts()
    val invalidUrlText = stringResource(R.string.radio_invalid_url)
    val importDoneText = stringResource(R.string.radio_import_done, 0)
    val importEmptyText = stringResource(R.string.radio_import_empty)
    var addOpen by remember { mutableStateOf(false) }
    var importOpen by remember { mutableStateOf(false) }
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
        var name by remember { mutableStateOf("") }
        var url by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { addOpen = false },
            title = { Text(stringResource(R.string.radio_add_station)) },
            text = {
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
            },
            confirmButton = {
                TextButton(onClick = {
                    if (!RadioStation.isStreamUrl(url)) {
                        showMessage(invalidUrlText)
                    } else {
                        store.upsertStation(
                            RadioStation(NetworkSourceStore.newId(), name, url),
                        )
                        addOpen = false
                    }
                }) { Text(stringResource(R.string.network_save)) }
            },
            dismissButton = {
                TextButton(onClick = { addOpen = false }) {
                    Text(stringResource(R.string.network_cancel))
                }
            },
        )
    }

    if (importOpen) {
        var url by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { importOpen = false },
            title = { Text(stringResource(R.string.radio_import_playlist)) },
            text = {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text(stringResource(R.string.radio_playlist_url)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    importOpen = false
                    importing = true
                    scope.launch {
                        fetchRadioPlaylist(url, timeoutMs, userAgent)
                            .onSuccess { imported ->
                                val added = store.importStations(imported)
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
                }) { Text(stringResource(R.string.network_save)) }
            },
            dismissButton = {
                TextButton(onClick = { importOpen = false }) {
                    Text(stringResource(R.string.network_cancel))
                }
            },
        )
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
    userAgent: String = "Navora",
    clientFactory: (NetworkSourceConfig, String?) -> NetworkClient =
        { config, password -> networkClient(config, password, timeoutMs, userAgent) },
) {
    val sources by store.sources.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val errorTexts = networkErrorTexts()
    val testOkText = stringResource(R.string.network_test_ok)
    val scanDoneText = stringResource(R.string.network_scan_done, 0)
    var formSource by remember { mutableStateOf<NetworkSourceConfig?>(null) }
    var formOpen by remember { mutableStateOf(false) }
    var browsing by remember { mutableStateOf<NetworkSourceConfig?>(null) }
    var stack by remember { mutableStateOf<List<NetBrowseLevel>>(emptyList()) }
    var entries by remember { mutableStateOf<List<NetworkEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }

    fun clientFor(config: NetworkSourceConfig): NetworkClient =
        clientFactory(config, store.passwordFor(config.id))

    val visibleEntries = if (showHiddenFolders) {
        entries
    } else {
        entries.filterNot { it.name.startsWith(".") }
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
                formSource = null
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
                                browsing = source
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
                            formSource = source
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
                    if (stack.isEmpty()) browsing = null else stack = stack.dropLast(1)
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
                            clientFor(config).walkAudio(level?.path ?: "")
                                .onSuccess { found ->
                                    found.forEach { entry ->
                                        runCatching {
                                            repository.upsertExternal(entry.toTrack(config))
                                        }
                                    }
                                    showMessage(scanDoneText.format(found.size))
                                }
                                .onFailure { error ->
                                    showMessage(
                                        errorTexts[errorKindOf(error)]
                                            ?: errorTexts.getValue(NetworkErrorKind.UNKNOWN),
                                    )
                                }
                            scanning = false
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
                if (browsing?.id == config.id) browsing = config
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
    showMessage: (String) -> Unit,
) {
    var kind by remember { mutableStateOf(initial?.kind ?: NetworkKind.SMB) }
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var host by remember { mutableStateOf(initial?.host ?: "") }
    var port by remember {
        mutableStateOf((initial?.port ?: NetworkKind.SMB.defaultPort).toString())
    }
    var username by remember { mutableStateOf(initial?.username ?: "") }
    var password by remember { mutableStateOf("") }
    var basePath by remember { mutableStateOf(initial?.basePath ?: "") }
    var useTls by remember { mutableStateOf(initial?.useTls ?: false) }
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

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (initial == null) {
                        R.string.network_add_source
                    } else {
                        R.string.network_edit_source
                    },
                ),
            )
        },
        text = {
            Column(
                Modifier
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NetworkKind.entries.forEach { option ->
                        FilterChip(
                            selected = kind == option,
                            onClick = {
                                kind = option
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
        },
        confirmButton = {
            Row {
                TextButton(onClick = {
                    val config = buildConfig()
                    if (config == null) {
                        showMessage(invalidText)
                    } else {
                        onTest(config, password.takeIf { it.isNotEmpty() })
                    }
                }) { Text(stringResource(R.string.network_test)) }
                TextButton(onClick = {
                    val config = buildConfig()
                    if (config == null) {
                        showMessage(invalidText)
                    } else {
                        onSave(config, password.takeIf { it.isNotEmpty() })
                    }
                }) { Text(stringResource(R.string.network_save)) }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.network_cancel))
            }
        },
    )
}
