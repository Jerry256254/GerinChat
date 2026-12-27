package cz.kuclab.hertzchat.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzIcons
import cz.kuclab.hertzchat.ui.theme.HertzMotion
import cz.kuclab.hertzchat.ui.theme.HertzShapes

enum class GlassMenuHorizontal { Start, End, Center }
enum class GlassMenuVertical { Auto, Above, Below }

data class GlassMenuPlacement(
    val horizontal: GlassMenuHorizontal = GlassMenuHorizontal.End,
    val vertical: GlassMenuVertical = GlassMenuVertical.Auto,
    val gap: Dp = HertzDimensions.GridMedium,
)

internal class GlassMenuPositionProvider(
    private val placement: GlassMenuPlacement,
    private val marginPx: Int,
    private val gapPx: Int,
    private val onAboveAnchorChange: (Boolean) -> Unit = {},
    private val onPositioned: () -> Unit = {},
) : PopupPositionProvider {
    private var lastAboveAnchor: Boolean? = null

    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val rtl = layoutDirection == LayoutDirection.Rtl
        val minX = marginPx
        val maxX = (windowSize.width - popupContentSize.width - marginPx).coerceAtLeast(minX)
        val desiredX = when (placement.horizontal) {
            GlassMenuHorizontal.Start -> if (rtl) {
                anchorBounds.right - popupContentSize.width
            } else {
                anchorBounds.left
            }
            GlassMenuHorizontal.End -> if (rtl) {
                anchorBounds.left
            } else {
                anchorBounds.right - popupContentSize.width
            }
            GlassMenuHorizontal.Center -> (windowSize.width - popupContentSize.width) / 2
        }
        val x = desiredX.coerceIn(minX, maxX)

        val minY = marginPx
        val maxY = (windowSize.height - popupContentSize.height - marginPx).coerceAtLeast(minY)
        val below = anchorBounds.bottom + gapPx
        val above = anchorBounds.top - popupContentSize.height - gapPx
        val belowFits = below <= maxY
        val aboveFits = above >= minY
        val aboveAnchor = when (placement.vertical) {
            GlassMenuVertical.Above -> aboveFits
            GlassMenuVertical.Below -> !belowFits
            GlassMenuVertical.Auto -> !belowFits && aboveFits
        }
        val desiredY = if (aboveAnchor) above else below
        if (popupContentSize.width > 0 && popupContentSize.height > 0) {
            if (lastAboveAnchor != aboveAnchor) {
                lastAboveAnchor = aboveAnchor
                onAboveAnchorChange(aboveAnchor)
            }
            onPositioned()
        }
        val result = IntOffset(x, desiredY.coerceIn(minY, maxY))
        return result
    }
}

/**
 * The single anchored popup menu. A custom position provider aligns the exact
 * leading/trailing edges with the calling control, or centers the popup on the
 * window, and flips vertically only when space requires it. Bounded internal
 * glass blur never affects the window or activity behind the popup.
 */
@Composable
fun GlassMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    placement: GlassMenuPlacement = GlassMenuPlacement(),
    content: @Composable ColumnScope.() -> Unit,
) {
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val density = LocalDensity.current
    val maxHeight = minOf(
        HertzDimensions.MenuMaxHeight,
        (configuration.screenHeightDp * HertzDimensions.MenuMaxScreenFraction).dp,
    )
    val marginPx = with(density) { HertzDimensions.ScreenPadding.roundToPx() }
    val gapPx = with(density) { placement.gap.roundToPx() }
    var aboveAnchor by remember(placement.vertical) {
        mutableStateOf(placement.vertical == GlassMenuVertical.Above)
    }
    var positionReady by remember(expanded) { mutableStateOf(!expanded) }
    var showPopup by remember { mutableStateOf(expanded) }
    val animation = remember { Animatable(0f) }
    val enterSpec = HertzMotion.overlayEnterSpec<Float>()
    val exitSpec = HertzMotion.overlayExitSpec<Float>()
    val positionProvider = remember(placement, marginPx, gapPx, expanded) {
        GlassMenuPositionProvider(
            placement,
            marginPx,
            gapPx,
            onAboveAnchorChange = { aboveAnchor = it },
            onPositioned = { positionReady = true },
        )
    }
    LaunchedEffect(expanded) {
        if (expanded) {
            showPopup = true
        } else if (showPopup) {
            animation.animateTo(0f, exitSpec)
            showPopup = false
        }
    }
    LaunchedEffect(expanded, positionReady) {
        // Auto placement is known only after the popup has been measured. Start
        // moving only then, so the scale animation uses the actual vertical origin.
        if (expanded && positionReady) {
            animation.animateTo(1f, enterSpec)
        }
    }
    val layoutDirection = LocalLayoutDirection.current
    val pivotX = when (placement.horizontal) {
        GlassMenuHorizontal.End -> if (layoutDirection == LayoutDirection.Ltr) 1f else 0f
        GlassMenuHorizontal.Start -> if (layoutDirection == LayoutDirection.Ltr) 0f else 1f
        GlassMenuHorizontal.Center -> 0.5f
    }
    val pivotY = if (aboveAnchor) 1f else 0f

    if (showPopup) {
        Popup(
            popupPositionProvider = positionProvider,
            onDismissRequest = onDismissRequest,
            properties = PopupProperties(
                focusable = expanded,
                dismissOnBackPress = expanded,
                dismissOnClickOutside = expanded,
                clippingEnabled = true,
            ),
        ) {
            Box(
                modifier = Modifier.graphicsLayer {
                    val fraction = animation.value
                    val scale = 0.96f + 0.04f * fraction
                    alpha = fraction
                    scaleX = scale
                    scaleY = scale
                    transformOrigin = TransformOrigin(pivotX, pivotY)
                },
            ) {
                GlassSurface(
                    modifier = modifier.widthIn(
                        min = HertzDimensions.MenuMinWidth,
                        max = HertzDimensions.MenuMaxWidth,
                    ),
                    shape = HertzShapes.Menu,
                    fill = HertzGlass.menuFill(),
                    shadowElevation = HertzDimensions.FloatingElevation,
                    internalBlur = true,
                ) {
                    Column(
                        modifier = Modifier
                            .width(IntrinsicSize.Max)
                            .heightIn(max = maxHeight)
                            .padding(HertzDimensions.GridMedium),
                    ) {
                        Column(
                            modifier = Modifier
                                .clip(HertzShapes.Control)
                                .verticalScroll(rememberScrollState()),
                        ) {
                            content()
                        }
                    }
                }
            }
        }
    }
}

