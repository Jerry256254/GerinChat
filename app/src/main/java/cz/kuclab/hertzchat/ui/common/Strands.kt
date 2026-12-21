package cz.kuclab.hertzchat.ui.common

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzMotion
import kotlin.math.PI
import kotlin.math.sin

/**
 * Flowing audio strands: several sine threads streaming across the view. Their
 * shape is strictly a function of the live audio [level]. Reduced motion keeps
 * a static waveform that still responds to the level without a time phase.
 *
 * [active] gates the infinite phase: when false (a paused voice bubble, a
 * recorder at rest) no infinite transition is composed at all and the strands
 * hold the same static, level-driven waveform reduced motion uses - an idle
 * bubble full of paused voice messages costs zero animation frames.
 */
@Composable
fun Strands(
    /** 0..1 audio level driving every strand's amplitude. */
    level: Float,
    color: Color,
    modifier: Modifier = Modifier,
    strandCount: Int = 5,
    /** Whether the strands may flow. The phase only runs when this is true and reduced motion is off. */
    active: Boolean = true,
) {
    val phase = rememberStrandsPhase(active && !HertzMotion.reduced)
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cy = h / 2f
        val clamped = level.coerceIn(0f, 1f)
        val stroke = Stroke(width = HertzDimensions.StrokeWidthThin.toPx())
        repeat(strandCount) { i ->
            val front = i / (strandCount - 1f).coerceAtLeast(1f)
            val amp = h * (0.05f + 0.40f * clamped) * (1f - front * 0.45f)
            val path = Path()
            val steps = 56
            for (s in 0..steps) {
                val f = s / steps.toFloat()
                val x = w * f
                val envelope = sin(PI.toFloat() * f)
                val y = cy + (
                    sin(f * 2 * PI.toFloat() * 1.5f + phase + i * 0.9f) +
                        0.35f * sin(f * 2 * PI.toFloat() * 3f - phase * 1.3f + i * 1.7f)
                    ) * amp * envelope
                if (s == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, color.copy(alpha = 0.95f - front * 0.55f), style = stroke)
        }
    }
}

/**
 * The flowing time phase, or 0f (the static waveform) when [running] is false.
 * The infinite transition only exists in the composition while running, so an
 * inactive strand never ticks a frame.
 */
@Composable
private fun rememberStrandsPhase(running: Boolean): Float {
    if (!running) return 0f
    val transition = rememberInfiniteTransition(label = "strands")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(2600, easing = LinearEasing)),
        label = "strands-flow",
    )
    return phase
}
