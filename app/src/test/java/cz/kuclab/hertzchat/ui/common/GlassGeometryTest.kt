package cz.kuclab.hertzchat.ui.common

import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import org.junit.Assert.assertEquals
import org.junit.Test

class GlassGeometryTest {
    @Test
    fun `switch thumb keeps the same grid inset in both positions`() {
        val expectedTravel = HertzDimensions.SwitchWidth -
            HertzDimensions.SwitchThumbSize -
            (HertzDimensions.Grid + HertzDimensions.Grid)
        assertEquals(expectedTravel, HertzDimensions.SwitchTravel)
    }

    @Test
    fun `bar controls and title island share one height`() {
        assertEquals(HertzDimensions.TouchTarget, HertzDimensions.BarHeight)
        assertEquals(HertzDimensions.TouchTarget, HertzDimensions.ControlHeight)
    }
}
