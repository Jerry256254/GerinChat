package cz.kuclab.hertzchat.ui.assistant.agent

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentSendClickGateTest {
    @Test
    fun `repeated taps cannot queue duplicate sends before acceptance`() {
        val gate = AgentSendClickGate()
        val workers = 32
        val ready = CountDownLatch(workers)
        val start = CountDownLatch(1)
        val done = CountDownLatch(workers)
        val winners = AtomicInteger(0)
        val executor = Executors.newFixedThreadPool(workers)
        try {
            repeat(workers) {
                executor.execute {
                    ready.countDown()
                    start.await()
                    if (gate.tryBegin()) winners.incrementAndGet()
                    done.countDown()
                }
            }
            assertTrue(ready.await(5, TimeUnit.SECONDS))
            start.countDown()
            assertTrue(done.await(5, TimeUnit.SECONDS))
        } finally {
            executor.shutdownNow()
        }

        assertEquals(1, winners.get())
        assertTrue(gate.isPending())
        assertFalse(gate.tryBegin())
    }

    @Test
    fun `acceptance or rejection rearms exactly one next send`() {
        val gate = AgentSendClickGate()
        assertTrue(gate.tryBegin())
        gate.finish()
        assertFalse(gate.isPending())
        assertTrue(gate.tryBegin())
        assertFalse(gate.tryBegin())
        gate.finish()
        assertTrue(gate.tryBegin())
    }
}
