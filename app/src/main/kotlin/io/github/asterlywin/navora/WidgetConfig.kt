package io.github.asterlywin.navora

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Size
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.asterlywin.navora.core.settingsschema.AccentColor
import io.github.asterlywin.navora.core.settingsschema.ThemeMode
import io.github.asterlywin.navora.core.ui.MaskDiscEmblem
import io.github.asterlywin.navora.core.ui.SkipGlyph
import io.github.asterlywin.navora.core.ui.rememberSkipSlideState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Draft widget configuration edited by [WidgetConfigScreen]. */
data class WidgetConfigDraft(
    val style: String = WidgetPrefs.STYLE_FULL,
    val artwork: Boolean = true,
    val opacityPercent: Int = 100,
    val queueInfo: Boolean = true,
    val backgroundColor: Int = 0,
    val mainColor: Int = 0,
    val secondaryColor: Int = 0,
    val emptyCover: Boolean = false,
    val autoColor: Boolean = false,
)

/**
 * Widget configuration, per widget, the reference player-ease layout: a live preview
 * card on top, the resize hint banner, background/main/secondary
 * color pickers (alpha included), the empty-cover and
 * auto-color-from-cover checkboxes, then the seven styles and the
 * remaining per-widget options, with reset/confirm pinned at the
 * bottom. Every change repaints the preview immediately.
 */
class WidgetConfigActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val widgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        setResult(RESULT_CANCELED)
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        val lastState = WidgetPrefs.lastState(this)
        setContent {
            NavoraTheme(ThemeMode.DARK, AccentColor.SILVER) {
                Surface(
                    Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    var draft by rememberSaveable(key = "navora.app.WidgetConfig.draft",
                        stateSaver = androidx.compose.runtime.saveable.listSaver(
                            save = { d: WidgetConfigDraft ->
                                listOf(
                                    d.style, d.artwork, d.opacityPercent,
                                    d.queueInfo, d.backgroundColor, d.mainColor,
                                    d.secondaryColor, d.emptyCover, d.autoColor,
                                )
                            },
                            restore = { values ->
                                WidgetConfigDraft(
                                    style = values[0] as String,
                                    artwork = values[1] as Boolean,
                                    opacityPercent = values[2] as Int,
                                    queueInfo = values[3] as Boolean,
                                    backgroundColor = values[4] as Int,
                                    mainColor = values[5] as Int,
                                    secondaryColor = values[6] as Int,
                                    emptyCover = values[7] as Boolean,
                                    autoColor = values[8] as Boolean,
                                )
                            },
                        ),
                    ) {
                        mutableStateOf(
                            WidgetConfigDraft(
                                style = WidgetPrefs.style(this, widgetId),
                                artwork = WidgetPrefs.showArtwork(this, widgetId),
                                opacityPercent = WidgetPrefs.opacityPercent(
                                    this, widgetId,
                                ),
                                queueInfo = WidgetPrefs.showQueueInfo(
                                    this, widgetId,
                                ),
                                backgroundColor = WidgetPrefs.backgroundColor(
                                    this, widgetId,
                                ),
                                mainColor = WidgetPrefs.textColor(this, widgetId),
                                secondaryColor = WidgetPrefs.accentColor(
                                    this, widgetId,
                                ),
                                emptyCover = WidgetPrefs.emptyCover(
                                    this, widgetId,
                                ),
                                autoColor = WidgetPrefs.autoColor(this, widgetId),
                            ),
                        )
                    }
                    // Current cover for the preview + auto palette.
                    var coverBitmap by remember { mutableStateOf<Bitmap?>(null) }
                    LaunchedEffect(lastState.artwork) {
                        coverBitmap = withContext(Dispatchers.IO) {
                            decodeConfigCover(lastState.artwork)
                        }
                    }
                    WidgetConfigScreen(
                        draft = draft,
                        onDraftChange = { draft = it },
                        title = lastState.title,
                        artist = lastState.artist,
                        album = lastState.album,
                        playing = lastState.playing,
                        favorite = lastState.favorite,
                        coverBitmap = coverBitmap,
                        onReset = {
                            WidgetPrefs.reset(this@WidgetConfigActivity, widgetId)
                            draft = WidgetConfigDraft()
                            NavoraWidgetProvider.updateWidgetAsync(
                                this@WidgetConfigActivity,
                                widgetId,
                            )
                        },
                        onConfirm = {
                            WidgetPrefs.save(
                                this@WidgetConfigActivity,
                                widgetId,
                                draft.style,
                                draft.artwork,
                                opacityPercent = draft.opacityPercent,
                                showQueueInfo = draft.queueInfo,
                                backgroundColor = draft.backgroundColor,
                                textColor = draft.mainColor,
                                accentColor = draft.secondaryColor,
                                emptyCover = draft.emptyCover,
                                autoColor = draft.autoColor,
                            )
                            NavoraWidgetProvider.updateWidgetAsync(
                                this@WidgetConfigActivity,
                                widgetId,
                            )
                            setResult(
                                RESULT_OK,
                                Intent().putExtra(
                                    AppWidgetManager.EXTRA_APPWIDGET_ID,
                                    widgetId,
                                ),
                            )
                            finish()
                        },
                    )
                }
            }
        }
    }

    /** Small cover decode for the preview; null on any failure. */
    private fun decodeConfigCover(artworkUri: String?): Bitmap? {
        val uri = artworkUri?.takeIf { it.isNotBlank() }
            ?.let { runCatching { Uri.parse(it) }.getOrNull() } ?: return null
        return runCatching {
            if (Build.VERSION.SDK_INT >= 29) {
                contentResolver.loadThumbnail(uri, Size(256, 256), null)
            } else {
                contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it)
                }
            }
        }.getOrNull() ?: runCatching {
            contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it)
            }
        }.getOrNull()
    }
}

