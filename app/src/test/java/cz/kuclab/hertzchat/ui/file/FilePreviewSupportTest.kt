package cz.kuclab.hertzchat.ui.file

import org.junit.Assert.assertEquals
import org.junit.Test

class FilePreviewSupportTest {
    @Test
    fun `common chat attachments resolve to an in-app preview kind`() {
        assertEquals(FilePreviewKind.IMAGE, filePreviewKind("image/jpeg", "a.jpg"))
        assertEquals(FilePreviewKind.VIDEO, filePreviewKind("application/octet-stream", "clip.mp4"))
        assertEquals(FilePreviewKind.AUDIO, filePreviewKind("audio/mpeg", "note.mp3"))
        assertEquals(FilePreviewKind.PDF, filePreviewKind("application/pdf", "a.pdf"))
        assertEquals(FilePreviewKind.TEXT, filePreviewKind("text/plain", "readme.txt"))
        assertEquals(FilePreviewKind.OFFICE, filePreviewKind("application/octet-stream", "sheet.xlsx"))
        assertEquals(FilePreviewKind.OTHER, filePreviewKind("application/zip", "archive.zip"))
    }
}
