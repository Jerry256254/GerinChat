package cz.kuclab.hertzchat.ui.assistant.agent

import java.util.concurrent.atomic.AtomicBoolean

/**
 * Synchronously rejects repeated send taps until the first payload is accepted
 * into the durable outbox or rejected. StateFlow collection is deliberately not
 * part of this gate: correctness must not depend on a recomposition arriving.
 */
internal class AgentSendClickGate {
    private val pending = AtomicBoolean(false)

    fun tryBegin(): Boolean = pending.compareAndSet(false, true)

    fun finish() {
        pending.set(false)
    }

    fun isPending(): Boolean = pending.get()
}
