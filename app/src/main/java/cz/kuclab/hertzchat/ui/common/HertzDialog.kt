package cz.kuclab.hertzchat.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzShapes

/**
 * The single alert-dialog layout. Material's AlertDialog no longer owns title,
 * text or action geometry: long locales wrap instead of colliding, and every
 * dialog uses the same glass container, 24 dp grid and blur window.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HertzAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    properties: DialogProperties = DialogProperties(),
) {
    Dialog(onDismissRequest = onDismissRequest, properties = properties) {
        WindowBlurBehind()
        GlassSurface(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = HertzDimensions.ScreenPadding)
                .widthIn(max = HertzDimensions.DialogMaxWidth),
            shape = HertzShapes.Dialog,
            fill = HertzGlass.dialogFill(),
            shadowElevation = HertzDimensions.FloatingElevation,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(HertzDimensions.DialogPadding),
            ) {
                if (icon != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = HertzDimensions.RowSpacing),
                        contentAlignment = Alignment.Center,
                    ) {
                        icon()
                    }
                }
                if (title != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = HertzDimensions.GridMedium),
                    ) {
                        CompositionLocalProvider(
                            LocalTextStyle provides MaterialTheme.typography.titleLarge,
                            LocalContentColor provides HertzGlass.contentOnGlass(),
                        ) {
                            title()
                        }
                    }
                }
                if (text != null) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        CompositionLocalProvider(
                            LocalTextStyle provides MaterialTheme.typography.bodyMedium,
                            LocalContentColor provides HertzGlass.contentOnGlass(),
                        ) {
                            text()
                        }
                    }
                }
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = HertzDimensions.DialogPadding),
                    maxItemsInEachRow = 2,
                    horizontalArrangement = Arrangement.spacedBy(
                        HertzDimensions.ControlGap,
                        Alignment.End,
                    ),
                    verticalArrangement = Arrangement.spacedBy(HertzDimensions.GridMedium),
                ) {
                    dismissButton?.invoke()
                    confirmButton()
                }
            }
        }
    }
}

/** The single modal-bottom-sheet wrapper with the same glass material as dialogs. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HertzModalBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    content: @Composable ColumnScope.() -> Unit,
) {
    GlassDialogTheme {
        ModalBottomSheet(
            onDismissRequest = onDismissRequest,
            modifier = modifier,
            sheetState = sheetState,
            shape = HertzShapes.Dialog,
            containerColor = HertzGlass.dialogFill(),
            contentColor = HertzGlass.contentOnGlass(),
            scrimColor = Color.Transparent,
            dragHandle = {
                Box(
                    modifier = Modifier
                        .padding(
                            top = HertzDimensions.GridMedium,
                            bottom = HertzDimensions.RowSpacing,
                        )
                        .size(
                            width = HertzDimensions.SheetHandleWidth,
                            height = HertzDimensions.SheetHandleHeight,
                        )
                        .clip(HertzShapes.Pill)
                        .background(HertzGlass.stroke()),
                )
            },
        ) {
            WindowBlurBehind()
            content()
        }
    }
}
