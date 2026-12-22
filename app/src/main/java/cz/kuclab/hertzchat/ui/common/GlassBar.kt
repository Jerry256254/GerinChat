package cz.kuclab.hertzchat.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzIcons
import cz.kuclab.hertzchat.ui.theme.HertzOnScrim
import cz.kuclab.hertzchat.ui.theme.HertzScrim
import cz.kuclab.hertzchat.ui.theme.HertzShapes
import dev.chrisbanes.haze.HazeState

/**
 * The single floating top-bar geometry. Every leading control, title island,
 * trailing action and external-surface variant uses the same 48 dp height,
 * 8 dp gaps and horizontal grid. [leading] is used for the home profile avatar.
 */
@Composable
fun GlassBar(
    title: String,
    hazeState: HazeState?,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    onTitleClick: (() -> Unit)? = null,
    /** Anchored popup content lives inside the title surface so its bounds are the visible bubble. */
    titleMenu: (@Composable BoxScope.() -> Unit)? = null,
    titleContent: (@Composable BoxScope.() -> Unit)? = null,
    /** Optional status dot or count layered over the title without changing bar geometry. */
    titleBadge: (@Composable BoxScope.() -> Unit)? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = HertzDimensions.BarHorizontalPadding)
            .padding(top = HertzDimensions.Grid, bottom = HertzDimensions.BarVerticalPadding),
        horizontalArrangement = Arrangement.spacedBy(HertzDimensions.ControlGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            GlassCircleButton(
                icon = HertzIcons.Back,
                contentDescription = stringResource(R.string.common_back),
                onClick = onBack,
                hazeState = hazeState,
            )
        }
        leading?.invoke()
        GlassSurface(
            shape = HertzShapes.Pill,
            hazeState = hazeState,
            onClick = onTitleClick,
            shadowElevation = HertzDimensions.FloatingElevation,
            modifier = Modifier.weight(1f).height(HertzDimensions.BarHeight),
        ) {
            titleMenu?.invoke(this)
            if (titleContent != null) {
                titleContent()
            } else {
                BarTitle(
                    title = title,
                    color = HertzGlass.contentOnGlass(),
                )
            }
            titleBadge?.invoke(this)
        }
        actions?.invoke(this)
    }
}

/**
 * Chrome for WebView, camera, player, editor and media surfaces. It keeps the
 * exact GlassBar geometry. External pixels use a translucent readable scrim;
 * callers with ordinary Compose image content may additionally supply
 * [hazeState] and set [onScrim] false for real bounded Haze blur.
 */
@Composable
fun ExternalChromeBar(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    backContentDescription: String = stringResource(R.string.common_back),
    backIcon: ImageVector = HertzIcons.Back,
    hazeState: HazeState? = null,
    onScrim: Boolean = true,
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = HertzDimensions.BarHorizontalPadding)
            .padding(top = HertzDimensions.Grid, bottom = HertzDimensions.BarVerticalPadding),
        horizontalArrangement = Arrangement.spacedBy(HertzDimensions.ControlGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            GlassCircleButton(
                icon = backIcon,
                contentDescription = backContentDescription,
                onClick = onBack,
                hazeState = hazeState,
                onScrim = onScrim,
            )
        }
        GlassSurface(
            shape = HertzShapes.Pill,
            fill = if (onScrim) HertzScrim.copy(alpha = 0.62f) else HertzGlass.fill(),
            hazeState = hazeState,
            shadowElevation = HertzDimensions.FloatingElevation,
            modifier = Modifier.weight(1f).height(HertzDimensions.BarHeight),
        ) {
            BarTitle(
                title = title,
                color = if (onScrim) HertzOnScrim else HertzGlass.contentOnGlass(),
            )
        }
        actions?.invoke(this)
    }
}

@Composable
private fun BoxScope.BarTitle(
    title: String,
    color: androidx.compose.ui.graphics.Color,
) {
    Text(
        title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color = color,
        textAlign = TextAlign.Center,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .align(Alignment.Center)
            .fillMaxWidth()
            .padding(horizontal = HertzDimensions.CardPadding),
    )
}
