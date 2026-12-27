package cz.kuclab.hertzchat.ui.assistant.agent

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.network.agent.account.AccountTodoItem
import cz.kuclab.hertzchat.network.agent.account.AccountTodoList
import cz.kuclab.hertzchat.network.agent.account.AccountTodos
import cz.kuclab.hertzchat.ui.common.GlassSurface
import cz.kuclab.hertzchat.ui.common.GlassTextButton
import cz.kuclab.hertzchat.ui.common.HertzGlass
import cz.kuclab.hertzchat.ui.common.HertzListRow
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzMotion
import cz.kuclab.hertzchat.ui.theme.HertzShapes

internal data class TodoVisibleLists(
    val open: List<AccountTodoItem>,
    val done: List<AccountTodoItem>,
)

internal fun visibleTodoLists(list: AccountTodoList): TodoVisibleLists = TodoVisibleLists(
    open = list.items.filterNot { it.done },
    done = list.items.filter { it.done },
)

@Composable
internal fun TodosFeature(
    viewModel: GerinFeaturesViewModel,
    noticeCode: String?,
    onBack: () -> Unit,
) {
    val state by viewModel.accountTodos.collectAsState()
    var selectedList by rememberSaveable { mutableStateOf("user") }
    var completedExpanded by rememberSaveable { mutableStateOf(false) }
    val yoursLabel = stringResource(R.string.gerin_todos_yours)
    val gerinLabel = stringResource(R.string.gerin_todos_gerin)
    FeaturePage(
        title = stringResource(R.string.gerin_todos_title),
        subtitle = stringResource(R.string.gerin_todos_subtitle),
        onBack = onBack,
        busy = state.busy && state.data == null,
        errorCode = state.errorCode,
        noticeCode = noticeCode,
    ) {
        item(key = "todos-refresh") {
            GlassTextButton(
                text = stringResource(R.string.gerin_todos_refresh),
                onClick = viewModel::refreshActive,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        val todos = state.data
        if (todos == null && !state.busy && state.errorCode == null) {
            item(key = "todos-empty") {
                FeatureMessage(text = stringResource(R.string.gerin_todos_empty), error = false)
            }
        } else if (todos != null) {
            item(key = "todos-switch") {
                TodoListSwitch(
                    selected = selectedList,
                    yoursLabel = yoursLabel,
                    gerinLabel = gerinLabel,
                    onSelect = {
                        selectedList = it
                        completedExpanded = false
                    },
                )
            }
            val list = selectedTodoList(todos, selectedList)
            val visible = visibleTodoLists(list)
            item(key = "todos-counts") {
                Text(
                    text = stringResource(R.string.gerin_todos_counts, list.openCount, list.doneCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (visible.open.isEmpty()) {
                item(key = "todos-open-empty") {
                    FeatureMessage(
                        text = stringResource(
                            if (list.items.isEmpty()) {
                                R.string.gerin_todos_empty_list
                            } else {
                                R.string.gerin_todos_empty_open
                            },
                        ),
                        error = false,
                    )
                }
            } else {
                items(visible.open, key = { item -> "open-${list.id}-${item.id}" }) { item ->
                    HertzListRow { TodoTaskRow(item = item, completed = false) }
                }
            }
            if (visible.done.isNotEmpty()) {
                item(key = "todos-done-toggle") {
                    CompletedToggle(
                        count = visible.done.size,
                        expanded = completedExpanded,
                        onToggle = { completedExpanded = !completedExpanded },
                    )
                }
                if (completedExpanded) {
                    items(visible.done, key = { item -> "done-${list.id}-${item.id}" }) { item ->
                        HertzListRow { TodoTaskRow(item = item, completed = true) }
                    }
                }
            }
        }
    }
}

private fun selectedTodoList(todos: AccountTodos, selected: String): AccountTodoList =
    if (selected == "agent") todos.agent else todos.user

@Composable
private fun TodoListSwitch(
    selected: String,
    yoursLabel: String,
    gerinLabel: String,
    onSelect: (String) -> Unit,
) {
    GlassSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = HertzShapes.Control,
        fill = HertzGlass.fill(),
        shadowElevation = HertzDimensions.NoElevation,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(HertzDimensions.Grid),
            horizontalArrangement = Arrangement.spacedBy(HertzDimensions.Grid),
        ) {
            TodoSwitchSegment(
                label = yoursLabel,
                selected = selected != "agent",
                onClick = { onSelect("user") },
                modifier = Modifier.weight(1f),
            )
            TodoSwitchSegment(
                label = gerinLabel,
                selected = selected == "agent",
                onClick = { onSelect("agent") },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun TodoSwitchSegment(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fill by animateColorAsState(
        targetValue = if (selected) HertzGlass.fillRaised() else HertzGlass.fill().copy(alpha = 0f),
        animationSpec = HertzMotion.microSpec(),
        label = "todoSwitchFill",
    )
    Box(
        modifier = modifier
            .clip(HertzShapes.Control)
            .background(fill)
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = HertzDimensions.GridLarge, vertical = HertzDimensions.GridLarge),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) HertzGlass.contentOnGlass() else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun TodoTaskRow(item: AccountTodoItem, completed: Boolean) {
    GlassSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = HertzShapes.Card,
        fill = HertzGlass.fill(),
        shadowElevation = HertzDimensions.NoElevation,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(HertzDimensions.CardPadding),
            horizontalArrangement = Arrangement.spacedBy(HertzDimensions.GridLarge),
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 6.dp)
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(
                        if (completed) {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                        } else {
                            HertzGlass.accentText()
                        },
                    ),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.text.ifBlank { stringResource(R.string.gerin_todos_untitled) },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = if (completed) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        HertzGlass.contentOnGlass()
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!item.due.isNullOrBlank()) {
                    Text(
                        text = stringResource(R.string.gerin_todos_due, item.due),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = HertzDimensions.Grid),
                    )
                }
                val note = item.note?.trim().orEmpty()
                if (note.isNotEmpty()) {
                    var expanded by rememberSaveable(item.id) { mutableStateOf(false) }
                    var canExpand by remember(item.id, note) { mutableStateOf(false) }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateContentSize(HertzMotion.containerSpec()),
                    ) {
                    Text(
                        text = note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = if (expanded) Int.MAX_VALUE else 2,
                        overflow = TextOverflow.Ellipsis,
                        onTextLayout = { layout ->
                            if (!expanded && layout.hasVisualOverflow) canExpand = true
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = HertzDimensions.Grid),
                    )
                    if (canExpand || expanded) {
                        GlassTextButton(
                            text = stringResource(
                                if (expanded) R.string.gerin_todos_collapse_note else R.string.gerin_todos_expand_note,
                            ),
                            onClick = { expanded = !expanded },
                            modifier = Modifier.padding(top = HertzDimensions.Grid),
                        )
                    }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompletedToggle(
    count: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    GlassSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = HertzShapes.Control,
        fill = HertzGlass.fill(),
        shadowElevation = HertzDimensions.NoElevation,
        onClick = onToggle,
    ) {
        Text(
            text = stringResource(
                if (expanded) R.string.gerin_todos_hide_done else R.string.gerin_todos_show_done,
                count,
            ),
            style = MaterialTheme.typography.labelLarge,
            color = HertzGlass.accentText(),
            modifier = Modifier
                .fillMaxWidth()
                .padding(HertzDimensions.CardPadding),
        )
    }
}
