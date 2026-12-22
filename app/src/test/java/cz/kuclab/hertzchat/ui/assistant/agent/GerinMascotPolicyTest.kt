package cz.kuclab.hertzchat.ui.assistant.agent

import cz.kuclab.hertzchat.ui.common.GerinMascotState
import org.junit.Assert.assertEquals
import org.junit.Test

class GerinMascotPolicyTest {
    @Test
    fun `official activity phases map to their bundled mascots`() {
        assertEquals(
            GerinMascotState.THINKING,
            gerinMascotState(true, true, "thinking", null, false, false),
        )
        assertEquals(
            GerinMascotState.USING_TOOLS,
            gerinMascotState(true, true, "using_tools", null, false, false),
        )
        assertEquals(
            GerinMascotState.DONE,
            gerinMascotState(true, true, "done", null, false, false, donePhaseVisible = true),
        )
        assertEquals(
            GerinMascotState.DONE,
            gerinMascotState(true, true, null, null, false, true),
        )
    }

    @Test
    fun `offline error stopped and waiting always override done`() {
        assertEquals(
            GerinMascotState.IDLE,
            gerinMascotState(false, true, "thinking", null, false, true),
        )
        assertEquals(
            GerinMascotState.IDLE,
            gerinMascotState(true, true, "done", "E_AGENT", false, true),
        )
        assertEquals(
            GerinMascotState.IDLE,
            gerinMascotState(true, true, "done", null, true, true),
        )
        assertEquals(
            GerinMascotState.IDLE,
            gerinMascotState(true, true, "waiting_for_user", null, false, true),
        )
    }

    @Test
    fun `idle is the fallback for no link and unknown phases`() {
        assertEquals(
            GerinMascotState.IDLE,
            gerinMascotState(true, false, "thinking", null, false, false),
        )
        assertEquals(
            GerinMascotState.IDLE,
            gerinMascotState(true, true, "done", null, false, false),
        )
        assertEquals(
            GerinMascotState.IDLE,
            gerinMascotState(true, true, "unknown", null, false, false),
        )
    }
}
