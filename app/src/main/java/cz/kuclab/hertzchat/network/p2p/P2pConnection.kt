package cz.kuclab.hertzchat.network.p2p

import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.Socket
import java.net.SocketException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

private const val MAX_FRAME_SIZE = 32 * 1024 * 1024 // generous ceiling against a malicious/corrupt length prefix

/** An I2P destination-to-destination TCP stream is reliable and ordered but has no built-in message boundaries, so every frame gets a 4-byte length prefix. */
class P2pConnection(private val socket: Socket) {
    private val input = DataInputStream(socket.getInputStream())
    private val output = DataOutputStream(socket.getOutputStream())
    private val writeMonitor = Any()

    @Volatile private var closed = false

    init {
        // Latency matters more than nagle-sized batches for interactive chat traffic.
        // Some I2P socket implementations do not expose every option, hence best-effort.
        runCatching { socket.tcpNoDelay = true }
        runCatching { socket.keepAlive = true }
    }

    /** Writes one complete frame. The monitor keeps concurrent length prefixes and payloads from interleaving. */
    fun send(bytes: ByteArray) {
        synchronized(writeMonitor) {
            if (closed) throw SocketException("Connection is closed")
            output.writeInt(bytes.size)
            output.write(bytes)
            output.flush()
        }
    }

    /**
     * Bounded variant of [send]. A coroutine timeout alone cannot interrupt a classic
     * blocking socket write, so the blocking call runs on a single daemon worker while
     * the caller suspends (no caller thread is held). A timeout closes the socket -
     * the only reliable way to release a wedged writer and every waiter - before
     * returning false. Returns true when the frame left, false on timeout or I/O
     * failure; cancellation of the caller propagates CancellationException and closes
     * the socket only while the write is still in flight.
     */
    suspend fun sendWithTimeout(bytes: ByteArray, timeoutMs: Long): Boolean {
        require(timeoutMs > 0)
        val inFlight = AtomicBoolean(true)
        val sent = withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine<Boolean> { cont ->
                cont.invokeOnCancellation {
                    // Release a wedged writer only while the write is still in flight.
                    // The close is handed to the pool so the cancelling thread (possibly
                    // main, via P2pChatService.stop()) never blocks in socket teardown.
                    if (inFlight.get()) writeExecutor.execute { close() }
                }
                if (!cont.isActive) return@suspendCancellableCoroutine
                writeExecutor.execute {
                    val failed = try {
                        send(bytes)
                        false
                    } catch (_: Throwable) {
                        true
                    } finally {
                        inFlight.set(false)
                    }
                    // CancellableContinuation.resume atomically arbitrates success
                    // versus cancellation; a separate isActive check would be a
                    // check-then-act race. If cancellation won, this is a no-op and
                    // the optional handler runs instead of resuming the caller.
                    cont.resume(!failed) { _, _, _ ->
                        if (inFlight.get()) close()
                    }
                }
            }
        }
        if (sent == null) {
            // Timeout: close synchronously before reporting failure - "false" means the
            // connection is dead, and closing is what releases the wedged writer.
            close()
            return false
        }
        return sent
    }

    /** Blocks until a full frame arrives. Throws (typically java.io.EOFException/IOException) when the connection closes. */
    fun receive(): ByteArray {
        val size = input.readInt()
        require(size in 0..MAX_FRAME_SIZE) { "Implausible frame size $size" }
        val bytes = ByteArray(size)
        input.readFully(bytes)
        return bytes
    }

    /**
     * Cancellable variant of [receive] for the read loops. A thread blocked in a
     * classic socket read ignores thread interruption, so the read runs on a single
     * daemon worker while the caller suspends (no caller thread is held), and
     * cancellation releases the reader by closing the socket - the only reliable way.
     * The close is handed to the pool from the cancellation handler, so the cancelling
     * thread (possibly main, via P2pChatService.stop()) never blocks in socket
     * teardown and no lifecycle monitor is held across it. Receive failures propagate
     * as the original exception, exactly like a direct [receive] call. stop()
     * additionally closes every tracked socket on IO as a backstop, so repeated
     * start/stop cannot strand a reader thread on a half-closed socket.
     */
    suspend fun receiveCancellable(): ByteArray {
        val result = suspendCancellableCoroutine<Result<ByteArray>> { cont ->
            val inFlight = AtomicBoolean(true)
            cont.invokeOnCancellation {
                // Close only while a read is actually blocked; a read that already finished
                // must not take the connection down with it.
                if (inFlight.get()) readExecutor.execute { close() }
            }
            if (!cont.isActive) return@suspendCancellableCoroutine
            readExecutor.execute {
                val readResult = runCatching { receive() }
                inFlight.set(false)
                // Resume the Result itself so both success and failure use the
                // atomic CancellableContinuation.resume path. getOrThrow below
                // restores the original I/O exception on the calling coroutine.
                cont.resume(readResult) { _, _, _ ->
                    if (inFlight.get()) close()
                }
            }
        }
        return result.getOrThrow()
    }

    fun close() {
        if (closed) return
        closed = true
        runCatching { socket.close() }
    }

    private companion object {
        // Separate cached pools so a wedged writer can never starve a reader (and vice
        // versa); idle threads are reclaimed after 60s. A wedged socket is closed on
        // timeout/cancellation, so its worker exits instead of accumulating forever.
        val readExecutor = Executors.newCachedThreadPool { runnable ->
            Thread(runnable, "hertz-p2p-reader").apply { isDaemon = true }
        }
        val writeExecutor = Executors.newCachedThreadPool { runnable ->
            Thread(runnable, "hertz-p2p-writer").apply { isDaemon = true }
        }
    }
}
