package cz.kuclab.hertzchat.ui.common

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzShapes

/**
 * The permanent Gerin assistant contact's avatar: the optimized mascot
 * drawable (res/drawable-nodpi/gerin_avatar.png) in the same circle treatment
 * as [GlassAvatar], shared by the chat-list row and the contacts row.
 *
 * A plain clipped disc, not a GlassSurface: the row card already draws the
 * glass edge, so no second persistent border nests inside the card.
 */
@Composable
fun GerinContactAvatar(
    modifier: Modifier = Modifier,
    size: Dp = HertzDimensions.AvatarSize,
    contentDescription: String? = null,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(HertzShapes.Pill)
            .background(HertzGlass.fillRaised()),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(R.drawable.gerin_avatar),
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().clip(HertzShapes.Pill),
        )
    }
}
