package cz.kuclab.hertzchat.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.foundation.interaction.MutableInteractionSource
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
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    interactionSource: MutableInteractionSource? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val fieldInteractionSource = interactionSource ?: remember { MutableInteractionSource() }
    val contentColor = HertzGlass.contentOnGlass()
    val secondaryColor = if (isError) scheme.error else scheme.onSurfaceVariant
    Column(modifier = modifier) {
        GlassSurface(
            modifier = Modifier.fillMaxWidth(),
            shape = if (singleLine && label == null) HertzShapes.Pill else HertzShapes.InputSheet,
            fill = if (isError) scheme.errorContainer.copy(alpha = 0.45f) else HertzGlass.fill(),
            shadowElevation = HertzDimensions.NoElevation,
            interactionSource = fieldInteractionSource,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (label != null) {
                    Box(modifier = Modifier.padding(start = HertzDimensions.CardPadding, end = HertzDimensions.CardPadding, top = HertzDimensions.GridMedium)) {
                        FieldTextStyle(MaterialTheme.typography.labelSmall, secondaryColor, label)
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = HertzDimensions.ControlHeight)
                        .padding(
                            start = HertzDimensions.CardPadding,
                            end = HertzDimensions.CardPadding,
                            top = if (label != null) HertzDimensions.Grid else HertzDimensions.RowSpacing,
                            bottom = if (label != null) HertzDimensions.RowSpacing else HertzDimensions.RowSpacing,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (leadingIcon != null) {
                        Box(modifier = Modifier.padding(end = HertzDimensions.GridMedium)) {
                            FieldTextStyle(MaterialTheme.typography.bodyLarge, secondaryColor, leadingIcon)
                        }
                    }
                    BasicTextField(
                        value = value,
                        onValueChange = onValueChange,
                        modifier = Modifier.weight(1f),
                        enabled = enabled,
                        readOnly = readOnly,
                        textStyle = textStyle.copy(color = if (enabled) contentColor else contentColor.copy(alpha = 0.38f)),
                        cursorBrush = SolidColor(if (isError) scheme.error else scheme.primary),
                        visualTransformation = visualTransformation,
                        keyboardOptions = keyboardOptions,
                        keyboardActions = keyboardActions,
                        singleLine = singleLine,
                        maxLines = maxLines,
                        minLines = minLines,
                        interactionSource = fieldInteractionSource,
                        decorationBox = { innerTextField ->
                            Box {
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
                        Box(modifier = Modifier.padding(start = HertzDimensions.GridMedium)) {
                            FieldTextStyle(MaterialTheme.typography.bodyLarge, secondaryColor, trailingIcon)
                        }
                    }
                }
            }
        }
        if (supportingText != null) {
            Box(modifier = Modifier.padding(start = HertzDimensions.CardPadding, end = HertzDimensions.CardPadding, top = HertzDimensions.Grid)) {
                FieldTextStyle(MaterialTheme.typography.labelSmall, secondaryColor, supportingText)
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