@Composable
fun WidgetConfigScreen(
    draft: WidgetConfigDraft,
    onDraftChange: (WidgetConfigDraft) -> Unit,
    title: String = "",
    artist: String = "",
    album: String = "",
    playing: Boolean = false,
    favorite: Boolean = false,
    coverBitmap: Bitmap? = null,
    onReset: () -> Unit = {},
    onConfirm: () -> Unit = {},
) {
    // Which color slot the picker panel edits: 0 bg, 1 main, 2 secondary.
    var pickerSlot by rememberSaveable(key = "navora.app.WidgetConfig.pickerSlot") { mutableIntStateOf(-1) }
    val autoColors = remember(draft.autoColor, coverBitmap) {
        if (draft.autoColor && coverBitmap != null) {
            val scaled = if (coverBitmap.width > 48 || coverBitmap.height > 48) {
                runCatching {
                    Bitmap.createScaledBitmap(coverBitmap, 48, 48, true)
                }.getOrNull() ?: coverBitmap
            } else {
                coverBitmap
            }
            val pixels = IntArray(scaled.width * scaled.height)
            runCatching {
                scaled.getPixels(
                    pixels, 0, scaled.width, 0, 0, scaled.width, scaled.height,
                )
                WidgetColorLogic.fromPixels(pixels)
            }.getOrNull()
        } else {
            null
        }
    }
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp),
        ) {
            Text(
                text = stringResource(R.string.widget_config_title),
                style = MaterialTheme.typography.titleLarge,
            )
            Spacer(Modifier.size(14.dp))
            WidgetPreviewCard(
                draft = draft,
                autoColors = autoColors,
                title = title,
                artist = artist,
                album = album,
                playing = playing,
                favorite = favorite,
                coverBitmap = coverBitmap,
            )
            Spacer(Modifier.size(14.dp))
            // Resize hint banner (the reference player info strip).
            Row(
                Modifier.fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(1.dp, MaterialTheme.colorScheme.outline)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Filled.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp),
                )
                Spacer(Modifier.size(12.dp))
                Text(
                    text = stringResource(R.string.widget_config_resize_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.size(18.dp))
            // Three color pickers, physical order like the reference:
            // background / main / secondary.
            CompositionLocalProvider(
                LocalLayoutDirection provides LayoutDirection.Ltr,
            ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                WidgetColorSwatch(
                    labelRes = R.string.widget_config_color_background,
                    color = draft.backgroundColor,
                    defaultColor = WidgetColorLogic.DEFAULT_BACKGROUND,
                    selected = pickerSlot == 0,
                    onClick = { pickerSlot = if (pickerSlot == 0) -1 else 0 },
                )
                WidgetColorSwatch(
                    labelRes = R.string.widget_config_color_main,
                    color = draft.mainColor,
                    defaultColor = WidgetColorLogic.DEFAULT_MAIN,
                    selected = pickerSlot == 1,
                    onClick = { pickerSlot = if (pickerSlot == 1) -1 else 1 },
                )
                WidgetColorSwatch(
                    labelRes = R.string.widget_config_color_secondary,
                    color = draft.secondaryColor,
                    defaultColor = WidgetColorLogic.DEFAULT_SECONDARY,
                    selected = pickerSlot == 2,
                    onClick = { pickerSlot = if (pickerSlot == 2) -1 else 2 },
                )
            }
            }
            if (pickerSlot in 0..2) {
                Spacer(Modifier.size(12.dp))
                val slotColor = when (pickerSlot) {
                    0 -> draft.backgroundColor
                    1 -> draft.mainColor
                    else -> draft.secondaryColor
                }
                val slotDefault = when (pickerSlot) {
                    0 -> WidgetColorLogic.DEFAULT_BACKGROUND
                    1 -> WidgetColorLogic.DEFAULT_MAIN
                    else -> WidgetColorLogic.DEFAULT_SECONDARY
                }
                WidgetColorPickerPanel(
                    color = slotColor,
                    defaultColor = slotDefault,
                    onColorChange = { picked ->
                        onDraftChange(
                            when (pickerSlot) {
                                0 -> draft.copy(backgroundColor = picked)
                                1 -> draft.copy(mainColor = picked)
                                else -> draft.copy(secondaryColor = picked)
                            },
                        )
                    },
                )
            }
            Spacer(Modifier.size(14.dp))
            WidgetCheckboxRow(
                labelRes = R.string.widget_config_empty_cover,
                checked = draft.emptyCover,
            ) { onDraftChange(draft.copy(emptyCover = it)) }
            WidgetCheckboxRow(
                labelRes = R.string.widget_config_auto_color,
                checked = draft.autoColor,
            ) { onDraftChange(draft.copy(autoColor = it)) }
            Spacer(Modifier.size(20.dp))
            Text(
                text = stringResource(R.string.widget_config_more_options),
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.size(8.dp))
            listOf(
                WidgetPrefs.STYLE_COMPACT to R.string.widget_config_compact,
                WidgetPrefs.STYLE_FULL to R.string.widget_config_full,
                WidgetPrefs.STYLE_LARGE to R.string.widget_config_large,
                WidgetPrefs.STYLE_COVER_ONLY to
                    R.string.widget_config_cover_only,
                WidgetPrefs.STYLE_TEXT_ONLY to
                    R.string.widget_config_text_only,
                WidgetPrefs.STYLE_LARGE_COVER to
                    R.string.widget_config_large_cover,
                WidgetPrefs.STYLE_QUEUE to R.string.widget_config_queue,
            ).forEach { (value, labelRes) ->
                Row(
                    Modifier.fillMaxWidth()
                        .clickable { onDraftChange(draft.copy(style = value)) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = draft.style == value,
                        onClick = { onDraftChange(draft.copy(style = value)) },
                    )
                    Text(stringResource(labelRes))
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.widget_config_artwork),
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = draft.artwork,
                    onCheckedChange = { onDraftChange(draft.copy(artwork = it)) },
                )
            }
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.widget_config_queue_info),
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = draft.queueInfo,
                    onCheckedChange = {
                        onDraftChange(draft.copy(queueInfo = it))
                    },
                )
            }
            Spacer(Modifier.size(12.dp))
            Text(
                text = stringResource(R.string.widget_config_transparency),
                style = MaterialTheme.typography.titleMedium,
            )
            WidgetPrefs.OPACITY_LEVELS.forEach { level ->
                Row(
                    Modifier.fillMaxWidth()
                        .clickable {
                            onDraftChange(draft.copy(opacityPercent = level))
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = draft.opacityPercent == level,
                        onClick = {
                            onDraftChange(draft.copy(opacityPercent = level))
                        },
                    )
                    Text(
                        stringResource(
                            when (level) {
                                100 -> R.string.widget_config_opacity_opaque
                                75 -> R.string.widget_config_opacity_75
                                50 -> R.string.widget_config_opacity_50
                                else -> R.string.widget_config_opacity_25
                            },
                        ),
                    )
                }
            }
            Spacer(Modifier.size(16.dp))
        }
        // Reset / confirm pinned at the bottom, like the reference.
        Row(
            Modifier.fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, MaterialTheme.colorScheme.outline)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            OutlinedButton(onClick = onReset, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.widget_config_reset))
            }
            Button(onClick = onConfirm, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.widget_config_confirm))
            }
        }
    }
}

