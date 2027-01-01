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

/** Proxy test-connection state, driven by the app layer. */
sealed interface ProxyTestUiState {
    data object Idle : ProxyTestUiState
    data object Testing : ProxyTestUiState
    data class Success(val latencyMs: Long) : ProxyTestUiState
    data object Failed : ProxyTestUiState
}

/**
 * Proxy form (network page). Explicit Save: the password goes to the
 * Keystore via the app layer, never into settings/backup, and a blank
 * password field keeps the saved one (clearing the username clears it).
 * Test uses the form values as typed, saved or not.
 */
/**
 * Background-playback battery card: the real exemption status
 * (PowerManager.isIgnoringBatteryOptimizations), guidance for the
 * general case and for Xiaomi's MIUI/HyperOS autostart + battery
 * saver switches, and a link to the system battery settings. The
 * status re-reads on every resume, so returning from the system
 * settings shows the new state without reopening the page. No
 * direct exemption request is fired: that intent needs a manifest
 * permission Navora deliberately does not declare — the user picks
 * Navora in the system list themselves.
 */
@Composable
internal fun BatteryBlock(onOpenBatterySettings: () -> Unit) {
    val context = LocalContext.current
    fun readExempt(): Boolean = runCatching {
        val powerManager =
            context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        powerManager?.isIgnoringBatteryOptimizations(
            context.packageName,
        ) == true
    }.getOrDefault(false)
    var exempt by remember { mutableStateOf(readExempt()) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) exempt = readExempt()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    Column {
        Text(
            text = stringResource(
                if (exempt) {
                    R.string.settings_battery_status_exempt
                } else {
                    R.string.settings_battery_status_restricted
                },
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = if (exempt) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.error
            },
            modifier = Modifier.testTag("settings_battery_status"),
        )
        Spacer(Modifier.size(8.dp))
        Text(
            text = stringResource(R.string.settings_battery_guide),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.size(8.dp))
        Text(
            text = stringResource(R.string.settings_battery_guide_miui),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.size(12.dp))
        Button(
            onClick = onOpenBatterySettings,
            modifier = Modifier.testTag("settings_battery_open"),
        ) {
            Text(stringResource(R.string.settings_battery_open))
        }
    }
}

