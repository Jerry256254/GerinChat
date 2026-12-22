package cz.kuclab.hertzchat.network.agent.features

import cz.kuclab.hertzchat.network.agent.AgentContractException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GerinMemorySoulJsonTest {
    private val versionA = "a".repeat(64)

    @Test
    fun `memory document parses entries version and ready`() {
        val document = GerinMemorySoulJson.parseMemory(
            """{"entries":["one","two"],"version":"$versionA","ready":true,"extra":1}""",
        )
        assertEquals(listOf("one", "two"), document.entries)
        assertEquals(versionA, document.version)
        assertTrue(document.ready)
    }

    @Test
    fun `empty memory document parses`() {
        val document = GerinMemorySoulJson.parseMemory(
            """{"entries":[],"version":"$versionA","ready":false}""",
        )
        assertEquals(emptyList<String>(), document.entries)
        assertFalse(document.ready)
    }

    @Test
    fun `memory document rejects missing or malformed required fields`() {
        val malformed = listOf(
            "not json",
            "[]",
            "{}",
            """{"version":"$versionA","ready":true}""",
            """{"entries":{},"version":"$versionA","ready":true}""",
            """{"entries":[true],"version":"$versionA","ready":true}""",
            """{"entries":[],"ready":true}""",
            """{"entries":[],"version":null,"ready":true}""",
            """{"entries":[],"version":"$versionA"}""",
            """{"entries":[],"version":"$versionA","ready":1}""",
        )
        malformed.forEach { body ->
            try {
                GerinMemorySoulJson.parseMemory(body)
                throw AssertionError("accepted malformed memory body: $body")
            } catch (expected: AgentContractException) {
                // expected
            }
        }
    }

    @Test
    fun `soul document parses text version and ready`() {
        val document = GerinMemorySoulJson.parseSoul(
            """{"text":"Be kind.","version":"$versionA","ready":true}""",
        )
        assertEquals("Be kind.", document.text)
        assertEquals(versionA, document.version)
        assertTrue(document.ready)
    }

    @Test
    fun `soul document accepts empty text but rejects missing fields`() {
        val empty = GerinMemorySoulJson.parseSoul(
            """{"text":"","version":"$versionA","ready":false}""",
        )
        assertEquals("", empty.text)
        assertFalse(empty.ready)
        val malformed = listOf(
            """{"version":"$versionA","ready":true}""",
            """{"text":null,"version":"$versionA","ready":true}""",
            """{"text":"x","version":"$versionA"}""",
            """{"text":"x","ready":true}""",
        )
        malformed.forEach { body ->
            try {
                GerinMemorySoulJson.parseSoul(body)
                throw AssertionError("accepted malformed soul body: $body")
            } catch (expected: AgentContractException) {
                // expected
            }
        }
    }

    @Test
    fun `put body round trips entries and version with escaping`() {
        val entries = listOf("quote \" inside", "line\nbreak", "unicode héllo", "tab\there")
        val body = GerinMemorySoulJson.memoryPutBody(entries, versionA)
        val root = Json.parseToJsonElement(body).jsonObject
        assertEquals(entries, root["entries"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals(versionA, root["version"]!!.jsonPrimitive.content)
    }

    @Test
    fun `put body always serializes the required version`() {
        val root = Json.parseToJsonElement(
            GerinMemorySoulJson.memoryPutBody(listOf("one"), versionA),
        ).jsonObject
        assertEquals(versionA, root["version"]!!.jsonPrimitive.content)
        assertEquals(
            listOf("one"),
            root["entries"]!!.jsonArray.map { it.jsonPrimitive.content },
        )
    }
}
