package io.github.asterlywin.navora.feature.dsp

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.asterlywin.navora.core.dspmath.EqualizerPreset
import io.github.asterlywin.navora.core.dspmath.EqualizerSettings
import io.github.asterlywin.navora.core.dspmath.ReplayGainMode
import io.github.asterlywin.navora.core.settingsschema.NavoraSettings
import io.github.asterlywin.navora.core.ui.CrackDivider
import io.github.asterlywin.navora.core.ui.SharpSlider
import androidx.compose.ui.text.font.FontFamily
import kotlin.math.roundToInt

/**
 * Phase 1 DSP page: 10-band equalizer with presets and ReplayGain (track/album,
 * preamp, clipping prevention). The 20-band EQ and the rest of the DSP manager
 * arrive in phase 3.
 */
@Composable
fun DspScreen(
    settings: NavoraSettings,
    onSettingsChange: (NavoraSettings) -> Unit,
    modifier: Modifier = Modifier,
) {
    val eq = settings.equalizer
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Text(
            text = stringResource(R.string.dsp_title),
            style = MaterialTheme.typography.titleLarge,
        )
        Spacer(Modifier.size(8.dp))
        CrackDivider()
        Spacer(Modifier.size(8.dp))

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.dsp_equalizer),
                style = MaterialTheme.typography.titleMedium,
            )
            Switch(
                checked = eq.enabled,
                onCheckedChange = { enabled ->
                    onSettingsChange(settings.copy(equalizer = eq.copy(enabled = enabled)))
                },
            )
        }

        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            EqualizerPreset.entries
                .filter { it != EqualizerPreset.CUSTOM }
                .forEach { preset ->
                    FilterChip(
                        selected = eq.preset == preset,
                        onClick = {
                            onSettingsChange(
                                settings.copy(equalizer = eq.withPreset(preset).copy(enabled = true)),
                            )
                        },
                        label = { Text(stringResource(preset.labelRes())) },
                    )
                }
            if (eq.preset == EqualizerPreset.CUSTOM) {
                FilterChip(
                    selected = true,
                    onClick = {},
                    label = { Text(stringResource(R.string.dsp_preset_custom)) },
                )
            }
        }
        Spacer(Modifier.size(8.dp))

        EqualizerSettings.BANDS_HZ.forEachIndexed { band, hz ->
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (hz >= 1000) "${hz / 1000}k" else "$hz",
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier.size(width = 44.dp, height = 24.dp),
                )
                SharpSlider(
                    value = eq.gainsDb[band],
                    onValueChange = { value ->
                        val stepped = value.roundToInt().toFloat()
                        onSettingsChange(
                            settings.copy(equalizer = eq.withGain(band, stepped).copy(enabled = true)),
                        )
                    },
                    valueRange = -EqualizerSettings.MAX_GAIN_DB..EqualizerSettings.MAX_GAIN_DB,
                    steps = (EqualizerSettings.MAX_GAIN_DB * 2 - 1).toInt(),
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "%+d".format(eq.gainsDb[band].roundToInt()),
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier.size(width = 36.dp, height = 24.dp),
                )
            }
        }

        Spacer(Modifier.size(24.dp))
        Text(
            text = stringResource(R.string.dsp_replaygain),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            text = stringResource(R.string.dsp_replaygain_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.size(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = settings.replayGainMode == ReplayGainMode.OFF,
                onClick = { onSettingsChange(settings.copy(replayGainMode = ReplayGainMode.OFF)) },
                label = { Text(stringResource(R.string.dsp_rg_off)) },
            )
            FilterChip(
                selected = settings.replayGainMode == ReplayGainMode.TRACK,
                onClick = { onSettingsChange(settings.copy(replayGainMode = ReplayGainMode.TRACK)) },
                label = { Text(stringResource(R.string.dsp_rg_track)) },
            )
            FilterChip(
                selected = settings.replayGainMode == ReplayGainMode.ALBUM,
                onClick = { onSettingsChange(settings.copy(replayGainMode = ReplayGainMode.ALBUM)) },
                label = { Text(stringResource(R.string.dsp_rg_album)) },
            )
        }
        Spacer(Modifier.size(8.dp))
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.dsp_rg_preamp),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Text(
                "%+d dB".format(settings.replayGainPreampDb.roundToInt()),
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
            )
        }
        SharpSlider(
            value = settings.replayGainPreampDb,
            onValueChange = { value ->
                onSettingsChange(settings.copy(replayGainPreampDb = value.roundToInt().toFloat()))
            },
            valueRange = -15f..15f,
            steps = 29,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.dsp_rg_prevent_clipping),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = settings.replayGainPreventClipping,
                onCheckedChange = { checked ->
                    onSettingsChange(settings.copy(replayGainPreventClipping = checked))
                },
            )
        }
    }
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
    EqualizerPreset.CUSTOM -> R.string.dsp_preset_custom
}
