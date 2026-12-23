package cz.kuclab.hertzchat.ui.common

import androidx.compose.foundation.Image
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzShapes

/**
 * Gerin's transparent local artwork. Unlike ordinary user avatars it deliberately
 * has no glass disc, clip, edge or Haze underlay, so the mascot floats on the
 * surrounding surface. Click handling and the shared 120 ms press feedback stay.
 */
@Composable
fun GerinContactAvatar(
    modifier: Modifier = Modifier,
    size: Dp = HertzDimensions.AvatarSize,
    contentDescription: String? = null,
    state: GerinMascotState = GerinMascotState.IDLE,
    onClick: (() -> Unit)? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val press = if (onClick != null) glassPressAlpha(interactionSource) else 0f
    val clickable = if (onClick != null) {
        Modifier.glassClickable(interactionSource = interactionSource, onClick = onClick)
    } else {
        Modifier
    }
    Box(
        modifier = modifier.size(size).then(clickable)
            .glassFocusRing(HertzShapes.Pill, interactionSource),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(
                when (state) {
                    GerinMascotState.IDLE -> R.drawable.gerin_avatar
                    GerinMascotState.TYPING -> R.drawable.gerin_avatar_typing
                    GerinMascotState.THINKING -> R.drawable.gerin_mascot_thinking
                    GerinMascotState.USING_TOOLS -> R.drawable.gerin_mascot_using_tools
                    GerinMascotState.DONE -> R.drawable.gerin_mascot_done
                },
            ),
            contentDescription = contentDescription,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize().alpha(1f - 0.12f * press),
        )
    }
}
