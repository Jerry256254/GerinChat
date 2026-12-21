package cz.kuclab.hertzchat.locale

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLanguageTest {
    @Test
    fun `system label is delegated to localized resources`() {
        val system = SUPPORTED_LANGUAGES.first { it.code == LANGUAGE_SYSTEM }

        assertNull(system.nativeName)
        assertEquals(LANGUAGE_SYSTEM, SUPPORTED_LANGUAGES.first().code)
    }

    @Test
    fun `real languages keep unique codes and native names`() {
        val languages = SUPPORTED_LANGUAGES.filter { it.code != LANGUAGE_SYSTEM }

        assertEquals(languages.size, languages.map { it.code }.distinct().size)
        assertTrue(languages.all { !it.nativeName.isNullOrBlank() })
        assertTrue(languages.none { it.nativeName!!.contains(" / ") })
    }
}
