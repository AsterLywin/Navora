package io.github.asterlywin.navora.feature.dsp

import android.content.ActivityNotFoundException
import android.content.Intent
import android.media.audiofx.AudioEffect
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.asterlywin.navora.core.dspmath.DspSettings
import io.github.asterlywin.navora.core.dspmath.EqQuality
import io.github.asterlywin.navora.core.dspmath.EqualizerPreset
import io.github.asterlywin.navora.core.dspmath.EqualizerSettings
import io.github.asterlywin.navora.core.dspmath.ReplayGainMode
import io.github.asterlywin.navora.core.dspmath.UserEqPreset
import io.github.asterlywin.navora.core.dspmath.UserPresetManager
import io.github.asterlywin.navora.core.settingsschema.NavoraSettings
import io.github.asterlywin.navora.core.ui.CrackDivider
import io.github.asterlywin.navora.core.ui.SharpSlider
import io.github.asterlywin.navora.core.ui.rememberReducedMotion
import io.github.asterlywin.navora.core.ui.NavoraDialog
import io.github.asterlywin.navora.player.api.BitPerfectState
import io.github.asterlywin.navora.player.api.DspBus
import kotlin.math.log10
import kotlin.math.roundToInt

/**
 * Phase 3 DSP manager: 20-band equalizer with preamp, user presets and
 * quality levels; ReplayGain; limiter; peak normalizer; balance/mono;
 * separate speed and pitch; rule-based crossfade; bit-perfect USB output
 * with a real output-path report; and the level meter / waveform.
 * Shadow-mask identity throughout: sharp corners, diamond sliders,
 * monospace numbers, red only for the live peak.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DspScreen(
    settings: NavoraSettings,
    onSettingsChange: (NavoraSettings) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dsp = settings.dsp
    val eq = dsp.equalizer
    fun update(transform: (DspSettings) -> DspSettings) {
        onSettingsChange(settings.withDsp(transform(dsp)))
    }
    // Preset change animates the DISPLAYED band values/curve
    // (300ms); the DSP itself applies instantly through settings.
    // Manual slider drags snap (preset becomes CUSTOM), so the
    // thumb never lags the finger.
    val dspReducedMotion = rememberReducedMotion()
    var displayGains by remember { mutableStateOf(eq.gainsDb) }
    var lastPresetKey by remember {
        mutableStateOf(eq.preset.name + ":" + (eq.userPresetName ?: ""))
    }
    LaunchedEffect(eq.gainsDb, eq.preset, eq.userPresetName) {
        val presetKey = eq.preset.name + ":" + (eq.userPresetName ?: "")
        val presetChanged = presetKey != lastPresetKey
        lastPresetKey = presetKey
        if (!presetChanged || dspReducedMotion ||
            eq.preset == EqualizerPreset.CUSTOM
        ) {
            displayGains = eq.gainsDb
        } else {
            val from = displayGains
            val to = eq.gainsDb
            animate(0f, 1f, animationSpec = tween(300)) { fraction, _ ->
                displayGains = to.mapIndexed { index, target ->
                    val start = from.getOrElse(index) { target }
                    start + (target - start) * fraction
                }
            }
            displayGains = to
        }
    }

    // Perf (audit item 21): LazyColumn sections — off-screen sections
    // and EQ band rows do not compose, so a slider tick recomposes only
    // the visible rows instead of all ~20 sliders + every section.
    LazyColumn(
        modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
    ) {
      item(key = "header") {
        Column {
        Spacer(Modifier.size(16.dp))
        Text(
            text = stringResource(R.string.dsp_title),
            style = MaterialTheme.typography.titleLarge,
        )
        Spacer(Modifier.size(8.dp))
        CrackDivider()
        Spacer(Modifier.size(8.dp))

        LevelMeterSection()
        Spacer(Modifier.size(16.dp))
        }
      }

      item(key = "eq_header") {
        Column {
        // --- Equalizer -----------------------------------------------------
        SectionHeader(
            title = stringResource(R.string.dsp_equalizer),
            checked = eq.enabled,
            onCheckedChange = { enabled ->
                update { it.copy(equalizer = eq.copy(enabled = enabled)) }
            },
        )
        PresetRow(settings, dsp, onSettingsChange)
        SwitchRow(
            label = stringResource(R.string.dsp_eq_auto_genre),
            checked = dsp.eqAutoByGenre,
            onCheckedChange = { checked ->
                update { it.copy(eqAutoByGenre = checked) }
            },
        )
        Hint(stringResource(R.string.dsp_eq_auto_genre_hint))
        Hint(stringResource(R.string.dsp_eq_band_reset_hint))
        Spacer(Modifier.size(8.dp))
        // W6 curve EQ: same gains store as the sliders below (audit §4-3).
        Text(
            text = stringResource(R.string.dsp_eq_curve),
            style = MaterialTheme.typography.bodyLarge,
        )
        Hint(stringResource(R.string.dsp_eq_curve_hint))
        Spacer(Modifier.size(4.dp))
        EqCurve(
            gainsDb = displayGains,
            contentDescription = stringResource(R.string.dsp_eq_curve),
            onGainChange = { band, gain ->
                update { it.copy(equalizer = eq.withGain(band, gain).copy(enabled = true)) }
            },
        )
        Spacer(Modifier.size(8.dp))
        }
      }
      itemsIndexed(
        EqualizerSettings.BANDS_HZ,
        key = { band, _ -> "eq_band_$band" },
      ) { band, hz ->
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = bandLabel(hz),
                    style = MaterialTheme.typography.bodyMedium
                        .copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier
                        .size(width = 48.dp, height = 24.dp)
                        // Long-press resets this band (audit 19).
                        .combinedClickable(
                            onClick = {},
                            onLongClick = {
                                update {
                                    it.copy(
                                        equalizer = eq.withGain(band, 0f),
                                    )
                                }
                            },
                        ),
                )
                SharpSlider(
                    value = displayGains.getOrElse(band) { eq.gainsDb[band] },
                    onValueChange = { value ->
                        val stepped = (value * 2).roundToInt() / 2f
                        update {
                            it.copy(equalizer = eq.withGain(band, stepped).copy(enabled = true))
                        }
                    },
                    valueRange = -EqualizerSettings.MAX_GAIN_DB..EqualizerSettings.MAX_GAIN_DB,
                    steps = (EqualizerSettings.MAX_GAIN_DB * 4 - 1).toInt(),
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "%+.1f".format(displayGains.getOrElse(band) { eq.gainsDb[band] }),
                    style = MaterialTheme.typography.bodyMedium
                        .copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier.size(width = 44.dp, height = 24.dp),
                )
            }
      }
      item(key = "eq_footer") {
        Column {
        LabeledSlider(
            label = stringResource(R.string.dsp_eq_preamp),
            valueText = "%+.0f dB".format(eq.preampDb),
            value = eq.preampDb,
            valueRange = -15f..15f,
            steps = 29,
            onValueChange = { value ->
                update { it.copy(equalizer = eq.withPreamp(value.roundToInt().toFloat())) }
            },
        )
        Text(
            text = stringResource(R.string.dsp_eq_quality),
            style = MaterialTheme.typography.bodyLarge,
        )
        Spacer(Modifier.size(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EqQuality.entries.forEach { quality ->
                FilterChip(
                    selected = eq.quality == quality,
                    onClick = {
                        update { it.copy(equalizer = eq.copy(quality = quality)) }
                    },
                    label = { Text(stringResource(quality.labelRes())) },
                )
            }
        }

        }
      }
      item(key = "replaygain") {
        Column {
        // --- ReplayGain ----------------------------------------------------
        Spacer(Modifier.size(24.dp))
        SectionTitle(stringResource(R.string.dsp_replaygain))
        Hint(stringResource(R.string.dsp_replaygain_hint))
        Spacer(Modifier.size(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = dsp.replayGainMode == ReplayGainMode.OFF,
                onClick = { update { it.copy(replayGainMode = ReplayGainMode.OFF) } },
                label = { Text(stringResource(R.string.dsp_rg_off)) },
            )
            FilterChip(
                selected = dsp.replayGainMode == ReplayGainMode.TRACK,
                onClick = { update { it.copy(replayGainMode = ReplayGainMode.TRACK) } },
                label = { Text(stringResource(R.string.dsp_rg_track)) },
            )
            FilterChip(
                selected = dsp.replayGainMode == ReplayGainMode.ALBUM,
                onClick = { update { it.copy(replayGainMode = ReplayGainMode.ALBUM) } },
                label = { Text(stringResource(R.string.dsp_rg_album)) },
            )
        }
        LabeledSlider(
            label = stringResource(R.string.dsp_rg_preamp),
            valueText = "%+d dB".format(dsp.replayGainPreampDb.roundToInt()),
            value = dsp.replayGainPreampDb,
            valueRange = -15f..15f,
            steps = 29,
            onValueChange = { value ->
                update { it.copy(replayGainPreampDb = value.roundToInt().toFloat()) }
            },
        )
        SwitchRow(
            label = stringResource(R.string.dsp_rg_prevent_clipping),
            checked = dsp.replayGainPreventClipping,
            onCheckedChange = { checked ->
                update { it.copy(replayGainPreventClipping = checked) }
            },
        )
        SwitchRow(
            label = stringResource(R.string.dsp_rg_analyze),
            checked = dsp.replayGainAnalyze,
            onCheckedChange = { checked ->
                update { it.copy(replayGainAnalyze = checked) }
            },
        )
        Hint(stringResource(R.string.dsp_rg_analyze_hint))

        }
      }
      item(key = "limiter") {
        Column {
        // --- Limiter -------------------------------------------------------
        Spacer(Modifier.size(24.dp))
        SectionHeader(
            title = stringResource(R.string.dsp_limiter),
            checked = dsp.limiterEnabled,
            onCheckedChange = { enabled -> update { it.copy(limiterEnabled = enabled) } },
        )
        Hint(stringResource(R.string.dsp_limiter_hint))
        LabeledSlider(
            label = stringResource(R.string.dsp_limiter_ceiling),
            valueText = "%.1f dB".format(dsp.limiterCeilingDb),
            value = dsp.limiterCeilingDb,
            valueRange = -12f..0f,
            steps = 23,
            onValueChange = { value ->
                update { it.copy(limiterCeilingDb = (value * 2).roundToInt() / 2f) }
            },
        )

        }
      }
      item(key = "normalizer") {
        Column {
        // --- Normalizer ----------------------------------------------------
        Spacer(Modifier.size(24.dp))
        SectionHeader(
            title = stringResource(R.string.dsp_normalizer),
            checked = dsp.normalizerEnabled,
            onCheckedChange = { enabled -> update { it.copy(normalizerEnabled = enabled) } },
        )
        Hint(stringResource(R.string.dsp_normalizer_hint))
        LabeledSlider(
            label = stringResource(R.string.dsp_normalizer_target),
            valueText = "%.0f dB".format(dsp.normalizerTargetDb),
            value = dsp.normalizerTargetDb,
            valueRange = -24f..0f,
            steps = 23,
            onValueChange = { value ->
                update { it.copy(normalizerTargetDb = value.roundToInt().toFloat()) }
            },
        )

        }
      }
      item(key = "channels") {
        Column {
        // --- Balance / mono -------------------------------------------------
        Spacer(Modifier.size(24.dp))
        SectionTitle(stringResource(R.string.dsp_channels))
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.dsp_balance_left),
                style = MaterialTheme.typography.bodyMedium,
            )
            SharpSlider(
                value = dsp.balance,
                onValueChange = { value ->
                    update { it.copy(balance = (value * 20).roundToInt() / 20f) }
                },
                valueRange = -1f..1f,
                steps = 39,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(R.string.dsp_balance_right),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        SwitchRow(
            label = stringResource(R.string.dsp_mono),
            checked = dsp.mono,
            onCheckedChange = { checked -> update { it.copy(mono = checked) } },
        )

        }
      }
      item(key = "speed_pitch") {
        Column {
        // --- Speed / pitch --------------------------------------------------
        Spacer(Modifier.size(24.dp))
        SectionTitle(stringResource(R.string.dsp_speed_pitch))
        LabeledSlider(
            label = stringResource(R.string.dsp_speed),
            valueText = "%.2f×".format(dsp.speed),
            value = dsp.speed,
            valueRange = DspSettings.MIN_SPEED..DspSettings.MAX_SPEED,
            steps = 54,
            onValueChange = { value ->
                update { it.copy(speed = (value * 20).roundToInt() / 20f) }
            },
        )
        LabeledSlider(
            label = stringResource(R.string.dsp_pitch),
            valueText = "%+.0f %s".format(
                dsp.pitchSemitones,
                stringResource(R.string.dsp_pitch_unit),
            ),
            value = dsp.pitchSemitones,
            valueRange = DspSettings.MIN_PITCH_SEMITONES..DspSettings.MAX_PITCH_SEMITONES,
            steps = 23,
            onValueChange = { value ->
                update { it.copy(pitchSemitones = value.roundToInt().toFloat()) }
            },
        )
        if (dsp.speed != 1f || dsp.pitchSemitones != 0f) {
            TextButton(
                onClick = { update { it.copy(speed = 1f, pitchSemitones = 0f) } },
            ) {
                Text(stringResource(R.string.dsp_reset))
            }
        }

        }
      }
      item(key = "crossfade") {
        Column {
        // --- Crossfade ------------------------------------------------------
        Spacer(Modifier.size(24.dp))
        SectionTitle(stringResource(R.string.dsp_crossfade))
        Hint(stringResource(R.string.dsp_crossfade_hint))
        LabeledSlider(
            label = stringResource(R.string.dsp_crossfade),
            valueText = if (dsp.crossfadeMs == 0L) {
                stringResource(R.string.dsp_crossfade_off)
            } else {
                stringResource(R.string.dsp_seconds, (dsp.crossfadeMs / 1000).toInt())
            },
            value = dsp.crossfadeMs / 1000f,
            valueRange = 0f..12f,
            steps = 11,
            onValueChange = { value ->
                update { it.copy(crossfadeMs = value.roundToInt() * 1000L) }
            },
        )

        }
      }
      item(key = "output") {
        Column {
        // --- Output / bit-perfect ------------------------------------------
        Spacer(Modifier.size(24.dp))
        SectionTitle(stringResource(R.string.dsp_output))
        OutputSection(dsp) { enabled -> update { it.copy(bitPerfect = enabled) } }
        MusicFxButton()
        }
      }
      item(key = "stats") {
        Column {
        // --- Statistics / scrobbling (audit 18) ---------------------------
        Spacer(Modifier.size(24.dp))
        SectionTitle(stringResource(R.string.dsp_stats))
        LabeledSlider(
            label = stringResource(R.string.dsp_play_threshold),
            valueText = stringResource(
                R.string.dsp_play_threshold_value,
                settings.playCountThresholdSeconds,
            ),
            value = settings.playCountThresholdSeconds.toFloat(),
            valueRange = 5f..120f,
            steps = 22,
            onValueChange = { value ->
                onSettingsChange(
                    settings.copy(
                        playCountThresholdSeconds =
                            (value.roundToInt() / 5 * 5).coerceIn(5, 120),
                    ),
                )
            },
        )
        SwitchRow(
            label = stringResource(R.string.dsp_scrobble),
            checked = settings.scrobbleEnabled,
            onCheckedChange = { checked ->
                onSettingsChange(settings.copy(scrobbleEnabled = checked))
            },
        )
        Hint(stringResource(R.string.dsp_scrobble_hint))
        Spacer(Modifier.size(24.dp))
        ResetAllDspButton {
            // Defaults for every DSP field; user EQ presets live outside
            // the DSP aggregate and survive.
            onSettingsChange(settings.withDsp(DspSettings()))
        }
        Spacer(Modifier.size(32.dp))
        }
      }
    }
}

/**
 * System MusicFX panel (audit 19), opened on the player's real audio
 * session (published by the service through [DspBus.audioSessionId];
 * 0 before the player exists = the global panel). Failure is shown,
 * never silent.
 */
