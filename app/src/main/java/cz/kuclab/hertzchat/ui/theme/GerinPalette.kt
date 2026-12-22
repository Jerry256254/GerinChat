package cz.kuclab.hertzchat.ui.theme

import kotlin.math.pow

/** Single source for the dark Gerin Chat material. Values are opaque ARGB longs. */
object GerinPalette {
    const val Background: Long = 0xFF0C0C0D
    const val Primary: Long = 0xFFC8282B
    const val PrimaryText: Long = 0xFFF26B6D
    const val OnPrimary: Long = 0xFFFFFFFF
    const val PrimaryContainer: Long = 0xFF3A1315
    const val OnPrimaryContainer: Long = 0xFFFFB4B6

    const val Text: Long = 0xFFF2F2F3
    const val TextSecondary: Long = 0xFFD0D0D4
    const val SurfaceLowest: Long = 0xFF0C0C0D
    const val SurfaceLow: Long = 0xFF121214
    const val SurfaceContainer: Long = 0xFF1A1A1D
    const val SurfaceHigh: Long = 0xFF232327
    const val SurfaceHighest: Long = 0xFF2B2B2F
    const val SurfaceVariant: Long = 0xFF242428
    const val Outline: Long = 0xFF8A8A8F

    const val Error: Long = 0xFFFFB4AB
    const val OnError: Long = 0xFF690005
    const val ErrorContainer: Long = 0xFF93000A
    const val OnErrorContainer: Long = 0xFFFFDAD6
    const val Scrim: Long = 0xFF000000

    /** Requested Gerin profile tiles; kept here with every other color role. */
    const val SoulTileStart: Long = 0xFFC8282B
    const val SoulTileEnd: Long = 0xFF7E111C
    const val MemoryTileStart: Long = 0xFF2468A9
    const val MemoryTileEnd: Long = 0xFF173F8F
    const val OnProfileTile: Long = 0xFFFFFFFF
}

internal fun relativeLuminance(argb: Long): Double {
    fun channel(value: Long): Double {
        val srgb = value.toDouble() / 255.0
        return if (srgb <= 0.04045) srgb / 12.92 else ((srgb + 0.055) / 1.055).pow(2.4)
    }
    val red = channel((argb ushr 16) and 0xFF)
    val green = channel((argb ushr 8) and 0xFF)
    val blue = channel(argb and 0xFF)
    return 0.2126 * red + 0.7152 * green + 0.0722 * blue
}

internal fun contrastRatio(first: Long, second: Long): Double {
    val a = relativeLuminance(first)
    val b = relativeLuminance(second)
    return (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05)
}
