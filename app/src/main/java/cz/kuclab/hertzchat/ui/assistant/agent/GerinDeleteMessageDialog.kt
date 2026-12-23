package cz.kuclab.hertzchat.ui.assistant.agent

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.ui.common.GlassPillButton
import cz.kuclab.hertzchat.ui.common.GlassTextButton
import cz.kuclab.hertzchat.ui.common.HertzAlertDialog

/**
 * Reusable glass confirmation for deleting one Gerin agent message.
 *
 * Texts are parameters so the caller owns string resources and locales. The
 * confirm action is destructive; while [deleteInProgress] is true both actions
 * are disabled so a double tap cannot send two DELETE requests. Final local
 * state must come from the server's message.deleted broadcast, not from this
 * dialog inventing a second event.
 */
@Composable
fun GerinDeleteMessageDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    title: String,
    body: String,
    confirmLabel: String = stringResource(R.string.common_delete),
    dismissLabel: String = stringResource(R.string.common_cancel),
    deleteInProgress: Boolean = false,
) {
    HertzAlertDialog(
        onDismissRequest = { if (!deleteInProgress) onDismiss() },
        title = { Text(title) },
        text = { Text(body) },
        dismissButton = {
            GlassTextButton(
                text = dismissLabel,
                onClick = onDismiss,
                enabled = !deleteInProgress,
            )
        },
        confirmButton = {
            GlassPillButton(
                text = confirmLabel,
                onClick = onConfirm,
                enabled = !deleteInProgress,
                destructive = true,
            )
        },
    )
}
