package cz.kuclab.hertzchat.ui.common

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.DialogProperties
import cz.kuclab.hertzchat.ui.theme.HertzShapes

/**
 * The single alert-dialog wrapper for the app. It owns the glass theme, shape,
 * content colors and window blur so callers only supply their content.
 * [WindowBlurBehind] is called exactly once from inside the dialog window.
 */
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
    GlassDialogTheme {
        AlertDialog(
            onDismissRequest = onDismissRequest,
            confirmButton = {
                // This slot is always composed inside the dialog window. Calling
                // it here once covers every title/text/icon combination without
                // accidentally applying blur to the activity window instead.
                WindowBlurBehind()
                confirmButton()
            },
            modifier = modifier,
            dismissButton = dismissButton,
            icon = icon,
            title = title,
            text = text,
            shape = HertzShapes.Dialog,
            containerColor = HertzGlass.dialogFill(),
            iconContentColor = HertzGlass.contentOnGlass(),
            titleContentColor = HertzGlass.contentOnGlass(),
            textContentColor = HertzGlass.contentOnGlass(),
            properties = properties,
        )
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
        ) {
            WindowBlurBehind()
            content()
        }
    }
}
