package cz.kuclab.hertzchat.diagnostics

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.ui.common.GlassTextButton
import cz.kuclab.hertzchat.ui.common.HertzAlertDialog
import cz.kuclab.hertzchat.ui.theme.HertzDimensions

/**
 * Shows the previous run's crash, if there was one, as soon as the app comes back up.
 *
 * The trace is the whole point, so it's presented verbatim and copyable rather than
 * summarised - "něco se pokazilo" would throw away the only useful information.
 */
@Composable
fun CrashReportDialog() {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var report by remember { mutableStateOf(CrashReporter.lastCrash(context)) }

    val text = report ?: return

    HertzAlertDialog(
        onDismissRequest = { },
        title = { Text(stringResource(R.string.crash_title)) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = HertzDimensions.CrashReportMaxHeight)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    stringResource(R.string.crash_message),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    lineHeight = 13.sp,
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                )
            }
        },
        confirmButton = {
            GlassTextButton(text = stringResource(R.string.crash_copy), onClick = { clipboard.setText(AnnotatedString(text)) })
        },
        dismissButton = {
            GlassTextButton(text = stringResource(R.string.common_close), onClick = { CrashReporter.clear(context); report = null })
        },
    )
}
