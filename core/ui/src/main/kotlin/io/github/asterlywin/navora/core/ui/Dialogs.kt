package io.github.asterlywin.navora.core.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay

/**
 * W7 unified dialog system (audit G13): one sharp, dense mask-identity shell
 * for every dialog — header (title + optional mono subtitle/breadcrumb),
 * crack divider, content, footer button row. Destructive confirms are red.
 * Every dialog in the app goes through here; no bare M3 AlertDialog remains.
 */
@Composable
fun NavoraDialog(
    onDismiss: () -> Unit,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    confirmText: String? = null,
    onConfirm: (() -> Unit)? = null,
    confirmEnabled: Boolean = true,
    destructive: Boolean = false,
    dismissText: String? = null,
    /** Cancel-button action when it differs from outside-tap
     *  dismiss (e.g. language prompt's English choice). */
    onDismissButton: (() -> Unit)? = null,
    /** Extra footer actions placed before cancel (e.g. Test, Copy). */
    extraActions: (@Composable () -> Unit)? = null,
    properties: DialogProperties = DialogProperties(),
    content: @Composable ColumnScope.() -> Unit,
) {
    // Enter fade+scale 0.95->1 (~180ms); dismiss is deferred
    // until the short exit fade has played, so the dialog never
    // pops out of existence. Confirm stays instant: a confirm
    // may legitimately keep the dialog open (validation), and
    // animating out first would hide that feedback.
    val reducedMotion = rememberReducedMotion()
    var visible by remember { mutableStateOf(false) }
    var dismissing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }
    LaunchedEffect(dismissing) {
        if (dismissing) {
            if (!reducedMotion) delay(130)
            onDismiss()
        }
    }
    val requestDismiss: () -> Unit = {
        if (reducedMotion) onDismiss() else {
            visible = false
            dismissing = true
        }
    }
    Dialog(onDismissRequest = requestDismiss, properties = properties) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(180)) + scaleIn(
                initialScale = 0.95f, animationSpec = tween(180),
            ),
            exit = fadeOut(tween(130)) + scaleOut(
                targetScale = 0.95f, animationSpec = tween(130),
            ),
        ) {
        Surface(
            modifier = modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .border(
                    1.dp,
                    MaterialTheme.colorScheme.outline,
                    RoundedCornerShape(6.dp),
                ),
            shape = RoundedCornerShape(6.dp),
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                Text(
                    text = title,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                CrackDivider(
                    Modifier.fillMaxWidth().padding(vertical = 10.dp),
                )
                content()
                Spacer(Modifier.size(14.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    extraActions?.invoke()
                    TextButton(onClick = { if (onDismissButton != null) onDismissButton() else requestDismiss() }) {
                        Text(
                            dismissText
                                ?: stringResource(R.string.dialog_cancel),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (confirmText != null && onConfirm != null) {
                        TextButton(
                            onClick = onConfirm,
                            enabled = confirmEnabled,
                        ) {
                            Text(
                                confirmText,
                                fontWeight = FontWeight.Bold,
                                color = when {
                                    !confirmEnabled ->
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    destructive -> NavoraIdentity.LiveRed
                                    else -> MaterialTheme.colorScheme.primary
                                },
                            )
                        }
                    }
                }
            }
        }
        }
    }
}

/**
 * THE selection marker (audit G13: one contract everywhere — dialogs, menus,
 * settings choices): a sharp silver diamond, filled when selected, hollow
 * outline when not. No radio buttons, no check glyphs, no play arrows.
 */
@Composable
fun SelectionMarker(selected: Boolean, modifier: Modifier = Modifier) {
    val fill = MaterialTheme.colorScheme.primary
    val outline = MaterialTheme.colorScheme.outline
    Canvas(
        modifier
            .size(18.dp)
            .semantics { this.selected = selected },
    ) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = size.minDimension / 2f - 1.5.dp.toPx()
        val diamond = Path().apply {
            moveTo(cx, cy - r)
            lineTo(cx + r, cy)
            lineTo(cx, cy + r)
            lineTo(cx - r, cy)
            close()
        }
        if (selected) {
            drawPath(diamond, fill)
            // Mask-eye point: the live centre stays hollow.
            drawCircle(
                color = Color.Transparent,
                radius = r * 0.22f,
                center = Offset(cx, cy),
            )
        } else {
            drawPath(diamond, outline, style = Stroke(width = 1.2.dp.toPx()))
        }
    }
}

