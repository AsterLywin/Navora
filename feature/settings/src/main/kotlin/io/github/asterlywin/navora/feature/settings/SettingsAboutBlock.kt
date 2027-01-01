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

/**
 * About page: emblem hero (deep black, silver, one red accent),
 * version chip, then license / credits / formats sections. Format
 * honesty is kept verbatim in spirit: playable formats are chips,
 * native-decoder formats are declared-not-played, ALAC is
 * device-codec-only. No duplicated «درباره» / version header.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AboutBlock(versionName: String) {
    Column(Modifier.fillMaxWidth()) {
        // Hero
        Column(
            Modifier.fillMaxWidth()
                .background(NavoraIdentity.Background)
                .border(1.dp, NavoraIdentity.Border)
                .padding(vertical = 28.dp, horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // App emblem in the identity header circle. Aster's
            // GitHub avatar belongs to the developer card below,
            // not to the app header.
            Box(
                Modifier
                    .size(104.dp)
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .background(NavoraIdentity.Card)
                    .border(
                        2.dp,
                        NavoraIdentity.LiveRed,
                        androidx.compose.foundation.shape.CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                MaskEmblem(
                    Modifier.size(68.dp),
                    color = NavoraIdentity.Silver,
                )
            }
            Spacer(Modifier.height(16.dp))
            Text(
                text = "Navora",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = NavoraIdentity.TextPrimary,
            )
            Spacer(Modifier.height(6.dp))
            Box(
                Modifier.border(1.dp, NavoraIdentity.LiveRed)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            ) {
                Text(
                    text = stringResource(
                        R.string.settings_about_version, versionName,
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    fontFamily = FontFamily.Monospace,
                    color = NavoraIdentity.Silver,
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.settings_about_tagline),
                style = MaterialTheme.typography.bodyMedium,
                color = NavoraIdentity.TextSecondary,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(20.dp))
        // Combo B: license + developer side-by-side centred cards,
        // credits as a wide card below.
        // License and developer cards share one layout and equal
        // dimensions: same circular 52dp badge, same title/body
        // structure, same width (weight) and same height
        // (IntrinsicSize.Min + fillMaxHeight).
        Row(
            Modifier.height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AboutLicenseCard(
                title = stringResource(R.string.settings_about_license_title),
                body = stringResource(R.string.settings_about_license),
                modifier = Modifier.weight(1f).fillMaxHeight()
                    .testTag("about_license_card"),
            )
            AboutDeveloperCard(
                title = stringResource(
                    R.string.settings_about_developer_title,
                ),
                body = stringResource(R.string.settings_about_developer),
                modifier = Modifier.weight(1f).fillMaxHeight()
                    .testTag("about_developer_card"),
            )
        }
        Spacer(Modifier.height(10.dp))
        AboutInfoCard(
            icon = Icons.Filled.LibraryMusic,
            title = stringResource(R.string.settings_about_credits_title),
            body = stringResource(R.string.settings_about_credits),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(20.dp))
        AboutSection(
            icon = Icons.Filled.Favorite,
            title = stringResource(R.string.settings_about_contribute_title),
            body = stringResource(R.string.settings_about_contribute),
        )
        // Combo A (Aster): 2x2 grid of pill chip-cards, circular icon
        // badge, title + subtitle, no raw URL text anywhere.
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AboutLinkChip(
                    icon = Icons.Filled.Code,
                    label = stringResource(R.string.settings_about_link_repo),
                    subtitle = stringResource(
                        R.string.settings_about_link_repo_sub,
                    ),
                    url = NavoraLinks.REPOSITORY,
                    modifier = Modifier.weight(1f),
                )
                AboutLinkChip(
                    icon = Icons.Filled.BugReport,
                    label = stringResource(R.string.settings_about_link_bug),
                    subtitle = stringResource(
                        R.string.settings_about_link_bug_sub,
                    ),
                    url = NavoraLinks.NEW_BUG_REPORT,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AboutLinkChip(
                    icon = Icons.Filled.Lightbulb,
                    label = stringResource(R.string.settings_about_link_idea),
                    subtitle = stringResource(
                        R.string.settings_about_link_idea_sub,
                    ),
                    url = NavoraLinks.NEW_IDEA,
                    modifier = Modifier.weight(1f),
                )
                AboutLinkChip(
                    icon = Icons.Filled.Forum,
                    label = stringResource(R.string.settings_about_link_issues),
                    subtitle = stringResource(
                        R.string.settings_about_link_issues_sub,
                    ),
                    url = NavoraLinks.ISSUES,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.height(20.dp))
        // Formats
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Filled.MusicNote,
                contentDescription = null,
                tint = NavoraIdentity.LiveRed,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.size(8.dp))
            Text(
                text = stringResource(R.string.settings_about_formats_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.settings_about_formats_playable),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf("MP3", "M4A/AAC", "OGG/Opus", "FLAC", "WAV").forEach {
                AboutFormatChip(it, playable = true)
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = stringResource(
                R.string.settings_about_formats_declared_title,
            ),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf("APE", "DSD", "WavPack", "TTA", "MPC", "Tracker").forEach {
                AboutFormatChip(it, playable = false)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.settings_about_formats_declared),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.settings_about_formats_alac),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Public project links shown in About. The repository has no issue
 * templates, so bug/idea entry points use the plain new-issue page
 * with a preselected label.
 */
