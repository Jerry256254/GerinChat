package cz.kuclab.hertzchat.ui.common

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzMotion

/** One full tumble in ms - faster reads as "working", slower as "stuck". */
private const val DEFAULT_ATOM_DURATION_MS = 1400

/**
 * The "atom" pending spinner: three elliptical rings tumbling inside a thin
 * circle around a nucleus dot. It spins exactly while the message state says
 * PENDING or SENT. Reduced motion keeps the same readable static mark.
 */
@Composable
fun AtomSpinner(
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = HertzDimensions.IconSizeSmall,
    durationMs: Int = DEFAULT_ATOM_DURATION_MS,
    /** False keeps the same static atom mark without starting an infinite transition. */
    animated: Boolean = true,
) {
    val angle = rememberAtomAngle(HertzMotion.reduced || !animated, durationMs)
    Canvas(modifier = Modifier.size(size).then(modifier)) {
        val d = size.toPx().coerceAtMost(this.size.minDimension)
        val r = d / 2f
        val center = Offset(this.size.width / 2f, this.size.height / 2f)
        val ring = Stroke(width = (d * 0.075f).coerceAtLeast(1.5f))
        drawCircle(color = color.copy(alpha = 0.35f), radius = r, center = center, style = ring)
        for (i in 0..2) {
            rotate(angle + i * 120f, center) {
                val w = r * 2f
                val h = r * 2f * 0.42f
                drawOval(
                    color = color,
                    topLeft = Offset(center.x - w / 2f, center.y - h / 2f),
                    size = androidx.compose.ui.geometry.Size(w, h),
                    style = ring,
                )
            }
        }
        drawCircle(color = color, radius = r * 0.16f, center = center)
    }
}

@Composable
private fun rememberAtomAngle(reducedMotion: Boolean, durationMs: Int): Float {
    if (reducedMotion) return 0f
    val transition = rememberInfiniteTransition(label = "atom")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(durationMs, easing = LinearEasing)),
        label = "atom-tumble",
    )
    return angle
}
