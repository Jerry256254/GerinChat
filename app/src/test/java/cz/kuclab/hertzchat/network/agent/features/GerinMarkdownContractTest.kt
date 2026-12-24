package cz.kuclab.hertzchat.network.agent.features

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GerinMarkdownContractTest {
    @Test
    fun `valid gerin-widget fence becomes a card and surrounding markdown stays`() {
        val source = """
            Intro

            ```gerin-widget
            {"version":1,"type":"card","title":"Test","facts":[{"label":"Stav","value":"OK"}]}
            ```

            Outro
        """.trimIndent()
        val content = gerinContentFromMarkdown(source)
        assertNotNull(content)
        assertEquals(3, content!!.blocks.size)
        assertTrue(content.blocks[1] is AgentContentBlock.Widget)
        assertEquals("Test", (content.blocks[1] as AgentContentBlock.Widget).widget.title)
    }

    @Test
    fun `invalid widget json stays an ordinary markdown fence`() {
        val source = "```gerin-widget\n{not json\n```"
        assertNull(gerinContentFromMarkdown(source))
    }

    @Test
    fun `internal markers and incomplete drafts are stripped`() {
        val cleaned = sanitizeGerinDisplayText(
            "Hello [gerin-context]secret[/gerin-context] E_AGENT_FAIL\n```gerin-widget\n{",
        )
        assertEquals("Hello", cleaned.trim())
    }
}
