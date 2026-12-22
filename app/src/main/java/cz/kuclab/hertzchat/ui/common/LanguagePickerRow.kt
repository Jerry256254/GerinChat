package cz.kuclab.hertzchat.ui.common


import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Language
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.locale.AppLanguage
import cz.kuclab.hertzchat.locale.LANGUAGE_SYSTEM
import cz.kuclab.hertzchat.locale.SUPPORTED_LANGUAGES

@Composable
private fun AppLanguage.displayName(): String =
    if (code == LANGUAGE_SYSTEM) stringResource(R.string.language_system) else nativeName.orEmpty()

/** Compose may wrap the Activity in a ContextThemeWrapper; unwrap it before recreating. */
private fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Shared between Onboarding and Settings so the language choice behaves the
 * same in both places: persists immediately, then recreates the Activity so
 * every screen re-reads its resources in the new language right away.
 */
@Composable
fun LanguagePickerRow(
    label: String,
    currentCode: String,
    onChange: (String) -> Unit,
    showIcon: Boolean = true,
) {
    var expanded by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val currentLabel = SUPPORTED_LANGUAGES.firstOrNull { it.code == currentCode }?.displayName() ?: currentCode

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(HertzDimensions.GridMedium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            if (showIcon) {
                Icon(
                    Icons.Filled.Language,
                    contentDescription = null,
                    tint = HertzGlass.contentOnGlass().copy(alpha = 0.72f),
                    modifier = Modifier.padding(end = HertzDimensions.GridLarge),
                )
            }
            Text(label, modifier = Modifier.weight(1f), maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        Box(
            contentAlignment = Alignment.CenterEnd,
        ) {
            GlassTextButton(
                text = currentLabel,
                onClick = { expanded = true },
                modifier = Modifier.wrapContentWidth(),
            )
            AppDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                SUPPORTED_LANGUAGES.forEach { language ->
                    GlassMenuItem(
                        text = language.displayName(),
                        onClick = {
                            expanded = false
                            if (language.code != currentCode) {
                                onChange(language.code)
                                context.findActivity()?.recreate()
                            }
                        },
                    )
                }
            }
        }
    }
}
