package cz.kuclab.hertzchat.ui.assistant.agent

import cz.kuclab.hertzchat.ui.common.GerinMascotState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
            gerinMascotState(true, true, "done", null, false, false),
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
            gerinMascotState(true, true, "unknown", null, false, false),
        )
        assertEquals(
            GerinMascotState.IDLE,
            gerinMascotState(true, true, null, null, false, false),
        )
    }

    @Test
    fun `short top bar activity includes done while typing remains a distinct state`() {
        assertEquals("thinking", gerinActivePhase(true, true, "thinking", null, false))
        assertEquals("using_tools", gerinActivePhase(true, true, "using_tools", null, false))
        assertEquals("done", gerinActivePhase(true, true, "done", null, false))
        assertNull(gerinActivePhase(true, true, "waiting_for_user", null, false))
        assertNull(gerinActivePhase(true, true, "unknown", null, false))
        assertNull(gerinActivePhase(true, true, null, null, false))
    }

    @Test
    fun `short activity fails closed for offline error stopped and missing link`() {
        assertNull(gerinActivePhase(false, true, "thinking", null, false))
        assertNull(gerinActivePhase(true, false, "thinking", null, false))
        assertNull(gerinActivePhase(true, true, "thinking", "E_AGENT", false))
        assertNull(gerinActivePhase(true, true, "thinking", null, true))
    }

    @Test
    fun `typing animation runs only for thinking and tools not done`() {
        assertEquals(true, isGerinTypingPhase("thinking"))
        assertEquals(true, isGerinTypingPhase("using_tools"))
        assertEquals(false, isGerinTypingPhase("done"))
        assertEquals(false, isGerinTypingPhase("waiting_for_user"))
        assertEquals(false, isGerinTypingPhase(null))
    }
}
