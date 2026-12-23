package cz.kuclab.hertzchat.ui.assistant.agent

import cz.kuclab.hertzchat.network.agent.AgentTool
import cz.kuclab.hertzchat.network.agent.GerinAgentContract
import cz.kuclab.hertzchat.network.agent.features.AgentSpace
import cz.kuclab.hertzchat.ui.theme.HertzIcons
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GerinToolsPickerTest {
    private fun space(id: String = "space-1", name: String = "Aircraft Register") = AgentSpace(
        id = id,
        name = name,
        isPublic = true,
        createdAtEpochMs = 0L,
        updatedAtEpochMs = 0L,
        url = null,
        title = null,
        description = null,
        imageUrl = null,
    )

    @Test
    fun `existing space maps to its real id and name`() {
        assertEquals(
            AgentTool(type = "space", name = "Aircraft Register", id = "space-1"),
            agentSpaceTool(space()),
        )
    }

    @Test
    fun `create actions use the same wire labels as the web`() {
        assertEquals(AgentTool(type = "space", name = "New Space"), newSpaceAgentTool())
        assertEquals(AgentTool(type = "miniapp", name = "New mini-app"), newMiniAppAgentTool())
    }

    @Test
    fun `rows reject duplicates invalid tools and the ninth selection`() {
        val candidate = agentSpaceTool(space())
        assertTrue(agentToolRowEnabled(emptyList(), candidate))
        assertFalse(agentToolRowEnabled(listOf(candidate), candidate))
        assertFalse(agentToolRowEnabled(emptyList(), agentSpaceTool(space(name = "x".repeat(81)))))
        assertFalse(agentToolRowEnabled(emptyList(), agentSpaceTool(space(id = "x".repeat(101)))))
        val eight = (1..GerinAgentContract.MAX_TOOLS).map { AgentTool("office", "Word") }
        assertFalse(agentToolRowEnabled(eight, AgentTool(type = "video", name = "Video")))
    }

    @Test
    fun `office and video candidates stay valid without ids`() {
        assertTrue(agentToolRowEnabled(emptyList(), AgentTool(type = "office", name = "Word")))
        assertTrue(agentToolRowEnabled(emptyList(), AgentTool(type = "video", name = "Video")))
        assertFalse(agentToolRowEnabled(emptyList(), AgentTool(type = "office", name = "Pages")))
    }

    @Test
    fun `popup dismissal returns from subpages before closing root`() {
        assertTrue(agentToolMenuShouldCloseOnDismiss(GerinToolMenuPage.ROOT))
        assertFalse(agentToolMenuShouldCloseOnDismiss(GerinToolMenuPage.SPACES))
        assertFalse(agentToolMenuShouldCloseOnDismiss(GerinToolMenuPage.MINIAPPS))
        assertFalse(agentToolMenuShouldCloseOnDismiss(GerinToolMenuPage.OFFICE))
    }

    @Test
    fun `all new tool icon paths parse`() {
        listOf(
            HertzIcons.Photos,
            HertzIcons.Files,
            HertzIcons.Spaces,
            HertzIcons.MiniApps,
            HertzIcons.Office,
            HertzIcons.Video,
            HertzIcons.Plus,
        ).forEach { assertNotNull(it) }
    }
}
