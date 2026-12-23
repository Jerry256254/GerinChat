package cz.kuclab.hertzchat.ui.common

import androidx.compose.ui.unit.dp
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ComposerGeometryTest {
    @Test
    fun `scroll down and send share the same center after icons move outward`() {
        val sendCenter = composerSideIconCenterFromEdge(HertzDimensions.ComposerRowHorizontalPadding)
        val scrollCenter = composerScrollDownEndPadding() + HertzDimensions.TouchTarget / 2
        assertEquals(sendCenter, scrollCenter)
    }

    @Test
    fun `side icons move four dp outward`() {
        val oldCenter = composerSideIconCenterFromEdge(HertzDimensions.GridMedium)
        val newCenter = composerSideIconCenterFromEdge(HertzDimensions.ComposerRowHorizontalPadding)
        assertEquals(HertzDimensions.Grid, oldCenter - newCenter)
    }

    @Test
    fun `outer and inner padding compensation keeps text position unchanged`() {
        val oldRowPlusInnerGap = HertzDimensions.GridMedium + HertzDimensions.GridMedium
        val newRowPlusInnerGap = HertzDimensions.Grid + HertzDimensions.GridLarge
        assertEquals(oldRowPlusInnerGap, newRowPlusInnerGap)
    }

    @Test
    fun `optical corrections stay bounded and never change the touch target`() {
        assertEquals(48.dp, HertzDimensions.TouchTarget)
        listOf(
            HertzDimensions.ComposerSendIconOffset,
            HertzDimensions.ComposerAttachIconOffset,
        ).forEach { offset ->
            assertTrue(abs(offset.x.value) <= 2f)
            assertTrue(abs(offset.y.value) <= 2f)
        }
    }
}
