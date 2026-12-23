package cz.kuclab.hertzchat.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownLinksTest {
    @Test
    fun `only valid https destinations are accepted`() {
        assertEquals("https://example.com/a?b=c", httpsUrlOrNull("https://example.com/a?b=c"))
        assertNull(httpsUrlOrNull("http://example.com"))
        assertNull(httpsUrlOrNull("javascript:alert(1)"))
        assertNull(httpsUrlOrNull("file:///etc/passwd"))
        assertNull(httpsUrlOrNull("intent://scan"))
        assertNull(httpsUrlOrNull("https://user:secret@example.com/"))
        assertNull(httpsUrlOrNull("https://example.com/a b"))
        assertNull(httpsUrlOrNull(""))
    }

    @Test
    fun `bare links preserve offsets and trailing sentence punctuation`() {
        val text = "See https://example.com/a?b=c, then https://example.org/x."
        val links = findBareHttpsUrls(text)
        assertEquals(2, links.size)
        assertEquals("https://example.com/a?b=c", links[0].url)
        assertEquals(text.substring(links[0].start, links[0].end), links[0].label)
        assertEquals(',', text[links[0].end])
        assertEquals("https://example.org/x", links[1].url)
        assertEquals('.', text[links[1].end])
    }

    @Test
    fun `angle brackets are consumed and unbalanced closing parentheses stay outside`() {
        val bracketed = findBareHttpsUrls("<https://example.com/a>")
        assertEquals(1, bracketed.size)
        assertEquals(0, bracketed.first().start)
        assertEquals("<https://example.com/a>".length, bracketed.first().end)
        assertEquals("https://example.com/a", bracketed.first().label)

        val text = "See (https://example.com/a)."
        val link = findBareHttpsUrls(text).single()
        assertEquals("https://example.com/a", link.url)
        assertEquals(')', text[link.end])
    }

    @Test
    fun `http www and unsafe lookalikes are not autolinked`() {
        assertTrue(findBareHttpsUrls("http://example.com www.example.com").isEmpty())
        assertTrue(findBareHttpsUrls("https://user@example.com").isEmpty())
        assertTrue(findBareHttpsUrls("2 * 3 * 4 snake_case_name").isEmpty())
    }

    @Test
    fun `GFM task markers are parsed without capturing ordinary bullets`() {
        assertEquals(MdTaskLine("", false, "a"), parseTaskLine("- [ ] a"))
        assertEquals(MdTaskLine("  ", true, "a"), parseTaskLine("  * [X] a"))
        assertEquals(MdTaskLine("", true, "a"), parseTaskLine("+ [x] a"))
        assertNull(parseTaskLine("- [y] a"))
        assertNull(parseTaskLine("1. [ ] a"))
        assertNull(parseTaskLine("- a"))
    }
}
