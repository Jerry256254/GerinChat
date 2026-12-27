package cz.kuclab.hertzchat.ui.common

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.VisualTransformation
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzShapes

/** Glass text field with Material-compatible slots, semantic colors and a 48dp minimum hit area. */
@Composable
fun HertzTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    label: (@Composable () -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    supportingText: (@Composable () -> Unit)? = null,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else 5,
    minLines: Int = 1,
    interactionSource: MutableInteractionSource? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val fieldInteractionSource = interactionSource ?: remember { MutableInteractionSource() }
    val contentColor = HertzGlass.contentOnGlass()
    val secondaryColor = if (isError) scheme.error else scheme.onSurfaceVariant
    val disabledAlpha = if (enabled) 1f else 0.38f
    val fieldHorizontalPadding = if (singleLine) HertzDimensions.GridXXLarge else HertzDimensions.CardPadding

    Column(modifier = modifier) {
        if (label != null) {
            // The label lives outside the clipped glass body. It cannot enter the
            // corner arcs and a labeled single-line field stays one 48dp row tall.
            Box(
                modifier = Modifier.padding(
                    start = HertzDimensions.GridLarge,
                    end = HertzDimensions.GridLarge,
                    bottom = HertzDimensions.Grid,
                ),
            ) {
                FieldTextStyle(
                    MaterialTheme.typography.labelSmall,
                    secondaryColor.copy(alpha = disabledAlpha),
                    label,
                )
            }
        }
        GlassSurface(
            modifier = Modifier.fillMaxWidth(),
            shape = if (singleLine) HertzShapes.Pill else HertzShapes.InputSheet,
            fill = if (isError) scheme.errorContainer.copy(alpha = 0.45f) else HertzGlass.fill(),
            shadowElevation = HertzDimensions.NoElevation,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = HertzDimensions.ControlHeight)
                    .padding(
                        start = fieldHorizontalPadding,
                        end = fieldHorizontalPadding,
                        top = HertzDimensions.GridMedium,
                        bottom = HertzDimensions.GridMedium,
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (leadingIcon != null) {
                    Box(
                        modifier = Modifier
                            .padding(end = HertzDimensions.GridMedium)
                            .size(HertzDimensions.IconSize),
                    ) {
                        FieldTextStyle(
                            MaterialTheme.typography.bodyLarge,
                            secondaryColor.copy(alpha = disabledAlpha),
                            leadingIcon,
                        )
                    }
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    modifier = Modifier.weight(1f),
                    enabled = enabled,
                    readOnly = readOnly,
                    textStyle = textStyle.copy(color = contentColor.copy(alpha = disabledAlpha)),
                    cursorBrush = SolidColor(
                        when {
                            value.isEmpty() -> Color.Transparent
                            isError -> scheme.error
                            else -> contentColor
                        },
                    ),
                    visualTransformation = visualTransformation,
                    keyboardOptions = keyboardOptions,
                    keyboardActions = keyboardActions,
                    singleLine = singleLine,
                    maxLines = maxLines,
                    minLines = minLines,
                    interactionSource = fieldInteractionSource,
                    decorationBox = { innerTextField ->
                        Box(modifier = Modifier.fillMaxWidth()) {
                            if (value.isEmpty() && placeholder != null) {
                                FieldTextStyle(
                                    textStyle,
                                    contentColor.copy(alpha = if (enabled) 0.55f else 0.38f),
                                    placeholder,
                                )
                            }
                            innerTextField()
                        }
                    },
                )
                if (trailingIcon != null) {
                    Box(
                        modifier = Modifier
                            .padding(start = HertzDimensions.GridMedium)
                            .size(HertzDimensions.IconSize),
                    ) {
                        FieldTextStyle(
                            MaterialTheme.typography.bodyLarge,
                            secondaryColor.copy(alpha = disabledAlpha),
                            trailingIcon,
                        )
                    }
                }
            }
        }
        if (supportingText != null) {
            Box(
                modifier = Modifier.padding(
                    start = HertzDimensions.CardPadding,
                    end = HertzDimensions.CardPadding,
                    top = HertzDimensions.Grid,
                ),
            ) {
                FieldTextStyle(
                    MaterialTheme.typography.labelSmall,
                    secondaryColor.copy(alpha = disabledAlpha),
                    supportingText,
                )
            }
        }
    }
}

@Composable
private fun FieldTextStyle(
    style: TextStyle,
    color: androidx.compose.ui.graphics.Color,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalTextStyle provides style,
        LocalContentColor provides color,
        content = content,
    )
}
