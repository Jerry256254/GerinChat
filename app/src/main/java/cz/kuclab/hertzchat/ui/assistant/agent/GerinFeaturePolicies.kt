package cz.kuclab.hertzchat.ui.assistant.agent

/** Bounded storage fraction without integer overflow or a NaN before quota loads. */
internal fun storageQuotaFraction(usedBytes: Long, quotaBytes: Long): Float {
    if (usedBytes <= 0L || quotaBytes <= 0L) return 0f
    return (usedBytes.toDouble() / quotaBytes.toDouble())
        .coerceIn(0.0, 1.0)
        .toFloat()
}
