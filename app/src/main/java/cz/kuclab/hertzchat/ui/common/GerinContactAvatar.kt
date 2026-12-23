package cz.kuclab.hertzchat.ui.common

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzShapes
import dev.chrisbanes.haze.HazeState

/** Gerin's local profile picture and Durry's official activity mascots; no network lookup is needed. */
@Composable
fun GerinContactAvatar(
    modifier: Modifier = Modifier,
    size: Dp = HertzDimensions.AvatarSize,
    contentDescription: String? = null,
    state: GerinMascotState = GerinMascotState.IDLE,
    onClick: (() -> Unit)? = null,
    hazeState: HazeState? = null,
) {
    GlassSurface(
        modifier = modifier.size(size),
        shape = HertzShapes.Pill,
        fill = HertzGlass.fillRaised(),
        showEdge = false,
        shadowElevation = HertzDimensions.NoElevation,
        onClick = onClick,
        hazeState = hazeState,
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
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().clip(HertzShapes.Pill),
        )
    }
}
