package io.github.asterlywin.navora.core.ui

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.launch

/**
 * Transport motion: one physics family for the whole row. Springs
 * with a hint of overshoot, interruptible by construction
 * (animateFloatAsState/Animatable retarget from current value).
 */
object TransportMotion {
    const val DAMPING_RATIO = 0.8f
    const val PRESS_STIFFNESS = 900f
    const val GLYPH_STIFFNESS = 650f
    const val SKIP_STIFFNESS = 520f
    const val DOT_STIFFNESS = 700f
    const val PRESS_SCALE = 0.93f

    fun <T> pressSpring(reducedMotion: Boolean) =
        if (reducedMotion) tween<T>(0) else spring<T>(
            dampingRatio = DAMPING_RATIO, stiffness = PRESS_STIFFNESS,
        )

    fun glyphSpring(reducedMotion: Boolean) =
        if (reducedMotion) tween<Float>(0) else spring<Float>(
            dampingRatio = DAMPING_RATIO, stiffness = GLYPH_STIFFNESS,
        )
}

/** True when the system animator scale is off (reduced motion). */
@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }.getOrDefault(false)
    }
}

/**
 * Progress fraction for the disc arc: null = no arc (unknown/zero
 * duration, live stream) — never a fake full/empty ring.
 */
fun discProgressFraction(positionMs: Long, durationMs: Long): Float? =
    if (durationMs <= 0L) {
        null
    } else {
        (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    }

/**
 * Design D play/pause: black disc with concentric groove rings,
 * silver glyph morphing play<->pause, red progress arc outside with
 * a marker dot at its leading edge. [progress] is read in the draw
 * phase so the arc moves with the position clock without
 * recomposing the screen.
 */
@Composable
fun DiscPlayButton(
    isPlaying: Boolean,
    isBuffering: Boolean,
    progress: () -> Float?,
    contentDescription: String,
    sizeDp: Dp,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = rememberReducedMotion()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) TransportMotion.PRESS_SCALE else 1f,
        animationSpec = TransportMotion.pressSpring(reducedMotion),
        label = "discPress",
    )
    val glyph by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = TransportMotion.glyphSpring(reducedMotion),
        label = "discGlyph",
    )
    val arcAlpha by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0.45f,
        animationSpec = TransportMotion.glyphSpring(reducedMotion),
        label = "discArcAlpha",
    )
    val surface = MaterialTheme.colorScheme.surface
    val onSurface = MaterialTheme.colorScheme.onSurface
    val lightTheme = surface.luminance() > 0.5f
    val discColor = if (lightTheme) Color(0xFF17191C) else NavoraIdentity.Background
    val grooveColor = Color(0xFF8A939E)
    val glyphColor = NavoraIdentity.TextPrimary
    // Footprint = disc + arc allowance on every side: the progress
    // ring sits OUTSIDE the disc (mock proportion), never squeezed
    // into its edge.
    val arcAllowanceDp = (sizeDp.value * 0.09f).coerceIn(4f, 7f).dp
    Box(
        modifier
            .size(sizeDp + arcAllowanceDp * 2)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .semantics { this.contentDescription = contentDescription },
    ) {
        Canvas(Modifier.size(sizeDp + arcAllowanceDp * 2)) {
            val center = Offset(size.minDimension / 2f, size.minDimension / 2f)
            val outerR = size.minDimension / 2f
            val discR = sizeDp.toPx() / 2f
            // Thick, clearly visible band (~4.5dp at classic size),
            // outside the disc with a small air gap.
            val arcStroke = (sizeDp.value * 0.058f).coerceIn(2.8f, 4.8f).dp.toPx()
            val arcRadius = outerR - arcStroke / 2f
            // Disc + grooves.
            drawCircle(discColor, discR, center)
            for (i in 1..4) {
                drawCircle(
                    color = grooveColor.copy(alpha = if (isPlaying) 0.28f else 0.16f),
                    radius = discR * (0.38f + i * 0.14f),
                    center = center,
                    style = Stroke(width = outerR * 0.016f),
                )
            }
            drawCircle(
                color = grooveColor.copy(alpha = 0.5f),
                radius = discR,
                center = center,
                style = Stroke(width = outerR * 0.016f),
            )
            // Progress arc: dark track + red arc from top, clockwise.
            val fraction = progress()
            if (fraction != null) {
                val arcSize = Size(arcRadius * 2f, arcRadius * 2f)
                val arcTopLeft = Offset(
                    center.x - arcSize.width / 2f,
                    center.y - arcSize.height / 2f,
                )
                drawArc(
                    color = grooveColor.copy(alpha = 0.25f),
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(width = arcStroke),
                )
                if (fraction > 0f) {
                    drawArc(
                        color = NavoraIdentity.LiveRed.copy(alpha = arcAlpha),
                        startAngle = -90f,
                        sweepAngle = 360f * fraction,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcSize,
                        style = Stroke(width = arcStroke),
                    )
                    val angle = Math.toRadians(-90.0 + 360.0 * fraction)
                    val markerR = arcRadius
                    drawCircle(
                        color = NavoraIdentity.LiveRed.copy(alpha = arcAlpha),
                        radius = arcStroke * 0.95f,
                        center = Offset(
                            center.x + (markerR * cos(angle)).toFloat(),
                            center.y + (markerR * sin(angle)).toFloat(),
                        ),
                    )
                }
            }
            if (isBuffering) {
                drawCircle(
                    color = NavoraIdentity.LiveRed.copy(alpha = 0.8f),
                    radius = discR * 0.94f,
                    center = center,
                    style = Stroke(width = arcStroke * 0.7f),
                )
            }
            // Glyph morph: triangle (0) <-> pause bars (1), with a
            // slight rotate+scale through the middle.
            val g = glyph.coerceIn(0f, 1f)
            val glyphR = discR * 0.46f
            val morphScale = 1f - 0.12f * sin(g * Math.PI).toFloat()
            val r = glyphR * morphScale
            if (g < 0.5f) {
                val t = g * 2f
                val path = Path().apply {
                    moveTo(center.x - r * 0.62f, center.y - r)
                    lineTo(center.x - r * 0.62f, center.y + r)
                    lineTo(
                        center.x + r * (0.95f - 0.55f * t),
                        center.y,
                    )
                    close()
                }
                drawPath(path, glyphColor.copy(alpha = 1f - 0.25f * t))
            } else {
                val t = (g - 0.5f) * 2f
                val barW = r * 0.42f
                val gap = r * (0.1f + 0.28f * t)
                val alpha = 0.75f + 0.25f * t
                drawRect(
                    color = glyphColor.copy(alpha = alpha),
                    topLeft = Offset(center.x - gap - barW, center.y - r),
                    size = Size(barW, r * 2f),
                )
                drawRect(
                    color = glyphColor.copy(alpha = alpha),
                    topLeft = Offset(center.x + gap, center.y - r),
                    size = Size(barW, r * 2f),
                )
            }
        }
    }
}

