package cz.kuclab.hertzchat.ui.assistant.agent

import cz.kuclab.hertzchat.network.agent.account.AccountTodoItem
import cz.kuclab.hertzchat.network.agent.account.AccountTodoList
import org.junit.Assert.assertEquals
import org.junit.Test

class GerinTodosVisibilityTest {
    @Test
    fun `default lists keep unfinished tasks separate from completed ones`() {
        val list = AccountTodoList(
            id = "user",
            items = listOf(
                AccountTodoItem(id = "1", text = "open", status = "open"),
                AccountTodoItem(id = "2", text = "done", status = "done"),
                AccountTodoItem(id = "3", text = "also open", status = "open"),
            ),
        )
        val visible = visibleTodoLists(list)
        assertEquals(listOf("1", "3"), visible.open.map { it.id })
        assertEquals(listOf("2"), visible.done.map { it.id })
    }
}
