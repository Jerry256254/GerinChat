package cz.kuclab.hertzchat.ui.common

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzShapes

/**
 * Small compact pill shared by attachments, tool chips and Space chips.
 * Width follows the label so several pills can sit on one row.
 */
@Composable
fun HertzCompactPill(
    text: String,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    leading: (@Composable () -> Unit)? = null,
    trailingIcon: ImageVector? = null,
    trailingDescription: String? = null,
    onTrailingClick: (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    fill: Color = HertzGlass.fill(),
    contentColor: Color = HertzGlass.contentOnGlass(),
    enabled: Boolean = true,
) {
    GlassSurface(
        modifier = modifier
            .wrapContentWidth()
            .widthIn(max = HertzDimensions.CompactPillMaxWidth)
            .heightIn(min = HertzDimensions.CompactPillHeight),
        shape = HertzShapes.Pill,
        fill = fill,
        shadowElevation = HertzDimensions.NoElevation,
        onClick = onClick,
        onLongClick = onLongClick,
        enabled = enabled,
    ) {
        Row(
            modifier = Modifier.padding(
                start = HertzDimensions.GridMedium,
                end = if (trailingIcon != null) HertzDimensions.Grid else HertzDimensions.GridMedium,
                top = HertzDimensions.Grid,
                bottom = HertzDimensions.Grid,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(HertzDimensions.Grid),
        ) {
            when {
                leading != null -> leading()
                leadingIcon != null -> Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(HertzDimensions.CompactPillIcon),
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (trailingIcon != null) {
                val trailingInteraction = remember { MutableInteractionSource() }
                val trailingModifier = Modifier.size(HertzDimensions.CompactPillHeight)
                Box(
                    modifier = if (onTrailingClick != null) {
                        trailingModifier.glassClickable(
                            interactionSource = trailingInteraction,
                            onClick = onTrailingClick,
                        )
                    } else {
                        trailingModifier
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = trailingIcon,
                        contentDescription = trailingDescription,
                        tint = contentColor,
                        modifier = Modifier.size(HertzDimensions.CompactPillIcon),
                    )
                }
            }
        }
    }
}
