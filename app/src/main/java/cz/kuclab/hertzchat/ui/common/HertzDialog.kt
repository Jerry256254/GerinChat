package cz.kuclab.hertzchat.ui.common

import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzShapes

/** Keep the activity behind a dialog sharp and at its original brightness. */
@Composable
internal fun ClearDialogWindowEffects() {
    val view = LocalView.current
    DisposableEffect(view) {
        val provider = (view as? DialogWindowProvider) ?: (view.parent as? DialogWindowProvider)
        provider?.window?.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        onDispose { }
    }
}

/**
 * The single alert-dialog layout. Material's AlertDialog no longer owns title,
 * text or action geometry: long locales wrap instead of colliding, and every
 * dialog uses the same compact glass container and bounded internal blur.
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
    properties: DialogProperties = DialogProperties(usePlatformDefaultWidth = false),
) {
    Dialog(onDismissRequest = onDismissRequest, properties = properties) {
        ClearDialogWindowEffects()
        // Enter only: dismissing removes the window immediately so motion never
        // holds the buttons or the back gesture.
        HertzOverlayAppear {
            GlassSurface(
                modifier = modifier
                    .fillMaxWidth()
                    .padding(horizontal = HertzDimensions.ScreenPadding)
                    .widthIn(max = HertzDimensions.DialogMaxWidth),
                shape = HertzShapes.Dialog,
                fill = HertzGlass.dialogFill(),
                shadowElevation = HertzDimensions.FloatingElevation,
                internalBlur = true,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(HertzDimensions.GridXXLarge),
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
                            .padding(top = HertzDimensions.GridXLarge),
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
            containerColor = Color.Transparent,
            contentColor = HertzGlass.contentOnGlass(),
            scrimColor = Color.Transparent,
            dragHandle = null,
        ) {
            ClearDialogWindowEffects()
            GlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = HertzShapes.Dialog,
                fill = HertzGlass.dialogFill(),
                shadowElevation = HertzDimensions.NoElevation,
                internalBlur = true,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .navigationBarsPadding(),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                top = HertzDimensions.GridMedium,
                                bottom = HertzDimensions.RowSpacing,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(
                                    width = HertzDimensions.SheetHandleWidth,
                                    height = HertzDimensions.SheetHandleHeight,
                                )
                                .clip(HertzShapes.Pill)
                                .background(HertzGlass.stroke()),
                        )
                    }
                    content()
                }
            }
        }
    }
}
