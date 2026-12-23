package cz.kuclab.hertzchat.data.agent

import cz.kuclab.hertzchat.network.agent.AgentProgress

const val AGENT_DONE_LEASE_MS = 30_000L

fun isAwaitingFinalAgentMessage(phase: String?): Boolean = phase == "done"

/** Records one done transition; repeated done events never extend its lease. */
fun GerinAgentState.withProgress(
    progress: AgentProgress?,
    nowEpochMs: Long,
): GerinAgentState {
    val doneAt = when {
        !isAwaitingFinalAgentMessage(progress?.phase) -> null
        isAwaitingFinalAgentMessage(this.progress?.phase) -> progressDoneAtEpochMs ?: nowEpochMs
        else -> nowEpochMs
    }
    return copy(progress = progress, progressDoneAtEpochMs = doneAt)
}

/** Done is only a short bridge to the final message, never a permanent typing state. */
fun GerinAgentState.isDoneLeaseActive(nowEpochMs: Long): Boolean {
    if (!isAwaitingFinalAgentMessage(progress?.phase)) return false
    val startedAt = progressDoneAtEpochMs ?: return false
    val age = nowEpochMs - startedAt
    return age >= 0L && age <= AGENT_DONE_LEASE_MS
}

fun GerinAgentState.enforceDoneLease(nowEpochMs: Long): GerinAgentState =
    if (isAwaitingFinalAgentMessage(progress?.phase) && !isDoneLeaseActive(nowEpochMs)) {
        withProgress(null, nowEpochMs)
    } else {
        this
    }

/** A late done without a current job must not recreate typing after the final message. */
fun shouldApplyAgentProgress(phase: String?, hasCurrentJob: Boolean): Boolean =
    !isAwaitingFinalAgentMessage(phase) || hasCurrentJob

/** A new job always starts at thinking; only an idempotent receipt keeps its current phase. */
fun receiptProgress(current: AgentProgress?, wasCurrent: Boolean): AgentProgress =
    if (wasCurrent) current ?: AgentProgress("thinking") else AgentProgress("thinking")
