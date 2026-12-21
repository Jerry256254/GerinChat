package cz.kuclab.hertzchat.ui.common

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.dp
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzIcons
import cz.kuclab.hertzchat.ui.theme.HertzShapes

/** In-chat find bar. Navigation wraps to a second row instead of crushing the query. */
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
        modifier = modifier
            .fillMaxWidth()
            .padding(
                horizontal = HertzDimensions.BarHorizontalPadding,
                vertical = HertzDimensions.Grid,
            ),
        shape = if (matchCount > 0) HertzShapes.InputSheet else HertzShapes.Pill,
        hazeState = hazeState,
        onClick = { focusRequester.requestFocus() },
        interactionSource = interactionSource,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = HertzDimensions.Grid, vertical = HertzDimensions.Grid),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(HertzDimensions.Grid),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassCircleButton(
                    icon = HertzIcons.Close,
                    contentDescription = stringResource(R.string.chat_search_close),
                    onClick = onClose,
                )
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(focusRequester)
                        .padding(horizontal = HertzDimensions.GridMedium),
                    singleLine = true,
                    textStyle = LocalTextStyle.current.copy(color = HertzGlass.contentOnGlass()),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    interactionSource = interactionSource,
                    decorationBox = { inner ->
                        if (query.isEmpty()) {
                            Text(
                                stringResource(R.string.chat_search_placeholder),
                                color = HertzGlass.contentOnGlass().copy(alpha = 0.55f),
                                maxLines = 1,
                            )
                        }
                        inner()
                    },
                )
                if (matchCount > 0) {
                    Text(
                        "${matchIndex + 1}/$matchCount",
                        style = MaterialTheme.typography.labelMedium,
                        color = HertzGlass.contentOnGlass().copy(alpha = 0.7f),
                    )
                }
            }
            if (matchCount > 0) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(
                        HertzDimensions.ControlGap,
                        Alignment.End,
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassCircleButton(
                        icon = HertzIcons.ScrollUp,
                        contentDescription = stringResource(R.string.chat_search_previous),
                        onClick = onPrev,
                    )
                    GlassCircleButton(
                        icon = HertzIcons.ScrollDown,
                        contentDescription = stringResource(R.string.chat_search_next),
                        onClick = onNext,
                    )
                }
            }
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
