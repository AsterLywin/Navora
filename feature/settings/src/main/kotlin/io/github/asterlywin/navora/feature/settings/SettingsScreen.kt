package io.github.asterlywin.navora.feature.settings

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.asterlywin.navora.core.settingsschema.AccentColor
import io.github.asterlywin.navora.core.ui.CrackDivider
import io.github.asterlywin.navora.core.ui.MaskEmblem
import io.github.asterlywin.navora.core.settingsschema.AppLanguage
import io.github.asterlywin.navora.core.settingsschema.NavoraSettings
import io.github.asterlywin.navora.core.settingsschema.ThemeMode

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
) {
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

        SectionTitle(R.string.settings_section_language)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
        Spacer(Modifier.size(24.dp))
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
