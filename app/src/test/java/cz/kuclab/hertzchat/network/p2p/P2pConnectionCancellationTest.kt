package cz.kuclab.hertzchat.network.p2p

import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Real-loopback-Socket tests for [P2pConnection.receiveCancellable]: the blocking
 * read must be releasable by coroutine cancellation, by [P2pConnection.close] and by
 * the peer hanging up - none of them may strand a reader thread. Transport-level
 * pending-socket close (LanTransport/I2pTransport acceptedSockets) needs Android
 * NSD/I2P classes and is covered by device verification instead.
 */
class P2pConnectionCancellationTest {

    /** A connected pair: [first] is wrapped in a P2pConnection, [second] is the peer. */
    private fun socketPair(): Pair<Socket, Socket> {
        val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val client = Socket()
        client.connect(InetSocketAddress(InetAddress.getByName("127.0.0.1"), server.localPort), 2_000)
        val peer = server.accept()
        server.close()
        return client to peer
    }

    private fun awaitTrue(deadlineMs: Long, condition: () -> Boolean): Boolean {
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(deadlineMs)
        while (System.nanoTime() < deadline) {
            if (condition()) return true
            Thread.sleep(20)
        }
        return condition()
    }

    @Test
    fun receiveCancellableDeliversFrameFromRealSocket() = runBlocking {
        val (client, peer) = socketPair()
        val connection = P2pConnection(client)
        val payload = byteArrayOf(1, 2, 3, 4)
        Thread {
            val out = DataOutputStream(peer.getOutputStream())
            out.writeInt(payload.size)
            out.write(payload)
            out.flush()
        }.start()

        val received = withTimeout(3_000) { connection.receiveCancellable() }

        assertArrayEquals(payload, received)
        connection.close()
        peer.close()
    }

    @Test
    fun cancellingBlockedReceiveReleasesReaderAndClosesSocket() = runBlocking {
        val (client, peer) = socketPair()
        val connection = P2pConnection(client)
        val job = launch(Dispatchers.IO) { connection.receiveCancellable() }
        Thread.sleep(300) // let the read block in readInt()

        job.cancel()
        withTimeout(3_000) { job.join() }

        assertTrue("cancelled read coroutine must complete", job.isCancelled)
        assertTrue(
            "cancellation must close the socket to release the blocked reader",
            awaitTrue(3_000) { client.isClosed },
        )
        connection.close()
        peer.close()
    }

    @Test
    fun closeReleasesBlockedReceive() = runBlocking {
        val (client, peer) = socketPair()
        val connection = P2pConnection(client)
        val completed = AtomicBoolean(false)
        val job = launch(Dispatchers.IO) {
            try {
                connection.receiveCancellable()
            } catch (_: Exception) {
                // expected: the socket was closed under the reader
            }
            completed.set(true)
        }
        Thread.sleep(300) // let the read block in readInt()

        connection.close()
        withTimeout(3_000) { job.join() }

        assertTrue("blocked read must end when the connection is closed", completed.get())
        peer.close()
    }

    @Test
    fun peerHangupEndsBlockedReceive() = runBlocking {
        val (client, peer) = socketPair()
        val connection = P2pConnection(client)
        val completed = AtomicBoolean(false)
        val job = launch(Dispatchers.IO) {
            try {
                connection.receiveCancellable()
            } catch (_: Exception) {
                // expected: EOF/socket error from the peer hanging up
            }
            completed.set(true)
        }
        Thread.sleep(300) // let the read block in readInt()

        peer.close()
        withTimeout(3_000) { job.join() }

        assertTrue("blocked read must end when the peer hangs up", completed.get())
        connection.close()
    }

    /**
     * Deterministic (latch-driven, no sleeps) test of the cancellation path of
     * [P2pConnection.sendWithTimeout] - distinct from the timeout path: the write is
     * confirmed in flight via a latch, then the caller is cancelled. The wedged writer
     * must be released by the socket close and the caller must see cancellation.
     */
    @Test
    fun cancellingSendWithTimeoutClosesSocketAndPropagatesCancellation() = runBlocking {
        val socket = BlockingWriteSocket()
        val connection = P2pConnection(socket)
        val job = launch(Dispatchers.IO) {
            connection.sendWithTimeout(ByteArray(32), timeoutMs = 60_000)
        }
        assertTrue("write must be in flight before cancelling", socket.awaitWriteStarted(2_000))

        job.cancel()
        withTimeout(3_000) { job.join() }

        assertTrue("cancelled send must complete as cancelled", job.isCancelled)
        assertTrue("cancellation must close the socket to release the wedged writer", socket.awaitClosed(2_000))
        connection.close()
    }

    @Test
    fun sendWithTimeoutStillDeliversFrameOverRealSocket() = runBlocking {
        val (client, peer) = socketPair()
        val connection = P2pConnection(client)
        val payload = byteArrayOf(9, 8, 7)

        val sent = withTimeout(3_000) { connection.sendWithTimeout(payload, 1_000) }

        assertTrue(sent)
        val input = DataInputStream(peer.getInputStream())
        assertEquals(payload.size, input.readInt())
        val buf = ByteArray(payload.size)
        input.readFully(buf)
        assertArrayEquals(payload, buf)
        connection.close()
        peer.close()
    }

    /** A socket whose writes block until [close] releases them; latches make the test deterministic. */
    private class BlockingWriteSocket : Socket() {
        private val closed = AtomicBoolean(false)
        private val writeStarted = CountDownLatch(1)
        private val released = CountDownLatch(1)

        override fun getInputStream() = ByteArrayInputStream(ByteArray(0))
        override fun getOutputStream() = object : OutputStream() {
            override fun write(b: Int) = awaitRelease()
            override fun write(b: ByteArray, off: Int, len: Int) = awaitRelease()

            private fun awaitRelease() {
                writeStarted.countDown()
                released.await(5, TimeUnit.SECONDS)
            }
        }

        override fun close() {
            closed.set(true)
            released.countDown()
        }

        override fun isClosed(): Boolean = closed.get()

        fun awaitWriteStarted(timeoutMs: Long): Boolean = writeStarted.await(timeoutMs, TimeUnit.MILLISECONDS)

        fun awaitClosed(timeoutMs: Long): Boolean {
            val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
            while (System.nanoTime() < deadline) {
                if (closed.get()) return true
                Thread.sleep(10)
            }
            return closed.get()
        }
    }
}
