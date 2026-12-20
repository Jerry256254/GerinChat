package cz.kuclab.hertzchat.network.p2p

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class P2pConnectionTest {
    @Test
    fun sendWritesOneLengthPrefixedFrame() {
        val wire = ByteArrayOutputStream()
        val socket = object : Socket() {
            override fun getInputStream() = ByteArrayInputStream(ByteArray(0))
            override fun getOutputStream() = wire
        }
        val connection = P2pConnection(socket)
        val payload = byteArrayOf(1, 2, 3, 4)

        connection.send(payload)

        val framed = wire.toByteArray()
        assertArrayEquals(byteArrayOf(0, 0, 0, 4, 1, 2, 3, 4), framed)
        connection.close()
    }

    @Test
    fun blockingWriteTimesOutAndClosesSocket() = runBlocking {
        val socket = BlockingSocket()
        val connection = P2pConnection(socket)
        val startedAt = System.nanoTime()

        val result = withTimeout(2_000) {
            connection.sendWithTimeout(ByteArray(32), timeoutMs = 100)
        }
        val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt)

        assertFalse(result)
        assertTrue("timeout must close the wedged socket", socket.closed.get())
        assertTrue("timeout took ${elapsedMs}ms", elapsedMs < 1_500)
        connection.close()
    }

    private class BlockingSocket : Socket() {
        val closed = AtomicBoolean(false)
        private val released = CountDownLatch(1)

        override fun getInputStream() = ByteArrayInputStream(ByteArray(0))
        override fun getOutputStream() = object : OutputStream() {
            override fun write(b: Int) = awaitRelease()
            override fun write(b: ByteArray, off: Int, len: Int) = awaitRelease()

            private fun awaitRelease() {
                released.await(2, TimeUnit.SECONDS)
            }
        }

        override fun close() {
            closed.set(true)
            released.countDown()
        }

        override fun isClosed(): Boolean = closed.get()
    }
}
