package cz.kuclab.hertzchat.network.agent.account

import cz.kuclab.hertzchat.network.agent.GerinHandoverJson
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GerinTodosAndBrowserJsonTest {
    @Test
    fun `todos parser keeps the user list first and the agent list second`() {
        val todos = GerinTodosJson.parseTodos(
            """{"lists":[{"id":"agent","items":[{"id":"a1","text":"agent task","status":"done","note":"n"}]},{"id":"user","items":[{"id":"u1","text":"mine","status":"open","due":"2026-12-28"}]}]}""",
        )
        assertEquals("user", todos.user.id)
        assertEquals("agent", todos.agent.id)
        assertEquals("mine", todos.user.items.single().text)
        assertEquals("2026-12-28", todos.user.items.single().due)
        assertEquals(1, todos.user.openCount)
        assertEquals(1, todos.agent.doneCount)
        assertEquals("n", todos.agent.items.single().note)
    }

    @Test
    fun `empty todo lists stay empty`() {
        val todos = GerinTodosJson.parseTodos("""{"lists":[{"id":"user","items":[]},{"id":"agent","items":[]}]}""")
        assertTrue(todos.user.items.isEmpty())
        assertTrue(todos.agent.items.isEmpty())
    }

    @Test
    fun `message handover fields become a takeover card`() {
        val source = Json.parseToJsonElement(
            """{"handover":true,"handoverReason":"login","handoverUrl":"https://example.test","handoverSession":"main","handoverId":"h1"}""",
        ) as JsonObject
        val handover = GerinHandoverJson.parseFromMessage(source)
        assertNotNull(handover)
        assertEquals("h1", handover!!.id)
        assertEquals("login", handover.reason)
        assertEquals("https://example.test", handover.url)
        assertEquals("main", handover.session)
        assertEquals(handover, GerinHandoverJson.decode(GerinHandoverJson.encode(handover)))
    }

    @Test
    fun `manual handover null means no takeover`() {
        assertNull(GerinHandoverJson.parseHandoverResponse("""{"handover":null}"""))
    }

    @Test
    fun `browser status and tabs parse the documented fields`() {
        val status = GerinBrowserJson.parseStatus(
            """{"active":true,"url":"https://example.test","session":"main","lastUsed":"now","pendingLogin":true,"status":"waiting"}""",
        )
        assertTrue(status.active)
        assertTrue(status.pendingLogin)
        val tabs = GerinBrowserJson.parseTabs("""{"tabs":[{"title":"One","url":"https://a.test"}],"activeIndex":0}""")
        assertEquals(1, tabs.tabs.size)
        assertEquals(0, tabs.activeIndex)
    }
}