/**
 * The one menu row in the whole app. Existing menus stay plain text; a host
 * that explicitly needs a richer picker can supply a decorative icon and a
 * secondary line without creating a second menu implementation.
 */
@Composable
fun GlassMenuItem(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    destructive: Boolean = false,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    secondaryText: String? = null,
) {
    val contentColor = HertzGlass.contentOnGlass()
    val color = when {
        !enabled -> contentColor.copy(alpha = 0.38f)
        destructive -> MaterialTheme.colorScheme.error
        else -> contentColor
    }
    val interactionSource = remember { MutableInteractionSource() }
    val press = glassPressAlpha(interactionSource)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = HertzDimensions.MenuItemMinHeight)
            .clip(HertzShapes.Control)
            .background(contentColor.copy(alpha = 0.08f * press), HertzShapes.Control)
            .clickable(interactionSource = interactionSource, indication = null, enabled = enabled, onClick = onClick)
            .padding(
                horizontal = HertzDimensions.MenuHorizontalPadding,
                vertical = HertzDimensions.GridMedium,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier
                    .padding(end = HertzDimensions.GridLarge)
                    .size(HertzDimensions.IconSizeMedium),
            )
        }
        if (icon == null && secondaryText == null) {
            Text(
                text,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = color,
                modifier = Modifier.weight(1f),
            )
        } else {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = color,
                )
                if (secondaryText != null) {
                    Text(
                        text = secondaryText,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        color = color.copy(alpha = 0.68f),
                    )
                }
            }
        }
    }
}

/** Attachment choices open above the attach control and share its leading edge. */
@Composable
fun AttachmentMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    onPickImage: () -> Unit,
    onPickVideo: () -> Unit,
    onPickFile: () -> Unit,
    onTakePhoto: (() -> Unit)? = null,
) {
    GlassMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = Modifier.width(HertzDimensions.MenuMaxWidth),
        placement = GlassMenuPlacement(
            horizontal = GlassMenuHorizontal.Start,
            vertical = GlassMenuVertical.Above,
        ),
    ) {
        val tiles = buildList {
            if (onTakePhoto != null) {
                add(
                    ActionTile(
                        title = stringResource(R.string.common_take_photo),
                        subtitle = stringResource(R.string.common_take_photo_desc),
                        icon = HertzIcons.Camera,
                        onClick = { onDismissRequest(); onTakePhoto() },
                    ),
                )
            }
            add(
                ActionTile(
                    title = stringResource(R.string.common_image),
                    subtitle = stringResource(R.string.common_image_desc),
                    icon = HertzIcons.Photos,
                    onClick = { onDismissRequest(); onPickImage() },
                ),
            )
            add(
                ActionTile(
                    title = stringResource(R.string.common_video),
                    subtitle = stringResource(R.string.common_video_desc),
                    icon = HertzIcons.Video,
                    onClick = { onDismissRequest(); onPickVideo() },
                ),
            )
            add(
                ActionTile(
                    title = stringResource(R.string.common_file),
                    subtitle = stringResource(R.string.common_file_desc),
                    icon = HertzIcons.Files,
                    onClick = { onDismissRequest(); onPickFile() },
                ),
            )
        }
        ActionTileGrid(
            tiles = tiles,
            modifier = Modifier.padding(vertical = HertzDimensions.Grid),
        )
    }
}