@Composable
private fun MusicFxButton() {
    val context = LocalContext.current
    val audioSessionId by DspBus.audioSessionId
        .collectAsStateWithLifecycle()
    var unavailable by remember { mutableStateOf(false) }
    TextButton(onClick = {
        unavailable = false
        val intent = Intent(
            AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL,
        ).apply {
            putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
            putExtra(
                AudioEffect.EXTRA_CONTENT_TYPE,
                AudioEffect.CONTENT_TYPE_MUSIC,
            )
            putExtra(AudioEffect.EXTRA_AUDIO_SESSION, audioSessionId)
        }
        try {
            context.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            unavailable = true
        } catch (e: SecurityException) {
            unavailable = true
        }
    }) {
        Text(stringResource(R.string.dsp_musicfx))
    }
    if (unavailable) {
        Hint(stringResource(R.string.dsp_musicfx_unavailable))
    }
}

@Composable
private fun ResetAllDspButton(onReset: () -> Unit) {
    var confirm by rememberSaveable(key = "navora.dsp.DspScreen.confirm") { mutableStateOf(false) }
    TextButton(onClick = { confirm = true }) {
        Text(stringResource(R.string.dsp_reset_all))
    }
    if (confirm) {
        NavoraDialog(
    onDismiss = { confirm = false },
    title = stringResource(R.string.dsp_reset_all),
    confirmText = stringResource(R.string.dsp_reset),
    onConfirm = {
                        confirm = false
                        onReset()
                    },
    dismissText = stringResource(R.string.dsp_cancel),
    onDismissButton = { confirm = false },
) {}
    }
}

