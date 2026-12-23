package cz.kuclab.hertzchat.ui.assistant.agent

import cz.kuclab.hertzchat.network.agent.account.AccountAgentDocuments
import cz.kuclab.hertzchat.network.agent.account.AccountAgentProfileUpdate
import cz.kuclab.hertzchat.network.agent.account.AccountHeartbeatUpdate

/** Bounded storage fraction without integer overflow or a NaN before quota loads. */
internal fun storageQuotaFraction(usedBytes: Long, quotaBytes: Long): Float {
    if (usedBytes <= 0L || quotaBytes <= 0L) return 0f
    return (usedBytes.toDouble() / quotaBytes.toDouble())
        .coerceIn(0.0, 1.0)
        .toFloat()
}

/** Returns null instead of erasing profile fields omitted by the server. */
internal fun behaviorProfileUpdate(
    documents: AccountAgentDocuments,
    behavior: String,
): AccountAgentProfileUpdate? {
    val name = documents.name ?: return null
    val instructions = documents.instructions ?: return null
    val heartbeat = documents.heartbeat
    return AccountAgentProfileUpdate(
        name = name,
        instructions = instructions,
        behavior = behavior.trim(),
        heartbeat = AccountHeartbeatUpdate(
            enabled = heartbeat.enabled,
            intervalMinutes = heartbeat.intervalMinutes,
            prompt = heartbeat.prompt,
            conversationId = heartbeat.conversationId,
        ),
    )
}

internal data class UsageResetCountdown(val days: Long, val hours: Long, val minutes: Long)

/** Ceiling to whole minutes keeps a reset less than one minute away visible as 1 min. */
internal fun usageResetCountdown(resetAtEpochMs: Long?, nowEpochMs: Long): UsageResetCountdown? {
    if (resetAtEpochMs == null || resetAtEpochMs <= nowEpochMs) return null
    val remainingMs = resetAtEpochMs - nowEpochMs
    val totalMinutes = remainingMs / 60_000L + if (remainingMs % 60_000L == 0L) 0L else 1L
    return UsageResetCountdown(
        days = totalMinutes / 1_440L,
        hours = (totalMinutes % 1_440L) / 60L,
        minutes = totalMinutes % 60L,
    )
}
