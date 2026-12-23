package cz.kuclab.hertzchat.network.agent.features

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GerinSpaceActionUrlTest {
    @Test
    fun `frozen public Space root is accepted`() {
        val url = "https://heygerin.com/app/spaces/0a72e019f9099a97"
        assertEquals(url, heygerinSpaceActionUrlOrNull(url))
    }

    @Test
    fun `trailing slash and default HTTPS port are accepted`() {
        val url = "https://heygerin.com:443/app/spaces/space-1/"
        assertEquals(url, heygerinSpaceActionUrlOrNull(url))
    }

    @Test
    fun `non HTTPS and lookalike hosts are rejected`() {
        assertNull(heygerinSpaceActionUrlOrNull("http://heygerin.com/app/spaces/space-1"))
        assertNull(heygerinSpaceActionUrlOrNull("https://heygerin.com.evil.test/app/spaces/space-1"))
        assertNull(heygerinSpaceActionUrlOrNull("https://evil.test/app/spaces/space-1"))
    }

    @Test
    fun `userinfo and nondefault ports are rejected`() {
        assertNull(heygerinSpaceActionUrlOrNull("https://user:pass@heygerin.com/app/spaces/space-1"))
        assertNull(heygerinSpaceActionUrlOrNull("https://heygerin.com:8443/app/spaces/space-1"))
    }

    @Test
    fun `queries fragments and nested paths are rejected`() {
        assertNull(heygerinSpaceActionUrlOrNull("https://heygerin.com/app/spaces/space-1?next=evil"))
        assertNull(heygerinSpaceActionUrlOrNull("https://heygerin.com/app/spaces/space-1#fragment"))
        assertNull(heygerinSpaceActionUrlOrNull("https://heygerin.com/app/spaces/space-1/index.html"))
    }

    @Test
    fun `other first party routes and unsafe ids are rejected`() {
        assertNull(heygerinSpaceActionUrlOrNull("https://heygerin.com/app/link/gerinchat"))
        assertNull(heygerinSpaceActionUrlOrNull("https://heygerin.com/app/spaces/.."))
        assertNull(heygerinSpaceActionUrlOrNull("https://heygerin.com/app/spaces/bad%20id"))
    }

    @Test
    fun `null and blank values are rejected`() {
        assertNull(heygerinSpaceActionUrlOrNull(null))
        assertNull(heygerinSpaceActionUrlOrNull(""))
        assertNull(heygerinSpaceActionUrlOrNull(" "))
    }
}
