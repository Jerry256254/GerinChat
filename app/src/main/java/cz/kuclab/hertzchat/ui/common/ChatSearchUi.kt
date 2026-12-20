package cz.kuclab.hertzchat.ui.common

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.dp
import cz.kuclab.hertzchat.ui.theme.HertzIcons
import cz.kuclab.hertzchat.ui.theme.HertzShapes

/** In-chat find bar: query field plus match counter with up/down navigation. */
@Composable
fun ChatSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    matchIndex: Int,
    matchCount: Int,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    hazeState: dev.chrisbanes.haze.HazeState? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focusRequester = remember { FocusRequester() }
    GlassSurface(
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        shape = HertzShapes.Pill,
        hazeState = hazeState,
        onClick = { focusRequester.requestFocus() },
        interactionSource = interactionSource,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlassCircleButton(
                icon = HertzIcons.Close,
                contentDescription = "Zavřít hledání",
                onClick = onClose,
            )
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier.weight(1f).focusRequester(focusRequester),
                singleLine = true,
                textStyle = LocalTextStyle.current.copy(color = HertzGlass.contentOnGlass()),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                interactionSource = interactionSource,
                decorationBox = { inner ->
                    if (query.isEmpty()) Text("Hledat v konverzaci…", color = HertzGlass.contentOnGlass().copy(alpha = 0.55f))
                    inner()
                },
            )
            if (matchCount > 0) {
                Text(
                    "${matchIndex + 1}/${matchCount}",
                    style = MaterialTheme.typography.labelMedium,
                    color = HertzGlass.contentOnGlass().copy(alpha = 0.7f),
                )
            }
            GlassCircleButton(
                icon = HertzIcons.ScrollUp,
                contentDescription = "Předchozí výskyt",
                onClick = onPrev,
                enabled = matchCount > 0,
            )
            GlassCircleButton(
                icon = HertzIcons.ScrollDown,
                contentDescription = "Další výskyt",
                onClick = onNext,
                enabled = matchCount > 0,
            )
        }
    }
}

/** Highlights every case-insensitive occurrence of [query] in [text] with the primary container. */
@Composable
fun highlightQuery(text: String, query: String): AnnotatedString {
    if (query.isBlank()) return AnnotatedString(text)
    val highlight = SpanStyle(
        background = MaterialTheme.colorScheme.primaryContainer,
        color = MaterialTheme.colorScheme.onPrimaryContainer,
    )
    return buildAnnotatedString {
        append(text)
        var from = 0
        while (true) {
            val found = text.indexOf(query, from, ignoreCase = true)
            if (found == -1) break
            addStyle(highlight, found, found + query.length)
            from = found + query.length.coerceAtLeast(1)
        }
    }
}
