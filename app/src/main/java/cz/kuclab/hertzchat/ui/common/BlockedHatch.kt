package cz.kuclab.hertzchat.ui.common

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shape
import cz.kuclab.hertzchat.ui.theme.HertzDimensions

/** Diagonal starts for a bounded hatch, extracted pure so coverage is JVM-testable. */
internal fun blockedHatchStarts(width: Float, height: Float, spacing: Float): List<Float> {
    if (width <= 0f || height <= 0f) return emptyList()
    require(spacing > 0f && spacing.isFinite()) { "Hatch spacing must be positive and finite" }
    val end = width + height
    val starts = mutableListOf<Float>()
    var start = -height
    while (start < end) {
        starts += start
        start += spacing
    }
    return starts
}

/**
 * The shared blocked-row treatment: restrained diagonal hatching clipped to the
 * card shape. A low-alpha overlay makes the whole row visibly hatched while the
 * nickname, avatar and Unblock label remain legible above the glass.
 */
fun Modifier.blockedHatch(shape: Shape, enabled: Boolean = true): Modifier = composed {
    if (!enabled) {
        Modifier
    } else {
        val color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)
        val spacing = HertzDimensions.GridXLarge
        Modifier
            .clip(shape)
            .drawWithContent {
                drawContent()
                val spacingPx = spacing.toPx()
                blockedHatchStarts(size.width, size.height, spacingPx).forEach { start ->
                    drawLine(
                        color = color,
                        start = Offset(start, 0f),
                        end = Offset(start + size.height, size.height),
                        strokeWidth = HertzDimensions.Hairline.toPx(),
                    )
                }
            }
    }
}