@Composable
private fun LevelMeterSection() {
    // Lifecycle-aware: plain collectAsState kept the subscription (and
    // therefore the service's meter computation, which gates on
    // subscriptionCount) running while the app was backgrounded.
    val level by DspBus.level.collectAsStateWithLifecycle()
    val silver = MaterialTheme.colorScheme.primary
    val outline = MaterialTheme.colorScheme.outline
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.dsp_meter),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            text = if (level.peak > 0f) {
                "%.1f dB".format(20 * log10(level.peak.toDouble()))
            } else {
                "-∞ dB"
            },
            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
            color = if (level.peak >= 0.99f) {
                Color(0xFFE11D2E)
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
    }
    Spacer(Modifier.size(4.dp))
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(48.dp),
    ) {
        val buckets = level.waveform
        if (buckets.isEmpty()) {
            drawLine(outline, Offset(0f, size.height / 2), Offset(size.width, size.height / 2))
            return@Canvas
        }
        val step = size.width / buckets.size
        val mid = size.height / 2f
        buckets.forEachIndexed { i, peak ->
            val h = (peak.coerceIn(0f, 1f) * mid).coerceAtLeast(1f)
            val x = i * step + step / 2f
            drawLine(
                color = if (peak >= 0.99f) Color(0xFFE11D2E) else silver,
                start = Offset(x, mid - h),
                end = Offset(x, mid + h),
                strokeWidth = (step * 0.6f).coerceAtLeast(1f),
            )
        }
    }
}

