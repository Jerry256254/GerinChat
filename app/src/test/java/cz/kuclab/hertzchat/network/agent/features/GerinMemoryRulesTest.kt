package cz.kuclab.hertzchat.network.agent.features

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GerinMemoryRulesTest {
    @Test
    fun `sanitize trims entries and drops blanks`() {
        assertEquals(
            listOf("one", "two"),
            GerinMemoryRules.sanitize(listOf("  one  ", "", "   ", "two", "\t\n")),
        )
        assertEquals(emptyList<String>(), GerinMemoryRules.sanitize(listOf(" ", "")))
    }

    @Test
    fun `valid documents pass validation including the exact limits`() {
        assertNull(GerinMemoryRules.validationError(emptyList()))
        assertNull(GerinMemoryRules.validationError(listOf("one")))
        assertNull(
            GerinMemoryRules.validationError(
                List(GerinMemorySoulContract.MAX_ENTRIES) { "entry$it" },
            ),
        )
        assertNull(
            GerinMemoryRules.validationError(
                listOf("x".repeat(GerinMemorySoulContract.MAX_ENTRY_CHARS)),
            ),
        )
        // 32 x 2000 = exactly the 64000 document limit.
        assertNull(
            GerinMemoryRules.validationError(
                List(32) { "x".repeat(GerinMemorySoulContract.MAX_ENTRY_CHARS) },
            ),
        )
    }

    @Test
    fun `too many entries map to memory full`() {
        assertEquals(
            GerinMemorySoulContract.E_MEMORY_FULL,
            GerinMemoryRules.validationError(
                List(GerinMemorySoulContract.MAX_ENTRIES + 1) { "entry$it" },
            ),
        )
    }

    @Test
    fun `over-long entry maps to invalid request`() {
        assertEquals(
            GerinMemorySoulContract.E_INVALID_REQUEST,
            GerinMemoryRules.validationError(
                listOf("x".repeat(GerinMemorySoulContract.MAX_ENTRY_CHARS + 1)),
            ),
        )
    }

    @Test
    fun `over-sized document maps to memory full`() {
        // Each entry is within the per-entry limit; only the total is exceeded.
        assertEquals(
            GerinMemorySoulContract.E_MEMORY_FULL,
            GerinMemoryRules.validationError(
                List(33) { "x".repeat(GerinMemorySoulContract.MAX_ENTRY_CHARS) },
            ),
        )
    }

    @Test
    fun `version format is a sha256 hex digest`() {
        assertTrue(isValidMemorySoulVersion("a".repeat(64)))
        assertTrue(isValidMemorySoulVersion("0123456789abcdef".repeat(4)))
        assertTrue(isValidMemorySoulVersion("A".repeat(64)))
        assertFalse(isValidMemorySoulVersion("a".repeat(63)))
        assertFalse(isValidMemorySoulVersion("a".repeat(65)))
        assertFalse(isValidMemorySoulVersion("g".repeat(64)))
        assertFalse(isValidMemorySoulVersion(""))
    }
}