object NavoraLinks {
    const val REPOSITORY = "https://github.com/AsterLywin/Navora"
    const val ISSUES = "https://github.com/AsterLywin/Navora/issues"
    const val NEW_BUG_REPORT =
        "https://github.com/AsterLywin/Navora/issues/new?labels=bug"
    const val NEW_IDEA =
        "https://github.com/AsterLywin/Navora/issues/new?labels=enhancement"
}

/**
 * One About link chip-card (combo A): pill shape, circular icon badge,
 * title + short subtitle, no visible URL. Opens in the browser.
 */
@Composable
internal fun AboutLinkChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    subtitle: String,
    url: String,
    modifier: Modifier = Modifier,
) {
    val uriHandler = LocalUriHandler.current
    Row(
        modifier
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(
                1.dp,
                MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
            )
            .clickable { uriHandler.openUri(url) }
            .padding(horizontal = 12.dp, vertical = 12.dp)
            .semantics { contentDescription = label },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(40.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(NavoraIdentity.LiveRed.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = NavoraIdentity.LiveRed,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.size(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun AboutSection(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    body: String,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            icon,
            contentDescription = null,
            tint = NavoraIdentity.LiveRed,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.size(8.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
    }
    Spacer(Modifier.height(6.dp))
    Text(
        text = body,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(20.dp))
}

/** Centred info card (combo B): icon, title, body, all centred. */
@Composable
internal fun AboutInfoCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(
                1.dp,
                MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
            )
            .padding(horizontal = 14.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(40.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(NavoraIdentity.LiveRed.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = NavoraIdentity.LiveRed,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = body,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * Shared license/developer card layout: circular 52dp badge,
 * title + body column, identical padding/heights so the two
 * side-by-side cards always match dimensions.
 */
@Composable
internal fun AboutBadgeCard(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    badge: @Composable () -> Unit,
) {
    Row(
        modifier
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(
                1.dp,
                MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
            )
            .padding(horizontal = 14.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        badge()
        Spacer(Modifier.size(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** License card: same layout as the developer card, icon badge. */
@Composable
internal fun AboutLicenseCard(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
) {
    AboutBadgeCard(title = title, body = body, modifier = modifier) {
        Box(
            Modifier
                .size(52.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(NavoraIdentity.LiveRed.copy(alpha = 0.16f))
                .border(
                    1.5.dp,
                    NavoraIdentity.LiveRed,
                    androidx.compose.foundation.shape.CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Filled.Info,
                contentDescription = null,
                tint = NavoraIdentity.LiveRed,
                modifier = Modifier.size(26.dp),
            )
        }
    }
}

/**
 * Developer card: Aster's GitHub profile picture (bundled asset,
 * fetched once at build-prep; no runtime network) as a circular
 * avatar beside the developer title and name.
 */
@Composable
internal fun AboutDeveloperCard(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
) {
    AboutBadgeCard(title = title, body = body, modifier = modifier) {
        Image(
            painter = painterResource(
                R.drawable.github_avatar_asterlywin,
            ),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(52.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .border(
                    1.5.dp,
                    NavoraIdentity.LiveRed,
                    androidx.compose.foundation.shape.CircleShape,
                ),
        )
    }
}

/**
 * Format chip (combo A): playable = pill, red border, red check
 * badge; declared = dashed dim pill, clock badge. Names stay LTR.
 */
@Composable
internal fun AboutFormatChip(name: String, playable: Boolean) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(50)
    val outline = MaterialTheme.colorScheme.outline
    Row(
        Modifier
            .clip(shape)
            .background(
                if (playable) {
                    MaterialTheme.colorScheme.surfaceVariant
                } else {
                    MaterialTheme.colorScheme.surface
                },
            )
            .then(
                if (playable) {
                    Modifier.border(1.dp, NavoraIdentity.LiveRed, shape)
                } else {
                    Modifier.drawBehind {
                        drawRoundRect(
                            color = outline.copy(alpha = 0.6f),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(
                                width = 1.dp.toPx(),
                                pathEffect = androidx.compose.ui.graphics
                                    .PathEffect.dashPathEffect(
                                        floatArrayOf(6f, 6f),
                                    ),
                            ),
                            cornerRadius = androidx.compose.ui.geometry
                                .CornerRadius(size.height / 2f),
                        )
                    }
                },
            )
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(18.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(
                    if (playable) {
                        NavoraIdentity.LiveRed
                    } else {
                        outline.copy(alpha = 0.35f)
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (playable) Icons.Filled.Check else Icons.Filled.Schedule,
                contentDescription = null,
                tint = androidx.compose.ui.graphics.Color.White,
                modifier = Modifier.size(12.dp),
            )
        }
        Spacer(Modifier.size(6.dp))
        Text(
            text = name,
            style = MaterialTheme.typography.labelLarge,
            fontFamily = FontFamily.Monospace,
            color = if (playable) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
    }
}
