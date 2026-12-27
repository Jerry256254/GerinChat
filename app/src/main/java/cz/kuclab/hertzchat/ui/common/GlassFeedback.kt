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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzMotion
import cz.kuclab.hertzchat.ui.theme.HertzShapes
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

/** Every in-app toast, snackbar, and transient banner stays up this long, then leaves on its own. */
internal const val NOTICE_VISIBLE_MS = 3_000L

/**
 * Download results raised while the fullscreen media viewer owns a separate
 * window. The activity host is covered by that window, so the viewer mirrors
 * these messages into its own bounded glass host. No replay: a stale result
 * must never appear when a later viewer opens.
 */
internal object MediaViewerNoticeBus {
    private val _notices = MutableSharedFlow<String>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val notices: SharedFlow<String> = _notices

    fun post(message: String) {
        _notices.tryEmit(message)
    }
}

/** Snackbar in the same glass material as every other floating surface. */
@Composable
fun GlassSnackbarHost(
    hostState: SnackbarHostState,
    modifier: Modifier = Modifier,
    hazeState: HazeState? = null,
    internalBlur: Boolean = false,
) {
    val currentData = hostState.currentSnackbarData
    val lastData = remember { mutableStateOf<SnackbarData?>(null) }
    if (currentData != null && lastData.value !== currentData) lastData.value = currentData
    // This host draws the current snackbar itself, so it also owns the timeout.
    // Each notice stays for three seconds and then dismisses itself.
    LaunchedEffect(currentData) {
        val data = currentData ?: return@LaunchedEffect
        delay(NOTICE_VISIBLE_MS)
        if (hostState.currentSnackbarData === data) data.dismiss()
    }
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
            // A separate dialog/WebView window cannot use the activity HazeState.
            // Keying the surface gives its bounded PixelCopy blur a fresh capture
            // for each notice instead of reusing the previous message's frame.
            key(data.visuals.message) {
                GlassSurface(
                    modifier = Modifier
                        .padding(
                            horizontal = HertzDimensions.BarHorizontalPadding,
                            vertical = HertzDimensions.GridMedium,
                        )
                        .widthIn(max = HertzDimensions.DialogMaxWidth),
                    shape = HertzShapes.InputSheet,
                    fill = HertzGlass.fillRaised(),
                    shadowElevation = HertzDimensions.FloatingElevation,
                    hazeState = hazeState,
                    internalBlur = internalBlur,
                ) {
                    Row(
                        modifier = Modifier
                            .widthIn(max = HertzDimensions.DialogMaxWidth)
                            .padding(
                                horizontal = HertzDimensions.CardPadding,
                                vertical = HertzDimensions.GridMedium,
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = data.visuals.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = HertzGlass.contentOnGlass(),
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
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
