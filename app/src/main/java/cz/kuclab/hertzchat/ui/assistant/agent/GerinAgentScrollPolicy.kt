package cz.kuclab.hertzchat.ui.assistant.agent

/** Reverse-layout index 0/1 means the newest row is still on screen. */
internal fun agentShouldFollowLatest(firstVisibleItemIndex: Int): Boolean =
    firstVisibleItemIndex <= 1

/** Same threshold as the existing P2P chat screens' shared scroll-down button. */
internal fun agentScrollDownVisible(firstVisibleItemIndex: Int): Boolean =
    firstVisibleItemIndex > 2

private const val AGENT_CHANNEL_TYPING_SESSION = "channel"

/**
 * Keeps one animation identity while a typing session is continuously visible.
 * Job-id and draft updates must not recreate the indicator; hiding it ends the
 * session and a later genuine session receives a fresh identity.
 */
internal fun gerinLiveAnswerKey(jobId: String?): String =
    "agent-live-${jobId ?: AGENT_CHANNEL_TYPING_SESSION}"

internal fun gerinBoundMessageKey(
    messageId: String,
    boundLiveKeys: Map<String, String>,
): String = boundLiveKeys[messageId] ?: messageId

internal fun stableAgentTypingSessionKey(
    visible: Boolean,
    jobId: String?,
    retainedKey: String?,
): String? = if (!visible) {
    null
} else {
    retainedKey ?: jobId ?: AGENT_CHANNEL_TYPING_SESSION
}