@Composable
private fun PresetRow(
    settings: NavoraSettings,
    dsp: DspSettings,
    onSettingsChange: (NavoraSettings) -> Unit,
) {
    val eq = dsp.equalizer
    var showSave by rememberSaveable(key = "navora.dsp.DspScreen.showSave") { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        EqualizerPreset.entries
            .filter { it != EqualizerPreset.CUSTOM && it != EqualizerPreset.USER }
            .forEach { preset ->
                FilterChip(
                    selected = eq.preset == preset,
                    onClick = {
                        onSettingsChange(
                            settings.withDsp(
                                dsp.copy(equalizer = eq.withPreset(preset).copy(enabled = true)),
                            ),
                        )
                    },
                    label = { Text(stringResource(preset.labelRes())) },
                )
            }
        settings.userEqPresets.forEach { user ->
            FilterChip(
                selected = eq.preset == EqualizerPreset.USER && eq.userPresetName == user.name,
                onClick = {
                    onSettingsChange(
                        settings.withDsp(
                            dsp.copy(equalizer = eq.withUserPreset(user).copy(enabled = true)),
                        ),
                    )
                },
                label = { Text(user.name) },
            )
        }
        if (eq.preset == EqualizerPreset.CUSTOM) {
            FilterChip(
                selected = true,
                onClick = {},
                label = { Text(stringResource(R.string.dsp_preset_custom)) },
            )
        }
        FilterChip(
            selected = false,
            onClick = { showSave = true },
            label = { Text(stringResource(R.string.dsp_preset_save)) },
        )
    }
    var showRename by rememberSaveable(key = "navora.dsp.DspScreen.showRename") { mutableStateOf(false) }
    if (eq.preset == EqualizerPreset.USER && eq.userPresetName != null) {
        Row {
            TextButton(onClick = { showRename = true }) {
                Text(stringResource(R.string.dsp_preset_rename))
            }
            TextButton(
                onClick = {
                    onSettingsChange(
                        settings.copy(
                            userEqPresets = settings.userEqPresets
                                .filterNot { it.name == eq.userPresetName },
                        ).withDsp(
                            dsp.copy(
                                equalizer = eq.copy(
                                    preset = EqualizerPreset.CUSTOM,
                                    userPresetName = null,
                                ),
                            ),
                        ),
                    )
                },
            ) {
                Text(stringResource(R.string.dsp_preset_delete))
            }
        }
    }
    if (showRename && eq.userPresetName != null) {
        var name by rememberSaveable(eq.userPresetName, key = "navora.dsp.DspScreen.name:${eq.userPresetName}") {
            mutableStateOf(eq.userPresetName ?: "")
        }
        var renameError by rememberSaveable(key = "navora.dsp.DspScreen.renameError") { mutableStateOf(false) }
        NavoraDialog(
    onDismiss = { showRename = false },
    title = stringResource(R.string.dsp_preset_rename_title),
    confirmText = stringResource(R.string.dsp_preset_rename),
    onConfirm = {
                            val oldName = eq.userPresetName
                            val renamed = oldName?.let {
                                UserPresetManager.rename(settings.userEqPresets, it, name)
                            }
                            if (renamed == null || oldName == null) {
                                // Blank or colliding name: refused, dialog stays.
                                renameError = true
                            } else {
                                val clean = UserEqPreset.sanitizeName(name) ?: oldName
                                onSettingsChange(
                                    settings.copy(userEqPresets = renamed).withDsp(
                                        dsp.copy(
                                            equalizer = eq.copy(userPresetName = clean),
                                        ),
                                    ),
                                )
                                showRename = false
                            }
                        },
    dismissText = stringResource(R.string.dsp_cancel),
    onDismissButton = { showRename = false },
) {
Column {
                    OutlinedTextField(
                        value = name,
                        onValueChange = {
                            name = it
                            renameError = false
                        },
                        label = { Text(stringResource(R.string.dsp_preset_name)) },
                        singleLine = true,
                        isError = renameError,
                    )
                    if (renameError) {
                        Text(
                            text = stringResource(R.string.dsp_preset_rename_error),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
}
    }
    if (showSave) {
        var name by rememberSaveable(key = "navora.dsp.DspScreen.name2") { mutableStateOf("") }
        NavoraDialog(
    onDismiss = { showSave = false },
    title = stringResource(R.string.dsp_preset_save_title),
    confirmText = stringResource(R.string.dsp_save),
    onConfirm = {
                            val clean = UserEqPreset.sanitizeName(name)
                            if (clean != null) {
                                val preset = UserEqPreset(clean, eq.gainsDb, eq.preampDb)
                                val presets = (settings.userEqPresets
                                    .filterNot { it.name == clean } + preset)
                                    .takeLast(UserEqPreset.MAX_PRESETS)
                                onSettingsChange(
                                    settings.copy(userEqPresets = presets).withDsp(
                                        dsp.copy(equalizer = eq.withUserPreset(preset)),
                                    ),
                                )
                            }
                            showSave = false
                        },
    dismissText = stringResource(R.string.dsp_cancel),
    onDismissButton = { showSave = false },
) {
OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.dsp_preset_name)) },
                    singleLine = true,
                )
}
    }
}

