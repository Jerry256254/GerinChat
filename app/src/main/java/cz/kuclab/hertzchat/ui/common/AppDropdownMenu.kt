package cz.kuclab.hertzchat.ui.common

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Shared picker wrapper with the same bounded glass and exact anchor alignment. */
@Composable
fun AppDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    placement: GlassMenuPlacement = GlassMenuPlacement(),
    content: @Composable ColumnScope.() -> Unit,
) {
    GlassMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        placement = placement,
        content = content,
    )
}
