package cz.kuclab.hertzchat.ui.assistant.agent

import cz.kuclab.hertzchat.network.agent.GerinAgentContract
import cz.kuclab.hertzchat.ui.common.GerinMascotState

private val GERIN_TYPING_PHASES = setOf("thinking", "using_tools", "done")
private val GERIN_ACTIVE_PHASES = GERIN_TYPING_PHASES

/**
 * Done remains typing during the repository's bounded final-message lease. This
 * bridges the server interval between job removal, done and agent.message without
 * making the indicator permanent; final, stop and error clear it immediately.
 */
fun isGerinTypingPhase(phase: String?): Boolean = phase in GERIN_TYPING_PHASES

/** Short top-bar activity shares the connection/error guards and the same live phases. */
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

/**
 * The server-provided short activity label (agent.progress label) wins when
 * present during a live phase; otherwise null tells the UI to use its safe
 * localized phase fallback. Nothing is fabricated when the server sends none.
 */
fun gerinActivityLabel(serverLabel: String?, phase: String?): String? {
    if (phase !in GERIN_TYPING_PHASES) return null
    return serverLabel
        ?.takeIf { it.isNotBlank() && it.length <= GerinAgentContract.MAX_PROGRESS_LABEL_CHARS }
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
