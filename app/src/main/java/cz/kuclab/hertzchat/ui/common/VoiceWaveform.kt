package cz.kuclab.hertzchat.ui.common

/** A single normalized bar in a voice-message waveform. */
data class VoiceWaveBar(
    val normalizedHeight: Float,
    val alpha: Float,
)

/** Pixel geometry that always fits the available width with discrete bars. */
data class VoiceWaveGeometry(
    val count: Int,
    val barWidth: Float,
    val gap: Float,
    val totalWidth: Float,
)

/**
 * Deterministic, allocation-light waveform geometry shared by the composable and
 * unit tests. It contains no clock, random source or infinite animation phase.
 */
object VoiceWaveform {
    private val pattern = floatArrayOf(
        0.35f, 0.62f, 0.45f, 0.90f, 0.55f, 0.75f,
        0.40f, 0.68f, 0.50f, 0.84f, 0.38f, 0.58f,
    )

    /**
     * Fits bars and at least a 1px gap inside [width]. Round rectangles drawn
     * with this geometry need no out-of-bounds stroke-cap allowance.
     */
    fun geometry(
        width: Float,
        requestedBarWidth: Float,
        requestedGap: Float,
        minimumCount: Int = 5,
        maximumCount: Int = 64,
    ): VoiceWaveGeometry {
        if (
            !width.isFinite() || width <= 0f ||
            !requestedBarWidth.isFinite() || requestedBarWidth <= 0f ||
            !requestedGap.isFinite() || requestedGap < 0f
        ) {
            return VoiceWaveGeometry(0, 0f, 0f, 0f)
        }
        val maxCount = maximumCount.coerceAtLeast(1)
        val minCount = minimumCount.coerceIn(1, maxCount)
        val desiredGap = requestedGap.coerceAtLeast(1f)
        val desiredCount = ((width + desiredGap) / (requestedBarWidth + desiredGap))
            .toInt()
            .coerceIn(minCount, maxCount)
        // Every additional bar needs 1px for itself and 1px for its gap.
        val fitCount = ((width + 1f) / 2f).toInt().coerceAtLeast(1)
        val count = minOf(desiredCount, fitCount, maxCount).coerceAtLeast(1)
        val gap = if (count > 1) {
            minOf(
                desiredGap,
                ((width - count.toFloat()) / (count - 1)).coerceAtLeast(1f),
            )
        } else {
            0f
        }
        val barWidth = minOf(
            requestedBarWidth,
            (width - gap * (count - 1)) / count.toFloat(),
        ).coerceAtLeast(0f)
        return VoiceWaveGeometry(
            count = count,
            barWidth = barWidth,
            gap = gap,
            totalWidth = barWidth * count + gap * (count - 1),
        )
    }

    fun create(level: Float, count: Int): List<VoiceWaveBar> {
        if (count <= 0) return emptyList()
        val normalizedLevel = when {
            level.isNaN() -> 0f
            level == Float.POSITIVE_INFINITY -> 1f
            level == Float.NEGATIVE_INFINITY -> 0f
            else -> level.coerceIn(0f, 1f)
        }
        val amplitude = 0.22f + 0.78f * normalizedLevel
        return List(count) { index ->
            val wave = pattern[index % pattern.size]
            VoiceWaveBar(
                normalizedHeight = ((0.25f + 0.75f * wave) * amplitude).coerceIn(0.08f, 1f),
                alpha = 0.55f + 0.45f * wave,
            )
        }
    }
}