/**
 * Live preview of the widget as it will paint: cover (or the reserved
 * empty space / emblem), title, artist-album, transport + heart, gear
 * in the corner, over a wallpaper-like backdrop so background alpha
 * is visible. Colors come from the draft (auto palette included).
 */
@Composable
internal fun WidgetPreviewCard(
    draft: WidgetConfigDraft,
    autoColors: WidgetColorLogic.Colors?,
    title: String,
    artist: String,
    album: String,
    playing: Boolean,
    favorite: Boolean,
    coverBitmap: Bitmap?,
) {
    val colors = WidgetColorLogic.previewColors(
        background = draft.backgroundColor,
        main = draft.mainColor,
        secondary = draft.secondaryColor,
        opacityPercent = draft.opacityPercent,
        auto = autoColors,
    )
    val bg = Color(colors.background)
    val main = Color(colors.main)
    val secondary = Color(colors.secondary)
    val kind = WidgetLogic.kindForStyle(draft.style)
    // Same canonical spec the RemoteViews layouts paint from: same
    // rows, same buttons present/absent, same physical order. No
    // gear, no circled play, no favorite/progress unless the kind
    // really paints them.
    val spec = WidgetLogic.spec(kind)
    val showCover = draft.artwork && spec.artwork
    val fullCover = spec.artwork && spec.coverDp == 0

    @Composable
    fun Cover(modifier: Modifier) {
        Box(
            modifier.background(secondary.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center,
        ) {
            when {
                draft.emptyCover -> Unit // reserved empty space
                coverBitmap != null -> Image(
                    bitmap = coverBitmap.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                else -> MaskDiscEmblem(Modifier.size(48.dp))
            }
        }
    }

    @Composable
    fun TransportRow() {
        val previewSlide = rememberSkipSlideState()
        val previousDesc = stringResource(R.string.widget_previous)
        val nextDesc = stringResource(R.string.widget_next)
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = if (spec.transportBelow) {
                Arrangement.SpaceEvenly
            } else {
                Arrangement.End
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (spec.shuffle) {
                Icon(
                    Icons.Filled.Shuffle,
                    contentDescription = stringResource(
                        R.string.widget_shuffle,
                    ),
                    tint = main,
                    modifier = Modifier.size(spec.sideButtonDp.dp),
                )
            }
            if (spec.seekButtons) {
                Icon(
                    Icons.Filled.Replay10,
                    contentDescription = stringResource(
                        R.string.widget_seek_back,
                    ),
                    tint = main,
                    modifier = Modifier.size(spec.sideButtonDp.dp),
                )
            }
            SkipGlyph(
                next = false,
                slide = previewSlide,
                sizeDp = spec.sideButtonDp.dp,
                tint = main,
                modifier = Modifier.semantics {
                    contentDescription = previousDesc
                },
            )
            Icon(
                if (playing) Icons.Filled.Pause
                else Icons.Filled.PlayArrow,
                contentDescription = stringResource(
                    R.string.widget_play_pause,
                ),
                // Real widget: red pause while playing, plain play else.
                tint = if (playing) secondary else main,
                modifier = Modifier.size(spec.playButtonDp.dp),
            )
            SkipGlyph(
                next = true,
                slide = previewSlide,
                sizeDp = spec.sideButtonDp.dp,
                tint = main,
                modifier = Modifier.semantics {
                    contentDescription = nextDesc
                },
            )
            if (spec.seekButtons) {
                Icon(
                    Icons.Filled.Forward10,
                    contentDescription = stringResource(
                        R.string.widget_seek_forward,
                    ),
                    tint = main,
                    modifier = Modifier.size(spec.sideButtonDp.dp),
                )
            }
            if (spec.repeat) {
                Icon(
                    Icons.Filled.Repeat,
                    contentDescription = stringResource(
                        R.string.widget_repeat,
                    ),
                    tint = main,
                    modifier = Modifier.size(spec.sideButtonDp.dp),
                )
            }
            if (spec.favorite) {
                Icon(
                    if (favorite) Icons.Filled.Favorite
                    else Icons.Filled.FavoriteBorder,
                    contentDescription = stringResource(
                        R.string.widget_favorite_add,
                    ),
                    tint = if (favorite) secondary else main,
                    modifier = Modifier.size(spec.sideButtonDp.dp),
                )
            }
        }
    }

    Box(
        Modifier.fillMaxWidth()
            .background(
                Brush.linearGradient(
                    listOf(
                        Color(0xFF2A2E33),
                        Color(0xFF101214),
                        Color(0xFF3A0E14),
                    ),
                ),
            )
            .border(1.dp, MaterialTheme.colorScheme.outline)
            .padding(18.dp),
    ) {
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(bg)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            CompositionLocalProvider(
                LocalLayoutDirection provides LayoutDirection.Ltr,
            ) {
            if (fullCover && showCover) {
                Cover(Modifier.fillMaxWidth().height(140.dp))
                Spacer(Modifier.size(10.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (showCover && !fullCover) {
                    Cover(Modifier.size(spec.coverDp.dp))
                    Spacer(Modifier.size(12.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = title.ifBlank {
                            stringResource(R.string.widget_preview_title)
                        },
                        color = main,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (spec.artist) {
                        Text(
                            text = artist.ifBlank {
                                stringResource(
                                    R.string.widget_preview_artist_album,
                                )
                            },
                            color = main.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (spec.album && album.isNotBlank()) {
                        Text(
                            text = album,
                            color = main.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (spec.queueInfo && draft.queueInfo) {
                        Text(
                            text = stringResource(
                                R.string.widget_preview_queue,
                            ),
                            color = main.copy(alpha = 0.72f),
                            maxLines = 1,
                        )
                    }
                }
                if (!spec.transportBelow) {
                    Box(Modifier.weight(1.2f)) { TransportRow() }
                }
            }
            if (spec.progress) {
                Spacer(Modifier.size(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "0:00",
                        color = main.copy(alpha = 0.72f),
                    )
                    Spacer(Modifier.size(8.dp))
                    Box(
                        Modifier.weight(1f).height(4.dp)
                            .background(main.copy(alpha = 0.25f)),
                    ) {
                        Box(
                            Modifier.fillMaxWidth(0.35f).height(4.dp)
                                .background(secondary),
                        )
                    }
                    Spacer(Modifier.size(8.dp))
                    Text(
                        text = "0:00",
                        color = main.copy(alpha = 0.72f),
                    )
                }
            }
            if (spec.transportBelow) {
                Spacer(Modifier.size(8.dp))
                TransportRow()
            }
            if (spec.queueList) {
                Spacer(Modifier.size(10.dp))
                repeat(3) { index ->
                    Row(
                        Modifier.fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${index + 1}",
                            color = main.copy(alpha = 0.72f),
                            modifier = Modifier.size(36.dp),
                        )
                        Text(
                            text = title.ifBlank {
                                stringResource(
                                    R.string.widget_preview_title,
                                )
                            },
                            color = main,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            }
        }
    }
}

/** One big labeled color swatch; checkerboard shows through alpha. */
@Composable
internal fun WidgetColorSwatch(
    labelRes: Int,
    color: Int,
    defaultColor: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val label = stringResource(labelRes)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
        )
        Spacer(Modifier.size(8.dp))
        Box(
            Modifier.size(72.dp)
                .border(
                    width = if (selected) 3.dp else 1.dp,
                    color = if (selected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.outline
                    },
                )
                .clickable(onClick = onClick)
                .semantics { contentDescription = label },
        ) {
            Checkerboard(Modifier.fillMaxSize())
            Box(
                Modifier.fillMaxSize()
                    .background(Color(if (color != 0) color else defaultColor)),
            )
        }
    }
}

@Composable
internal fun Checkerboard(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val cell = size.minDimension / 6f
        val light = Color(0xFFF2F3F5)
        val dark = Color(0xFF9AA3AD)
        var row = 0
        var y = 0f
        while (y < size.height) {
            var col = 0
            var x = 0f
            while (x < size.width) {
                drawRect(
                    color = if ((row + col) % 2 == 0) light else dark,
                    topLeft = Offset(x, y),
                    size = androidx.compose.ui.geometry.Size(cell, cell),
                )
                x += cell
                col++
            }
            y += cell
            row++
        }
    }
}

/**
 * Picker panel for one color slot: theme/default, transparent, the
 * swatch palette, and an alpha (opacity) slider. Picking a palette
 * color keeps the current alpha unless it was fully transparent.
 */
@Composable
internal fun WidgetColorPickerPanel(
    color: Int,
    defaultColor: Int,
    onColorChange: (Int) -> Unit,
) {
    val transparentLabel = stringResource(R.string.widget_config_transparent)
    val effective = if (color != 0) color else defaultColor
    val alphaPercent = (WidgetColorLogic.alphaOf(effective) * 100) / 255
    Column(
        Modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(1.dp, MaterialTheme.colorScheme.outline)
            .padding(14.dp),
    ) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .border(
                        width = if (color == 0) 3.dp else 1.dp,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    .clickable { onColorChange(0) }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                Text(stringResource(R.string.widget_config_color_theme))
            }
            Spacer(Modifier.size(8.dp))
            Box(
                Modifier.size(40.dp)
                    .border(
                        width = if (WidgetColorLogic.isTransparent(color)) {
                            3.dp
                        } else {
                            1.dp
                        },
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    .clickable {
                        onColorChange(WidgetColorLogic.transparent(effective))
                    }
                    .semantics {
                        contentDescription = transparentLabel
                    },
            ) {
                Checkerboard(Modifier.fillMaxSize())
            }
            Spacer(Modifier.size(8.dp))
            WidgetPrefs.COLOR_PALETTE.filter { it != 0 }.forEach { swatch ->
                Box(
                    Modifier.size(40.dp)
                        .background(Color(swatch))
                        .border(
                            width = if (
                                (color and 0x00FFFFFF) ==
                                (swatch and 0x00FFFFFF) && color != 0
                            ) {
                                3.dp
                            } else {
                                1.dp
                            },
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        .clickable {
                            val alpha = WidgetColorLogic.alphaOf(effective)
                            onColorChange(
                                WidgetColorLogic.withAlpha(
                                    swatch,
                                    if (alpha == 0) 255 else alpha,
                                ),
                            )
                        },
                )
                Spacer(Modifier.size(8.dp))
            }
        }
        Spacer(Modifier.size(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(
                    R.string.widget_config_color_opacity,
                    alphaPercent,
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.size(12.dp))
            Slider(
                value = alphaPercent.toFloat(),
                onValueChange = { percent ->
                    onColorChange(
                        WidgetColorLogic.withAlpha(
                            effective,
                            (percent.toInt().coerceIn(0, 100) * 255) / 100,
                        ),
                    )
                },
                valueRange = 0f..100f,
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            text = stringResource(R.string.widget_config_transparent),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun WidgetCheckboxRow(
    labelRes: Int,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
    }
}

