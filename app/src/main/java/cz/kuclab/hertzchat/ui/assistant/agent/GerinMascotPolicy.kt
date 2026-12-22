package cz.kuclab.hertzchat.ui.assistant.agent

import cz.kuclab.hertzchat.ui.common.GerinMascotState

/** Pure activity mapping; idle fallbacks always win over a previous short done state. */
fun gerinMascotState(
    connected: Boolean,
    hasLink: Boolean,
    phase: String?,
    errorCode: String?,
    stopped: Boolean,
    doneMessageVisible: Boolean,
    donePhaseVisible: Boolean = false,
): GerinMascotState = when {
    !connected -> GerinMascotState.IDLE
    stopped || !errorCode.isNullOrBlank() -> GerinMascotState.IDLE
    hasLink && phase == "waiting_for_user" -> GerinMascotState.IDLE
    hasLink && phase == "using_tools" -> GerinMascotState.USING_TOOLS
    hasLink && phase == "thinking" -> GerinMascotState.THINKING
    hasLink && donePhaseVisible -> GerinMascotState.DONE
    doneMessageVisible -> GerinMascotState.DONE
    else -> GerinMascotState.IDLE
}
