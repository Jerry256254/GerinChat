package cz.kuclab.hertzchat.network.agent.account

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GerinAccountValidationTest {

    // ---------- schedule task ids: ^[a-f0-9-]{36}$ ----------

    @Test
    fun `schedule id accepts lowercase uuid shape`() {
        assertTrue(isValidScheduleTaskId("123e4567-e89b-42d3-a456-556642440000"))
        assertTrue(isValidScheduleTaskId("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"))
    }

    @Test
    fun `schedule id rejects uppercase`() {
        assertFalse(isValidScheduleTaskId("123E4567-E89B-42D3-A456-556642440000"))
        assertFalse(isValidScheduleTaskId("AAAAAAAA-AAAA-AAAA-AAAA-AAAAAAAAAAAA"))
    }

    @Test
    fun `schedule id rejects wrong length and foreign chars`() {
        assertFalse(isValidScheduleTaskId("123e4567-e89b-42d3-a456-55664244000")) // 35
        assertFalse(isValidScheduleTaskId("123e4567-e89b-42d3-a456-5566424400000")) // 37
        assertFalse(isValidScheduleTaskId("")) 
        assertFalse(isValidScheduleTaskId("123e4567-e89b-42d3-a456-55664244000g"))
        assertFalse(isValidScheduleTaskId("task-1"))
        assertFalse(isValidScheduleTaskId("../etc/passwd"))
    }

    // ---------- brain node paths ----------

    @Test
    fun `brain node path accepts durry fixture shapes`() {
        assertTrue(isValidBrainNodePath("hermes/SOUL.md"))
        assertTrue(isValidBrainNodePath("dreams/2026-12-22.md"))
        assertTrue(isValidBrainNodePath("SOUL.md"))
        assertTrue(isValidBrainNodePath("a/b/c/d.md"))
    }

    @Test
    fun `brain node path rejects traversal absolute and controls`() {
        assertFalse(isValidBrainNodePath("../secret.md"))
        assertFalse(isValidBrainNodePath("hermes/../secret.md"))
        assertFalse(isValidBrainNodePath("/etc/passwd"))
        assertFalse(isValidBrainNodePath("~/secret.md"))
        assertFalse(isValidBrainNodePath("hermes\\SOUL.md"))
        assertFalse(isValidBrainNodePath("hermes//SOUL.md"))
        assertFalse(isValidBrainNodePath("hermes/"))
        assertFalse(isValidBrainNodePath("/hermes"))
        assertFalse(isValidBrainNodePath(""))
        assertFalse(isValidBrainNodePath("hermes/./SOUL.md"))
        assertFalse(isValidBrainNodePath("hermes/SOUL.md\u0000"))
        assertFalse(isValidBrainNodePath("hermes/" + "a".repeat(600)))
    }

    // ---------- generic ids stay strict ----------

    @Test
    fun `generic account id rejects slashes and traversal`() {
        assertTrue(isValidAccountId("watch_1"))
        assertTrue(isValidAccountId("abc-DEF.123"))
        assertFalse(isValidAccountId("hermes/SOUL.md"))
        assertFalse(isValidAccountId(".."))
        assertFalse(isValidAccountId("."))
        assertFalse(isValidAccountId(""))
    }

    @Test
    fun `dream file name validation`() {
        assertTrue(isValidDreamFileName("2026-12-22.md"))
        assertTrue(isValidDreamFileName("dream_1.txt"))
        assertFalse(isValidDreamFileName("../x.md"))
        assertFalse(isValidDreamFileName("a/b.md"))
        assertFalse(isValidDreamFileName("."))
        assertFalse(isValidDreamFileName("a".repeat(65)))
    }

    @Test
    fun `skill path validation`() {
        assertTrue(isValidAccountSkillPath("skills/demo/SKILL.md"))
        assertFalse(isValidAccountSkillPath("../SKILL.md"))
        assertFalse(isValidAccountSkillPath("/abs/SKILL.md"))
        assertFalse(isValidAccountSkillPath("a".repeat(513)))
    }

    // ---------- calendar ICS url ----------

    @Test
    fun `calendar ics url requires https without userinfo`() {
        assertTrue(isValidCalendarIcsUrl("https://calendar.example.com/feed.ics"))
        assertFalse(isValidCalendarIcsUrl("http://calendar.example.com/feed.ics"))
        assertFalse(isValidCalendarIcsUrl("https://user:pass@calendar.example.com/feed.ics"))
        assertFalse(isValidCalendarIcsUrl("ftp://calendar.example.com/feed.ics"))
        assertFalse(isValidCalendarIcsUrl("https://"))
        assertFalse(isValidCalendarIcsUrl("https://example.com/" + "a".repeat(2000)))
        assertFalse(isValidCalendarIcsUrl(""))
    }

    // ---------- watch url SSRF guard ----------

    @Test
    fun `watch url accepts public http and https`() {
        assertTrue(isValidPublicWatchUrl("https://example.com/page"))
        assertTrue(isValidPublicWatchUrl("http://example.com/page"))
        assertTrue(isValidPublicWatchUrl("https://8.8.8.8/page"))
    }

    @Test
    fun `watch url rejects private loopback and intranet targets`() {
        assertFalse(isValidPublicWatchUrl("https://localhost/page"))
        assertFalse(isValidPublicWatchUrl("https://foo.localhost/page"))
        assertFalse(isValidPublicWatchUrl("http://printer.local/page"))
        assertFalse(isValidPublicWatchUrl("http://nas.internal/page"))
        assertFalse(isValidPublicWatchUrl("http://intranet/page")) // single label
        assertFalse(isValidPublicWatchUrl("http://127.0.0.1/page"))
        assertFalse(isValidPublicWatchUrl("http://10.0.0.5/page"))
        assertFalse(isValidPublicWatchUrl("http://172.16.0.1/page"))
        assertFalse(isValidPublicWatchUrl("http://192.168.1.1/page"))
        assertFalse(isValidPublicWatchUrl("http://169.254.169.254/latest/meta-data"))
        assertFalse(isValidPublicWatchUrl("http://100.64.0.1/page"))
        assertFalse(isValidPublicWatchUrl("http://[::1]/page"))
        assertFalse(isValidPublicWatchUrl("http://[fc00::1]/page"))
        assertFalse(isValidPublicWatchUrl("http://[fe80::1]/page"))
        assertFalse(isValidPublicWatchUrl("https://user:pass@example.com/page"))
        assertFalse(isValidPublicWatchUrl("ftp://example.com/page"))
        assertFalse(isValidPublicWatchUrl("file:///etc/passwd"))
        assertFalse(isValidPublicWatchUrl(""))
    }

    @Test
    fun `watch url accepts global ipv6`() {
        assertTrue(isValidPublicWatchUrl("http://[2001:4860:4860::8888]/page"))
    }

    // ---------- gmail ----------

    @Test
    fun `gmail app password rules`() {
        assertTrue(isValidGmailAppPassword("abcdefghijklmnop")) // 16
        assertTrue(isValidGmailAppPassword("a".repeat(64)))
        assertFalse(isValidGmailAppPassword("short"))
        assertFalse(isValidGmailAppPassword("a".repeat(65)))
        assertFalse(isValidGmailAppPassword("abcd efgh ijkl mnop"))
        assertFalse(isValidGmailAppPassword(""))
    }

    @Test
    fun `gmail address rules`() {
        assertTrue(isValidGmailAddress("user@gmail.com"))
        assertTrue(isValidGmailAddress("first.last+tag@example.co.uk"))
        assertFalse(isValidGmailAddress("not-an-email"))
        assertFalse(isValidGmailAddress("a@b"))
        assertFalse(isValidGmailAddress(""))
    }

    // ---------- timezone ----------

    @Test
    fun `iana timezone validation`() {
        assertTrue(isValidIanaTimeZone("Europe/Prague"))
        assertTrue(isValidIanaTimeZone("UTC"))
        assertTrue(isValidIanaTimeZone("America/New_York"))
        assertFalse(isValidIanaTimeZone("Not/AZone"))
        assertFalse(isValidIanaTimeZone("+01:00"))
        assertFalse(isValidIanaTimeZone("Prague"))
        assertFalse(isValidIanaTimeZone(""))
    }

    // ---------- watches and modes ----------

    @Test
    fun `watch mode and interval rules`() {
        assertTrue(isValidWatchMode("zmena"))
        assertTrue(isValidWatchMode("obsahuje"))
        assertTrue(isValidWatchMode("neobsahuje"))
        assertFalse(isValidWatchMode("change"))
        assertFalse(isValidWatchMode(""))
        assertTrue(isValidWatchInterval(10))
        assertTrue(isValidWatchInterval(1440))
        assertFalse(isValidWatchInterval(9))
        assertFalse(isValidWatchInterval(1441))
    }

    @Test
    fun `schedule action rules`() {
        assertTrue(isValidScheduleAction("pause"))
        assertTrue(isValidScheduleAction("resume"))
        assertTrue(isValidScheduleAction("delete"))
        assertFalse(isValidScheduleAction("run"))
    }

    // ---------- connector credentials ----------

    @Test
    fun `connector credential validation`() {
        assertTrue(areValidConnectorCredentials(mapOf("apiKey" to "secret-value")))
        assertFalse(areValidConnectorCredentials(emptyMap()))
        assertFalse(areValidConnectorCredentials(mapOf("bad key" to "v")))
        assertFalse(areValidConnectorCredentials(mapOf("key" to "")))
        assertFalse(areValidConnectorCredentials(mapOf("key" to "a".repeat(4097))))
        assertFalse(areValidConnectorCredentials(mapOf("../key" to "v")))
    }

    @Test
    fun `secret shaped keys are detected`() {
        assertTrue(containsSecretShapedKey(listOf("id", "name", "apiToken")))
        assertTrue(containsSecretShapedKey(listOf("password")))
        assertTrue(containsSecretShapedKey(listOf("clientSecret")))
        assertFalse(containsSecretShapedKey(listOf("id", "name", "description", "fields", "hint", "connected", "account", "connectedAt")))
    }

    // ---------- agent profile ----------

    @Test
    fun `agent profile update validation`() {
        val valid = AccountAgentProfileUpdate(
            name = "Gerin",
            instructions = "Be helpful",
            behavior = "Calm",
            heartbeat = AccountHeartbeatUpdate(
                enabled = true,
                intervalMinutes = 60,
                prompt = "Check in",
                conversationId = "conv-1",
            ),
        )
        assertTrue(isValidAgentProfileUpdate(valid))
        assertFalse(isValidAgentProfileUpdate(valid.copy(name = "a".repeat(51))))
        assertFalse(isValidAgentProfileUpdate(valid.copy(instructions = "a".repeat(12001))))
        assertFalse(isValidAgentProfileUpdate(valid.copy(behavior = "a".repeat(12001))))
        // heartbeat enabled requires a valid interval and conversation id
        assertFalse(isValidAgentProfileUpdate(valid.copy(heartbeat = valid.heartbeat.copy(intervalMinutes = 4))))
        assertFalse(isValidAgentProfileUpdate(valid.copy(heartbeat = valid.heartbeat.copy(intervalMinutes = 1441))))
        assertFalse(isValidAgentProfileUpdate(valid.copy(heartbeat = valid.heartbeat.copy(conversationId = null))))
        assertFalse(isValidAgentProfileUpdate(valid.copy(heartbeat = valid.heartbeat.copy(conversationId = ""))))
        assertFalse(isValidAgentProfileUpdate(valid.copy(heartbeat = valid.heartbeat.copy(prompt = "a".repeat(4001)))))
        // disabled heartbeat needs no interval or conversation
        assertTrue(isValidAgentProfileUpdate(valid.copy(heartbeat = AccountHeartbeatUpdate(enabled = false, intervalMinutes = null, prompt = null, conversationId = null))))
    }
}
