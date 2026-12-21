package cz.kuclab.hertzchat.network.p2p

import android.app.Application
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import cz.kuclab.hertzchat.R
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

private const val SERVICE_TYPE = "_hertzchat._tcp."
private const val ATTR_CONTACT_ID = "cid"
private const val CONNECT_TIMEOUT_MS = 4_000

/**
 * Finds and connects to contacts on the same local network (same Wi-Fi or hotspot)
 * with genuinely zero infrastructure - no server, no bootstrap host, no reseed, not
 * even an internet connection. Each device announces itself over mDNS/DNS-SD (the
 * same mechanism printers and Chromecasts use) and connects directly by IP.
 *
 * This is the one configuration where "no servers at all" is literally true. Over
 * the internet it can't work - two phones behind different NATs have no way to find
 * each other without *something* in the middle - which is what [I2pTransport] is
 * for. The two run side by side: LAN is tried first because it's faster and works
 * offline, I2P covers everything else.
 *
 * Sockets handed out here are plain [Socket]s carrying the exact same length-prefixed
 * frames as I2P ones, so everything above this layer (Signal sessions, media chunking,
 * delivery state) is identical and transport-agnostic.
 */
@Singleton
class LanTransport @Inject constructor(
    private val app: Application,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val nsdManager by lazy { app.getSystemService(android.content.Context.NSD_SERVICE) as NsdManager }

    /**
     * Guards [generation] and every published field below. The NSD register/discover/
     * resolve calls are placed inside this lock (they are fire-and-forget binder calls
     * that return once queued, with results delivered later via callbacks), so [stop]
     * can never slip between a generation check and the call - a registration that
     * lands after stop is impossible by construction, not just unlikely.
     */
    private val lifecycleLock = Any()

    /** Monotonically increasing lifecycle; only the latest generation may publish state, call NSD or mutate peers. */
    @Volatile private var generation = 0L

    @Volatile private var serverSocket: ServerSocket? = null
    private var registrationListener: NsdManager.RegistrationListener? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    /** Accepted sockets not yet collected by the upper layer - closed on stop so buffered/pre-HELLO sockets never leak. */
    private val acceptedSockets = ConcurrentHashMap.newKeySet<Socket>()

    /** contactId -> last known address on this network. */
    private val peers = ConcurrentHashMap<String, InetSocketAddress>()
    private val serviceNames = ConcurrentHashMap<String, String>()

    private val _peerCount = MutableStateFlow(0)
    val peerCount: StateFlow<Int> = _peerCount

    private val _incomingConnections = MutableSharedFlow<Socket>(extraBufferCapacity = 16)
    val incomingConnections: SharedFlow<Socket> = _incomingConnections

    /** True while [gen] is still the latest lifecycle; stale work must no-op. */
    private fun isCurrent(gen: Long): Boolean = generation == gen

    /**
     * Asynchronous: bumps the generation under [lifecycleLock] and hands the actual
     * ServerSocket/NSD work to the IO scope, so the caller (P2pChatService.start(),
     * possibly holding its own lock) never runs socket or binder calls. Only the
     * latest generation may publish anything - a start superseded by a stop/start
     * closes what it created instead of leaking it.
     */
    fun start(myContactId: String) {
        val gen = synchronized(lifecycleLock) {
            if (serverSocket != null) return
            ++generation
        }
        scope.launch { startLocked(gen, myContactId) }
    }

    private fun startLocked(gen: Long, myContactId: String) {
        val socket = runCatching { ServerSocket(0) }.getOrNull() ?: return
        val published = synchronized(lifecycleLock) {
            if (!isCurrent(gen)) {
                false
            } else {
                serverSocket = socket
                true
            }
        }
        if (!published) {
            // Superseded while starting - close rather than leak.
            runCatching { socket.close() }
            return
        }
        acceptLoop(socket, gen)
        register(myContactId, socket.localPort, gen)
        discover(myContactId, gen)
    }

    private fun acceptLoop(socket: ServerSocket, gen: Long) {
        scope.launch {
            while (true) {
                val incoming = runCatching { socket.accept() }.getOrNull() ?: break
                acceptedSockets += incoming
                // Generation check and emission are one critical section. stop()
                // takes the same lock, so it cannot slip between the check and
                // tryEmit and leave a newly published socket outside its snapshot.
                val emitted = synchronized(lifecycleLock) {
                    if (!isCurrent(gen) || serverSocket !== socket) {
                        acceptedSockets -= incoming
                        false
                    } else {
                        _incomingConnections.tryEmit(incoming).also { success ->
                            if (!success) acceptedSockets -= incoming
                        }
                    }
                }
                if (!emitted) {
                    val stale = !isCurrent(gen) || serverSocket !== socket
                    runCatching { incoming.close() }
                    if (stale) break
                }
            }
        }
    }

    /** Called by the upper layer when it takes ownership of an accepted socket. */
    internal fun releaseAccepted(socket: Socket) {
        acceptedSockets -= socket
    }

    private fun register(myContactId: String, port: Int, gen: Long) {
        val info = NsdServiceInfo().apply {
            // The service name is only a display label and gets renamed on collision;
            // the contactId in the attributes is what peers actually match on.
            serviceName = "Gerin-" + myContactId.take(8)
            serviceType = SERVICE_TYPE
            this.port = port
            setAttribute(ATTR_CONTACT_ID, myContactId)
        }
        // Every callback is generation-gated: a callback arriving after stop() (or
        // after a superseding start) must not touch state or place further NSD calls.
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo?) { if (!isCurrent(gen)) return }
            override fun onRegistrationFailed(info: NsdServiceInfo?, errorCode: Int) { if (!isCurrent(gen)) return }
            override fun onServiceUnregistered(info: NsdServiceInfo?) { if (!isCurrent(gen)) return }
            override fun onUnregistrationFailed(info: NsdServiceInfo?, errorCode: Int) { if (!isCurrent(gen)) return }
        }
        // Publish the listener and place the binder call in the same critical section:
        // stop() either snapshots this listener for unregister (the call happened
        // first) or invalidates the generation first (the call is skipped).
        synchronized(lifecycleLock) {
            if (!isCurrent(gen)) return
            registrationListener = listener
            runCatching { nsdManager.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) }
        }
    }

    private fun discover(myContactId: String, gen: Long) {
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String?) { if (!isCurrent(gen)) return }
            override fun onDiscoveryStopped(serviceType: String?) { if (!isCurrent(gen)) return }
            override fun onStartDiscoveryFailed(serviceType: String?, errorCode: Int) { if (!isCurrent(gen)) return }
            override fun onStopDiscoveryFailed(serviceType: String?, errorCode: Int) { if (!isCurrent(gen)) return }

            override fun onServiceFound(info: NsdServiceInfo?) {
                if (!isCurrent(gen)) return
                if (info == null || info.serviceType?.contains("hertzchat") != true) return
                resolve(info, myContactId, gen)
            }

            override fun onServiceLost(info: NsdServiceInfo?) {
                val name = info?.serviceName ?: return
                synchronized(lifecycleLock) {
                    if (!isCurrent(gen)) return
                    val contactId = serviceNames.remove(name) ?: return
                    peers.remove(contactId)
                    _peerCount.value = peers.size
                }
            }
        }
        synchronized(lifecycleLock) {
            if (!isCurrent(gen)) return
            discoveryListener = listener
            runCatching { nsdManager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener) }
        }
    }

    // NsdServiceInfo.host and resolveService() are deprecated in favour of
    // getHostAddresses()/registerServiceInfoCallback(), which only exist on API 34+.
    // minSdk here is 26, so the deprecated pair is the only version that works on every
    // device the app supports - revisit if minSdk ever reaches 34.
    @Suppress("DEPRECATION")
    private fun resolve(info: NsdServiceInfo, myContactId: String, gen: Long) {
        val resolveListener = object : NsdManager.ResolveListener {
            override fun onResolveFailed(info: NsdServiceInfo?, errorCode: Int) { if (!isCurrent(gen)) return }
            override fun onServiceResolved(resolved: NsdServiceInfo?) {
                resolved ?: return
                val contactId = resolved.attributes[ATTR_CONTACT_ID]?.toString(Charsets.UTF_8) ?: return
                if (contactId == myContactId) return // our own announcement echoed back
                val host = resolved.host ?: return
                synchronized(lifecycleLock) {
                    if (!isCurrent(gen)) return
                    resolved.serviceName?.let { serviceNames[it] = contactId }
                    peers[contactId] = InetSocketAddress(host, resolved.port)
                    _peerCount.value = peers.size
                }
            }
        }
        // Same atomicity as register/discover: no resolve call may land after stop().
        synchronized(lifecycleLock) {
            if (!isCurrent(gen)) return
            runCatching { nsdManager.resolveService(info, resolveListener) }
        }
    }

    /** Non-null when this contact is reachable on the current local network. */
    fun addressFor(contactId: String): InetSocketAddress? = peers[contactId]

    /**
     * Whether [contactId] was actually announced at [address] on this network.
     *
     * An I2P destination is cryptographic proof of who dialled us; a plain LAN socket
     * carries no such proof, so an inbound peer claiming to be a given contact has to at
     * least be coming from the address mDNS advertised for them. Without this check
     * anyone on the same Wi-Fi could claim a contact's identity and swallow the messages
     * meant for them - they could never read any (everything is Signal-encrypted to the
     * real contact's keys) but they could stop them arriving.
     */
    fun matchesDiscovered(contactId: String, address: java.net.InetAddress?): Boolean {
        address ?: return false
        return peers[contactId]?.address == address
    }

    /** Opens a direct LAN socket, or throws if that contact isn't on this network right now. */
    fun connectTo(contactId: String): Socket {
        val address = peers[contactId] ?: error(app.getString(R.string.network_contact_not_lan))
        return Socket().apply { connect(address, CONNECT_TIMEOUT_MS) }
    }

    /**
     * Synchronously invalidates the generation and snapshots every published resource
     * under [lifecycleLock] - so no late socket, listener, peer or registration can
     * appear afterwards - then closes/unregisters on IO. The caller is often main
     * (via P2pChatService.stop() in onDestroy) and must not wait on teardown.
     */
    fun stop() {
        val snapshot = synchronized(lifecycleLock) {
            generation++ // invalidate: stale callbacks, accept loops and NSD calls no-op
            val s = StopSnapshot(
                serverSocket = serverSocket,
                registration = registrationListener,
                discovery = discoveryListener,
                accepted = acceptedSockets.toList(),
            )
            serverSocket = null
            registrationListener = null
            discoveryListener = null
            acceptedSockets.clear()
            peers.clear()
            serviceNames.clear()
            _peerCount.value = 0
            s
        }
        scope.launch {
            runCatching { snapshot.registration?.let { nsdManager.unregisterService(it) } }
            runCatching { snapshot.discovery?.let { nsdManager.stopServiceDiscovery(it) } }
            runCatching { snapshot.serverSocket?.close() }
            snapshot.accepted.forEach { runCatching { it.close() } }
        }
    }

    private data class StopSnapshot(
        val serverSocket: ServerSocket?,
        val registration: NsdManager.RegistrationListener?,
        val discovery: NsdManager.DiscoveryListener?,
        val accepted: List<Socket>,
    )
}
