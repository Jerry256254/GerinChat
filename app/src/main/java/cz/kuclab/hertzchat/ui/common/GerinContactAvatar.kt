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

/** Local mascot states. Server-driven per-user avatars need a separate API contract. */
enum class GerinMascotState { IDLE, TYPING }

/** The shared Gerin profile picture, with the supplied typing mascot while Gerin works. */
@Composable
fun GerinContactAvatar(
    modifier: Modifier = Modifier,
    size: Dp = HertzDimensions.AvatarSize,
    contentDescription: String? = null,
    state: GerinMascotState = GerinMascotState.IDLE,
    onClick: (() -> Unit)? = null,
) {
    GlassSurface(
        modifier = modifier.size(size),
        shape = HertzShapes.Pill,
        fill = HertzGlass.fillRaised(),
        showEdge = false,
        shadowElevation = HertzDimensions.NoElevation,
        onClick = onClick,
    ) {
        Image(
            painter = painterResource(
                if (state == GerinMascotState.TYPING) {
                    R.drawable.gerin_avatar_typing
                } else {
                    R.drawable.gerin_avatar
                },
            ),
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().clip(HertzShapes.Pill),
        )
    }
}
