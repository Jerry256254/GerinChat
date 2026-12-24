package cz.kuclab.hertzchat.data.agent

import cz.kuclab.hertzchat.network.agent.AgentProgress

const val AGENT_DONE_LEASE_MS = 30_000L
const val AGENT_ORPHANED_PROGRESS_LEASE_MS = AGENT_DONE_LEASE_MS

private val AGENT_WORK_PHASES = setOf("thinking", "using_tools")

fun isAwaitingFinalAgentMessage(phase: String?): Boolean = phase == "done"

fun isActiveAgentWorkPhase(phase: String?): Boolean = phase in AGENT_WORK_PHASES

/**
 * Records one progress transition. New work rearms terminal suppression; repeated
 * events never extend an existing done or orphaned-job lease.
 */
fun GerinAgentState.withProgress(
    progress: AgentProgress?,
    nowEpochMs: Long,
): GerinAgentState {
    if (isAwaitingFinalAgentMessage(progress?.phase)) {
        if (agentTerminalEventReceived) return this
        if (isAwaitingFinalAgentMessage(this.progress?.phase) && !isDoneLeaseActive(nowEpochMs)) {
            return markAgentTerminalEventReceived()
        }
        val orphanedAt = progressOrphanedAtEpochMs
        if (isActiveAgentWorkPhase(this.progress?.phase) && orphanedAt != null) {
            val orphanAge = nowEpochMs - orphanedAt
            if (orphanAge < 0L || orphanAge > AGENT_ORPHANED_PROGRESS_LEASE_MS) {
                return markAgentTerminalEventReceived()
            }
        }
    }
    val newWork = isActiveAgentWorkPhase(progress?.phase)
    val phaseChanged = progress?.phase != this.progress?.phase
    val doneAt = when {
        !isAwaitingFinalAgentMessage(progress?.phase) -> null
        isAwaitingFinalAgentMessage(this.progress?.phase) -> progressDoneAtEpochMs ?: nowEpochMs
        else -> nowEpochMs
    }
    return copy(
        progress = progress,
        // The server-provided short label wins when present; null means the UI
        // falls back to localized phase strings. Local progress has no label.
        activityLabel = progress?.label,
        progressDoneAtEpochMs = doneAt,
        progressOrphanedAtEpochMs = if (progress == null || phaseChanged) {
            null
        } else {
            progressOrphanedAtEpochMs
        },
        agentTerminalEventReceived = if (newWork) false else agentTerminalEventReceived,
    )
}

/** A final message, stop or error ends typing and suppresses a late done event. */
fun GerinAgentState.markAgentTerminalEventReceived(): GerinAgentState = copy(
    progress = null,
    activityLabel = null,
    progressDoneAtEpochMs = null,
    progressOrphanedAtEpochMs = null,
    agentTerminalEventReceived = true,
)

/** Done is only a short bridge to the final message, never a permanent typing state. */
fun GerinAgentState.isDoneLeaseActive(nowEpochMs: Long): Boolean {
    if (!isAwaitingFinalAgentMessage(progress?.phase)) return false
    val startedAt = progressDoneAtEpochMs ?: return false
    val age = nowEpochMs - startedAt
    return age >= 0L && age <= AGENT_DONE_LEASE_MS
}

fun GerinAgentState.enforceDoneLease(nowEpochMs: Long): GerinAgentState =
    if (isAwaitingFinalAgentMessage(progress?.phase) && !isDoneLeaseActive(nowEpochMs)) {
        markAgentTerminalEventReceived()
    } else {
        this
    }

/**
 * Job disappearance is not terminal: Durry's live fixture removes the job from
 * GET /jobs before done and agent.message arrive. Keep orphaned work visible for
 * one bounded lease so done can replace it without a typing-indicator flicker.
 */
fun GerinAgentState.reconcileAgentProgress(
    hasCurrentJob: Boolean,
    nowEpochMs: Long,
): GerinAgentState {
    if (isAwaitingFinalAgentMessage(progress?.phase)) {
        val reconciled = enforceDoneLease(nowEpochMs)
        return if (hasCurrentJob) reconciled.copy(progressOrphanedAtEpochMs = null) else reconciled
    }
    if (!isActiveAgentWorkPhase(progress?.phase)) {
        return if (hasCurrentJob) copy(progressOrphanedAtEpochMs = null) else this
    }
    if (hasCurrentJob) return copy(progressOrphanedAtEpochMs = null)

    val orphanedAt = progressOrphanedAtEpochMs ?: nowEpochMs
    val age = nowEpochMs - orphanedAt
    return if (age >= 0L && age <= AGENT_ORPHANED_PROGRESS_LEASE_MS) {
        copy(progressOrphanedAtEpochMs = orphanedAt)
    } else {
        markAgentTerminalEventReceived()
    }
}

/**
 * Job presence alone never decides done. After a terminal final, late work
 * phases are ignored unless the event belongs to a different, non-terminated
 * current job. Local send/receipt paths call withProgress directly and can
 * explicitly rearm a genuinely new job.
 */
fun shouldApplyAgentProgress(
    state: GerinAgentState,
    phase: String?,
    rearmWork: Boolean = false,
): Boolean {
    if (isAwaitingFinalAgentMessage(phase) && state.agentTerminalEventReceived) return false
    if (isActiveAgentWorkPhase(phase) && state.agentTerminalEventReceived && !rearmWork) return false
    return true
}

/** A new job always starts at thinking; only an idempotent receipt keeps its current phase. */
fun receiptProgress(current: AgentProgress?, wasCurrent: Boolean): AgentProgress =
    if (wasCurrent) current ?: AgentProgress("thinking") else AgentProgress("thinking")
