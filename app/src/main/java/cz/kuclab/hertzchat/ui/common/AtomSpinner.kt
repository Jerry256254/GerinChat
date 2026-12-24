package cz.kuclab.hertzchat.ui.common

import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzMotion

/** One full turn in ms - fast enough to read as working, calm enough not to shout. */
private const val DEFAULT_ATOM_DURATION_MS = 1400

/**
 * A small circular sending/loading indicator. [angleOverride] lets a screen share
 * one animation clock across all visible rows instead of creating one infinite
 * transition per message. Reduced motion keeps a readable static ring.
 */
@Composable
fun AtomSpinner(
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = HertzDimensions.IconSizeSmall,
    durationMs: Int = DEFAULT_ATOM_DURATION_MS,
    /** False keeps the same static mark without starting an infinite transition. */
    animated: Boolean = true,
    angleOverride: State<Float>? = null,
) {
    val localAngle = rememberAtomAngle(HertzMotion.reduced || !animated || angleOverride != null, durationMs)
    Canvas(modifier = Modifier.size(size).then(modifier)) {
        // Snapshot state is read in the draw phase. The frame clock therefore
        // invalidates this small Canvas, not the screen that owns the rows.
        val angle = angleOverride?.value ?: localAngle
        val d = size.toPx().coerceAtMost(this.size.minDimension)
        val r = d / 2f
        val center = Offset(this.size.width / 2f, this.size.height / 2f)
        val ring = Stroke(width = (d * 0.075f).coerceAtLeast(1.5f))
        drawCircle(color = color.copy(alpha = 0.25f), radius = r, center = center, style = ring)
        drawArc(
            color = color,
            startAngle = angle,
            sweepAngle = 270f,
            useCenter = false,
            topLeft = Offset(center.x - r, center.y - r),
            size = androidx.compose.ui.geometry.Size(r * 2f, r * 2f),
            style = ring,
        )
    }
}

/**
 * One frame clock for all pending indicators on a screen; idle screens do no work.
 * Callers pass the State itself and read `.value` only inside a draw lambda.
 */
@Composable
fun rememberSharedAtomAngle(enabled: Boolean): State<Float> {
    val angle = remember { mutableFloatStateOf(0f) }
    val reduced = HertzMotion.reduced
    LaunchedEffect(enabled, reduced) {
        if (!enabled || reduced) {
            angle.floatValue = 0f
            return@LaunchedEffect
        }
        val startedAt = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                angle.floatValue = (((now - startedAt) / (DEFAULT_ATOM_DURATION_MS * 1_000_000f)) * 360f) % 360f
            }
        }
    }
    return angle
}

@Composable
private fun rememberAtomAngle(reducedMotion: Boolean, durationMs: Int): Float {
    if (reducedMotion) return 0f
    val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "atom")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            androidx.compose.animation.core.tween(durationMs, easing = androidx.compose.animation.core.LinearEasing),
        ),
        label = "atom-tumble",
    )
    return angle
}