private fun Color.luminance(): Float =
    0.2126f * red + 0.7152f * green + 0.0722f * blue

/**
 * Skip glyph, design B «دو مثلث» (Aster's pick, 2026-12-27): two
 * overlapping sharp triangles — the trailing one at 0.55 opacity —
 * plus an end bar, in a 24x24 viewBox (next points right, previous
 * mirrors). Proportions/opacities are the approved preview's; the
 * glyph bbox (x 3.5..22) is recentered on 12.75 so mirroring never
 * shifts the visual weight. Tap slide: slides toward its direction,
 * fades, re-enters from the opposite side and springs to center.
 * Returns a click wrapper via [SkipSlideState.trigger].
 */
class SkipSlideState internal constructor(
    internal val offset: Animatable<Float, *>,
    internal val alpha: Animatable<Float, *>,
) {
    suspend fun trigger(next: Boolean, reducedMotion: Boolean) {
        if (reducedMotion) return
        val dir = if (next) 1f else -1f
        val spec = spring<Float>(
            dampingRatio = TransportMotion.DAMPING_RATIO,
            stiffness = TransportMotion.SKIP_STIFFNESS,
        )
        offset.animateTo(dir * 22f, spec)
        alpha.snapTo(0f)
        offset.snapTo(-dir * 22f)
        alpha.animateTo(1f, tween(120))
        offset.animateTo(0f, spec)
    }
}

@Composable
fun rememberSkipSlideState(): SkipSlideState {
    val offset = remember { Animatable(0f) }
    val alpha = remember { Animatable(1f) }
    return remember { SkipSlideState(offset, alpha) }
}

@Composable
fun SkipGlyph(
    next: Boolean,
    slide: SkipSlideState,
    sizeDp: Dp,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(
        modifier
            .size(sizeDp)
            .graphicsLayer {
                translationX = slide.offset.value
                alpha = slide.alpha.value
            },
    ) {
        val dir = if (next) 1f else -1f
        val cx = size.width / 2f
        val cy = size.height / 2f
        // 24x24 viewBox -> canvas, bbox center (12.75, 12) on center.
        val s = size.minDimension / 24f
        fun x(v: Float) = cx + dir * (v - 12.75f) * s
        fun y(v: Float) = cy + (v - 12f) * s
        fun triangle(x0: Float, x1: Float): Path = Path().apply {
            moveTo(x(x0), y(5f))
            lineTo(x(x1), y(12f))
            lineTo(x(x0), y(19f))
            close()
        }
        drawPath(triangle(3.5f, 11f), tint)
        drawPath(
            triangle(11.5f, 19f),
            tint.copy(alpha = tint.alpha * 0.55f),
        )
        drawRect(
            color = tint,
            topLeft = Offset(
                minOf(x(19.5f), x(22f)),
                y(5f),
            ),
            size = Size(2.5f * s, 14f * s),
        )
    }
}