/** One selectable row with the unified marker; used by choice dialogs/menus. */
@Composable
fun NavoraChoiceRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(4.dp))
            .then(
                if (selected) {
                    Modifier.background(MaterialTheme.colorScheme.surfaceVariant)
                } else {
                    Modifier
                },
            )
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SelectionMarker(selected)
        Spacer(Modifier.size(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = label,
                fontSize = 15.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Single-choice dialog with the one marker contract (audit §5). */
@Composable
fun <T> NavoraChoiceDialog(
    title: String,
    options: List<Pair<T, String>>,
    selected: T?,
    onPick: (T) -> Unit,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    optionSubtitles: Map<T, String> = emptyMap(),
) {
    NavoraDialog(onDismiss = onDismiss, title = title, subtitle = subtitle) {
        LazyColumn(Modifier.heightIn(max = 420.dp)) {
            items(options, key = { it.first.toString() }) { (value, label) ->
                NavoraChoiceRow(
                    label = label,
                    selected = value == selected,
                    onClick = { onPick(value) },
                    subtitle = optionSubtitles[value],
                )
            }
        }
    }
}

/** Destructive-action confirmation: cancel is always a no-op. */
@Composable
fun NavoraConfirmDialog(
    title: String,
    body: String,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    destructive: Boolean = true,
) {
    NavoraDialog(
        onDismiss = onDismiss,
        title = title,
        subtitle = subtitle,
        confirmText = confirmText,
        onConfirm = onConfirm,
        destructive = destructive,
    ) {
        Text(
            text = body,
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Name validation shared by every create/rename dialog (W7). */
enum class NameValidation { OK, EMPTY, DUPLICATE }

/**
 * A name is usable when non-blank and not already taken (case-insensitive),
 * ignoring [excludeName] (the item being renamed keeping its own name).
 */
fun validateName(
    raw: String,
    existingNames: Collection<String>,
    excludeName: String? = null,
): NameValidation {
    val name = raw.trim()
    if (name.isEmpty()) return NameValidation.EMPTY
    val taken = existingNames.any {
        it != excludeName && it.trim().equals(name, ignoreCase = true)
    }
    return if (taken) NameValidation.DUPLICATE else NameValidation.OK
}

/**
 * Input dialog with validation: empty/duplicate names are blocked with an
 * error line and a disabled confirm — never silently renamed or merged.
 */
@Composable
fun NavoraInputDialog(
    title: String,
    label: String,
    initial: String,
    confirmText: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    existingNames: Collection<String> = emptyList(),
    excludeName: String? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    maxLength: Int = 120,
) {
    var value by remember { mutableStateOf(initial) }
    var touched by remember { mutableStateOf(false) }
    val validation = validateName(value, existingNames, excludeName)
    NavoraDialog(
        onDismiss = onDismiss,
        title = title,
        subtitle = subtitle,
        confirmText = confirmText,
        onConfirm = { if (validation == NameValidation.OK) onConfirm(value.trim()) },
        confirmEnabled = validation == NameValidation.OK,
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = {
                value = it.take(maxLength)
                touched = true
            },
            label = { Text(label) },
            singleLine = true,
            isError = touched && validation != NameValidation.OK,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            modifier = Modifier.fillMaxWidth(),
        )
        if (touched && validation != NameValidation.OK) {
            Text(
                text = stringResource(
                    when (validation) {
                        NameValidation.EMPTY -> R.string.dialog_name_empty
                        NameValidation.DUPLICATE -> R.string.dialog_name_duplicate
                        NameValidation.OK -> R.string.dialog_name_empty
                    },
                ),
                fontSize = 12.sp,
                color = NavoraIdentity.LiveRed,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

/**
 * Unified menu shell (audit G13): sharp 6dp card, 1dp identity border, flat.
 * Same signature as M3 DropdownMenu so menus migrate by renaming the call.
 */
@Composable
fun NavoraDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier.border(
            1.dp,
            MaterialTheme.colorScheme.outline,
            RoundedCornerShape(6.dp),
        ),
        shape = RoundedCornerShape(6.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        content = content,
    )
}
