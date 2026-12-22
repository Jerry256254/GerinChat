package cz.kuclab.hertzchat.ui.common

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class GlassMenuPositionProviderTest {
    private val window = IntSize(1080, 2400)
    private val popup = IntSize(400, 300)

    @Test
    fun endAlignmentKeepsTrailingEdgesAndOpensBelow() {
        var aboveAnchor: Boolean? = null
        val provider = GlassMenuPositionProvider(
            GlassMenuPlacement(gap = 8.dp),
            16,
            8,
            onAboveAnchorChange = { aboveAnchor = it },
        )

        val result = provider.calculatePosition(
            anchorBounds = IntRect(700, 100, 900, 200),
            windowSize = window,
            layoutDirection = LayoutDirection.Ltr,
            popupContentSize = popup,
        )

        assertEquals(IntOffset(500, 208), result)
        assertEquals(900, result.x + popup.width)
        assertEquals(false, aboveAnchor)
    }

    @Test
    fun centerAlignmentCentersPopupOnWindowBelowAnchor() {
        val provider = GlassMenuPositionProvider(
            GlassMenuPlacement(
                horizontal = GlassMenuHorizontal.Center,
                vertical = GlassMenuVertical.Below,
                gap = 8.dp,
            ),
            16,
            8,
        )

        val result = provider.calculatePosition(
            anchorBounds = IntRect(190, 100, 890, 200),
            windowSize = window,
            layoutDirection = LayoutDirection.Ltr,
            popupContentSize = popup,
        )

        assertEquals(IntOffset(340, 208), result)
        assertEquals(window.width / 2, result.x + popup.width / 2)
    }

    @Test
    fun autoPlacementFlipsAboveWhenBelowDoesNotFit() {
        var aboveAnchor: Boolean? = null
        val provider = GlassMenuPositionProvider(
            GlassMenuPlacement(gap = 8.dp),
            16,
            8,
            onAboveAnchorChange = { aboveAnchor = it },
        )

        val result = provider.calculatePosition(
            anchorBounds = IntRect(700, 2100, 900, 2200),
            windowSize = window,
            layoutDirection = LayoutDirection.Ltr,
            popupContentSize = popup,
        )

        assertEquals(IntOffset(500, 1792), result)
        assertEquals(2092, result.y + popup.height)
        assertEquals(true, aboveAnchor)
    }

    @Test
    fun attachmentPlacementSharesLeadingEdgeAndStopsAboveAnchor() {
        val provider = GlassMenuPositionProvider(
            GlassMenuPlacement(
                horizontal = GlassMenuHorizontal.Start,
                vertical = GlassMenuVertical.Above,
                gap = 8.dp,
            ),
            16,
            8,
        )
        val attachmentPopup = IntSize(400, 500)

        val result = provider.calculatePosition(
            anchorBounds = IntRect(42, 2179, 168, 2305),
            windowSize = window,
            layoutDirection = LayoutDirection.Ltr,
            popupContentSize = attachmentPopup,
        )

        assertEquals(IntOffset(42, 1671), result)
        assertEquals(2171, result.y + attachmentPopup.height)
    }

    @Test
    fun placementClampsToWindowMargin() {
        val provider = GlassMenuPositionProvider(GlassMenuPlacement(gap = 8.dp), 16, 8)

        val result = provider.calculatePosition(
            anchorBounds = IntRect(0, 100, 100, 200),
            windowSize = window,
            layoutDirection = LayoutDirection.Ltr,
            popupContentSize = IntSize(500, 300),
        )

        assertEquals(16, result.x)
    }
}
