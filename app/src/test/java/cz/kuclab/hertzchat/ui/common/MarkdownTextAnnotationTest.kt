package cz.kuclab.hertzchat.ui.common

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownTextAnnotationTest {
    @Test
    fun `markdown link keeps its label and annotates the exact https destination`() {
        val rendered = markdown("[label](https://example.com/a?b=c)")
        assertEquals("label", rendered.text)
        val links = rendered.links()
        assertEquals(1, links.size)
        assertEquals("https://example.com/a?b=c", links.single().item)
    }

    @Test
    fun `bare autolink preserves trailing punctuation as plain text`() {
        val rendered = markdown("See https://example.com/a.")
        assertEquals("See https://example.com/a.", rendered.text)
        val link = rendered.links().single()
        assertEquals("https://example.com/a", link.item)
        assertEquals("https://example.com/a", rendered.text.substring(link.start, link.end))
    }

    @Test
    fun `unsafe links images and code spans never receive URL annotations`() {
        assertTrue(markdown("[label](javascript:alert(1))").links().isEmpty())
        assertTrue(markdown("![alt](https://example.com/a.png)").links().isEmpty())
        assertTrue(markdown("`https://example.com`").links().isEmpty())
    }

    private fun markdown(source: String): AnnotatedString = buildAnnotatedString {
        appendInline(source)
    }

    private fun AnnotatedString.links() = getStringAnnotations(0, length).filter {
        it.tag == "GerinMarkdownUrl"
    }
}
