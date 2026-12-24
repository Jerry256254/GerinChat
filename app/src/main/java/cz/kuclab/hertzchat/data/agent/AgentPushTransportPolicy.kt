package cz.kuclab.hertzchat.data.agent

/** A distributor attempt is not a delivery transport; keep ntfy available meanwhile. */
internal fun needsNtfyFallbackDuringPushAttempt(
    enabled: Boolean,
    unifiedPushAttempted: Boolean,
    unifiedPushRegistered: Boolean,
    hasNtfyTopic: Boolean,
): Boolean = enabled && unifiedPushAttempted && !unifiedPushRegistered && !hasNtfyTopic
