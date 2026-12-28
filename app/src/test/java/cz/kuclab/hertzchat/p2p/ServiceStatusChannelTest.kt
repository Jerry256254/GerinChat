package cz.kuclab.hertzchat.p2p

import android.app.NotificationManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class ServiceStatusChannelTest {
    private class FakeStore(vararg existing: Pair<String, Int>) : StatusChannelStore {
        val channels = mutableMapOf(*existing)
        var creations = 0

        override fun exists(id: String) = id in channels

        override fun create(id: String, name: String, importance: Int) {
            creations++
            channels[id] = importance
        }
    }

    @Test
    fun `clean install creates the quietest usable channel once`() {
        val store = FakeStore()
        repeat(3) { ensureStatusChannel(store, "status", "Status") }
        assertEquals(1, store.creations)
        assertEquals(NotificationManager.IMPORTANCE_MIN, store.channels["status"])
    }

    @Test
    fun `channels left by earlier versions or raised by Android stay untouched`() {
        listOf(
            NotificationManager.IMPORTANCE_MIN,
            NotificationManager.IMPORTANCE_NONE,
            NotificationManager.IMPORTANCE_LOW,
        ).forEach { importance ->
            val store = FakeStore("status" to importance)
            ensureStatusChannel(store, "status", "Status")
            assertEquals(0, store.creations)
            assertEquals(importance, store.channels["status"])
        }
    }

    @Test
    fun `a rejected channel operation never reaches the service`() {
        val rejection = SecurityException("Not allowed")
        val store = object : StatusChannelStore {
            override fun exists(id: String) = false
            override fun create(id: String, name: String, importance: Int) = throw rejection
        }
        var reported: RuntimeException? = null
        ensureStatusChannel(store, "status", "Status") { reported = it }
        assertSame(rejection, reported)
    }
}
