package cz.kuclab.hertzchat.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzIcons

/**
 * The circular send button inside the input pill: the same frosted glass as
 * the mic and attach circles (not a blue dot), with the rocket glyph. Same
 * 48dp touch target everywhere, so the three controls line up exactly.
 */
@Composable
fun ChatInputSendButton(
    onClick: () -> Unit,
    contentDescription: String?,
    modifier: Modifier = Modifier,
) {
    GlassCircleButton(
        icon = HertzIcons.Send,
        contentDescription = contentDescription ?: stringResource(R.string.common_send),
        onClick = onClick,
        size = HertzDimensions.TouchTarget,
        modifier = modifier,
    )
}
