package cz.kuclab.hertzchat.ui.assistant.agent

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.network.agent.account.AccountTodoItem
import cz.kuclab.hertzchat.network.agent.account.AccountTodoList
import cz.kuclab.hertzchat.ui.common.AppCard
import cz.kuclab.hertzchat.ui.common.GlassTextButton
import cz.kuclab.hertzchat.ui.common.HertzGlass
import cz.kuclab.hertzchat.ui.theme.HertzDimensions

@Composable
internal fun TodosFeature(
    viewModel: GerinFeaturesViewModel,
    noticeCode: String?,
    onBack: () -> Unit,
) {
    val state by viewModel.accountTodos.collectAsState()
    val yoursTitle = stringResource(R.string.gerin_todos_yours)
    val gerinTitle = stringResource(R.string.gerin_todos_gerin)
    FeaturePage(
        title = stringResource(R.string.gerin_todos_title),
        subtitle = stringResource(R.string.gerin_todos_subtitle),
        onBack = onBack,
        busy = state.busy,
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
            todoListSection(
                keyPrefix = "user",
                title = yoursTitle,
                list = todos.user,
            )
            todoListSection(
                keyPrefix = "agent",
                title = gerinTitle,
                list = todos.agent,
            )
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.todoListSection(
    keyPrefix: String,
    title: String,
    list: AccountTodoList,
) {
    item(key = "$keyPrefix-header") {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = stringResource(R.string.gerin_todos_counts, list.openCount, list.doneCount),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = HertzDimensions.Grid),
        )
    }
    if (list.items.isEmpty()) {
        item(key = "$keyPrefix-empty") {
            FeatureMessage(text = stringResource(R.string.gerin_todos_empty_list), error = false)
        }
    } else {
        items(list.items, key = { item -> "$keyPrefix-${item.id}" }) { item ->
            TodoItemCard(item)
        }
    }
}

@Composable
private fun TodoItemCard(item: AccountTodoItem) {
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = item.text.ifBlank { stringResource(R.string.gerin_todos_untitled) },
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
        )
        Text(
            text = stringResource(if (item.done) R.string.gerin_todos_status_done else R.string.gerin_todos_status_open),
            style = MaterialTheme.typography.labelMedium,
            color = HertzGlass.accentText(),
            modifier = Modifier.padding(top = HertzDimensions.Grid),
        )
        if (!item.due.isNullOrBlank()) {
            Text(
                text = stringResource(R.string.gerin_todos_due, item.due),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = HertzDimensions.Grid),
            )
        }
        if (!item.note.isNullOrBlank()) {
            Text(
                text = item.note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = HertzDimensions.Grid),
            )
        }
    }
}
