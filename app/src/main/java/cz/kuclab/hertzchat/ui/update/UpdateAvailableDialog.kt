package cz.kuclab.hertzchat.ui.update

import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.ui.common.AtomSpinner
import cz.kuclab.hertzchat.ui.common.GlassTextButton
import cz.kuclab.hertzchat.ui.common.HertzAlertDialog
import cz.kuclab.hertzchat.ui.common.HertzLinearProgressIndicator
import cz.kuclab.hertzchat.ui.settings.UpdateCheckState
import cz.kuclab.hertzchat.update.UpdateInfo

/**
 * The cold-start nudge: a newer release exists, and new releases carry security
 * fixes - so the user hears about it without having to open settings. Updates
 * in place through the same installer the settings screen uses.
 */
@Composable
fun UpdateAvailableDialog(
    info: UpdateInfo,
    updateState: UpdateCheckState,
    onUpdate: () -> Unit,
    onOpenReleasePage: () -> Unit,
    onOpenInstallSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    HertzAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.update_title, info.latestVersion)) },
        text = {
            Column {
                Text(stringResource(R.string.update_message))
                when (updateState) {
                    is UpdateCheckState.Downloading -> {
                        if (updateState.progress < 0f) {
                            // Size unknown yet - indeterminate mark, not a bar stuck at 0 %.
                            AtomSpinner(
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = HertzDimensions.GridLarge),
                            )
                        } else {
                            HertzLinearProgressIndicator(
                                progress = updateState.progress,
                                modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridLarge),
                            )
                        }
                        Text(
                            stringResource(R.string.update_downloading, updateState.version),
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(top = HertzDimensions.GridMedium),
                        )
                    }
                    is UpdateCheckState.InstallBlocked -> {
                        Text(
                            stringResource(R.string.update_install_blocked),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(top = HertzDimensions.GridMedium),
                        )
                    }
                    is UpdateCheckState.Error -> {
                        Text(
                            updateState.message,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(top = HertzDimensions.GridMedium),
                        )
                    }
                    else -> Unit
                }
            }
        },
        confirmButton = {
            when (updateState) {
                is UpdateCheckState.Downloading -> Unit
                is UpdateCheckState.InstallBlocked -> {
                    GlassTextButton(text = stringResource(R.string.settings_open_install_settings), onClick = onOpenInstallSettings)
                }
                else -> {
                    if (info.apkUrl != null) {
                        GlassTextButton(text = stringResource(R.string.update_now), onClick = onUpdate)
                    } else {
                        GlassTextButton(text = stringResource(R.string.update_open_github), onClick = onOpenReleasePage)
                    }
                }
            }
        },
        dismissButton = {
            if (updateState !is UpdateCheckState.Downloading) {
                GlassTextButton(text = stringResource(R.string.update_later), onClick = onDismiss)
            }
        },
    )
}
