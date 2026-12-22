package cz.kuclab.hertzchat.ui.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GerinNavigationTest {
    @Test
    fun `gerin and OAuth hosts stay inside`() {
        assertEquals(GerinNavigation.STAY, gerinNavigationPolicy("https", "heygerin.com"))
        assertEquals(GerinNavigation.STAY, gerinNavigationPolicy("https", "app.heygerin.com"))
        assertEquals(GerinNavigation.STAY, gerinNavigationPolicy("https", "accounts.google.com"))
    }

    @Test
    fun `external https opens outside and other schemes are blocked`() {
        assertEquals(GerinNavigation.EXTERNAL, gerinNavigationPolicy("https", "example.com"))
        assertEquals(GerinNavigation.EXTERNAL, gerinNavigationPolicy("https", "heygerin.com.evil.example"))
        assertEquals(GerinNavigation.BLOCK, gerinNavigationPolicy("http", "heygerin.com"))
        assertEquals(GerinNavigation.BLOCK, gerinNavigationPolicy("file", "heygerin.com"))
        assertEquals(GerinNavigation.BLOCK, gerinNavigationPolicy("intent", "heygerin.com"))
    }

    @Test
    fun `trusted web origins require https and an exact allowed host`() {
        assertTrue(isTrustedGerinOrigin("https", "heygerin.com"))
        assertTrue(isTrustedGerinOrigin("https", "app.heygerin.com"))
        assertFalse(isTrustedGerinOrigin("http", "heygerin.com"))
        assertFalse(isTrustedGerinOrigin("https", "heygerin.com.evil.example"))
        assertFalse(isTrustedGerinOrigin("https", "accounts.google.com"))
        assertTrue(isTrustedGerinOrigin("https", "accounts.google.com", allowGoogleAuth = true))
        assertFalse(isTrustedGerinOrigin("http", "accounts.google.com", allowGoogleAuth = true))
    }

    @Test
    fun `quick action web sections use exact canonical paths`() {
        assertEquals("https://heygerin.com/app/spaces", GERIN_SPACES_URL)
        assertTrue(isGerinWebSectionPath("/app"))
        assertTrue(isGerinWebSectionPath("/app/"))
        assertTrue(isGerinWebSectionPath("/app/spaces"))
        assertTrue(isGerinWebSectionPath("/app/galerie"))
        assertTrue(isGerinWebSectionPath("/app/soubory"))
        assertFalse(isGerinWebSectionPath("/app/spaces/"))
        assertFalse(isGerinWebSectionPath("/app/spaces/123"))
        assertFalse(isGerinWebSectionPath("/app/link/gerinchat"))
        assertFalse(isGerinWebSectionPath("/app/oauth/authorize"))
    }

    @Test
    fun `file input mime types are filtered and deduplicated`() {
        assertEquals(
            listOf("image/*", "application/pdf"),
            gerinMimeTypes(arrayOf("image/*", ".jpg", "application/pdf; charset=binary", "bad value", "IMAGE/*")),
        )
    }
}
