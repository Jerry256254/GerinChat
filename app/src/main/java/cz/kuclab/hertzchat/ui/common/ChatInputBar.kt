package cz.kuclab.hertzchat.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzIcons
import dev.chrisbanes.haze.HazeState

/**
 * The circular send button inside the input pill: the same frosted glass as
 * the mic and attach circles (not a blue dot), with the rocket glyph. The same
 * 48dp touch target and 40dp visual disc keep all three composer controls aligned.
 */
@Composable
fun ChatInputSendButton(
    onClick: () -> Unit,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    GlassCircleButton(
        icon = HertzIcons.Send,
        contentDescription = contentDescription ?: stringResource(R.string.common_send),
        onClick = onClick,
        size = HertzDimensions.TouchTarget,
        visualSize = HertzDimensions.ComposerControlVisualSize,
        iconSize = HertzDimensions.ComposerIconSize,
        iconOffset = HertzDimensions.ComposerSendIconOffset,
        showFocusRing = false,
        modifier = modifier,
        enabled = enabled,
    )
}

/** Shared attachment action used by every ThreadInputBar host. */
@Composable
fun ChatInputAttachButton(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    hazeState: HazeState? = null,
) {
    GlassCircleButton(
        icon = HertzIcons.Attach,
        contentDescription = contentDescription,
        onClick = onClick,
        size = HertzDimensions.TouchTarget,
        visualSize = HertzDimensions.ComposerControlVisualSize,
        iconSize = HertzDimensions.ComposerIconSize,
        iconOffset = HertzDimensions.ComposerAttachIconOffset,
        showFocusRing = false,
        hazeState = hazeState,
        modifier = modifier,
        enabled = enabled,
    )
}