@Composable
private fun OutputSection(dsp: DspSettings, onBitPerfectChange: (Boolean) -> Unit) {
    val output by DspBus.output.collectAsStateWithLifecycle()
    SwitchRow(
        label = stringResource(R.string.dsp_bit_perfect),
        checked = dsp.bitPerfect,
        onCheckedChange = onBitPerfectChange,
    )
    Hint(stringResource(R.string.dsp_bit_perfect_hint))
    Spacer(Modifier.size(8.dp))
    val unknown = stringResource(R.string.dsp_output_unknown)
    Text(
        text = "${stringResource(R.string.dsp_output_device)}: " +
            (output.deviceName ?: output.deviceType ?: unknown),
        style = MaterialTheme.typography.bodyMedium
            .copy(fontFamily = FontFamily.Monospace),
    )
    val sampleRateHz = output.sampleRateHz
    val channelCount = output.channelCount
    if (sampleRateHz != null && channelCount != null) {
        Text(
            text = stringResource(
                R.string.dsp_output_format,
                output.codec ?: unknown,
                sampleRateHz,
                channelCount,
            ) + (output.bitrateKbps?.let {
                " · " + stringResource(R.string.dsp_output_bitrate, it)
            } ?: ""),
            style = MaterialTheme.typography.bodyMedium
                .copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Text(
        text = stringResource(
            when (output.bitPerfect) {
                BitPerfectState.OFF -> R.string.dsp_bp_off
                BitPerfectState.UNSUPPORTED_ANDROID -> R.string.dsp_bp_unsupported_android
                BitPerfectState.NO_USB_DEVICE -> R.string.dsp_bp_no_usb
                BitPerfectState.DEVICE_UNSUPPORTED -> R.string.dsp_bp_device_unsupported
                BitPerfectState.ACTIVE -> R.string.dsp_bp_active
            },
        ),
        style = MaterialTheme.typography.bodyMedium,
        color = if (output.bitPerfect == BitPerfectState.ACTIVE) {
            Color(0xFFE11D2E)
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
    )
}

@Composable
private fun SectionTitle(title: String) {
    Text(text = title, style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.size(4.dp))
    CrackDivider()
    Spacer(Modifier.size(8.dp))
}

@Composable
private fun SectionHeader(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = title, style = MaterialTheme.typography.titleMedium)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
    CrackDivider()
    Spacer(Modifier.size(8.dp))
}

@Composable
private fun Hint(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.size(4.dp))
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    onValueChange: (Float) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = valueText,
            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
        )
    }
    // Tick isolation: thumb follows row-local state; the settings
    // round-trip (and the DSP reshape it triggers) still happens live,
    // but this row never waits on it to repaint.
    var dragValue by remember(label) { mutableStateOf(value) }
    if (kotlin.math.abs(dragValue - value) > 0.0001f) {
        dragValue = value
    }
    SharpSlider(
        value = dragValue.coerceIn(valueRange.start, valueRange.endInclusive),
        onValueChange = { next ->
            dragValue = next
            onValueChange(next)
        },
        valueRange = valueRange,
        steps = steps,
        modifier = Modifier.fillMaxWidth(),
    )
}

