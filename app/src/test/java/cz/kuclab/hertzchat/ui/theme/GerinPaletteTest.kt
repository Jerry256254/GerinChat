package cz.kuclab.hertzchat.ui.theme

import org.junit.Assert.assertTrue
import org.junit.Test

class GerinPaletteTest {
    private fun assertContrast(minimum: Double, foreground: Long, background: Long) {
        val ratio = contrastRatio(foreground, background)
        assertTrue("contrast $ratio is below $minimum", ratio >= minimum)
    }

    @Test
    fun actionAndFocusColorsMeetNonTextContrast() {
        assertContrast(4.5, GerinPalette.OnPrimary, GerinPalette.Primary)
        assertContrast(3.0, GerinPalette.Primary, GerinPalette.Background)
        assertContrast(3.0, GerinPalette.Outline, GerinPalette.SurfaceHigh)
    }

    @Test
    fun bodyAndSmallAccentTextMeetAAOnEverySurface() {
        val surfaces = listOf(
            GerinPalette.Background,
            GerinPalette.SurfaceLow,
            GerinPalette.SurfaceContainer,
            GerinPalette.SurfaceHigh,
            GerinPalette.SurfaceHighest,
        )
        surfaces.forEach { surface ->
            assertContrast(4.5, GerinPalette.Text, surface)
            assertContrast(4.5, GerinPalette.TextSecondary, surface)
            assertContrast(4.5, GerinPalette.PrimaryText, surface)
        }
    }

    @Test
    fun semanticContainersKeepReadableForegrounds() {
        assertContrast(4.5, GerinPalette.OnPrimaryContainer, GerinPalette.PrimaryContainer)
        assertContrast(4.5, GerinPalette.Error, GerinPalette.Background)
        assertContrast(4.5, GerinPalette.OnErrorContainer, GerinPalette.ErrorContainer)
    }

    @Test
    fun profileTileTextMeetsAAAtBothGradientEnds() {
        listOf(
            GerinPalette.SoulTileStart,
            GerinPalette.SoulTileEnd,
            GerinPalette.MemoryTileStart,
            GerinPalette.MemoryTileEnd,
        ).forEach { background ->
            assertContrast(4.5, GerinPalette.OnProfileTile, background)
        }
    }
}
