package cz.kuclab.hertzchat.ui.chat

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import cz.kuclab.hertzchat.ui.theme.HertzDrawRed
import cz.kuclab.hertzchat.ui.theme.HertzScrim
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pins the pure math the photo editor's threading refactor extracted:
 * - [computeSampleSize] bounds the preview decode so a 48MP photo never loads
 *   at full size just to be shown small (the avatar cropper shares this decoder).
 * - [EditorStroke.scaled] / [Rect.scaled] map preview-bitmap coordinates into
 *   export pixels - wrong scales would paste strokes and crops into the wrong
 *   place of the shipped image. The export decode window is bounded below 4096 px.
 */
class PhotoEditorBitmapTest {

    @Test
    fun `small photos decode untouched`() {
        assertEquals(1, computeSampleSize(800, 600, 1024))
        assertEquals(1, computeSampleSize(1024, 768, 1024))
        assertEquals(1, computeSampleSize(2047, 1000, 1024)) // 2047/2 = 1023 < 1024
    }

    @Test
    fun `large photos downsample by a power of two into the bounded window`() {
        assertEquals(2, computeSampleSize(2048, 1536, 1024)) // 2048/2 = 1024 >= 1024
        assertEquals(2, computeSampleSize(4000, 3000, 1024)) // -> decoded 2000x1500
        assertEquals(4, computeSampleSize(8000, 6000, 1024)) // 48MP -> decoded 2000x1500
        assertEquals(8, computeSampleSize(12000, 9000, 1024))
    }

    @Test
    fun `decoded longest side stays within the bounded window for large photos`() {
        for (longest in listOf(2048, 3000, 4000, 8000, 12000, 20000)) {
            val sample = computeSampleSize(longest, longest * 3 / 4, 1024)
            assertTrue("sample must be a power of two", sample > 0 && sample and (sample - 1) == 0)
            val decoded = longest / sample
            assertTrue("decoded $decoded below window for $longest", decoded >= 1024)
            assertTrue("decoded $decoded above window for $longest", decoded < 2048)
        }
    }

    @Test
    fun `the avatar cropper keeps its historical 1024 cap`() {
        // Same inputs the old private decodeAvatarBitmap loop produced.
        assertEquals(1, computeSampleSize(1000, 1000, 1024))
        assertEquals(2, computeSampleSize(4000, 3000, 1024))
        assertEquals(4, computeSampleSize(8000, 6000, 1024))
    }

    @Test
    fun `export decode window stays below 4096 px even for huge camera photos`() {
        for (longest in listOf(2048, 3000, 4000, 8000, 12000, 20000, 48000)) {
            val sample = computeSampleSize(longest, longest * 3 / 4, 2048)
            val decoded = longest / sample
            assertTrue("export decoded $decoded px for source $longest", decoded < 4096)
        }
    }

    @Test
    fun `stroke scaling maps preview points into export pixels`() {
        val stroke = EditorStroke(
            points = listOf(Offset(10f, 20f), Offset(30f, 40f)),
            color = HertzDrawRed,
            widthPx = 24f,
            kind = StrokeKind.DRAW,
        )
        val scaled = stroke.scaled(4f, 4f)
        assertEquals(listOf(Offset(40f, 80f), Offset(120f, 160f)), scaled.points)
        assertEquals(96f, scaled.widthPx, 0.0001f)
        assertEquals(HertzDrawRed, scaled.color)
        assertEquals(StrokeKind.DRAW, scaled.kind)
    }

    @Test
    fun `stroke scaling handles per-axis scales and averages the brush width`() {
        val stroke = EditorStroke(
            points = listOf(Offset(10f, 20f)),
            color = HertzScrim,
            widthPx = 24f,
            kind = StrokeKind.CENSOR,
        )
        val scaled = stroke.scaled(2f, 4f)
        assertEquals(Offset(20f, 80f), scaled.points.single())
        assertEquals(24f * 3f, scaled.widthPx, 0.0001f) // (2 + 4) / 2
        assertEquals(StrokeKind.CENSOR, scaled.kind)
    }

    @Test
    fun `rect scaling maps each edge per axis`() {
        val rect = Rect(10f, 20f, 110f, 220f)
        assertEquals(Rect(20f, 40f, 220f, 440f), rect.scaled(2f, 2f))
        assertEquals(Rect(20f, 80f, 220f, 880f), rect.scaled(2f, 4f))
    }
}
