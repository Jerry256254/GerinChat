package cz.kuclab.hertzchat.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzShapes

/** One choice in an attachment or tool grid. Every tile uses the same size. */
data class ActionTile(
    val title: String,
    val icon: ImageVector,
    val onClick: () -> Unit,
    val subtitle: String? = null,
    val enabled: Boolean = true,
)

/**
 * Two-column grid shared by ordinary chat, group chat, and the Gerin attach menu.
 * Tiles keep one width and height. A leftover tile stays that size and sits in
 * the center of the last row.
 */
@Composable
fun ActionTileGrid(
    tiles: List<ActionTile>,
    modifier: Modifier = Modifier,
) {
    val columns = HertzDimensions.ActionTileColumns
    val gap = HertzDimensions.GridMedium
    val gridWidth = HertzDimensions.MenuMaxWidth - HertzDimensions.GridMedium * 2
    BoxWithConstraints(modifier = modifier.width(gridWidth)) {
        val tileWidth = (maxWidth - gap) / columns
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(gap),
        ) {
            tiles.chunked(columns).forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (row.size == 1) {
                        Arrangement.Center
                    } else {
                        Arrangement.spacedBy(gap)
                    },
                ) {
                    row.forEach { tile ->
                        ActionTileView(
                            tile = tile,
                            modifier = Modifier
                                .width(tileWidth)
                                .height(HertzDimensions.ActionTileHeight),
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ActionTileView(
    tile: ActionTile,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val content = HertzGlass.contentOnGlass()
    val enabled = tile.enabled
    Column(
        modifier = modifier
            .clip(HertzShapes.Control)
            .background(content.copy(alpha = if (enabled) 0.08f else 0.04f), HertzShapes.Control)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = tile.onClick,
            )
            .padding(HertzDimensions.GridLarge),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(HertzDimensions.ControlVisualSize)
                .clip(HertzShapes.Control)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f), HertzShapes.Control),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = tile.icon,
                contentDescription = null,
                tint = if (enabled) HertzGlass.accentText() else content.copy(alpha = 0.38f),
                modifier = Modifier.size(HertzDimensions.IconSize),
            )
        }
        Text(
            text = tile.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (enabled) content else content.copy(alpha = 0.38f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = HertzDimensions.GridMedium),
        )
        Text(
            text = tile.subtitle.orEmpty(),
            style = MaterialTheme.typography.labelSmall,
            color = content.copy(alpha = if (enabled) 0.68f else 0.38f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = HertzDimensions.Grid),
        )
    }
}
