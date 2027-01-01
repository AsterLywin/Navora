package io.github.asterlywin.navora.feature.settings

import android.content.Context
import android.os.PowerManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.github.asterlywin.navora.core.domain.UpdateRelease
import io.github.asterlywin.navora.core.media.LanguageIndexEntry
import io.github.asterlywin.navora.core.dspmath.EqQuality
import io.github.asterlywin.navora.core.dspmath.ReplayGainMode
import io.github.asterlywin.navora.core.model.FolderExclusions
import io.github.asterlywin.navora.core.model.LibraryLayout
import io.github.asterlywin.navora.core.model.ProxyConfig
import io.github.asterlywin.navora.core.model.ProxyType
import io.github.asterlywin.navora.core.model.TrackSort
import io.github.asterlywin.navora.core.settingsschema.AccentColor
import io.github.asterlywin.navora.core.settingsschema.AppFont
import io.github.asterlywin.navora.core.settingsschema.AppLanguage
import io.github.asterlywin.navora.core.settingsschema.ButtonAction
import io.github.asterlywin.navora.core.settingsschema.FileTheme
import io.github.asterlywin.navora.core.settingsschema.GestureAction
import io.github.asterlywin.navora.core.settingsschema.GestureSlot
import io.github.asterlywin.navora.core.settingsschema.LayoutForce
import io.github.asterlywin.navora.core.settingsschema.LayoutSkin
import io.github.asterlywin.navora.core.settingsschema.spec
import io.github.asterlywin.navora.core.settingsschema.NotificationButton
import io.github.asterlywin.navora.core.settingsschema.NavoraSettings
import io.github.asterlywin.navora.core.settingsschema.ReadyTheme
import io.github.asterlywin.navora.core.settingsschema.ScreenOrientation
import io.github.asterlywin.navora.core.settingsschema.StartAction
import io.github.asterlywin.navora.core.settingsschema.effectiveStartAction
import io.github.asterlywin.navora.core.settingsschema.ThemeMode
import io.github.asterlywin.navora.core.settingsschema.UserAgentChoice
import io.github.asterlywin.navora.core.ui.CrackDivider
import io.github.asterlywin.navora.core.ui.rememberReducedMotion
import io.github.asterlywin.navora.core.ui.MaskEmblem
import io.github.asterlywin.navora.core.ui.NavoraIdentity
import io.github.asterlywin.navora.core.ui.NavoraDialog

/** Language request/contribute entry points (prefilled issue). */
object LanguageLinks {
    const val REQUEST_LANGUAGE =
        "https://github.com/AsterLywin/Navora/issues/new" +
            "?title=Language%20request%3A%20" +
            "&body=Please%20add%20my%20language%3A%20%0A%0A" +
            "I%20can%20help%20translate%3A%20yes%2Fno"
    const val TRANSLATE_GUIDE =
        "https://github.com/AsterLywin/Navora/blob/main/" +
            "translations/README.md"
}

/**
 * Downloadable languages: explicit-tap fetch of the official index,
 * per-pack completeness, download/update/delete/use, and the
 * request/contribute entry points. Applying a pack recreates the
 * activity (same as switching fa/en) so every surface re-reads
 * strings through the pack resources.
 */
@Composable
internal fun LanguagePacksBlock(
    state: LanguagePackUiState,
    activeCode: String,
    onFetch: () -> Unit,
    onDownload: (LanguageIndexEntry) -> Unit,
    onDelete: (String) -> Unit,
    onUse: (String) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.settings_language_packs_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        when (state) {
            LanguagePackUiState.Idle -> {
                Button(onClick = onFetch) {
                    Text(stringResource(R.string.settings_language_fetch))
                }
            }
            LanguagePackUiState.FetchingIndex -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp))
                    Spacer(Modifier.size(12.dp))
                    Text(
                        stringResource(
                            R.string.settings_language_fetching,
                        ),
                    )
                }
            }
            is LanguagePackUiState.Error -> {
                Text(
                    text = stringResource(
                        if (state.offline) {
                            R.string.settings_language_error_offline
                        } else {
                            R.string.settings_language_error_failed
                        },
                    ),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(8.dp))
                Button(onClick = onFetch) {
                    Text(stringResource(R.string.settings_language_fetch))
                }
            }
            is LanguagePackUiState.Available -> {
                if (state.entries.isEmpty()) {
                    Text(
                        text = stringResource(
                            R.string.settings_language_none_available,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                state.entries.forEach { entry ->
                    val installedVersion = state.installed[entry.code]
                    val downloading = state.downloadingCode == entry.code
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = entry.nativeName +
                                    " · " + entry.englishName,
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Text(
                                text = stringResource(
                                    R.string
                                        .settings_language_completeness,
                                    entry.completenessPercent,
                                ) + if (installedVersion != null) {
                                    " · " + stringResource(
                                        R.string
                                            .settings_language_installed,
                                    )
                                } else {
                                    ""
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme
                                    .onSurfaceVariant,
                            )
                        }
                        when {
                            downloading -> {
                                CircularProgressIndicator(
                                    Modifier.size(20.dp),
                                )
                                Spacer(Modifier.size(8.dp))
                                Text(
                                    stringResource(
                                        R.string
                                            .settings_language_downloading,
                                    ),
                                )
                            }
                            installedVersion == null -> {
                                TextButton(
                                    onClick = { onDownload(entry) },
                                ) {
                                    Text(
                                        stringResource(
                                            R.string
                                                .settings_language_download,
                                        ),
                                    )
                                }
                            }
                            else -> {
                                if (entry.code == activeCode) {
                                    Text(
                                        stringResource(
                                            R.string
                                                .settings_language_active,
                                        ),
                                        color = NavoraIdentity.LiveRed,
                                    )
                                } else {
                                    TextButton(
                                        onClick = { onUse(entry.code) },
                                    ) {
                                        Text(
                                            stringResource(
                                                R.string
                                                    .settings_language_use,
                                            ),
                                        )
                                    }
                                }
                                if (entry.version > installedVersion) {
                                    TextButton(
                                        onClick = { onDownload(entry) },
                                    ) {
                                        Text(
                                            stringResource(
                                                R.string
                                                    .settings_language_update,
                                            ),
                                        )
                                    }
                                }
                                TextButton(
                                    onClick = { onDelete(entry.code) },
                                ) {
                                    Text(
                                        stringResource(
                                            R.string
                                                .settings_language_delete,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(20.dp))
        AboutSection(
            icon = Icons.Filled.Language,
            title = stringResource(
                R.string.settings_language_request_title,
            ),
            body = stringResource(
                R.string.settings_language_request_body,
            ),
        )
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            AboutLinkChip(
                icon = Icons.Filled.Language,
                label = stringResource(
                    R.string.settings_language_request_link,
                ),
                subtitle = stringResource(
                    R.string.settings_language_request_link_sub,
                ),
                url = LanguageLinks.REQUEST_LANGUAGE,
                modifier = Modifier.fillMaxWidth(),
            )
            AboutLinkChip(
                icon = Icons.Filled.Forum,
                label = stringResource(
                    R.string.settings_language_contribute_link,
                ),
                subtitle = stringResource(
                    R.string.settings_language_contribute_link_sub,
                ),
                url = LanguageLinks.TRANSLATE_GUIDE,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

