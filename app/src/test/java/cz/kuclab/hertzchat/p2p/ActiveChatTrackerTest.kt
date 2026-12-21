package cz.kuclab.hertzchat.p2p

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ActiveChatTrackerTest {
    @Test
    fun lateDisposeCannotClearANewerThread() {
        val tracker = ActiveChatTracker()
        tracker.setActiveThread("old")
        tracker.setActiveThread("new")

        tracker.clearActiveThread("old")
        assertEquals("new", tracker.activeThreadId.value)

        tracker.clearActiveThread("new")
        assertNull(tracker.activeThreadId.value)
    }

    @Test
    fun visibilityRequiresBothForegroundAndMatchingThread() {
        val tracker = ActiveChatTracker()
        tracker.setActiveThread("thread")
        assertFalse(tracker.isThreadVisible("thread"))

        tracker.appInForeground.value = true
        assertTrue(tracker.isThreadVisible("thread"))
        assertFalse(tracker.isThreadVisible("other"))
    }
}