@Composable
internal fun ProxyBlock(
    proxyConfig: ProxyConfig,
    proxyHasPassword: Boolean,
    onSaveProxy: (ProxyConfig, String?) -> Unit,
    proxyTestState: ProxyTestUiState,
    onTestProxy: (ProxyConfig, String?) -> Unit,
) {
    var type by remember(proxyConfig) { mutableStateOf(proxyConfig.type) }
    var host by remember(proxyConfig) { mutableStateOf(proxyConfig.host) }
    var portText by remember(proxyConfig) {
        mutableStateOf(if (proxyConfig.port > 0) proxyConfig.port.toString() else "")
    }
    var username by remember(proxyConfig) { mutableStateOf(proxyConfig.username) }
    var password by remember(proxyConfig) { mutableStateOf("") }
    var bypassLocal by remember(proxyConfig) { mutableStateOf(proxyConfig.bypassLocal) }
    // Not keyed by proxyConfig: saving changes that key, which would
    // reset the "saved" message before it is ever seen.
    var saved by remember { mutableStateOf(false) }
    var lastTested by remember { mutableStateOf<ProxyConfig?>(null) }

    val formConfig = ProxyConfig(
        type = type,
        host = host,
        port = portText.toIntOrNull() ?: 0,
        username = username,
        bypassLocal = bypassLocal,
    ).sanitized()
    val valid = type == ProxyType.NONE || formConfig.isEnabled

    fun passwordArg(): String? = when {
        password.isNotEmpty() -> password
        username.isBlank() -> "" // no username: drop any saved password
        proxyHasPassword -> null // blank keeps the saved password
        else -> ""
    }

    Column {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val types = listOf(
                ProxyType.NONE to R.string.settings_proxy_type_none,
                ProxyType.HTTP to R.string.settings_proxy_type_http,
                ProxyType.SOCKS5 to R.string.settings_proxy_type_socks5,
            )
            types.forEach { (value, labelRes) ->
                if (value == type) {
                    Button(
                        onClick = {},
                        modifier = Modifier.testTag("settings_proxy_type_" + value.name),
                    ) { Text(stringResource(labelRes)) }
                } else {
                    TextButton(
                        onClick = {
                            val oldDefault = type.defaultPort
                            type = value
                            saved = false
                            // Prefill/swap the conventional port, keep a
                            // port the user typed themselves.
                            if (value != ProxyType.NONE &&
                                (portText.isBlank() || portText.toIntOrNull() == oldDefault)
                            ) {
                                portText = value.defaultPort.toString()
                            }
                        },
                        modifier = Modifier.testTag("settings_proxy_type_" + value.name),
                    ) { Text(stringResource(labelRes)) }
                }
            }
        }
        if (type != ProxyType.NONE) {
            Spacer(Modifier.size(12.dp))
            OutlinedTextField(
                value = host,
                onValueChange = { host = it; saved = false },
                label = { Text(stringResource(R.string.settings_proxy_host)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth().testTag("settings_proxy_host"),
            )
            Spacer(Modifier.size(8.dp))
            OutlinedTextField(
                value = portText,
                onValueChange = {
                    portText = it.filter { ch -> ch.isDigit() }.take(5)
                    saved = false
                },
                label = { Text(stringResource(R.string.settings_proxy_port)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth().testTag("settings_proxy_port"),
            )
            Spacer(Modifier.size(8.dp))
            OutlinedTextField(
                value = username,
                onValueChange = { username = it; saved = false },
                label = { Text(stringResource(R.string.settings_proxy_username)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("settings_proxy_username"),
            )
            Spacer(Modifier.size(8.dp))
            OutlinedTextField(
                value = password,
                onValueChange = { password = it; saved = false },
                label = { Text(stringResource(R.string.settings_proxy_password)) },
                supportingText = if (proxyHasPassword) {
                    { Text(stringResource(R.string.settings_proxy_password_saved)) }
                } else {
                    null
                },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth().testTag("settings_proxy_password"),
            )
            Spacer(Modifier.size(8.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.settings_proxy_bypass_local),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        text = stringResource(R.string.settings_proxy_bypass_local_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.size(12.dp))
                Switch(
                    checked = bypassLocal,
                    onCheckedChange = { bypassLocal = it; saved = false },
                    modifier = Modifier.testTag("settings_proxy_bypass_local"),
                )
            }
            if (!valid) {
                Spacer(Modifier.size(8.dp))
                Text(
                    text = stringResource(R.string.settings_proxy_invalid),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        Spacer(Modifier.size(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    onSaveProxy(formConfig, passwordArg())
                    password = ""
                    saved = true
                },
                enabled = valid,
                modifier = Modifier.testTag("settings_proxy_save"),
            ) { Text(stringResource(R.string.settings_proxy_save)) }
            if (type != ProxyType.NONE) {
                TextButton(
                    onClick = {
                        lastTested = formConfig
                        onTestProxy(formConfig, passwordArg())
                    },
                    enabled = valid && proxyTestState !is ProxyTestUiState.Testing,
                    modifier = Modifier.testTag("settings_proxy_test"),
                ) { Text(stringResource(R.string.settings_proxy_test)) }
            }
        }
        if (saved) {
            Spacer(Modifier.size(8.dp))
            Text(
                text = stringResource(R.string.settings_proxy_saved),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        if (lastTested == formConfig) {
            when (val state = proxyTestState) {
                ProxyTestUiState.Idle -> Unit
                ProxyTestUiState.Testing -> {
                    Spacer(Modifier.size(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp))
                        Spacer(Modifier.size(8.dp))
                        Text(stringResource(R.string.settings_proxy_testing))
                    }
                }
                is ProxyTestUiState.Success -> {
                    Spacer(Modifier.size(8.dp))
                    Text(
                        text = stringResource(
                            R.string.settings_proxy_test_ok, state.latencyMs,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                ProxyTestUiState.Failed -> {
                    Spacer(Modifier.size(8.dp))
                    Text(
                        text = stringResource(R.string.settings_proxy_test_failed),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
        Spacer(Modifier.size(12.dp))
        Text(
            text = stringResource(R.string.settings_proxy_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

