package cz.kuclab.hertzchat.ui.assistant.agent

/** Bounded storage fraction without integer overflow or a NaN before quota loads. */
internal fun storageQuotaFraction(usedBytes: Long, quotaBytes: Long): Float {
    if (usedBytes <= 0L || quotaBytes <= 0L) return 0f
    return (usedBytes.toDouble() / quotaBytes.toDouble())
        .coerceIn(0.0, 1.0)
        .toFloat()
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
