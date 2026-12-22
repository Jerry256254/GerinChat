package cz.kuclab.hertzchat.network.agent.features

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultValidationTest {
    @Test
    fun `exact https origins are accepted`() {
        listOf(
            "https://example.com",
            "https://sub.domain.example.com",
            "https://example.com:8443",
            "https://192.168.0.1",
            "https://[::1]:8443",
        ).forEach { origin ->
            assertTrue("expected valid origin: $origin", isValidVaultOrigin(origin))
        }
    }

    @Test
    fun `anything beyond an exact https origin is rejected`() {
        listOf(
            "",
            " ",
            "example.com",
            "http://example.com",
            "ftp://example.com",
            "HTTPS://example.com",
            "javascript:alert(1)",
            "https://example.com/",
            "https://example.com/path",
            "https://example.com/path/",
            "https://example.com?x=1",
            "https://example.com?",
            "https://example.com#frag",
            "https://example.com#",
            "https://user@example.com",
            "https://user:pass@example.com",
            "https://",
            "https:///path",
            " https://example.com",
            "https://example.com ",
            "https://exa mple.com",
            "https://example.com:0",
            "https://example.com:65536",
            "https://example.com:abc",
        ).forEach { origin ->
            assertFalse("expected invalid origin: $origin", isValidVaultOrigin(origin))
        }
    }

    @Test
    fun `credential ids are path safe`() {
        listOf("cred-1", "A1b2_C3.d4", "x".repeat(128)).forEach { id ->
            assertTrue("expected valid id: $id", isValidVaultCredentialId(id))
        }
        listOf("", ".", "..", "../etc", "a/b", "a b", "a%b", "x".repeat(129), "id\n").forEach { id ->
            assertFalse("expected invalid id: $id", isValidVaultCredentialId(id))
        }
    }
}