private fun bandLabel(hz: Double): String = when {
    hz >= 1000 -> {
        val k = hz / 1000
        if (k == k.toInt().toDouble()) "${k.toInt()}k" else "%.1fk".format(k)
    }
    hz == hz.toInt().toDouble() -> hz.toInt().toString()
    else -> "%.1f".format(hz)
}

private fun EqQuality.labelRes(): Int = when (this) {
    EqQuality.ECONOMY -> R.string.dsp_quality_economy
    EqQuality.STANDARD -> R.string.dsp_quality_standard
    EqQuality.HIGH -> R.string.dsp_quality_high
    EqQuality.ULTRA -> R.string.dsp_quality_ultra
}

private fun EqualizerPreset.labelRes(): Int = when (this) {
    EqualizerPreset.FLAT -> R.string.dsp_preset_flat
    EqualizerPreset.BASS -> R.string.dsp_preset_bass
    EqualizerPreset.BASS_CUT -> R.string.dsp_preset_bass_cut
    EqualizerPreset.TREBLE -> R.string.dsp_preset_treble
    EqualizerPreset.VOCAL -> R.string.dsp_preset_vocal
    EqualizerPreset.ROCK -> R.string.dsp_preset_rock
    EqualizerPreset.POP -> R.string.dsp_preset_pop
    EqualizerPreset.JAZZ -> R.string.dsp_preset_jazz
    EqualizerPreset.CLASSICAL -> R.string.dsp_preset_classical
    EqualizerPreset.ELECTRONIC -> R.string.dsp_preset_electronic
    EqualizerPreset.ACOUSTIC -> R.string.dsp_preset_acoustic
    EqualizerPreset.LOUDNESS -> R.string.dsp_preset_loudness
    EqualizerPreset.METAL -> R.string.dsp_preset_metal
    EqualizerPreset.HIP_HOP -> R.string.dsp_preset_hip_hop
    EqualizerPreset.DANCE -> R.string.dsp_preset_dance
    EqualizerPreset.BLUES -> R.string.dsp_preset_blues
    EqualizerPreset.FOLK -> R.string.dsp_preset_folk
    EqualizerPreset.COUNTRY -> R.string.dsp_preset_country
    EqualizerPreset.RNB -> R.string.dsp_preset_rnb
    EqualizerPreset.REGGAE -> R.string.dsp_preset_reggae
    EqualizerPreset.PIANO -> R.string.dsp_preset_piano
    EqualizerPreset.SPEECH -> R.string.dsp_preset_speech
    EqualizerPreset.SOFT -> R.string.dsp_preset_soft
    EqualizerPreset.POWERFUL -> R.string.dsp_preset_powerful
    EqualizerPreset.CUSTOM -> R.string.dsp_preset_custom
    EqualizerPreset.USER -> R.string.dsp_preset_custom
}
