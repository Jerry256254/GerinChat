package cz.kuclab.hertzchat.ui.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzMotion
import cz.kuclab.hertzchat.ui.theme.HertzShapes

/** Snackbar in the same glass material as every other floating surface. */
@Composable
fun GlassSnackbarHost(
    hostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    val currentData = hostState.currentSnackbarData
    val lastData = remember { mutableStateOf<SnackbarData?>(null) }
    if (currentData != null && lastData.value !== currentData) lastData.value = currentData
    // Keep the last payload during the exit transition instead of blanking it immediately.
    val data = currentData ?: lastData.value
    AnimatedVisibility(
        visible = currentData != null,
        modifier = modifier,
        enter = fadeIn(animationSpec = HertzMotion.overlayEnterSpec()) +
            scaleIn(animationSpec = HertzMotion.overlayEnterSpec(), initialScale = 0.98f),
        exit = fadeOut(animationSpec = HertzMotion.overlayExitSpec()) +
            scaleOut(animationSpec = HertzMotion.overlayExitSpec(), targetScale = 0.98f),
    ) {
        if (data != null) {
            val actionLabel = data.visuals.actionLabel
            GlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = HertzDimensions.BarHorizontalPadding,
                        vertical = HertzDimensions.BarVerticalPadding,
                    ),
                shape = HertzShapes.InputSheet,
                fill = HertzGlass.fillRaised(),
                shadowElevation = HertzDimensions.FloatingElevation,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = HertzDimensions.CardPadding,
                            top = HertzDimensions.GridMedium,
                            bottom = HertzDimensions.GridMedium,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = data.visuals.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = HertzGlass.contentOnGlass(),
                        modifier = Modifier.weight(1f),
                    )
                    if (!actionLabel.isNullOrBlank()) {
                        GlassTextButton(
                            text = actionLabel,
                            onClick = { data.performAction() },
                        )
                    }
                }
            }
        }
    }
}

/** Bounded determinate progress drawn without layout-width animation. */
@Composable
fun HertzLinearProgressIndicator(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(HertzDimensions.ProgressHeight)
            .clip(HertzShapes.Pill)
            .background(trackColor),
    ) {
        drawRect(
            color = color,
            size = Size(this.size.width * progress.coerceIn(0f, 1f), this.size.height),
        )
    }
}
