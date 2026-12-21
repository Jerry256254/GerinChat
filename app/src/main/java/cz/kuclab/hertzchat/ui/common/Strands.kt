package cz.kuclab.hertzchat.ui.common

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzMotion

/**
 * Discrete rounded waveform bars driven only by the live audio [level]. Level
 * changes use one finite, reduced-motion-aware transition; there is no infinite
 * phase and an idle or paused bubble therefore never ticks animation frames.
 */
@Composable
fun Strands(
    /** 0..1 audio level driving every bar's amplitude. */
    level: Float,
    color: Color,
    modifier: Modifier = Modifier,
    strandCount: Int = 5,
    /** Emphasizes an actively playing or recording waveform. */
    active: Boolean = true,
) {
    val targetLevel = if (level.isFinite()) level.coerceIn(0f, 1f) else 0f
    val animatedLevel by animateFloatAsState(
        targetValue = targetLevel,
        animationSpec = HertzMotion.microSpec(),
        label = "voice-level",
    )
    Canvas(modifier = modifier) {
        val width = size.width
        val height = size.height
        if (width <= 0f || height <= 0f) return@Canvas

        val geometry = VoiceWaveform.geometry(
            width = width,
            requestedBarWidth = HertzDimensions.VoiceBarWidth.toPx(),
            requestedGap = HertzDimensions.VoiceBarGap.toPx(),
            minimumCount = strandCount,
        )
        if (geometry.count == 0 || geometry.barWidth <= 0f) return@Canvas
        val bars = VoiceWaveform.create(animatedLevel, geometry.count)
        val centerY = height / 2f
        val minimumHeight = HertzDimensions.VoiceBarMinHeight.toPx().coerceAtMost(height)
        val activityAlpha = if (active) 1f else 0.55f
        var x = ((width - geometry.totalWidth) / 2f).coerceAtLeast(0f)

        bars.forEach { bar ->
            val barHeight = (height * bar.normalizedHeight)
                .coerceIn(minimumHeight, height)
            // Bounded round rectangles include their corners inside this size;
            // unlike round line caps they cannot clip at the canvas edges.
            drawRoundRect(
                color = color.copy(alpha = color.alpha * bar.alpha * activityAlpha),
                topLeft = Offset(x, centerY - barHeight / 2f),
                size = Size(geometry.barWidth, barHeight),
                cornerRadius = CornerRadius(minOf(geometry.barWidth, barHeight) / 2f),
            )
            x += geometry.barWidth + geometry.gap
        }
    }
}
