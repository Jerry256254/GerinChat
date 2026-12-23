package cz.kuclab.hertzchat.ui.assistant.agent

import cz.kuclab.hertzchat.ui.common.GerinMascotState

private val GERIN_TYPING_PHASES = setOf("thinking", "using_tools")
private val GERIN_ACTIVE_PHASES = GERIN_TYPING_PHASES + "done"

fun isGerinTypingPhase(phase: String?): Boolean = phase in GERIN_TYPING_PHASES

/**
 * Short top-bar activity shares the connection/error guards. `done` is bounded
 * by the repository lease; the typing bubble separately excludes it via
 * [isGerinTypingPhase], so a finishing label never claims the agent is typing.
 */
fun gerinActivePhase(
    connected: Boolean,
    hasLink: Boolean,
    phase: String?,
    errorCode: String?,
    stopped: Boolean,
): String? {
    if (!connected || !hasLink || stopped || !errorCode.isNullOrBlank()) return null
    return phase?.takeIf { it in GERIN_ACTIVE_PHASES }
}

/** Pure activity mapping; idle fallbacks always win over a previous short done state. */
fun gerinMascotState(
    connected: Boolean,
    hasLink: Boolean,
    phase: String?,
    errorCode: String?,
    stopped: Boolean,
    doneMessageVisible: Boolean,
): GerinMascotState = when {
    !connected -> GerinMascotState.IDLE
    stopped || !errorCode.isNullOrBlank() -> GerinMascotState.IDLE
    hasLink && phase == "waiting_for_user" -> GerinMascotState.IDLE
    hasLink && phase == "using_tools" -> GerinMascotState.USING_TOOLS
    hasLink && phase == "thinking" -> GerinMascotState.THINKING
    hasLink && phase == "done" -> GerinMascotState.DONE
    doneMessageVisible -> GerinMascotState.DONE
    else -> GerinMascotState.IDLE
}
