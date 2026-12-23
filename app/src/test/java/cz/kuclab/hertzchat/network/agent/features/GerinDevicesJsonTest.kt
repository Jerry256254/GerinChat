package cz.kuclab.hertzchat.network.agent.features

import cz.kuclab.hertzchat.network.agent.AgentContractException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GerinDevicesJsonTest {
    private val link = """{"linkId":"lnk_one","deviceName":"Pixel","appVersion":"0.46.18","scopes":["gerin.agent.read","gerin.agent.write"],"createdAt":"2026-12-22T21:57:47.988Z","lastSeenAt":"2026-12-22T21:58:47.988Z","revokedAt":null,"current":true}"""

    @Test
    fun `list parses live metadata and null revocation`() {
        val links = GerinDevicesJson.parseList("""{"links":[$link]}""")
        assertEquals(1, links.size)
        val item = links.single()
        assertEquals("lnk_one", item.linkId)
        assertEquals("Pixel", item.deviceName)
        assertEquals(setOf("gerin.agent.read", "gerin.agent.write"), item.scopes)
        assertTrue(item.createdAtEpochMs > 0L)
        assertTrue(item.lastSeenAtEpochMs > item.createdAtEpochMs)
        assertNull(item.revokedAtEpochMs)
        assertTrue(item.current)
    }

    @Test
    fun `revoke requires confirmation and the same link id`() {
        val result = GerinDevicesJson.parseRevoke(
            """{"revoked":true,"linkId":"lnk_one","alreadyRevoked":false}""",
            "lnk_one",
        )
        assertEquals("lnk_one", result.linkId)
        assertEquals(false, result.alreadyRevoked)
        try {
            GerinDevicesJson.parseRevoke(
                """{"revoked":true,"linkId":"lnk_other","alreadyRevoked":false}""",
                "lnk_one",
            )
            throw AssertionError("accepted mismatched revoke id")
        } catch (expected: AgentContractException) {
            // expected
        }
    }

    @Test
    fun `malformed or ambiguous device lists fail closed`() {
        val invalid = listOf(
            """{"links":[${link.replace("lnk_one", "../private")}]}""",
            """{"links":[$link,${link.replace("lnk_one", "lnk_two")}]}""",
            """{"links":[${link.replace("\"current\":true", "\"current\":\"yes\"")}]}""",
            """{"links":[${link.replace("2026-12-22T21:57:47.988Z", "not-a-date")}]}""",
        )
        invalid.forEach { body ->
            try {
                GerinDevicesJson.parseList(body)
                throw AssertionError("accepted invalid device list")
            } catch (expected: AgentContractException) {
                // expected
            }
        }
    }
}
