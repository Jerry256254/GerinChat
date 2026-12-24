package cz.kuclab.hertzchat.network.agent.account

import cz.kuclab.hertzchat.network.agent.AgentContractException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GerinBehaviorCalendarContractTest {
    private val version = "a".repeat(64)
    private val eventId = "b42fb664-4404-42eb-a7fe-9fc2737b763e"
    private val eventBody =
        """{"id":"$eventId","revision":1,"title":"Contract test event","date":"2026-12-24","endDate":"2026-12-24","time":"09:30","endTime":"10:30","allDay":false,"timeZone":"Europe/Prague","kind":"event","calendar":"default","notes":"test","description":"test","done":false,"status":"scheduled","createdAt":"2026-12-23T21:31:01.116Z","updatedAt":"2026-12-23T21:31:01.116Z","deletedAt":null}"""

    @Test
    fun `behavior parses live response and validates patch body`() {
        val body = """{"behavior":"concise","version":"$version","options":["balanced","concise","thorough"]}"""
        val behavior = GerinAccountJson.parseBehavior(body)
        assertEquals("concise", behavior.behavior)
        assertEquals(version, behavior.version)
        assertEquals(GerinAccountContract.BEHAVIOR_OPTIONS, behavior.options)
        val patch = GerinAccountJson.behaviorBody("thorough", version)
        assertTrue(patch.contains("\"behavior\":\"thorough\""))
        assertTrue(patch.contains("\"version\":\"$version\""))
        expectFailure { GerinAccountJson.parseBehavior(body.replace("concise", "invalid")) }
        expectFailure { GerinAccountJson.behaviorBody("balanced", "stale") }
    }

    @Test
    fun `calendar parses durry create response and list pagination`() {
        val created = GerinAccountJson.parseCalendarEventMutation("""{"event":$eventBody}""", eventId)
        assertEquals(eventId, created.id)
        assertEquals(1L, created.revision)
        assertEquals("09:30", created.time)
        assertFalse(created.allDay)
        assertEquals("test", created.notes)
        val page = GerinAccountJson.parseCalendarEvents(
            """{"events":[$eventBody],"total":1,"limit":500,"offset":0,"hasMore":false}""",
        )
        assertEquals(1L, page.total)
        assertEquals(500, page.limit)
        assertFalse(page.hasMore)
        assertEquals(eventId, page.events.single().id)
    }

    @Test
    fun `calendar request supports all day and optimistic revision`() {
        val input = AccountCalendarEventInput(
            title = "  All day  ",
            date = "2026-12-24",
            timeZone = "Europe/Prague",
            notes = "note",
        )
        val create = GerinAccountJson.calendarEventBody(input)
        assertTrue(create.contains("\"allDay\":true"))
        assertTrue(create.contains("\"time\":null"))
        assertTrue(create.contains("\"title\":\"All day\""))
        val patch = GerinAccountJson.calendarEventBody(input.copy(time = "09:30"), revision = 3L)
        assertTrue(patch.contains("\"revision\":3"))
        assertTrue(patch.contains("\"allDay\":false"))
    }

    @Test
    fun `calendar rejects invalid identities dates times and inconsistent responses`() {
        assertFalse(isValidCalendarEventId("NOT-A-UUID"))
        assertFalse(isValidCalendarDate("2026-02-30"))
        assertFalse(isValidCalendarTime("24:00"))
        assertFalse(
            isValidCalendarEventInput(
                AccountCalendarEventInput(
                    title = "bad",
                    date = "2026-12-24",
                    endDate = "2026-12-23",
                    timeZone = "Europe/Prague",
                ),
            ),
        )
        expectFailure {
            GerinAccountJson.parseCalendarEventMutation(
                eventBody.replace("\"allDay\":false", "\"allDay\":true"),
            )
        }
        expectFailure {
            GerinAccountJson.parseCalendarEventMutation(
                """{"event":${eventBody.replace("\"revision\":1", "\"revision\":0")}}""",
            )
        }
        expectFailure {
            GerinAccountJson.parseCalendarDeleteAck("""{"deleted":false}""", eventId)
        }
        expectFailure {
            GerinAccountJson.parseCalendarDeleteAck("""{"event":$eventBody,"deleted":false}""", eventId)
        }
        GerinAccountJson.parseCalendarDeleteAck("""{"deleted":true}""", eventId)
    }

    private fun expectFailure(block: () -> Unit) {
        try {
            block()
            throw AssertionError("Expected contract failure")
        } catch (expected: AgentContractException) {
            // expected
        } catch (expected: IllegalArgumentException) {
            // request validation
        }
    }
}
