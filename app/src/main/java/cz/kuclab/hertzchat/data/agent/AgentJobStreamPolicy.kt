package cz.kuclab.hertzchat.data.agent

/** Job-stream typing events carry a 25 s lease; expiry fails closed. */
const val AGENT_JOB_TYPING_LEASE_MS = 25_000L

/** True when an event belongs to the currently streamed job; stale jobs are ignored. */
fun shouldApplyJobStreamEvent(streamJobId: String?, eventJobId: String?): Boolean =
    streamJobId != null && (eventJobId == null || eventJobId == streamJobId)

fun GerinAgentState.withJobTyping(typing: Boolean, nowEpochMs: Long): GerinAgentState =
    if (typing) {
        copy(jobTyping = true, jobTypingUntilEpochMs = nowEpochMs + AGENT_JOB_TYPING_LEASE_MS)
    } else {
        copy(jobTyping = false, jobTypingUntilEpochMs = 0L)
    }

/**
 * Typing true is only valid inside its 25 s lease. Expired leases and backwards
 * clocks (remaining longer than a full lease) fail closed to not-typing.
 */
fun GerinAgentState.enforceJobTypingLease(nowEpochMs: Long): GerinAgentState {
    if (!jobTyping) return this
    val remaining = jobTypingUntilEpochMs - nowEpochMs
    return if (remaining in 1L..AGENT_JOB_TYPING_LEASE_MS) {
        this
    } else {
        copy(jobTyping = false, jobTypingUntilEpochMs = 0L)
    }
}

/**
 * Job disappearance alone never clears typing: the main channel keeps its own
 * 30 s done/orphan leases and job-stream typing keeps its 25 s lease. Only the
 * lease enforcement runs here.
 */
fun GerinAgentState.onActiveJobsChanged(hasCurrentJob: Boolean, nowEpochMs: Long): GerinAgentState =
    enforceJobTypingLease(nowEpochMs)

/**
 * Final agent.message, agent.stopped, agent.error, a new current job or link loss
 * clears every ephemeral job-stream value. Agent drafts are partial assistant
 * answer text and are never persisted.
 */
fun GerinAgentState.clearJobStreamState(): GerinAgentState = copy(
    jobStreamJobId = null,
    jobTyping = false,
    jobTypingUntilEpochMs = 0L,
    agentDrafts = emptyList(),
    activityLabel = null,
    activityStep = null,
    activityTools = emptyMap(),
)
