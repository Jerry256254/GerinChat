package cz.kuclab.hertzchat.ui.common

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class ChatDraftCapitalizationTest {
    @Test
    fun `first letter and sentence starts are capitalized`() {
        val locale = Locale.US
        assertEquals("Hello", capitalizeChatDraft("hello", locale))
        assertEquals("Hello. World", capitalizeChatDraft("hello. world", locale))
        assertEquals("Hi!\nThere?", capitalizeChatDraft("hi!\nthere?", locale))
        assertEquals("Already", capitalizeChatDraft("Already", locale))
        assertEquals("", capitalizeChatDraft("", locale))
    }
}
