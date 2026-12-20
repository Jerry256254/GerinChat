package cz.kuclab.hertzchat.data.repository

import androidx.annotation.MainThread
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Keeps typing immediate while coalescing SharedPreferences writes on IO.
 * A generation check prevents an older delayed write or send-clear from
 * overwriting a newer draft. [flush] is for ViewModel.onCleared only.
 */
class DebouncedDraftSaver(
    private val store: DraftStore,
    private val threadId: String,
    private val scope: CoroutineScope,
    private val delayMs: Long = 300L,
) {
    private val generation = AtomicLong()
    private val writeLock = Any()
    private var pendingWrite: Job? = null

    /** True only while the user has not changed or cleared the draft yet. */
    fun canRestore(): Boolean = generation.get() == 0L

    @MainThread
    fun save(text: String) {
        val ticket = synchronized(writeLock) {
            pendingWrite?.cancel()
            generation.incrementAndGet()
        }
        pendingWrite = scope.launch(Dispatchers.IO) {
            delay(delayMs)
            writeIfCurrent(ticket) { store.set(threadId, text) }
        }
    }

    @MainThread
    fun clear() {
        val ticket = synchronized(writeLock) {
            pendingWrite?.cancel()
            generation.incrementAndGet()
        }
        pendingWrite = scope.launch(Dispatchers.IO) {
            writeIfCurrent(ticket) { store.clear(threadId) }
        }
    }

    @MainThread
    fun flush(text: String) {
        synchronized(writeLock) {
            generation.incrementAndGet()
            pendingWrite?.cancel()
            // SharedPreferences.apply updates memory immediately and schedules its
            // disk write; this infrequent lifecycle flush must not lose the draft.
            store.set(threadId, text)
        }
    }

    private fun writeIfCurrent(ticket: Long, write: () -> Unit) {
        synchronized(writeLock) {
            if (generation.get() == ticket) write()
        }
    }
}
