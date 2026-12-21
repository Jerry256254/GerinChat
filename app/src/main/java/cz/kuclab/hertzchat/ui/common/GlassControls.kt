package cz.kuclab.hertzchat.ui.common

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzIcons
import cz.kuclab.hertzchat.ui.theme.HertzMotion
import cz.kuclab.hertzchat.ui.theme.HertzShapes
import kotlin.math.roundToInt

/** Custom dark-glass switch: one 48 dp hit area and no Material You track/thumb. */
@Composable
fun GlassSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val press = if (enabled) glassPressAlpha(interaction) else 0f
    val position by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = HertzMotion.containerSpec(),
        label = "glassSwitch",
    )
    val track = if (checked) MaterialTheme.colorScheme.primary else HertzGlass.fillRaised()
    val thumb = if (checked) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        modifier = modifier
            .size(width = HertzDimensions.SwitchWidth, height = HertzDimensions.TouchTarget)
            .semantics { this.contentDescription = contentDescription }
            .toggleable(
                value = checked,
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
            .glassFocusRing(HertzShapes.Pill, interaction),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .size(width = HertzDimensions.SwitchWidth, height = HertzDimensions.SwitchHeight)
                .clip(HertzShapes.Pill)
                .background(track.copy(alpha = if (enabled) track.alpha else 0.38f))
                .glassEdge(HertzShapes.Pill),
        )
        Box(
            modifier = Modifier
                .offset(x = HertzDimensions.SwitchTravel * position)
                .padding(start = HertzDimensions.Grid)
                .size(HertzDimensions.SwitchThumbSize)
                .clip(HertzShapes.Pill)
                .background(thumb.copy(alpha = if (enabled) 1f else 0.38f)),
        )
        if (press > 0f) {
            Box(
                Modifier
                    .size(width = HertzDimensions.SwitchWidth, height = HertzDimensions.SwitchHeight)
                    .background(
                        HertzGlass.contentOnGlass().copy(alpha = 0.08f * press),
                        HertzShapes.Pill,
                    ),
            )
        }
    }
}

/** Custom checkbox used by onboarding, contacts and group member selection. */
@Composable
fun GlassCheckbox(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    contentDescription: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val press = if (enabled && onCheckedChange != null) glassPressAlpha(interaction) else 0f
    val change = onCheckedChange
    Box(
        modifier = modifier
            .size(HertzDimensions.TouchTarget)
            .semantics { this.contentDescription = contentDescription }
            .then(
                if (change != null) {
                    Modifier.toggleable(
                        value = checked,
                        interactionSource = interaction,
                        indication = null,
                        enabled = enabled,
                        role = Role.Checkbox,
                        onValueChange = change,
                    )
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(HertzDimensions.CheckboxVisualSize)
                .clip(HertzShapes.Small)
                .background(
                    if (checked) MaterialTheme.colorScheme.primary else HertzGlass.fill(),
                )
                .glassEdge(HertzShapes.Small, interaction),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Icon(
                    HertzIcons.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(HertzDimensions.IconSizeSmall),
                )
            }
            if (press > 0f) {
                Box(
                    Modifier
                        .matchParentSize()
                        .background(
                            HertzGlass.contentOnGlass().copy(alpha = 0.10f * press),
                            HertzShapes.Small,
                        ),
                )
            }
        }
    }
}

/** Bounded custom slider with a 48 dp touch height and no Material thumb. */
@Composable
fun GlassSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    contentDescription: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    var widthPx by remember { mutableIntStateOf(1) }
    val primary = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceContainerHigh
    val thumb = MaterialTheme.colorScheme.onPrimary
    val density = LocalDensity.current
    val thumbInsetPx = with(density) { HertzDimensions.SliderThumbRadius.toPx() }
    val trackHeightPx = with(density) { HertzDimensions.SliderTrackHeight.toPx() }
    val thumbRadiusPx = with(density) { HertzDimensions.SliderThumbRadius.toPx() }
    val thumbCoreRadiusPx = with(density) { HertzDimensions.SliderThumbCoreRadius.toPx() }
    val fraction = if (valueRange.endInclusive > valueRange.start) {
        ((value - valueRange.start) / (valueRange.endInclusive - valueRange.start)).coerceIn(0f, 1f)
    } else {
        0f
    }

    fun update(x: Float, width: Int) {
        if (!enabled || width <= 0) return
        val inset = thumbInsetPx
        val usable = (width - inset * 2).coerceAtLeast(1f)
        val newFraction = ((x - inset) / usable).coerceIn(0f, 1f)
        onValueChange(valueRange.start + newFraction * (valueRange.endInclusive - valueRange.start))
    }

    val dragState = rememberDraggableState { delta ->
        val inset = thumbInsetPx
        val usable = (widthPx - inset * 2).coerceAtLeast(1f)
        val deltaFraction = delta / usable
        val range = valueRange.endInclusive - valueRange.start
        onValueChange((value + deltaFraction * range).coerceIn(valueRange.start, valueRange.endInclusive))
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(HertzDimensions.TouchTarget)
            .onSizeChanged { widthPx = it.width.coerceAtLeast(1) }
            .semantics { this.contentDescription = contentDescription }
            .pointerInput(valueRange, enabled, widthPx) {
                detectTapGestures { update(it.x, size.width) }
            }
            .draggable(
                state = dragState,
                orientation = Orientation.Horizontal,
                enabled = enabled,
                interactionSource = interaction,
            )
            .glassFocusRing(HertzShapes.Pill, interaction),
    ) {
        val inset = thumbInsetPx
        val usable = (size.width - inset * 2).coerceAtLeast(1f)
        val centerY = size.height / 2f
        val trackHeight = trackHeightPx
        drawRoundRect(
            color = track,
            topLeft = Offset(inset, centerY - trackHeight / 2f),
            size = Size(usable, trackHeight),
            cornerRadius = CornerRadius(trackHeight / 2f),
        )
        drawRoundRect(
            color = primary.copy(alpha = if (enabled) 1f else 0.38f),
            topLeft = Offset(inset, centerY - trackHeight / 2f),
            size = Size(usable * fraction, trackHeight),
            cornerRadius = CornerRadius(trackHeight / 2f),
        )
        drawCircle(
            color = if (enabled) primary else primary.copy(alpha = 0.38f),
            radius = thumbRadiusPx,
            center = Offset(inset + usable * fraction, centerY),
        )
        drawCircle(
            color = thumb,
            radius = thumbCoreRadiusPx,
            center = Offset(inset + usable * fraction, centerY),
        )
    }
}

/** One hairline divider; no platform Material divider tint or inset. */
@Composable
fun GlassDivider(modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(HertzDimensions.Hairline)
            .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)),
    )
}
