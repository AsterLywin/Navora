package io.github.asterlywin.navora.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.asterlywin.navora.core.settingsschema.AccentColor
import io.github.asterlywin.navora.core.settingsschema.AppFont
import io.github.asterlywin.navora.core.settingsschema.ReadyTheme
import io.github.asterlywin.navora.core.ui.CrackDivider
import io.github.asterlywin.navora.core.ui.MaskEmblem
import io.github.asterlywin.navora.core.settingsschema.AppLanguage
import io.github.asterlywin.navora.core.settingsschema.NavoraSettings
import io.github.asterlywin.navora.core.settingsschema.ThemeMode
import io.github.asterlywin.navora.core.domain.UpdateRelease
import io.github.asterlywin.navora.core.settingsschema.FileTheme
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.TextButton

@OptIn(ExperimentalLayoutApi::class)
/**
 * Phase 1 settings, sectioned the AIMP way (playback / library / appearance /
 * language / about). Each later phase deepens its own section.
 */
@Composable
fun SettingsScreen(
    settings: NavoraSettings,
    onSettingsChange: (NavoraSettings) -> Unit,
    folders: List<String>,
    onRescan: () -> Unit,
    versionName: String,
    modifier: Modifier = Modifier,
    onCreateBackup: () -> Unit = {},
    onRestoreBackup: () -> Unit = {},
    onExportSettings: () -> Unit = {},
    onImportSettings: () -> Unit = {},
    // Phase 7: file themes + updates. State lives in the app layer.
    installedThemes: List<FileTheme> = emptyList(),
    onImportTheme: () -> Unit = {},
    onExportTheme: (FileTheme?) -> Unit = {},
    onDeleteTheme: (FileTheme) -> Unit = {},
    updateState: UpdateUiState = UpdateUiState.Idle,
    onCheckUpdate: () -> Unit = {},
    onDownloadUpdate: (UpdateRelease) -> Unit = {},
    onInstallUpdate: () -> Unit = {},
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }
    // Settings search (phase 5): a section shows when the query matches its
    // title or any of its item titles, in the current language.
    val query = searchQuery.trim().lowercase()
    @Composable
    fun sectionVisible(titleRes: Int, vararg itemRes: Int): Boolean {
        if (query.isEmpty()) return true
        val haystacks = listOf(titleRes) + itemRes.toList()
        return haystacks.any { stringResource(it).lowercase().contains(query) }
    }
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Text(
            text = stringResource(R.string.settings_title),
            style = MaterialTheme.typography.titleLarge,
        )
        Spacer(Modifier.size(12.dp))
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text(stringResource(R.string.settings_search_hint)) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        if (sectionVisible(R.string.settings_section_appearance, R.string.settings_theme, R.string.settings_accent, R.string.settings_ready_theme, R.string.settings_font, R.string.settings_text_size)) {
        SectionTitle(R.string.settings_section_appearance)
        Text(
            text = stringResource(R.string.settings_theme),
            style = MaterialTheme.typography.bodyLarge,
        )
        Spacer(Modifier.size(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = settings.themeMode == ThemeMode.SYSTEM,
                onClick = { onSettingsChange(settings.copy(themeMode = ThemeMode.SYSTEM)) },
                label = { Text(stringResource(R.string.settings_theme_system)) },
            )
            FilterChip(
                selected = settings.themeMode == ThemeMode.LIGHT,
                onClick = { onSettingsChange(settings.copy(themeMode = ThemeMode.LIGHT)) },
                label = { Text(stringResource(R.string.settings_theme_light)) },
            )
            FilterChip(
                selected = settings.themeMode == ThemeMode.DARK,
                onClick = { onSettingsChange(settings.copy(themeMode = ThemeMode.DARK)) },
                label = { Text(stringResource(R.string.settings_theme_dark)) },
            )
        }
        Spacer(Modifier.size(16.dp))
        Text(
            text = stringResource(R.string.settings_accent),
            style = MaterialTheme.typography.bodyLarge,
        )
        Spacer(Modifier.size(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AccentColor.entries.forEach { accent ->
                val selected = settings.accent == accent
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(6.dp))
                        .background(Color(accent.argb))
                        .border(
                            width = if (selected) 3.dp else 0.dp,
                            color = MaterialTheme.colorScheme.onSurface,
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(6.dp),
                        )
                        .clickable { onSettingsChange(settings.copy(accent = accent)) },
                )
            }
        }


        Spacer(Modifier.size(16.dp))
        Text(
            text = stringResource(R.string.settings_ready_theme),
            style = MaterialTheme.typography.bodyLarge,
        )
        Spacer(Modifier.size(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ReadyTheme.entries.forEach { theme ->
                FilterChip(
                    selected = settings.readyTheme == theme,
                    onClick = { onSettingsChange(settings.copy(readyTheme = theme)) },
                    label = {
                        Text(
                            stringResource(
                                when (theme) {
                                    ReadyTheme.SHADOW_MASK -> R.string.ready_theme_shadow
                                    ReadyTheme.MIDNIGHT -> R.string.ready_theme_midnight
                                    ReadyTheme.CRIMSON -> R.string.ready_theme_crimson
                                    ReadyTheme.GRAPHITE -> R.string.ready_theme_graphite
                                    ReadyTheme.PORCELAIN -> R.string.ready_theme_porcelain
                                },
                            ),
                        )
                    },
                )
            }
        }
        Spacer(Modifier.size(16.dp))
        Text(
            text = stringResource(R.string.settings_font),
            style = MaterialTheme.typography.bodyLarge,
        )
        Spacer(Modifier.size(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppFont.entries.forEach { font ->
                FilterChip(
                    selected = settings.fontChoice == font,
                    onClick = { onSettingsChange(settings.copy(fontChoice = font)) },
                    label = {
                        Text(
                            stringResource(
                                when (font) {
                                    AppFont.SYSTEM -> R.string.font_system
                                    AppFont.SANS -> R.string.font_sans
                                    AppFont.SERIF -> R.string.font_serif
                                    AppFont.MONOSPACE -> R.string.font_mono
                                },
                            ),
                        )
                    },
                )
            }
        }
        Spacer(Modifier.size(16.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.settings_text_size),
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                text = settings.textScalePercent.toString() + "%",
                style = MaterialTheme.typography.labelMedium,
            )
        }
        Slider(
            value = settings.textScalePercent.toFloat(),
            onValueChange = {
                onSettingsChange(settings.copy(textScalePercent = it.toInt()))
            },
            valueRange = 85f..130f,
            steps = 8,
        )
        }
        if (sectionVisible(R.string.settings_section_language)) {
        SectionTitle(R.string.settings_section_language)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = settings.language == AppLanguage.SYSTEM,
                onClick = { onSettingsChange(settings.copy(language = AppLanguage.SYSTEM)) },
                label = { Text(stringResource(R.string.settings_language_system)) },
            )
            FilterChip(
                selected = settings.language == AppLanguage.PERSIAN,
                onClick = { onSettingsChange(settings.copy(language = AppLanguage.PERSIAN)) },
                label = { Text(stringResource(R.string.settings_language_persian)) },
            )
            FilterChip(
                selected = settings.language == AppLanguage.ENGLISH,
                onClick = { onSettingsChange(settings.copy(language = AppLanguage.ENGLISH)) },
                label = { Text(stringResource(R.string.settings_language_english)) },
            )
        }

        }
        if (sectionVisible(R.string.settings_section_playback, R.string.settings_resume)) {
        SectionTitle(R.string.settings_section_playback)
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.settings_resume),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                    text = stringResource(R.string.settings_resume_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = settings.resumeOnStart,
                onCheckedChange = { onSettingsChange(settings.copy(resumeOnStart = it)) },
            )
        }

        }
        if (sectionVisible(R.string.section_playlists, R.string.auto_bookmark, R.string.smart_auto_update, R.string.smart_shuffle)) {
        SectionTitle(R.string.section_playlists)
        SwitchRow(
            titleRes = R.string.auto_bookmark,
            hintRes = R.string.auto_bookmark_desc,
            checked = settings.autoBookmark,
            onCheckedChange = { onSettingsChange(settings.copy(autoBookmark = it)) },
        )
        SwitchRow(
            titleRes = R.string.smart_auto_update,
            hintRes = R.string.smart_auto_update_desc,
            checked = settings.smartPlaylistAutoUpdate,
            onCheckedChange = {
                onSettingsChange(settings.copy(smartPlaylistAutoUpdate = it))
            },
        )
        SwitchRow(
            titleRes = R.string.smart_shuffle,
            hintRes = R.string.smart_shuffle_desc,
            checked = settings.smartShuffle,
            onCheckedChange = { onSettingsChange(settings.copy(smartShuffle = it)) },
        )

        }
        if (sectionVisible(R.string.settings_section_library, R.string.settings_rescan, R.string.settings_folders)) {
        SectionTitle(R.string.settings_section_library)
        Button(onClick = onRescan) {
            Text(stringResource(R.string.settings_rescan))
        }
        Spacer(Modifier.size(8.dp))
        Text(
            text = stringResource(R.string.settings_folders),
            style = MaterialTheme.typography.bodyLarge,
        )
        Text(
            text = stringResource(R.string.settings_folders_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        folders.forEach { folder ->
            val included = folder !in settings.excludedFolders
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable {
                        val excluded = settings.excludedFolders.toMutableSet()
                        if (included) excluded.add(folder) else excluded.remove(folder)
                        onSettingsChange(settings.copy(excludedFolders = excluded))
                    }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = included,
                    onCheckedChange = { checked ->
                        val excluded = settings.excludedFolders.toMutableSet()
                        if (checked) excluded.remove(folder) else excluded.add(folder)
                        onSettingsChange(settings.copy(excludedFolders = excluded))
                    },
                )
                Text(
                    text = folder.ifBlank { stringResource(R.string.settings_folder_root) },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        }
        if (sectionVisible(R.string.settings_section_files, R.string.settings_auto_scan_saf, R.string.settings_scan_subfolders, R.string.settings_prefer_sidecar, R.string.settings_show_lyrics)) {
        SectionTitle(R.string.settings_section_files)
        SwitchRow(
            titleRes = R.string.settings_auto_scan_saf,
            hintRes = R.string.settings_auto_scan_saf_desc,
            checked = settings.autoScanSaf,
            onCheckedChange = { onSettingsChange(settings.copy(autoScanSaf = it)) },
        )
        SwitchRow(
            titleRes = R.string.settings_scan_subfolders,
            hintRes = R.string.settings_scan_subfolders_desc,
            checked = settings.scanSubfolders,
            onCheckedChange = { onSettingsChange(settings.copy(scanSubfolders = it)) },
        )
        SwitchRow(
            titleRes = R.string.settings_prefer_sidecar,
            hintRes = R.string.settings_prefer_sidecar_desc,
            checked = settings.preferSidecarLyrics,
            onCheckedChange = {
                onSettingsChange(settings.copy(preferSidecarLyrics = it))
            },
        )
        SwitchRow(
            titleRes = R.string.settings_show_lyrics,
            hintRes = R.string.settings_show_lyrics_desc,
            checked = settings.showLyrics,
            onCheckedChange = { onSettingsChange(settings.copy(showLyrics = it)) },
        )

        }

        if (sectionVisible(
                R.string.settings_section_network,
                R.string.settings_stream_buffer,
                R.string.settings_stream_reconnect,
                R.string.settings_stream_attempts,
                R.string.settings_network_timeout,
            )
        ) {
        SectionTitle(R.string.settings_section_network)
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.settings_stream_buffer),
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                text = stringResource(
                    R.string.settings_stream_buffer_value,
                    settings.streamBufferSeconds,
                ),
                style = MaterialTheme.typography.labelMedium,
            )
        }
        Slider(
            value = settings.streamBufferSeconds.toFloat(),
            onValueChange = {
                onSettingsChange(settings.copy(streamBufferSeconds = it.toInt()))
            },
            valueRange = 2f..60f,
            steps = 28,
        )
        Text(
            text = stringResource(R.string.settings_stream_buffer_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SwitchRow(
            titleRes = R.string.settings_stream_reconnect,
            hintRes = R.string.settings_stream_reconnect_desc,
            checked = settings.streamReconnect,
            onCheckedChange = { onSettingsChange(settings.copy(streamReconnect = it)) },
        )
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.settings_stream_attempts),
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                text = stringResource(
                    R.string.settings_stream_attempts_value,
                    settings.streamReconnectAttempts,
                ),
                style = MaterialTheme.typography.labelMedium,
            )
        }
        Slider(
            value = settings.streamReconnectAttempts.toFloat(),
            onValueChange = {
                onSettingsChange(settings.copy(streamReconnectAttempts = it.toInt()))
            },
            valueRange = 0f..10f,
            steps = 9,
        )
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.settings_network_timeout),
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                text = stringResource(
                    R.string.settings_network_timeout_value,
                    settings.networkTimeoutSeconds,
                ),
                style = MaterialTheme.typography.labelMedium,
            )
        }
        Slider(
            value = settings.networkTimeoutSeconds.toFloat(),
            onValueChange = {
                onSettingsChange(settings.copy(networkTimeoutSeconds = it.toInt()))
            },
            valueRange = 3f..60f,
            steps = 18,
        )
        }

        if (sectionVisible(
                R.string.settings_section_controls,
                R.string.controls_resume_headset,
                R.string.controls_pause_headset,
                R.string.controls_resume_bluetooth,
                R.string.controls_pause_bluetooth,
                R.string.controls_headset_double,
                R.string.controls_seek_step,
            )
        ) {
        SectionTitle(R.string.settings_section_controls)
        SwitchRow(
            titleRes = R.string.controls_resume_headset,
            hintRes = R.string.controls_resume_headset_desc,
            checked = settings.resumeOnHeadsetConnect,
            onCheckedChange = {
                onSettingsChange(settings.copy(resumeOnHeadsetConnect = it))
            },
        )
        SwitchRow(
            titleRes = R.string.controls_pause_headset,
            hintRes = R.string.controls_pause_headset_desc,
            checked = settings.pauseOnHeadsetDisconnect,
            onCheckedChange = {
                onSettingsChange(settings.copy(pauseOnHeadsetDisconnect = it))
            },
        )
        SwitchRow(
            titleRes = R.string.controls_resume_bluetooth,
            hintRes = R.string.controls_resume_bluetooth_desc,
            checked = settings.resumeOnBluetoothConnect,
            onCheckedChange = {
                onSettingsChange(settings.copy(resumeOnBluetoothConnect = it))
            },
        )
        SwitchRow(
            titleRes = R.string.controls_pause_bluetooth,
            hintRes = R.string.controls_pause_bluetooth_desc,
            checked = settings.pauseOnBluetoothDisconnect,
            onCheckedChange = {
                onSettingsChange(settings.copy(pauseOnBluetoothDisconnect = it))
            },
        )
        SwitchRow(
            titleRes = R.string.controls_headset_double,
            hintRes = R.string.controls_headset_double_desc,
            checked = settings.headsetDoublePressNext,
            onCheckedChange = {
                onSettingsChange(settings.copy(headsetDoublePressNext = it))
            },
        )
        Spacer(Modifier.size(8.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.controls_seek_step),
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                text = stringResource(
                    R.string.controls_seek_step_value,
                    settings.seekStepSeconds,
                ),
                style = MaterialTheme.typography.labelMedium,
            )
        }
        Slider(
            value = settings.seekStepSeconds.toFloat(),
            onValueChange = {
                onSettingsChange(settings.copy(seekStepSeconds = it.toInt()))
            },
            valueRange = 5f..60f,
            steps = 10,
        )
        Text(
            text = stringResource(R.string.controls_widget_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        }

        if (sectionVisible(
                R.string.settings_section_backup,
                R.string.backup_create,
                R.string.backup_restore,
                R.string.settings_export,
                R.string.settings_import,
            )
        ) {
        SectionTitle(R.string.settings_section_backup)
        Button(onClick = onCreateBackup, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.backup_create))
        }
        Text(
            text = stringResource(R.string.backup_create_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.size(12.dp))
        Button(onClick = onRestoreBackup, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.backup_restore))
        }
        Text(
            text = stringResource(R.string.backup_restore_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.size(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onExportSettings, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.settings_export))
            }
            Button(onClick = onImportSettings, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.settings_import))
            }
        }
        }

        if (sectionVisible(
                R.string.settings_section_lyrics_online,
                R.string.settings_online_lyrics,
                R.string.settings_word_by_word,
            )
        ) {
        SectionTitle(R.string.settings_section_lyrics_online)
        SwitchRow(
            titleRes = R.string.settings_online_lyrics,
            hintRes = R.string.settings_online_lyrics_desc,
            checked = settings.onlineLyricsAuto,
            onCheckedChange = { onSettingsChange(settings.copy(onlineLyricsAuto = it)) },
        )
        SwitchRow(
            titleRes = R.string.settings_word_by_word,
            hintRes = R.string.settings_word_by_word_desc,
            checked = settings.wordByWordLyrics,
            onCheckedChange = { onSettingsChange(settings.copy(wordByWordLyrics = it)) },
        )
        }

        if (sectionVisible(
                R.string.settings_section_file_themes,
                R.string.theme_import,
                R.string.theme_export_current,
            )
        ) {
        SectionTitle(R.string.settings_section_file_themes)
        Text(
            text = stringResource(R.string.theme_file_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.size(12.dp))
        if (installedThemes.isEmpty()) {
            Text(
                text = stringResource(R.string.theme_none_installed),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        var previewTheme by remember { mutableStateOf<FileTheme?>(null) }
        installedThemes.forEach { theme ->
            val active = settings.activeFileThemeId == theme.id
            Row(
                Modifier
                    .fillMaxWidth()
                    .border(
                        width = if (active) 2.dp else 1.dp,
                        color = if (active) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outline
                        },
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
                    )
                    .clickable { previewTheme = theme }
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Palette swatches: background, card, accent, live.
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(theme.background, theme.card, theme.accent, theme.live)
                        .forEach { argb ->
                            Box(
                                Modifier
                                    .size(22.dp)
                                    .clip(
                                        androidx.compose.foundation.shape
                                            .RoundedCornerShape(4.dp),
                                    )
                                    .background(Color(argb))
                                    .border(
                                        1.dp,
                                        MaterialTheme.colorScheme.outline,
                                        androidx.compose.foundation.shape
                                            .RoundedCornerShape(4.dp),
                                    ),
                            )
                        }
                }
                Spacer(Modifier.size(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = theme.name,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    if (theme.author.isNotBlank()) {
                        Text(
                            text = theme.author,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (active) {
                        Text(
                            text = stringResource(R.string.theme_active),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                TextButton(onClick = { onExportTheme(theme) }) {
                    Text(stringResource(R.string.theme_export))
                }
                TextButton(onClick = { onDeleteTheme(theme) }) {
                    Text(stringResource(R.string.theme_delete))
                }
            }
            Spacer(Modifier.size(8.dp))
        }
        previewTheme?.let { theme ->
            AlertDialog(
                onDismissRequest = { previewTheme = null },
                title = { Text(theme.name) },
                text = {
                    Column {
                        // Preview on the theme's own colors before applying.
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .clip(
                                    androidx.compose.foundation.shape
                                        .RoundedCornerShape(theme.cornerRadiusDp.dp),
                                )
                                .background(Color(theme.background))
                                .border(
                                    1.dp,
                                    Color(theme.border),
                                    androidx.compose.foundation.shape
                                        .RoundedCornerShape(theme.cornerRadiusDp.dp),
                                )
                                .padding(16.dp),
                        ) {
                            Column {
                                Text(
                                    text = stringResource(R.string.theme_preview_title),
                                    color = Color(theme.text),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    text = stringResource(R.string.theme_preview_body),
                                    color = Color(theme.textSecondary),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Spacer(Modifier.size(8.dp))
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(
                                            androidx.compose.foundation.shape
                                                .RoundedCornerShape(6.dp),
                                        )
                                        .background(Color(theme.card))
                                        .border(
                                            1.dp,
                                            Color(theme.border),
                                            androidx.compose.foundation.shape
                                                .RoundedCornerShape(6.dp),
                                        )
                                        .padding(12.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.theme_preview_card),
                                        color = Color(theme.accent),
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                            }
                        }
                        if (theme.author.isNotBlank()) {
                            Spacer(Modifier.size(8.dp))
                            Text(
                                text = stringResource(
                                    R.string.theme_by_author,
                                    theme.author,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            onSettingsChange(
                                settings.copy(activeFileThemeId = theme.id),
                            )
                            previewTheme = null
                        },
                    ) { Text(stringResource(R.string.theme_apply)) }
                },
                dismissButton = {
                    TextButton(onClick = { previewTheme = null }) {
                        Text(stringResource(R.string.theme_cancel))
                    }
                },
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onImportTheme, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.theme_import))
            }
            Button(
                onClick = { onExportTheme(null) },
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.theme_export_current))
            }
        }
        if (settings.activeFileThemeId != null) {
            Spacer(Modifier.size(8.dp))
            Button(
                onClick = {
                    onSettingsChange(settings.copy(activeFileThemeId = null))
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.theme_use_ready))
            }
        }
        }

        if (sectionVisible(
                R.string.settings_section_updates,
                R.string.update_check,
                R.string.settings_update_on_start,
            )
        ) {
        SectionTitle(R.string.settings_section_updates)
        SwitchRow(
            titleRes = R.string.settings_update_on_start,
            hintRes = R.string.settings_update_on_start_desc,
            checked = settings.updateCheckOnStart,
            onCheckedChange = {
                onSettingsChange(settings.copy(updateCheckOnStart = it))
            },
        )
        when (val state = updateState) {
            UpdateUiState.Idle -> Button(
                onClick = onCheckUpdate,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.update_check)) }
            UpdateUiState.Checking -> Row(
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.update_checking))
            }
            UpdateUiState.UpToDate -> Column {
                Text(
                    text = stringResource(R.string.update_up_to_date),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Spacer(Modifier.size(8.dp))
                Button(onClick = onCheckUpdate, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.update_check))
                }
            }
            is UpdateUiState.Available -> Column {
                Text(
                    text = stringResource(
                        R.string.update_available,
                        state.release.versionName,
                    ),
                    style = MaterialTheme.typography.bodyLarge,
                )
                if (state.release.notes.isNotBlank()) {
                    Spacer(Modifier.size(8.dp))
                    Text(
                        text = state.release.notes.take(1000),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.size(12.dp))
                Button(
                    onClick = { onDownloadUpdate(state.release) },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.update_download)) }
                Text(
                    text = stringResource(R.string.update_verify_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            UpdateUiState.Downloading -> Row(
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.update_downloading))
            }
            is UpdateUiState.Ready -> Column {
                Text(
                    text = stringResource(
                        R.string.update_ready,
                        state.release.versionName,
                    ),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Spacer(Modifier.size(12.dp))
                Button(onClick = onInstallUpdate, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.update_install))
                }
            }
            is UpdateUiState.Failed -> Column {
                Text(
                    text = stringResource(state.messageRes),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error,
                )
                Spacer(Modifier.size(8.dp))
                Button(onClick = onCheckUpdate, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.update_check))
                }
            }
        }
        }

        if (sectionVisible(R.string.settings_section_about)) {
        SectionTitle(R.string.settings_section_about)
        MaskEmblem(Modifier.size(72.dp))
        Spacer(Modifier.size(12.dp))
        Text(
            text = stringResource(R.string.settings_about_version, versionName),
            style = MaterialTheme.typography.bodyLarge,
        )
        Text(
            text = stringResource(R.string.settings_about_license),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(R.string.settings_about_credits),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.size(8.dp))
        Text(
            text = stringResource(R.string.settings_about_formats),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.size(24.dp))
        }
    }
}

@Composable
private fun SwitchRow(
    titleRes: Int,
    hintRes: Int,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(titleRes),
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                text = stringResource(hintRes),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SectionTitle(labelRes: Int) {
    Spacer(Modifier.size(24.dp))
    Text(
        text = stringResource(labelRes),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
    )
    Spacer(Modifier.size(8.dp))
    CrackDivider()
    Spacer(Modifier.size(12.dp))
}

/** Update flow state shown in settings; driven by the app layer. */
sealed interface UpdateUiState {
    data object Idle : UpdateUiState
    data object Checking : UpdateUiState
    data object UpToDate : UpdateUiState
    data class Available(val release: UpdateRelease) : UpdateUiState
    data object Downloading : UpdateUiState
    data class Ready(val release: UpdateRelease) : UpdateUiState
    data class Failed(val messageRes: Int) : UpdateUiState
}
