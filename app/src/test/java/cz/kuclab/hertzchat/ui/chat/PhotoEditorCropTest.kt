package cz.kuclab.hertzchat.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Test

class PhotoEditorCropTest {
    @Test
    fun `null aspect keeps the full source and is still an active crop`() {
        val rect = defaultEditorCropRect(400, 200, null)
        assertEquals(0f, rect.left, 0f)
        assertEquals(0f, rect.top, 0f)
        assertEquals(400f, rect.right, 0f)
        assertEquals(200f, rect.bottom, 0f)
    }

    @Test
    fun `free aspect seeds a centered ninety percent rectangle`() {
        val rect = defaultEditorCropRect(400, 200, -1f)
        assertEquals(20f, rect.left, 0.001f)
        assertEquals(10f, rect.top, 0.001f)
        assertEquals(380f, rect.right, 0.001f)
        assertEquals(190f, rect.bottom, 0.001f)
    }

    @Test
    fun `square aspect uses the largest centered rectangle`() {
        val rect = defaultEditorCropRect(400, 200, 1f)
        assertEquals(100f, rect.left, 0.001f)
        assertEquals(0f, rect.top, 0.001f)
        assertEquals(300f, rect.right, 0.001f)
        assertEquals(200f, rect.bottom, 0.001f)
    }

    @Test
    fun `invalid bitmap bounds fail closed`() {
        assertEquals(androidx.compose.ui.geometry.Rect.Zero, defaultEditorCropRect(0, 200, 1f))
    }
}
