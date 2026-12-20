package cz.kuclab.hertzchat.ui.common

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cz.kuclab.hertzchat.ui.theme.HertzShapes

/** Calm text action for dialogs, cards and inline controls. */
@Composable
fun GlassTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    destructive: Boolean = false,
    contentColor: Color? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val resolvedColor = contentColor ?: if (destructive) scheme.error else HertzGlass.accentText()
    val effectiveColor = if (enabled) resolvedColor else resolvedColor.copy(alpha = 0.38f)
    GlassSurface(
        modifier = modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
        shape = HertzShapes.Pill,
        fill = Color.Transparent,
        shadowElevation = 0.dp,
        onClick = onClick,
        enabled = enabled,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = effectiveColor,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.Center).padding(horizontal = 16.dp, vertical = 12.dp),
        )
    }
}

/** Primary, outlined or destructive pill action with the same 120 ms glass press tint. */
@Composable
fun GlassPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    filled: Boolean = true,
    destructive: Boolean = false,
    icon: ImageVector? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val containerColor = when {
        !enabled -> HertzGlass.fill()
        filled && destructive -> scheme.error
        filled -> scheme.primary
        else -> Color.Transparent
    }
    val contentColor = when {
        !enabled -> HertzGlass.contentOnGlass().copy(alpha = 0.38f)
        destructive -> if (filled) scheme.onError else scheme.error
        filled -> scheme.onPrimary
        else -> HertzGlass.accentText()
    }
    GlassSurface(
        modifier = modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
        shape = HertzShapes.Pill,
        fill = containerColor,
        shadowElevation = 0.dp,
        onClick = onClick,
        enabled = enabled,
    ) {
        Row(
            modifier = Modifier.align(Alignment.Center).padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.padding(end = 8.dp).size(20.dp),
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                color = contentColor,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
