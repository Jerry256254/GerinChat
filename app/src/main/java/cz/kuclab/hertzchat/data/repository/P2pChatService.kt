package cz.kuclab.hertzchat.data.repository

import android.content.Context
import android.util.Base64
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.crypto.EncryptedEnvelope
import cz.kuclab.hertzchat.crypto.IdentityKeyManager
import cz.kuclab.hertzchat.crypto.MessageCipher
import cz.kuclab.hertzchat.crypto.RoomSignalProtocolStore
import cz.kuclab.hertzchat.crypto.toPreKeyBundle
import cz.kuclab.hertzchat.crypto.toWire
import cz.kuclab.hertzchat.data.db.ContactDao
import cz.kuclab.hertzchat.data.db.ContactEntity
import cz.kuclab.hertzchat.data.db.DeliveryState
import cz.kuclab.hertzchat.data.db.GroupDao
import cz.kuclab.hertzchat.data.db.GroupEntity
import cz.kuclab.hertzchat.data.db.GroupMemberDao
import cz.kuclab.hertzchat.data.db.GroupMemberEntity
import cz.kuclab.hertzchat.data.db.MessageDao
import cz.kuclab.hertzchat.data.db.MessageEntity
import cz.kuclab.hertzchat.data.db.MessageType
import cz.kuclab.hertzchat.data.model.ChatPayload
import cz.kuclab.hertzchat.data.model.MessageBatch
import cz.kuclab.hertzchat.data.model.MessageSequencer
import cz.kuclab.hertzchat.data.model.PayloadKind
import cz.kuclab.hertzchat.media.FileChunks
import cz.kuclab.hertzchat.media.ImageEditor
import cz.kuclab.hertzchat.media.MediaCrypto
import cz.kuclab.hertzchat.media.MediaStorage
import cz.kuclab.hertzchat.network.p2p.FriendRequestPayload
import cz.kuclab.hertzchat.network.p2p.FriendResponsePayload
import cz.kuclab.hertzchat.network.p2p.HertzId
import cz.kuclab.hertzchat.network.p2p.I2pState
import cz.kuclab.hertzchat.network.p2p.I2pTransport
import cz.kuclab.hertzchat.network.p2p.LanTransport
import cz.kuclab.hertzchat.network.p2p.P2pConnection
import java.io.File
import java.io.RandomAccessFile
import java.net.Socket
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.coroutines.resume
import org.signal.libsignal.protocol.IdentityKey
import org.signal.libsignal.protocol.SignalProtocolAddress

// Wire framing prefix byte for the length-prefixed frames sent over a P2pConnection.
private const val FRAME_HELLO: Byte = 0
private const val FRAME_MESSAGE: Byte = 1
private const val FRAME_PREKEY: Byte = 2
private const val FRAME_MEDIA_CHUNK: Byte = 3
private const val FRAME_FRIEND_REQUEST: Byte = 4
private const val FRAME_FRIEND_RESPONSE: Byte = 5

private const val RETRY_INTERVAL_MS = 15_000L
/** Idle backoff keeps background database wake-ups low; network events still flush immediately. */
private const val IDLE_RETRY_INTERVAL_MS = 60_000L
/** Idle open connections get a tiny ping on this cadence, so tunnels and NAT bindings stay warm instead of dying between messages. */
private const val HEARTBEAT_MS = 180_000L
/** A send that doesn't leave the device within this long is treated as a dead connection and re-dialled, instead of blocking behind TCP retransmits. */
private const val SEND_TIMEOUT_MS = 12_000L
/** A stale cached socket for an interactive payload gets a shorter chance before redial; media chunks keep the full timeout. */
private const val CACHED_SEND_TIMEOUT_MS = 4_000L
/** A SENT text unacked past this age gets its payload re-sent to solicit a fresh receipt (idempotent - the receiver just re-acks). */
private const val ACK_RESOLICIT_MS = 30_000L
/** Media is much more expensive to repeat, so an lost media ack backs off further before a full re-stream. */
private const val MEDIA_ACK_RESOLICIT_MS = 120_000L
private const val RETRY_BACKOFF_MAX_MS = 5 * 60_000L
private const val RETRY_LANE_LIMIT = 50
/** Incoming transfers with no progress past this age are discarded (their file handle closed, partial file deleted). */
private const val STALE_TRANSFER_MS = 30 * 60_000L
/** Attempts per chunk before the whole transfer is abandoned - re-dialing between attempts. */
private const val CHUNK_ATTEMPTS = 5
/** Friend requests are re-sent until accepted or this old - then they expire quietly. */
private const val REQUEST_EXPIRY_MS = 7 * 24 * 60 * 60_000L
/** Chunks buffered for transfers whose control payload hasn't arrived yet, per transfer - past this the sender is presumed broken and extras drop. */
private const val PENDING_CHUNKS_CAP = 16
private const val PENDING_CHUNK_IDS_CAP = 16
private const val MAX_INCOMING_TRANSFERS = 32
/** How many recent 1:1 contacts get pre-dialled the moment I2P connects (see [P2pChatService.warmRecentContacts]). */
private const val WARMUP_CONTACTS = 4

data class IncomingFriendRequest(val contactId: String, val nickname: String, val request: FriendRequestPayload)

sealed interface ChatServiceEvent {
    data class FriendRequestReceived(val request: IncomingFriendRequest) : ChatServiceEvent
    data class MessageReceived(val threadId: String, val message: MessageEntity) : ChatServiceEvent
}

/**
 * Orchestrates LAN + I2P transport and per-contact Signal encryption.
 * Message/media bytes travel only between the two devices over those transports;
 * the optional ntfy wake-up service carries empty pings, never message content.
 */
@Singleton
class P2pChatService @Inject constructor(
    @ApplicationContext private val context: Context,
    private val identityKeyManager: IdentityKeyManager,
    private val protocolStore: RoomSignalProtocolStore,
    private val contactDao: ContactDao,
    private val messageDao: MessageDao,
    private val groupDao: GroupDao,
    private val groupMemberDao: GroupMemberDao,
    private val mediaStorage: MediaStorage,
    private val i2pTransport: I2pTransport,
    private val lanTransport: LanTransport,
    private val settingsRepository: SettingsRepository,
    private val pushPinger: cz.kuclab.hertzchat.p2p.PushPinger,
) {
    private val json = Json { ignoreUnknownKeys = true }
    /** Process-lifetime scope for one-off database writes and queued sends. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** Recreated for every start and cancelled on stop, so collectors never accumulate. */
    @Volatile private var lifecycleScope: CoroutineScope? = null

    /**
     * Sockets we dialled, by contact - the send path. Kept strictly separate from
     * [incomingConnections]: the old single slot let an inbound dial evict (and close)
     * our outbound socket mid-write, which read exactly as "receiving works but
     * sending is stuck" whenever both sides talked at once.
     */
    private val outgoingConnections = java.util.concurrent.ConcurrentHashMap<String, P2pConnection>()
    /** Sockets peers dialled to us, by contact - the receive path. Never used for sending. */
    private val incomingConnections = java.util.concurrent.ConcurrentHashMap<String, P2pConnection>()
    /**
     * Every accepted inbound socket from the moment we collect it until its read loop
     * ends - including pre-HELLO sockets that are not in [incomingConnections] yet.
     * [stop] closes these so no accepted socket (or its blocked reader) ever leaks.
     */
    private val pendingSockets = java.util.concurrent.ConcurrentHashMap.newKeySet<Socket>()
    private val ciphers = ConcurrentHashMap<String, MessageCipher>()
    /** Serializes retry sweeps - the loop, the event-driven flushes and a manual send may all fire at once. */
    private val retryMutex = Mutex()
    private val retryAttempts = ConcurrentHashMap<String, Int>()
    private val retryNotBefore = ConcurrentHashMap<String, Long>()
    /** One dial at a time per contact - parallel dials evict each other's connections mid-write (see [sendFrameTo]). */
    private val dialMutexes = java.util.concurrent.ConcurrentHashMap<String, Mutex>()
    private fun dialMutexFor(contactId: String): Mutex = dialMutexes.getOrPut(contactId) { Mutex() }
    /** Avatar hashes already pull-requested per contact - stops every incoming message re-requesting the same photo while its transfer is still in flight. */
    private val requestedAvatarHashes = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val sentProfileStamps = ConcurrentHashMap<String, Pair<String, String?>>()
    private val localAvatarStamps = ConcurrentHashMap<String, Pair<String, String?>>()
    private val groupSyncFingerprints = ConcurrentHashMap<String, Int>()
    @Volatile private var cachedAvatarHash: String? = null
    @Volatile private var cachedAvatarHashValid = false


    val i2pState: StateFlow<I2pState> get() = i2pTransport.state
    val bootstrapPercent: StateFlow<Int> get() = i2pTransport.bootstrapPercent
    val bootstrapLabel: StateFlow<String?> get() = i2pTransport.bootstrapLabel
    val i2pDestination: StateFlow<String?> get() = i2pTransport.i2pDestination
    val i2pError: StateFlow<String?> get() = i2pTransport.error
    val i2pDiagnostics: StateFlow<String?> get() = i2pTransport.diagnostics
    val lanPeerCount: StateFlow<Int> get() = lanTransport.peerCount

    /** Retries starting the I2P router after a previous failure (e.g. no internet at the time). */
    fun retryI2p() {
        i2pTransport.start(identityKeyManager.i2pPrivateKey) { newKey -> identityKeyManager.i2pPrivateKey = newKey }
    }

    private val _incomingRequests = MutableStateFlow<List<IncomingFriendRequest>>(emptyList())
    val incomingRequests: StateFlow<List<IncomingFriendRequest>> = _incomingRequests

    private val _events = MutableSharedFlow<ChatServiceEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<ChatServiceEvent> = _events

    @Volatile private var blockedContactIds: Set<String> = emptySet()
    @Volatile private var started = false

    internal fun nextSeq(sentAtMs: Long): Long = MessageSequencer.next(sentAtMs)

    private data class IncomingTransfer(
        val contactId: String,
        /** Where the finished message belongs - the group for group media, otherwise the sender's 1:1 thread. */
        val threadId: String,
        /** Non-null only for group media, so the bubble can be attributed to the member who sent it. */
        val senderContactId: String?,
        val messageId: String,
        /** The control payload's own timestamp/sequence - the bubble sorts by *send* order, not by when its last byte landed. */
        val sentAt: Long,
        val seq: Long,
        val kind: PayloadKind,
        val key: ByteArray,
        val nonceSalt: ByteArray,
        val chunkCount: Int,
        val mimeType: String,
        val fileName: String?,
        val durationMs: Long?,
        val batchId: String?,
        val batchIndex: Int,
        val batchTotal: Int,
        val outputFile: File,
        val out: RandomAccessFile,
        /** Which chunk indexes already landed - retried chunks would otherwise "complete" a transfer early with holes. */
        val receivedIndices: MutableSet<Int> = mutableSetOf(),
        val startedAt: Long = System.currentTimeMillis(),
    )

    private val incomingTransfers = ConcurrentHashMap<String, IncomingTransfer>()

    /** What [stop] marked for teardown; the blocking closes run on IO outside the lifecycle monitor. */
    private data class TeardownSnapshot(
        val outgoing: List<P2pConnection>,
        val incoming: List<P2pConnection>,
        val pending: List<Socket>,
        val transfers: List<IncomingTransfer>,
    )

    private data class PendingChunks(
        val contactId: String,
        val startedAt: Long = System.currentTimeMillis(),
        val chunks: MutableMap<Int, ByteArray> = mutableMapOf(),
    )
    /** Chunks that beat their control payload here - held until it arrives (or they go stale), never dropped on the floor. */
    private val pendingChunks = ConcurrentHashMap<String, PendingChunks>()

    @Synchronized
    fun start() {
        if (started) return
        started = true
        val lifecycle = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        lifecycleScope = lifecycle

        lifecycle.launch { contactDao.observeBlocked().collect { blocked -> blockedContactIds = blocked.map { it.contactId }.toSet() } }
        lifecycle.launch {
            i2pTransport.i2pDestination.collect { address -> if (address != null) identityKeyManager.i2pDestination = address }
        }
        lifecycle.launch {
            i2pTransport.incomingConnections.collect { socket -> handleIncomingSocket(socket, viaLan = false) }
        }
        lifecycle.launch {
            lanTransport.incomingConnections.collect { socket -> handleIncomingSocket(socket, viaLan = true) }
        }
        lifecycle.launch { retryPendingLoop() }
        lifecycle.launch { heartbeatLoop() }
        // Event-driven flushes: the moment the network (or a specific peer)
        // proves reachable, anything waiting goes out immediately instead of
        // sitting until the next retry tick.
        lifecycle.launch {
            // StateFlow already drops consecutive repeats, so this only fires
            // on genuine transitions into CONNECTED.
            i2pTransport.state.collect { state ->
                if (state == I2pState.CONNECTED) {
                    runCatching { retryPendingNow() }
                    runCatching { retryPendingRequests() }
                    // Just joined the network - push who we are to whoever is
                    // already online, so a changed name/photo propagates on
                    // connect instead of waiting for the next message.
                    broadcastProfile()
                    // And pre-dial the most recent contacts, so the first
                    // message after a cold start finds live sockets.
                    warmRecentContacts()
                }
            }
        }
        lifecycle.launch {
            lanTransport.peerCount.collect {
                runCatching { retryPendingNow() }
            }
        }
        lifecycle.launch {
            ensureSelfContact()
            // Backfill our own destination once I2P opens it, so the self entry isn't
            // left permanently address-less on the very first run.
            val destination = i2pTransport.i2pDestination.first { !it.isNullOrBlank() } ?: return@launch
            val myId = identityKeyManager.contactId()
            contactDao.find(myId)?.takeIf { it.i2pDestination.isBlank() }?.let {
                contactDao.update(it.copy(i2pDestination = destination))
            }
        }

        i2pTransport.start(identityKeyManager.i2pPrivateKey) { newKey -> identityKeyManager.i2pPrivateKey = newKey }
        lanTransport.start(identityKeyManager.contactId())
    }

    /**
     * A note to yourself has already arrived the moment it's written to the local
     * database - the "recipient" is this very device. Routing it out through I2P and
     * back would leave it sitting at "waiting for the recipient to come online" for
     * as long as the loopback takes (and forever if it never completes).
     */
    private fun isSelf(contactId: String): Boolean = contactId == identityKeyManager.contactId()

    /**
     * Everyone has themselves in their contacts, the way "Message yourself" works
     * elsewhere - and unconditionally, from the first launch onward.
     *
     * This used to run the full friend-request pipeline against our own Gerin ID once
     * I2P reached CONNECTED, to establish a genuine Signal session rather than a
     * shortcut. That session buys nothing now that notes to self are delivered locally
     * (see [isSelf]) and it cost the entry outright whenever the network never got
     * there: no I2P, no self contact. Writing the row directly needs neither the
     * network nor a destination, so the contact is simply always present.
     */
    private suspend fun ensureSelfContact() {
        val myId = identityKeyManager.contactId()
        if (contactDao.find(myId) != null) return
        contactDao.upsert(
            ContactEntity(
                contactId = myId,
                nickname = identityKeyManager.nickname,
                identityKeyBytes = identityKeyManager.identityKeyPair().publicKey.serialize(),
                // Filled in once I2P opens our destination; nothing is ever dialled for
                // a note to self, so an empty address here changes nothing.
                i2pDestination = i2pTransport.i2pDestination.value.orEmpty(),
                addedAt = System.currentTimeMillis(),
            ),
        )
    }

    /**
     * Non-blocking teardown. Synchronously: mark stopped, cancel the lifecycle scope
     * and snapshot every tracked connection/socket/transfer. The blocking closes
     * (sockets, transfer file handles) then run on IO, and the transports finish their
     * own teardown (router.shutdown() can join shutdown tasks for up to a minute) on
     * their IO scopes as well - so the caller, often main in
     * [cz.kuclab.hertzchat.p2p.P2pForegroundService.onDestroy], never waits on it and
     * no lifecycle monitor is held across router.shutdown()/socket close.
     */
    fun stop() {
        val teardown = synchronized(this) {
            if (!started) return
            started = false
            val lifecycle = lifecycleScope
            lifecycleScope = null
            val snapshot = TeardownSnapshot(
                outgoing = outgoingConnections.values.toList().also { outgoingConnections.clear() },
                incoming = incomingConnections.values.toList().also { incomingConnections.clear() },
                pending = pendingSockets.toList().also { pendingSockets.clear() },
                transfers = incomingTransfers.values.toList().also { incomingTransfers.clear() },
            )
            pendingChunks.clear()
            // Synchronous cancellation: receiveCancellable's cancellation handler hands
            // its socket close to the worker pool, so this never blocks the caller.
            lifecycle?.cancel()
            // Both transports snapshot under their own lock and finish teardown on IO,
            // so these calls are non-blocking; running them under this lock keeps a
            // concurrent start() from interleaving its transport start between our
            // marking and these calls.
            i2pTransport.stop()
            lanTransport.stop()
            snapshot
        }
        scope.launch {
            teardown.outgoing.forEach { runCatching { it.close() } }
            teardown.incoming.forEach { runCatching { it.close() } }
            teardown.pending.forEach { runCatching { it.close() } }
            teardown.transfers.forEach { runCatching { it.out.close() } }
        }
    }

    private fun cipherFor(contactId: String): MessageCipher =
        ciphers.computeIfAbsent(contactId) { MessageCipher(protocolStore, it) }

    // --- Identity / friend requests ---

    /** Null until I2P has opened our destination - there's no usable Gerin ID to share before that. */
    fun myHertzId(): HertzId? {
        val address = i2pTransport.i2pDestination.value ?: return null
        return HertzId(
            contactId = identityKeyManager.contactId(),
            nickname = identityKeyManager.nickname,
            identityKeyBase64 = Base64.encodeToString(identityKeyManager.identityKeyPair().publicKey.serialize(), Base64.NO_WRAP),
            i2pDestination = address,
        )
    }

    /** Result carries a human-readable reason on failure, since "nothing happened" after scanning a QR code is a bad silent failure mode. */
    suspend fun sendFriendRequest(target: HertzId, viaGroupId: String? = null): Result<FriendRequestSendStatus> = withContext(Dispatchers.IO) {
        if (target.i2pDestination.isBlank() || target.contactId.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException(context.getString(R.string.network_invalid_gerin_id)),
            )
        }
        // One classification point for scans, pasted IDs and group auto-introductions.
        // This also closes the race where the contact lands between scanning and dialling.
        val guard = friendRequestGuardStatus(
            targetContactId = target.contactId,
            selfContactId = identityKeyManager.contactId(),
            contactExists = contactDao.find(target.contactId) != null,
            groupExists = groupDao.find(target.contactId) != null,
            requestPending = hasPendingRequestTo(target.contactId),
        )
        if (guard != null) return@withContext Result.success(guard)
        val me = myHertzId() ?: return@withContext Result.failure(
            IllegalStateException(context.getString(R.string.network_i2p_not_ready)),
        )
        // Store the intent before dialling: a fast peer can answer before the
        // send call returns, and the response gate must already see this request.
        rememberPendingRequest(target)
        val result = runCatching {
            val payload = FriendRequestPayload(
                nickname = me.nickname,
                identityKeyBase64 = me.identityKeyBase64,
                i2pDestination = me.i2pDestination,
                preKeyBundle = identityKeyManager.currentPreKeyBundle().toWire(),
                viaGroupId = viaGroupId,
                pushTopic = settingsRepository.pushTopic(),
            )
            val connection = dialAndRegisterLocked(target.contactId, target.i2pDestination)
            check(connection.sendWithTimeout(frame(FRAME_FRIEND_REQUEST, json.encodeToString(payload).encodeToByteArray()), SEND_TIMEOUT_MS))
        }
        // A sent request may still never land (they were offline) - the retry
        // sweep keeps re-sending until they accept (or it expires).
        if (result.isFailure) forgetPendingRequest(target.contactId)
        result.map { FriendRequestSendStatus.SENT }
    }

    private fun pendingRequestTarget(contactId: String): HertzId? =
        identityKeyManager.pendingFriendRequests.asSequence().mapNotNull { entry ->
            runCatching {
                json.decodeFromString(HertzId.serializer(), entry.substringAfter("\n", ""))
            }.getOrNull()
        }.firstOrNull { it.contactId == contactId }

    private fun hasPendingRequestTo(contactId: String): Boolean = pendingRequestTarget(contactId) != null

    private fun rememberPendingRequest(target: HertzId) {
        val entry = "${System.currentTimeMillis()}\n${json.encodeToString(target)}"
        val kept = identityKeyManager.pendingFriendRequests.filterNot { it.substringAfter("\n", "") == json.encodeToString(target) }
        identityKeyManager.pendingFriendRequests = (kept + entry).toSet()
    }

    private fun forgetPendingRequest(contactId: String) {
        identityKeyManager.pendingFriendRequests = identityKeyManager.pendingFriendRequests.filterNot { entry ->
            runCatching { json.decodeFromString(HertzId.serializer(), entry.substringAfter("\n", "")) }.getOrNull()?.contactId == contactId
        }.toSet()
    }

    /** Re-sends every unaccepted request (and drops expired ones) - the other side may have been offline for all previous attempts. */
    private suspend fun retryPendingRequests() {
        if (i2pTransport.state.value != I2pState.CONNECTED) return
        val now = System.currentTimeMillis()
        val kept = mutableSetOf<String>()
        identityKeyManager.pendingFriendRequests.forEach { entry ->
            val createdAt = entry.substringBefore("\n", "").toLongOrNull() ?: 0L
            val target = runCatching { json.decodeFromString(HertzId.serializer(), entry.substringAfter("\n", "")) }.getOrNull()
            if (target == null || now - createdAt > REQUEST_EXPIRY_MS) return@forEach
            // Accepted meanwhile (their response may itself still be in flight) - stop asking.
            if (contactDao.find(target.contactId) != null) return@forEach
            kept += entry
            runCatching { sendFriendRequestNow(target) }
        }
        identityKeyManager.pendingFriendRequests = kept
    }

    /** The actual re-send behind [retryPendingRequests] - same payload shape as the original, fresh prekeys. */
    private suspend fun sendFriendRequestNow(target: HertzId) {
        val me = myHertzId() ?: return
        val payload = FriendRequestPayload(
            nickname = me.nickname,
            identityKeyBase64 = me.identityKeyBase64,
            i2pDestination = me.i2pDestination,
            preKeyBundle = identityKeyManager.currentPreKeyBundle().toWire(),
            pushTopic = settingsRepository.pushTopic(),
        )
        val connection = dialAndRegisterLocked(target.contactId, target.i2pDestination)
        check(connection.sendWithTimeout(frame(FRAME_FRIEND_REQUEST, json.encodeToString(payload).encodeToByteArray()), SEND_TIMEOUT_MS))
    }

    /**
     * Called straight from the UI when the user taps Accept, so everything it does has to
     * get off the main thread first: establishing the Signal session runs libsignal's
     * SessionBuilder, which reads and writes our identity/prekey tables through
     * [cz.kuclab.hertzchat.crypto.RoomSignalProtocolStore] synchronously. Room refuses
     * main-thread access outright ("Cannot access database on the main thread"), so
     * accepting a request crashed the app on the spot. The signed bundle is verified
     * before the contact row is committed, so a failed handshake cannot poison trust.
     */
    fun respondFriendRequest(request: IncomingFriendRequest, accept: Boolean) {
        scope.launch {
            runCatching {
                if (accept) {
                    val bundle = request.request.preKeyBundle
                    // Bind the bundle to the claimed identity and verify it before
                    // creating any trusted-contact state. A forged request must not
                    // poison the destination, nickname or push topic.
                    if (bundle.identityKeyBase64 != request.request.identityKeyBase64) return@runCatching
                    cipherFor(request.contactId).establishSessionFromBundle(bundle.toPreKeyBundle())
                    addTrustedContact(
                        request.contactId,
                        request.nickname,
                        request.request.identityKeyBase64,
                        request.request.i2pDestination,
                        request.request.pushTopic,
                    )
                }
                _incomingRequests.value = _incomingRequests.value.withoutIncomingContact(request.contactId)
                // Their request is answered - if we also had one pending to them, it served its purpose.
                forgetPendingRequest(request.contactId)
                if (accept) {
                    // Push mine and pull theirs: either direction alone can miss while
                    // the fresh session settles, together the photos land on both sides.
                    sendProfileTo(request.contactId, force = true)
                    requestProfile(request.contactId)
                }
                val me = myHertzId() ?: return@runCatching
                val response = FriendResponsePayload(
                    accepted = accept,
                    nickname = me.nickname,
                    identityKeyBase64 = me.identityKeyBase64,
                    i2pDestination = me.i2pDestination,
                    // The other half of the symmetric handshake described above - lets the
                    // original requester establish their own side of the session too.
                    preKeyBundle = if (accept) identityKeyManager.currentPreKeyBundle().toWire() else null,
                    pushTopic = if (accept) settingsRepository.pushTopic() else null,
                )
                val connection = dialAndRegisterLocked(request.contactId, request.request.i2pDestination)
                check(connection.sendWithTimeout(frame(FRAME_FRIEND_RESPONSE, json.encodeToString(response).encodeToByteArray()), SEND_TIMEOUT_MS))
            }
        }
    }

    private suspend fun addTrustedContact(contactId: String, nickname: String, identityKeyBase64: String, i2pDestination: String, pushTopic: String? = null) {
        val contact = mergeTrustedContact(
            previous = contactDao.find(contactId),
            contactId = contactId,
            nickname = nickname,
            identityKeyBytes = Base64.decode(identityKeyBase64, Base64.NO_WRAP),
            i2pDestination = i2pDestination,
            pushTopic = pushTopic,
            addedAtMs = System.currentTimeMillis(),
        )
        contactDao.upsert(contact)
    }

    // --- Groups ---

    /** All members must already be trusted 1:1 contacts (their sessions are what makes fan-out delivery work). The creator becomes the group's owner - see [GroupEntity.ownerId]. */
    fun createGroup(name: String, memberContactIds: List<String>) {
        scope.launch {
            val groupId = UUID.randomUUID().toString()
            val now = System.currentTimeMillis()
            val myId = identityKeyManager.contactId()
            groupDao.upsert(GroupEntity(groupId, name, createdAt = now, ownerId = myId))
            // Belt-and-suspenders against the same self-invite that could crash this: the
            // self contact never has a Signal session, so trySendPayload to it below would
            // throw NoSessionException. The picker already excludes it (ContactsViewModel).
            val members = memberContactIds.filter { it != myId }.mapNotNull { contactDao.find(it) }
            members.forEach { groupMemberDao.upsert(GroupMemberEntity(groupId, it.contactId, it.nickname)) }

            val me = myHertzId() ?: return@launch
            // Every member's HertzId (including the creator) so recipients who don't know each other yet can auto-introduce themselves.
            val roster = listOf(me) + members.map { HertzId(it.contactId, it.nickname, Base64.encodeToString(it.identityKeyBytes, Base64.NO_WRAP), it.i2pDestination) }
            val invite = ChatPayload(UUID.randomUUID().toString(), now, PayloadKind.GROUP_INVITE, groupId = groupId, groupName = name, groupMembers = roster, groupOwnerId = myId)
            coroutineScope {
                members.map { async { trySendPayload(it.contactId, invite) } }.awaitAll()
            }
        }
    }

    fun leaveGroup(groupId: String) {
        scope.launch { wipeGroupLocally(groupId) }
    }

    /**
     * Owner-only: deletes the group everywhere - every member gets a GROUP_DELETE
     * (which their client honours only from the recorded owner) and this device
     * wipes it too. Offline members catch up later: the delete leaves a tombstone
     * that is re-sent to anyone reaching us afterwards (see [syncGroupStateTo]).
     */
    fun deleteGroup(groupId: String) {
        scope.launch {
            val group = groupDao.find(groupId) ?: return@launch
            if (!canManage(group)) return@launch
            val members = groupMemberDao.findMembers(groupId)
            // Wipe locally FIRST: the sends below dial every member and a single
            // unreachable one used to stall the wipe for minutes, leaving the
            // "deleted" group on screen here long after members already lost it.
            // The tombstone still catches offline members up later.
            identityKeyManager.deletedGroupIds = identityKeyManager.deletedGroupIds + groupId
            wipeGroupLocally(groupId)
            val payload = ChatPayload(
                UUID.randomUUID().toString(), System.currentTimeMillis(), PayloadKind.GROUP_DELETE,
                groupId = groupId,
            )
            coroutineScope {
                members.map { async { trySendPayload(it.contactId, payload) } }.awaitAll()
            }
        }
    }

    /**
     * Groups created before owner tracking carry a blank owner - anyone in them
     * may manage (the pre-owner free-for-all), and the first manager stamps
     * themselves so the group converges to the strict model from then on.
     */
    private fun canManage(group: GroupEntity): Boolean {
        val myId = identityKeyManager.contactId()
        return group.ownerId.isBlank() || group.ownerId == myId
    }

    private suspend fun claimOwnershipIfLegacy(group: GroupEntity): GroupEntity {
        if (group.ownerId.isNotBlank()) return group
        val claimed = group.copy(ownerId = identityKeyManager.contactId())
        groupDao.upsert(claimed)
        return claimed
    }

    private suspend fun wipeGroupLocally(groupId: String) {
        groupMemberDao.deleteAllForGroup(groupId)
        groupDao.delete(groupId)
        messageDao.deleteAllForContact(groupId)
    }

    /**
     * Owner-only: adds already-trusted 1:1 contacts to an existing group. Broadcasting a
     * fresh [PayloadKind.GROUP_INVITE] to *everyone* (existing members and new ones alike)
     * rather than [PayloadKind.GROUP_ROSTER_UPDATE] is deliberate - a brand-new member has
     * no local [GroupEntity] to update yet and needs the same bootstrap a founding member
     * gets, while [handleGroupInvite] is already idempotent for members who do have one
     * (it only ever upserts, never deletes), so one message shape correctly serves both.
     */
    fun addGroupMembers(groupId: String, newContactIds: List<String>) {
        scope.launch {
            val group = groupDao.find(groupId) ?: return@launch
            val myId = identityKeyManager.contactId()
            if (!canManage(group)) return@launch
            claimOwnershipIfLegacy(group)
            val existing = groupMemberDao.findMembers(groupId)
            val toAdd = newContactIds.filter { id -> id != myId && existing.none { it.contactId == id } }.mapNotNull { contactDao.find(it) }
            if (toAdd.isEmpty()) return@launch
            toAdd.forEach { groupMemberDao.upsert(GroupMemberEntity(groupId, it.contactId, it.nickname)) }

            val me = myHertzId() ?: return@launch
            val allMembers = groupMemberDao.findMembers(groupId)
            val roster = listOf(me) + allMembers.mapNotNull { m -> contactDao.find(m.contactId)?.let { HertzId(it.contactId, it.nickname, Base64.encodeToString(it.identityKeyBytes, Base64.NO_WRAP), it.i2pDestination) } }
            val invite = ChatPayload(
                UUID.randomUUID().toString(), System.currentTimeMillis(), PayloadKind.GROUP_INVITE,
                groupId = groupId, groupName = group.name, groupMembers = roster, groupOwnerId = myId,
            )
            coroutineScope {
                allMembers.map { async { trySendPayload(it.contactId, invite) } }.awaitAll()
            }
        }
    }

    /** Owner-only: removes a member and tells every remaining member (and the removed one) the resulting roster - the removed member's own client is what turns "I'm not in this list" into actually leaving. */
    fun removeGroupMember(groupId: String, contactId: String) {
        scope.launch {
            val group = groupDao.find(groupId) ?: return@launch
            val myId = identityKeyManager.contactId()
            if (!canManage(group) || contactId == myId) return@launch
            contactDao.find(contactId) ?: return@launch
            val managed = claimOwnershipIfLegacy(group)
            // Local state updates instantly; the notifications fan out in the
            // background instead of blocking the member list on slow dials.
            groupMemberDao.deleteMember(groupId, contactId)
            scope.launch {
                trySendPayload(
                    contactId,
                    ChatPayload(
                        UUID.randomUUID().toString(), System.currentTimeMillis(), PayloadKind.GROUP_ROSTER_UPDATE,
                        groupId = groupId, groupName = managed.name, groupOwnerId = myId,
                        groupRoster = listOfNotNull(myHertzId()),
                    ),
                )
                broadcastRoster(managed)
            }
        }
    }

    /**
     * Pushes everything group-shaped that [contactId] may have missed while away:
     * a fresh invite for every group we own with them in it (invites are
     * fire-and-forget, so without this a member added while offline never sees
     * the group appear), plus a GROUP_DELETE per tombstone. Called when they prove
     * reachable - a HELLO - never on a timer, so it costs nothing when idle.
     */
    fun syncGroupStateTo(contactId: String) {
        scope.launch {
            val myId = identityKeyManager.contactId()
            val invites = runCatching { groupDao.allGroups() }.getOrDefault(emptyList())
                .filter { it.ownerId == myId }
                .mapNotNull { group ->
                    val members = groupMemberDao.findMembers(group.groupId)
                    if (members.none { it.contactId == contactId }) return@mapNotNull null
                    groupInvitePayload(group)
                }
            val deletes = identityKeyManager.deletedGroupIds.sorted()
            // Invite IDs/timestamps are intentionally excluded: only a real roster or
            // tombstone change may trigger another sync. Failed sends are never marked.
            val fingerprint = (
                invites.map { it.copy(messageId = "", sentAt = 0L, seq = 0L) }.toString() +
                    deletes.toString()
                ).hashCode()
            if (groupSyncFingerprints[contactId] == fingerprint) return@launch
            var allSent = true
            invites.forEach { invite ->
                if (!runCatching { trySendPayload(contactId, invite) }.getOrDefault(false)) allSent = false
            }
            deletes.forEach { groupId ->
                val sent = runCatching {
                    trySendPayload(
                        contactId,
                        ChatPayload(UUID.randomUUID().toString(), System.currentTimeMillis(), PayloadKind.GROUP_DELETE, groupId = groupId),
                    )
                }.getOrDefault(false)
                if (!sent) allSent = false
            }
            if (allSent) groupSyncFingerprints[contactId] = fingerprint else groupSyncFingerprints.remove(contactId)
        }
    }

    /** The same bootstrap invite [addGroupMembers] sends - extracted so late joiners get the identical shape. */
    private suspend fun groupInvitePayload(group: GroupEntity): ChatPayload? {
        val myId = identityKeyManager.contactId()
        val me = myHertzId() ?: return null
        val members = groupMemberDao.findMembers(group.groupId)
        val roster = listOf(me) + members.mapNotNull { m ->
            contactDao.find(m.contactId)?.let { HertzId(it.contactId, it.nickname, Base64.encodeToString(it.identityKeyBytes, Base64.NO_WRAP), it.i2pDestination) }
        }
        return ChatPayload(
            UUID.randomUUID().toString(), System.currentTimeMillis(), PayloadKind.GROUP_INVITE,
            groupId = group.groupId, groupName = group.name, groupMembers = roster, groupOwnerId = myId,
        )
    }

    private suspend fun broadcastRoster(group: GroupEntity) {
        val myId = identityKeyManager.contactId()
        val me = myHertzId() ?: return
        val members = groupMemberDao.findMembers(group.groupId)
        val roster = listOf(me) + members.mapNotNull { m -> contactDao.find(m.contactId)?.let { HertzId(it.contactId, it.nickname, Base64.encodeToString(it.identityKeyBytes, Base64.NO_WRAP), it.i2pDestination) } }
        val payload = ChatPayload(
            UUID.randomUUID().toString(), System.currentTimeMillis(), PayloadKind.GROUP_ROSTER_UPDATE,
            groupId = group.groupId, groupName = group.name, groupOwnerId = myId, groupRoster = roster,
        )
        coroutineScope {
            members.map { async { trySendPayload(it.contactId, payload) } }.awaitAll()
        }
    }

    private suspend fun handleGroupRosterUpdate(fromContactId: String, payload: ChatPayload) {
        val groupId = payload.groupId ?: return
        val group = groupDao.find(groupId) ?: return
        // Only the owner we already recorded for this group may change its membership -
        // otherwise any group member could forge a roster update and remove or add people.
        // Blank legacy owners fail closed too; otherwise every member could rewrite
        // or delete a group whose owner was never recorded.
        if (fromContactId != group.ownerId) return
        val roster = payload.groupRoster ?: return
        val myId = identityKeyManager.contactId()

        if (roster.none { it.contactId == myId }) {
            // We're not in the new roster: the owner removed us. Leave the same way
            // leaveGroup() does - there's nothing left here to be a member of.
            groupMemberDao.deleteAllForGroup(groupId)
            groupDao.delete(groupId)
            messageDao.deleteAllForContact(groupId)
            return
        }

        payload.groupName?.let { name -> groupDao.upsert(group.copy(name = name)) }
        groupMemberDao.deleteAllForGroup(groupId)
        roster.filter { it.contactId != myId }.forEach { member ->
            groupMemberDao.upsert(GroupMemberEntity(groupId, member.contactId, member.nickname))
            if (member.contactId != fromContactId && contactDao.find(member.contactId) == null) {
                // Same auto-introduction as a fresh invite: a newly-added member we don't
                // already know, vouched for by both of us trusting the group's owner.
                scope.launch { sendFriendRequest(member, viaGroupId = groupId) }
            }
        }
    }

    /**
     * Honours a group delete only from the owner we recorded - a forged delete
     * from anyone else would be a one-packet nuke of somebody's group.
     */
    private suspend fun handleGroupDelete(fromContactId: String, payload: ChatPayload) {
        val groupId = payload.groupId ?: return
        val group = groupDao.find(groupId) ?: return
        if (fromContactId != group.ownerId) return
        wipeGroupLocally(groupId)
    }

    private suspend fun handleGroupInvite(fromContactId: String, payload: ChatPayload) {
        val groupId = payload.groupId ?: return
        val name = payload.groupName ?: return
        val roster = payload.groupMembers ?: return
        val ownerId = payload.groupOwnerId ?: return
        val myContactId = identityKeyManager.contactId()
        // The sender must be the recorded owner, must name themselves as owner,
        // and the roster must contain both the owner and this recipient.
        if (ownerId != fromContactId ||
            roster.none { it.contactId == fromContactId } ||
            roster.none { it.contactId == myContactId }
        ) return

        // Re-invites may refresh the name/roster, but can never transfer ownership.
        val existingGroup = groupDao.find(groupId)
        if (existingGroup != null && existingGroup.ownerId != fromContactId) return
        groupDao.upsert(
            existingGroup?.copy(name = name)
                ?: GroupEntity(groupId, name, createdAt = System.currentTimeMillis(), ownerId = fromContactId),
        )
        roster.filter { it.contactId != myContactId }.forEach { member ->
            groupMemberDao.upsert(GroupMemberEntity(groupId, member.contactId, member.nickname))
            if (member.contactId != fromContactId && contactDao.find(member.contactId) == null) {
                scope.launch { sendFriendRequest(member, viaGroupId = groupId) }
            }
        }
    }

    // --- @mentions ---

    /** Resolves `@nickname` tokens in a group message to contactIds, purely for the "you were mentioned" notification - not sent over the wire, every member re-derives it locally from the same roster. */
    suspend fun resolveMentions(groupId: String, text: String): List<String> {
        val ids = mutableListOf<String>()
        groupMemberDao.findMembers(groupId).forEach { member ->
            if (Regex("@" + Regex.escape(member.nickname) + "\\b").containsMatchIn(text)) ids += member.contactId
        }
        return ids
    }

    // --- Messaging ---

    fun sendText(contactId: String, text: String, batch: MessageBatch? = null) {
        val now = batch?.sentAt ?: System.currentTimeMillis()
        val payload = ChatPayload(
            messageId = UUID.randomUUID().toString(),
            sentAt = now,
            kind = PayloadKind.TEXT,
            seq = nextSeq(now),
            batchId = batch?.id,
            batchIndex = batch?.index ?: 0,
            batchTotal = batch?.total ?: 1,
            text = text,
        )
        scope.launch {
            messageDao.upsert(
                MessageEntity(
                    messageId = payload.messageId,
                    contactId = contactId,
                    fromMe = true,
                    type = MessageType.TEXT,
                    text = text,
                    timestamp = payload.sentAt,
                    seq = payload.seq,
                    deliveryState = DeliveryState.PENDING,
                    batchId = batch?.id,
                    batchIndex = batch?.index ?: 0,
                    batchTotal = batch?.total ?: 1,
                ),
            )
            if (isSelf(contactId)) {
                messageDao.updateState(payload.messageId, DeliveryState.DELIVERED)
            } else {
                val delivered = trySendPayload(contactId, payload)
                messageDao.updateState(payload.messageId, if (delivered) DeliveryState.SENT else DeliveryState.PENDING)
            }
        }
    }

    /** Fans the message out individually to every member (each already has its own 1:1 Signal session - there's no group sender-key ratchet here). */
    fun sendGroupText(groupId: String, text: String, batch: MessageBatch? = null) {
        scope.launch {
            val members = groupMemberDao.findMembers(groupId)
            val mentions = resolveMentions(groupId, text)
            val messageId = UUID.randomUUID().toString()
            val now = batch?.sentAt ?: System.currentTimeMillis()
            val seq = nextSeq(now)
            messageDao.upsert(
                MessageEntity(
                    messageId = messageId,
                    contactId = groupId,
                    fromMe = true,
                    type = MessageType.TEXT,
                    text = text,
                    timestamp = now,
                    seq = seq,
                    deliveryState = DeliveryState.PENDING,
                    mentionedContactIds = mentions.takeIf { it.isNotEmpty() }?.joinToString(","),
                    batchId = batch?.id,
                    batchIndex = batch?.index ?: 0,
                    batchTotal = batch?.total ?: 1,
                ),
            )
            if (members.isEmpty()) {
                // Solo group (just me) - a note to self has already arrived the
                // moment it's written, same as the self 1:1 chat.
                messageDao.updateState(messageId, DeliveryState.DELIVERED)
                return@launch
            }
            val payload = ChatPayload(
                messageId = messageId,
                sentAt = now,
                kind = PayloadKind.TEXT,
                seq = seq,
                batchId = batch?.id,
                batchIndex = batch?.index ?: 0,
                batchTotal = batch?.total ?: 1,
                text = text,
                groupId = groupId,
            )
            // Members dial in parallel - sequential dials would multiply one
            // slow I2P handshake by the member count on every group message.
            val delivered = coroutineScope {
                members.map { async { trySendPayload(it.contactId, payload) } }.awaitAll().any { it }
            }
            messageDao.updateState(messageId, if (delivered) DeliveryState.SENT else DeliveryState.PENDING)
        }
    }

    /** Returns true if the envelope made it onto a connection successfully - not a delivery receipt, just "left this device". */
    /**
     * encrypt() is what actually threw the NoSessionException that used to crash the app
     * outright (see the FriendResponsePayload fix above for why a session could be
     * missing in the first place) - wrapped now so any future encryption failure fails
     * this one send instead of taking the whole app down. A message that can't be
     * encrypted can't be sent either way, so "not delivered" is the correct outcome,
     * not a crash.
     */
    private suspend fun trySendPayload(contactId: String, payload: ChatPayload): Boolean = runCatching {
        val contact = contactDao.find(contactId) ?: return false
        // Every payload carries who we currently are - the receiver syncs our
        // nickname/avatar off ordinary traffic, so an offline peer catches up
        // on the next message instead of missing a one-shot broadcast forever.
        val stamped = payload.copy(
            senderNickname = identityKeyManager.nickname,
            senderAvatarHash = myAvatarHash(),
            senderI2PDest = identityKeyManager.i2pDestination.takeIf { it.isNotBlank() },
        )
        val envelope = cipherFor(contactId).encrypt(json.encodeToString(stamped).encodeToByteArray())
        val frameType = if (envelope.isPreKeyMessage) FRAME_PREKEY else FRAME_MESSAGE
        sendFrameTo(
            contactId,
            contact.i2pDestination,
            frame(frameType, envelope.ciphertext),
            cachedTimeoutMs = CACHED_SEND_TIMEOUT_MS,
        )
    }.getOrDefault(false)

    private suspend fun sendFrameTo(
        contactId: String,
        i2pDestination: String,
        bytes: ByteArray,
        cachedTimeoutMs: Long = SEND_TIMEOUT_MS,
    ): Boolean {
        // A TCP stream is full-duplex. Reusing an inbound stream for replies avoids a
        // dial-back/HELLO loop while the separate maps still prevent simultaneous dials
        // from evicting each other.
        connectionForSend(contactId)?.let { cached ->
            if (cached.sendWithTimeout(bytes, cachedTimeoutMs)) return true
            evictConnection(contactId, cached)
        }
        // One dial per contact at a time; whoever waited rechecks both caches first,
        // since the winner may already have connected or received an inbound stream.
        return dialMutexFor(contactId).withLock {
            connectionForSend(contactId)?.let { winner ->
                if (winner.sendWithTimeout(bytes, cachedTimeoutMs)) return@withLock true
                evictConnection(contactId, winner)
            }
            runCatching {
                val fresh = dialAndRegister(contactId, i2pDestination)
                val sent = fresh.sendWithTimeout(bytes, SEND_TIMEOUT_MS)
                if (!sent) evictConnection(contactId, fresh)
                sent
            }.getOrDefault(false)
        }
    }

    private fun connectionForSend(contactId: String): P2pConnection? =
        outgoingConnections[contactId] ?: incomingConnections[contactId]

    private fun evictConnection(contactId: String, connection: P2pConnection) {
        outgoingConnections.remove(contactId, connection)
        incomingConnections.remove(contactId, connection)
        connection.close()
    }

    private suspend fun dialAndRegister(contactId: String, i2pDestination: String): P2pConnection = withContext(Dispatchers.IO) {
        val lifecycle = checkNotNull(lifecycleScope) { context.getString(R.string.network_service_not_started) }
        // Same local network wins: it's direct, near-instant, works with no internet at
        // all, and needs no bootstrap of any kind. I2P is the fallback for everyone else.
        val socket: Socket = if (lanTransport.addressFor(contactId) != null) {
            runCatching { lanTransport.connectTo(contactId) }.getOrElse { i2pTransport.connectTo(i2pDestination) }
        } else {
            i2pTransport.connectTo(i2pDestination)
        }
        val connection = P2pConnection(socket)
        if (!connection.sendWithTimeout(frame(FRAME_HELLO, identityKeyManager.contactId().encodeToByteArray()), SEND_TIMEOUT_MS)) {
            // Same failure as the old check { }, but the half-open socket is closed
            // instead of leaked.
            connection.close()
            throw IllegalStateException(context.getString(R.string.network_hello_failed))
        }
        // The service may have been stopped while the dial was in flight - never
        // register (or leak) a connection that outlives the lifecycle that created it.
        if (!lifecycle.isActive || !registerOutgoing(contactId, connection)) {
            connection.close()
            throw IllegalStateException(context.getString(R.string.network_service_not_started))
        }
        lifecycle.launch { readLoop(contactId, connection) }
        connection
    }

    /** Friend requests and responses obey the same one-dial-per-contact rule as messages. */
    private suspend fun dialAndRegisterLocked(contactId: String, i2pDestination: String): P2pConnection =
        dialMutexFor(contactId).withLock {
            connectionForSend(contactId) ?: dialAndRegister(contactId, i2pDestination)
        }

    /**
     * Registers under the same monitor [stop] clears with, so a dial racing a stop
     * either lands in stop's snapshot (and is closed there) or is rejected here.
     * Returns false - and closes [connection] - when the service is no longer started.
     */
    private fun registerOutgoing(contactId: String, connection: P2pConnection): Boolean {
        var evicted: P2pConnection? = null
        val registered = synchronized(this) {
            if (!started) {
                false
            } else {
                evicted = outgoingConnections.put(contactId, connection)
                true
            }
        }
        if (!registered) {
            connection.close()
            return false
        }
        evicted?.let { if (it !== connection) it.close() }
        return true
    }

    /** Same race-safe registration for the inbound path; see [registerOutgoing]. */
    private fun registerIncoming(contactId: String, connection: P2pConnection): Boolean {
        var evicted: P2pConnection? = null
        val registered = synchronized(this) {
            if (!started) {
                false
            } else {
                evicted = incomingConnections.put(contactId, connection)
                true
            }
        }
        if (!registered) {
            connection.close()
            return false
        }
        evicted?.let { if (it !== connection) it.close() }
        return true
    }

    // --- Media ---

    /**
     * Large-file variant: the staged file is copied and chunked straight off disk,
     * so sending a video or APK holds one 16KB chunk in RAM instead of the whole
     * file. Chunks stream from the local copy, but the staged source is opened for
     * that copy inside this IO job. Callers must keep it alive until [onComplete];
     * voice messages delete it from that callback, never when this function returns.
     */
    fun sendMedia(
        contactId: String,
        sourceFile: File,
        mimeType: String,
        kind: PayloadKind,
        fileName: String?,
        durationMs: Long? = null,
        batch: MessageBatch? = null,
        onComplete: ((Boolean) -> Unit)? = null,
    ) {
        scope.launch {
            var delivered = false
            try {
                val size = sourceFile.length()
                val transferId = UUID.randomUUID()
                val key = MediaCrypto.generateKey()
                val nonceSalt = MediaCrypto.generateNonceSalt()
                val extension = mediaStorage.extensionFor(mimeType)
                val localCopy = runCatching { mediaStorage.newOutgoingCopyFromFile(sourceFile, extension) }.getOrNull()
                val messageId = UUID.randomUUID().toString()
                val chunkCount = FileChunks.chunkCount(size, MediaCrypto.CHUNK_SIZE).coerceAtLeast(1)
                val now = batch?.sentAt ?: System.currentTimeMillis()
                val control = ChatPayload(
                    messageId = messageId,
                    sentAt = now,
                    kind = kind,
                    seq = nextSeq(now),
                    batchId = batch?.id,
                    batchIndex = batch?.index ?: 0,
                    batchTotal = batch?.total ?: 1,
                    mediaMimeType = mimeType,
                    mediaFileName = fileName,
                    mediaSizeBytes = size,
                    mediaDurationMs = durationMs,
                    mediaTransferId = transferId.toString(),
                    mediaKeyBase64 = Base64.encodeToString(key, Base64.NO_WRAP),
                    mediaNonceSaltBase64 = Base64.encodeToString(nonceSalt, Base64.NO_WRAP),
                    mediaChunkCount = chunkCount,
                )

                messageDao.upsert(
                    MessageEntity(
                        messageId = messageId,
                        contactId = contactId,
                        fromMe = true,
                        type = kind.toMessageType(),
                        mediaPath = localCopy?.absolutePath,
                        mediaMimeType = mimeType,
                        mediaFileName = fileName,
                        mediaDurationMs = durationMs,
                        timestamp = control.sentAt,
                        seq = control.seq,
                        deliveryState = DeliveryState.PENDING,
                        batchId = batch?.id,
                        batchIndex = batch?.index ?: 0,
                        batchTotal = batch?.total ?: 1,
                    ),
                )

                if (localCopy == null || size <= 0) {
                    messageDao.updateState(messageId, DeliveryState.FAILED)
                    return@launch
                }
                if (isSelf(contactId)) {
                    messageDao.updateState(messageId, DeliveryState.DELIVERED)
                    delivered = true
                    return@launch
                }

                val contact = contactDao.find(contactId)
                delivered = contact != null && runCatching {
                    check(trySendPayload(contactId, control))
                    check(sendChunkStreamFromFile(contactId, contact.i2pDestination, transferId, key, nonceSalt, localCopy, chunkCount))
                }.isSuccess
                messageDao.updateState(messageId, if (delivered) DeliveryState.SENT else DeliveryState.PENDING)
            } finally {
                onComplete?.invoke(delivered)
            }
        }
    }

    /** Awaitable variant used by the bounded multi-attachment pool. */
    suspend fun sendMediaAwait(
        contactId: String,
        sourceFile: File,
        mimeType: String,
        kind: PayloadKind,
        fileName: String?,
        durationMs: Long? = null,
        batch: MessageBatch? = null,
    ): Boolean = suspendCancellableCoroutine { continuation ->
        sendMedia(contactId, sourceFile, mimeType, kind, fileName, durationMs, batch) { delivered ->
            continuation.resume(delivered)
        }
    }

    fun sendMedia(contactId: String, sourceBytes: ByteArray, mimeType: String, kind: PayloadKind, fileName: String?, durationMs: Long? = null) {
        val transferId = UUID.randomUUID()
        val key = MediaCrypto.generateKey()
        val nonceSalt = MediaCrypto.generateNonceSalt()
        val extension = mediaStorage.extensionFor(mimeType)
        val localCopy = mediaStorage.newOutgoingCopy(sourceBytes, extension)
        val messageId = UUID.randomUUID().toString()
        val chunkCount = (sourceBytes.size + MediaCrypto.CHUNK_SIZE - 1) / MediaCrypto.CHUNK_SIZE

        val now = System.currentTimeMillis()
        val control = ChatPayload(
            messageId = messageId,
            sentAt = now,
            kind = kind,
            seq = nextSeq(now),
            mediaMimeType = mimeType,
            mediaFileName = fileName,
            mediaSizeBytes = sourceBytes.size.toLong(),
            mediaDurationMs = durationMs,
            mediaTransferId = transferId.toString(),
            mediaKeyBase64 = Base64.encodeToString(key, Base64.NO_WRAP),
            mediaNonceSaltBase64 = Base64.encodeToString(nonceSalt, Base64.NO_WRAP),
            mediaChunkCount = chunkCount,
        )

        scope.launch {
            messageDao.upsert(
                MessageEntity(
                    messageId = messageId,
                    contactId = contactId,
                    fromMe = true,
                    type = kind.toMessageType(),
                    mediaPath = localCopy.absolutePath,
                    mediaMimeType = mimeType,
                    mediaFileName = fileName,
                    mediaDurationMs = durationMs,
                    timestamp = control.sentAt,
                    seq = control.seq,
                    deliveryState = DeliveryState.PENDING,
                ),
            )

            if (isSelf(contactId)) {
                messageDao.updateState(messageId, DeliveryState.DELIVERED)
                return@launch
            }

            val contact = contactDao.find(contactId)
            val delivered = contact != null && runCatching {
                check(trySendPayload(contactId, control))
                check(sendChunkStream(contactId, contact.i2pDestination, transferId, key, nonceSalt, sourceBytes))
            }.isSuccess
            messageDao.updateState(messageId, if (delivered) DeliveryState.SENT else DeliveryState.PENDING)
        }
    }

    /**
     * Streams encrypted chunks over whatever connection is currently alive, re-attempting
     * each chunk a few times (sendFrameTo re-dials between attempts). Without per-chunk
     * retries, one failed chunk out of hundreds abandons the whole photo - over flaky
     * I2P that makes large attachments effectively undeliverable.
     */
    private suspend fun sendChunkStream(contactId: String, i2pDestination: String, transferId: UUID, key: ByteArray, nonceSalt: ByteArray, sourceBytes: ByteArray): Boolean {
        var offset = 0
        var index = 0
        while (offset < sourceBytes.size) {
            val end = minOf(offset + MediaCrypto.CHUNK_SIZE, sourceBytes.size)
            if (!sendOneChunk(contactId, i2pDestination, transferId, key, nonceSalt, index, sourceBytes.copyOfRange(offset, end))) return false
            offset = end
            index++
        }
        return true
    }

    /**
     * The large-file variant: reads 16KB slices straight off disk, so sending a
     * video or APK holds one chunk in RAM instead of the whole file. Random access
     * (not a forward stream) so a retried chunk re-reads the same bytes.
     */
    private suspend fun sendChunkStreamFromFile(contactId: String, i2pDestination: String, transferId: UUID, key: ByteArray, nonceSalt: ByteArray, sourceFile: File, chunkCount: Int): Boolean {
        return runCatching {
            FileChunks.Reader(sourceFile, MediaCrypto.CHUNK_SIZE).use { reader ->
                if (reader.chunkCount != chunkCount) return@runCatching false
                repeat(chunkCount) { index ->
                    if (!sendOneChunk(contactId, i2pDestination, transferId, key, nonceSalt, index, reader.readChunk(index))) return@runCatching false
                }
            }
            true
        }.getOrDefault(false)
    }

    /** Encrypts one chunk and pushes it through the per-chunk retry loop. */
    private suspend fun sendOneChunk(contactId: String, i2pDestination: String, transferId: UUID, key: ByteArray, nonceSalt: ByteArray, index: Int, plaintext: ByteArray): Boolean {
        val cipherChunk = MediaCrypto.encryptChunk(key, nonceSalt, index, plaintext)
        var sent = false
        var attempts = 0
        while (!sent && attempts < CHUNK_ATTEMPTS) {
            sent = sendFrameTo(contactId, i2pDestination, frameMediaChunk(transferId, index, cipherChunk))
            attempts++
        }
        return sent
    }

    /**
     * Group media, fanned out per member like [sendGroupText] is. The media itself is
     * encrypted once with one symmetric key (the bytes on the wire are identical for
     * every member), but that key travels inside the per-member Signal-encrypted control
     * payload - so each member unwraps it through their own ratchet and there's still no
     * shared group key anywhere.
     */
    /**
     * Large-file variant of group send - same off-disk chunking as [sendMedia],
     * fanned out per member. Must be called off the main thread.
     */
    fun sendGroupMedia(
        groupId: String,
        sourceFile: File,
        mimeType: String,
        kind: PayloadKind,
        fileName: String?,
        durationMs: Long? = null,
        batch: MessageBatch? = null,
        onComplete: ((Boolean) -> Unit)? = null,
    ) {
        scope.launch {
            var delivered = false
            try {
                val size = sourceFile.length()
                val transferId = UUID.randomUUID()
                val key = MediaCrypto.generateKey()
                val nonceSalt = MediaCrypto.generateNonceSalt()
                val extension = mediaStorage.extensionFor(mimeType)
                val localCopy = runCatching { mediaStorage.newOutgoingCopyFromFile(sourceFile, extension) }.getOrNull()
                val messageId = UUID.randomUUID().toString()
                val chunkCount = FileChunks.chunkCount(size, MediaCrypto.CHUNK_SIZE).coerceAtLeast(1)
                val now = batch?.sentAt ?: System.currentTimeMillis()
                val control = ChatPayload(
                    messageId = messageId,
                    sentAt = now,
                    kind = kind,
                    seq = nextSeq(now),
                    batchId = batch?.id,
                    batchIndex = batch?.index ?: 0,
                    batchTotal = batch?.total ?: 1,
                    mediaMimeType = mimeType,
                    mediaFileName = fileName,
                    mediaSizeBytes = size,
                    mediaDurationMs = durationMs,
                    mediaTransferId = transferId.toString(),
                    mediaKeyBase64 = Base64.encodeToString(key, Base64.NO_WRAP),
                    mediaNonceSaltBase64 = Base64.encodeToString(nonceSalt, Base64.NO_WRAP),
                    mediaChunkCount = chunkCount,
                    groupId = groupId,
                )

                messageDao.upsert(
                    MessageEntity(
                        messageId = messageId,
                        contactId = groupId,
                        fromMe = true,
                        type = kind.toMessageType(),
                        mediaPath = localCopy?.absolutePath,
                        mediaMimeType = mimeType,
                        mediaFileName = fileName,
                        mediaDurationMs = durationMs,
                        timestamp = control.sentAt,
                        seq = control.seq,
                        deliveryState = DeliveryState.PENDING,
                        batchId = batch?.id,
                        batchIndex = batch?.index ?: 0,
                        batchTotal = batch?.total ?: 1,
                    ),
                )

                if (localCopy == null || size <= 0) {
                    messageDao.updateState(messageId, DeliveryState.FAILED)
                    return@launch
                }
                val members = groupMemberDao.findMembers(groupId)
                if (members.isEmpty()) {
                    messageDao.updateState(messageId, DeliveryState.DELIVERED)
                    delivered = true
                    return@launch
                }
                delivered = coroutineScope {
                    members.map { member ->
                        async {
                            val contact = contactDao.find(member.contactId)
                            contact != null && runCatching {
                                check(trySendPayload(member.contactId, control))
                                check(sendChunkStreamFromFile(member.contactId, contact.i2pDestination, transferId, key, nonceSalt, localCopy, chunkCount))
                            }.isSuccess
                        }
                    }.awaitAll().any { it }
                }
                messageDao.updateState(messageId, if (delivered) DeliveryState.SENT else DeliveryState.PENDING)
            } finally {
                onComplete?.invoke(delivered)
            }
        }
    }

    suspend fun sendGroupMediaAwait(
        groupId: String,
        sourceFile: File,
        mimeType: String,
        kind: PayloadKind,
        fileName: String?,
        durationMs: Long? = null,
        batch: MessageBatch? = null,
    ): Boolean = suspendCancellableCoroutine { continuation ->
        sendGroupMedia(groupId, sourceFile, mimeType, kind, fileName, durationMs, batch) { delivered ->
            continuation.resume(delivered)
        }
    }

    fun sendGroupMedia(groupId: String, sourceBytes: ByteArray, mimeType: String, kind: PayloadKind, fileName: String?, durationMs: Long? = null) {
        val transferId = UUID.randomUUID()
        val key = MediaCrypto.generateKey()
        val nonceSalt = MediaCrypto.generateNonceSalt()
        val extension = mediaStorage.extensionFor(mimeType)
        val localCopy = mediaStorage.newOutgoingCopy(sourceBytes, extension)
        val messageId = UUID.randomUUID().toString()
        val chunkCount = (sourceBytes.size + MediaCrypto.CHUNK_SIZE - 1) / MediaCrypto.CHUNK_SIZE

        val now = System.currentTimeMillis()
        val control = ChatPayload(
            messageId = messageId,
            sentAt = now,
            kind = kind,
            seq = nextSeq(now),
            mediaMimeType = mimeType,
            mediaFileName = fileName,
            mediaSizeBytes = sourceBytes.size.toLong(),
            mediaDurationMs = durationMs,
            mediaTransferId = transferId.toString(),
            mediaKeyBase64 = Base64.encodeToString(key, Base64.NO_WRAP),
            mediaNonceSaltBase64 = Base64.encodeToString(nonceSalt, Base64.NO_WRAP),
            mediaChunkCount = chunkCount,
            groupId = groupId,
        )

        scope.launch {
            messageDao.upsert(
                MessageEntity(
                    messageId = messageId,
                    contactId = groupId,
                    fromMe = true,
                    type = kind.toMessageType(),
                    mediaPath = localCopy.absolutePath,
                    mediaMimeType = mimeType,
                    mediaFileName = fileName,
                    mediaDurationMs = durationMs,
                    timestamp = control.sentAt,
                    seq = control.seq,
                    deliveryState = DeliveryState.PENDING,
                ),
            )

            val members = groupMemberDao.findMembers(groupId)
            if (members.isEmpty()) {
                // Solo group (just me) - see sendGroupText.
                messageDao.updateState(messageId, DeliveryState.DELIVERED)
                return@launch
            }
            val delivered = coroutineScope {
                members.map { member ->
                    async {
                        val contact = contactDao.find(member.contactId)
                        contact != null && runCatching {
                            check(trySendPayload(member.contactId, control))
                            check(sendChunkStream(member.contactId, contact.i2pDestination, transferId, key, nonceSalt, sourceBytes))
                        }.isSuccess
                    }
                }.awaitAll().any { it }
            }
            messageDao.updateState(messageId, if (delivered) DeliveryState.SENT else DeliveryState.PENDING)
        }
    }

    // --- Avatar ---

    /** Saves the new avatar locally and pushes it to every existing contact. */
    fun updateMyAvatar(jpegBytes: ByteArray) {
        // Called from the profile screen: writing a full-size JPEG is disk I/O and
        // belongs off the main thread, same as everything else in here.
        scope.launch {
            mediaStorage.selfAvatarFile().writeBytes(ImageEditor.downscaleAvatar(jpegBytes))
            cachedAvatarHashValid = false
            broadcastProfile(force = true)
        }
    }

    /** Commits a new own nickname locally, fixes the self row (which the self chat and list read), and pushes it to every contact. */
    suspend fun updateMyNickname(value: String): Unit = withContext(Dispatchers.IO) {
        val trimmed = value.trim()
        if (trimmed.isEmpty() || trimmed == identityKeyManager.nickname) return@withContext
        identityKeyManager.nickname = trimmed
        val myId = identityKeyManager.contactId()
        contactDao.find(myId)?.let { contactDao.update(it.copy(nickname = trimmed)) }
        broadcastProfile(force = true)
    }

    /** Hash of our current avatar for the per-payload profile stamp - cached, the file only changes through [updateMyAvatar]. Null when we have no photo. */
    private fun myAvatarHash(): String? {
        if (cachedAvatarHashValid) return cachedAvatarHash
        val file = mediaStorage.selfAvatarFile().takeIf { it.exists() }
        cachedAvatarHash = file?.let { runCatching { sha256Hex(it.readBytes()) }.getOrNull() }
        cachedAvatarHashValid = true
        return cachedAvatarHash
    }

    private fun sha256Hex(bytes: ByteArray): String =
        java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun localAvatarHash(contactId: String, path: String?): String? {
        val file = path?.let { File(it) }?.takeIf { it.exists() }
        if (file == null) {
            localAvatarStamps.remove(contactId)
            return null
        }
        val cached = localAvatarStamps[contactId]
        if (cached?.first == file.absolutePath) return cached.second
        val hash = runCatching { sha256Hex(file.readBytes()) }.getOrNull()
        localAvatarStamps[contactId] = file.absolutePath to hash
        return hash
    }

    /**
     * Applies the sender profile stamped on an incoming payload: the nickname lands
     * directly, and a mismatched avatar hash pulls the full photo. Skipped for call
     * audio (50 packets a second would re-hash for nothing - the call signaling
     * around it already carries the same stamp) and for our own loopback.
     */
    private fun applySenderProfile(contactId: String, payload: ChatPayload) {
        if (payload.kind == PayloadKind.CALL_AUDIO) return
        if (payload.senderNickname == null && payload.senderAvatarHash == null && payload.senderI2PDest == null) return
        if (contactId == identityKeyManager.contactId()) return
        scope.launch {
            val contact = contactDao.find(contactId) ?: return@launch
            val nickname = payload.senderNickname?.trim().orEmpty()
            var updated = contact
            if (nickname.isNotEmpty() && nickname != contact.nickname) {
                updated = updated.copy(nickname = nickname)
            }
            val i2pDest = payload.senderI2PDest
            if (i2pDest != null && i2pDest.isNotBlank() && i2pDest != contact.i2pDestination) {
                updated = updated.copy(i2pDestination = i2pDest)
            }
            if (updated != contact) contactDao.update(updated)
            val remoteHash = payload.senderAvatarHash
            val localHash = localAvatarHash(contactId, contact.avatarPath)
            if (remoteHash == localHash) return@launch
            if (remoteHash == null) {
                localAvatarStamps.remove(contactId)
                contact.avatarPath?.let { runCatching { File(it).delete() } }
                contactDao.find(contactId)?.let { contactDao.update(it.copy(avatarPath = null)) }
            } else if (requestedAvatarHashes[contactId] != remoteHash) {
                requestedAvatarHashes[contactId] = remoteHash
                requestProfile(contactId)
            }
        }
    }

    /**
     * Pushes our current nickname (and avatar, if any) to every contact, so both update
     * on their side without anyone re-scanning a QR code. Called after an avatar change
     * and after a nickname change alike - profile data is tiny and changes are rare.
     */
    fun broadcastProfile(force: Boolean = false) {
        scope.launch {
            val myId = identityKeyManager.contactId()
            contactDao.observeContacts().first().forEach { contact ->
                if (contact.contactId == myId) return@forEach
                sendProfileTo(contact.contactId, force)
            }
        }
    }

    /** Sends a profile only when its stamp changed, unless the peer explicitly asks or it is new. */
    fun sendProfileTo(contactId: String, force: Boolean = false) {
        scope.launch {
            val stamp = identityKeyManager.nickname to myAvatarHash()
            if (!force && sentProfileStamps[contactId] == stamp) return@launch
            val sent = runCatching {
                trySendPayload(
                    contactId,
                    ChatPayload(
                        UUID.randomUUID().toString(),
                        System.currentTimeMillis(),
                        PayloadKind.PROFILE_UPDATE,
                        profileNickname = identityKeyManager.nickname,
                        pushTopic = settingsRepository.pushTopic(),
                    ),
                )
            }.getOrDefault(false)
            if (!sent) return@launch
            sentProfileStamps[contactId] = stamp
            mediaStorage.selfAvatarFile().takeIf { it.exists() }?.let { sendAvatarTo(contactId, ImageEditor.downscaleAvatar(it.readBytes())) }
        }
    }

    /**
     * Asks a contact to push their current profile back. Accept-time pushes alone
     * miss whenever the other side's session isn't usable yet - the pull closes the
     * loop, so a new contact's photo appears without them having to re-save it.
     */
    fun requestProfile(contactId: String) {
        scope.launch {
            runCatching {
                trySendPayload(
                    contactId,
                    ChatPayload(UUID.randomUUID().toString(), System.currentTimeMillis(), PayloadKind.PROFILE_REQUEST),
                )
            }
        }
    }

    private fun sendAvatarTo(contactId: String, jpegBytes: ByteArray) {
        val transferId = UUID.randomUUID()
        val key = MediaCrypto.generateKey()
        val nonceSalt = MediaCrypto.generateNonceSalt()
        val chunkCount = (jpegBytes.size + MediaCrypto.CHUNK_SIZE - 1) / MediaCrypto.CHUNK_SIZE
        val control = ChatPayload(
            messageId = UUID.randomUUID().toString(),
            sentAt = System.currentTimeMillis(),
            kind = PayloadKind.AVATAR,
            mediaMimeType = "image/jpeg",
            mediaSizeBytes = jpegBytes.size.toLong(),
            mediaTransferId = transferId.toString(),
            mediaKeyBase64 = Base64.encodeToString(key, Base64.NO_WRAP),
            mediaNonceSaltBase64 = Base64.encodeToString(nonceSalt, Base64.NO_WRAP),
            mediaChunkCount = chunkCount,
        )
        scope.launch {
            val contact = contactDao.find(contactId) ?: return@launch
            runCatching {
                check(trySendPayload(contactId, control))
                check(sendChunkStream(contactId, contact.i2pDestination, transferId, key, nonceSalt, jpegBytes))
            }
        }
    }

    private fun frameMediaChunk(transferId: UUID, chunkIndex: Int, ciphertext: ByteArray): ByteArray {
        val header = java.nio.ByteBuffer.allocate(1 + 16 + 4)
            .put(FRAME_MEDIA_CHUNK)
            .putLong(transferId.mostSignificantBits)
            .putLong(transferId.leastSignificantBits)
            .putInt(chunkIndex)
        return header.array() + ciphertext
    }

    private fun beginIncomingTransfer(contactId: String, payload: ChatPayload) {
        val rawTransferId = payload.mediaTransferId ?: return
        // Canonical UUIDs are the only valid file/map keys; never use a peer string
        // as a path fragment.
        val transferId = runCatching { UUID.fromString(rawTransferId).toString() }.getOrNull() ?: return
        // A re-solicited control for a transfer that already finished - just re-ack, don't rebuild anything.
        if (incomingTransfers.containsKey(transferId)) return
        if (incomingTransfers.size >= MAX_INCOMING_TRANSFERS) return
        if (pendingChunks[transferId]?.contactId?.let { it != contactId } == true) return
        val key = payload.mediaKeyBase64?.let { runCatching { Base64.decode(it, Base64.NO_WRAP) }.getOrNull() } ?: return
        val nonceSalt = payload.mediaNonceSaltBase64?.let { runCatching { Base64.decode(it, Base64.NO_WRAP) }.getOrNull() } ?: return
        val chunkCount = payload.mediaChunkCount ?: return
        if (chunkCount <= 0 || chunkCount > 1_000_000) return
        val mimeType = payload.mediaMimeType ?: "application/octet-stream"
        val outputFile = if (payload.kind == PayloadKind.AVATAR) {
            mediaStorage.newContactAvatarFile(contactId)
        } else {
            mediaStorage.fileFor(transferId, mediaStorage.extensionFor(mimeType))
        }

        val transfer = IncomingTransfer(
            contactId = contactId,
            threadId = payload.groupId ?: contactId,
            senderContactId = payload.groupId?.let { contactId },
            messageId = payload.messageId,
            sentAt = payload.sentAt,
            seq = payload.seq,
            kind = payload.kind,
            key = key,
            nonceSalt = nonceSalt,
            chunkCount = chunkCount,
            mimeType = mimeType,
            fileName = payload.mediaFileName,
            durationMs = payload.mediaDurationMs,
            batchId = payload.batchId,
            batchIndex = payload.batchIndex,
            batchTotal = payload.batchTotal,
            outputFile = outputFile,
            out = RandomAccessFile(outputFile, "rw"),
        )
        incomingTransfers[transferId] = transfer
        // Chunks that beat the control here get written now, at their own offsets.
        pendingChunks.remove(transferId)?.let { pending ->
            if (pending.contactId == contactId) {
                pending.chunks.forEach { (index, ciphertext) -> writeChunk(transfer, index, ciphertext) }
            }
        }
        maybeCompleteTransfer(transferId, transfer)
    }

    /** Writes one chunk at its own offset - order-independent, duplicate-safe. Returns false when the chunk is corrupt. */
    private fun writeChunk(transfer: IncomingTransfer, chunkIndex: Int, ciphertext: ByteArray): Boolean {
        if (chunkIndex < 0 || chunkIndex >= transfer.chunkCount) return false
        val plaintext = runCatching { MediaCrypto.decryptChunk(transfer.key, transfer.nonceSalt, chunkIndex, ciphertext) }.getOrNull() ?: return false
        synchronized(transfer) {
            if (!transfer.receivedIndices.add(chunkIndex)) return true // retried duplicate - already have it
            runCatching {
                transfer.out.seek(chunkIndex.toLong() * MediaCrypto.CHUNK_SIZE)
                transfer.out.write(plaintext)
            }.getOrElse { return false }
        }
        return true
    }

    private suspend fun onMediaChunkReceived(bytes: ByteArray, senderContactId: String?) {
        val senderId = senderContactId ?: return
        // Media chunks are accepted only from a known, unblocked contact and only
        // for that contact's transfer. Unauthenticated sockets cannot fill the heap.
        if (senderId in blockedContactIds || contactDao.find(senderId) == null) return
        if (bytes.size < 1 + 16 + 4) return
        val buffer = java.nio.ByteBuffer.wrap(bytes, 1, bytes.size - 1)
        val transferId = UUID(buffer.long, buffer.long).toString()
        val chunkIndex = buffer.int
        val ciphertext = bytes.copyOfRange(1 + 16 + 4, bytes.size)
        if (chunkIndex < 0 || ciphertext.size > cz.kuclab.hertzchat.media.MediaCrypto.CHUNK_SIZE + 1024) return

        val transfer = incomingTransfers[transferId]
        if (transfer == null) {
            // Control hasn't arrived yet - hold a bounded number of chunks, tied to
            // the sender, rather than allowing unlimited IDs or 32 MB frames.
            synchronized(pendingChunks) {
                val existing = pendingChunks[transferId]
                if (existing == null && pendingChunks.size >= PENDING_CHUNK_IDS_CAP) return
                val pending = existing ?: PendingChunks(senderId).also { pendingChunks[transferId] = it }
                if (pending.contactId != senderId) return
                synchronized(pending) {
                    if (pending.chunks.size < PENDING_CHUNKS_CAP) pending.chunks.putIfAbsent(chunkIndex, ciphertext)
                }
            }
            return
        }
        if (transfer.contactId != senderId) return
        if (!writeChunk(transfer, chunkIndex, ciphertext)) return
        maybeCompleteTransfer(transferId, transfer)
    }

    private fun maybeCompleteTransfer(transferId: String, transfer: IncomingTransfer) {
        val complete = synchronized(transfer) { transfer.receivedIndices.size >= transfer.chunkCount }
        if (!complete) return
        if (incomingTransfers.remove(transferId) == null) return
        runCatching { transfer.out.close() }

        if (transfer.kind == PayloadKind.AVATAR) {
            // The photo we pulled has landed - the hash guard lifts, so a
            // *newer* photo later pulls again instead of being swallowed.
            requestedAvatarHashes.remove(transfer.contactId)
            localAvatarStamps.remove(transfer.contactId)
            scope.launch {
                contactDao.find(transfer.contactId)?.let {
                    val previous = it.avatarPath?.let { path -> java.io.File(path) }
                    contactDao.update(it.copy(avatarPath = transfer.outputFile.absolutePath))
                    if (previous != null && previous.absolutePath != transfer.outputFile.absolutePath) {
                        runCatching { previous.delete() }
                    }
                }
            }
            return
        }

        val entity = MessageEntity(
            messageId = transfer.messageId,
            contactId = transfer.threadId,
            fromMe = false,
            type = transfer.kind.toMessageType(),
            mediaPath = transfer.outputFile.absolutePath,
            mediaMimeType = transfer.mimeType,
            mediaFileName = transfer.fileName,
            mediaDurationMs = transfer.durationMs,
            timestamp = transfer.sentAt,
            seq = transfer.seq,
            deliveryState = DeliveryState.DELIVERED,
            senderContactId = transfer.senderContactId,
            batchId = transfer.batchId,
            batchIndex = transfer.batchIndex,
            batchTotal = transfer.batchTotal,
        )
        scope.launch {
            // Retries reuse the message id, so a completed transfer may simply be the
            // second copy of something already shown - store idempotently, but only
            // notify (and vibrate) the first time.
            if (messageDao.find(transfer.messageId) == null) {
                messageDao.upsert(entity)
                _events.tryEmit(ChatServiceEvent.MessageReceived(transfer.threadId, entity))
            }
        }
        sendDeliveredAck(transfer.contactId, transfer.messageId)
    }

    private fun PayloadKind.toMessageType(): MessageType = when (this) {
        PayloadKind.IMAGE -> MessageType.IMAGE
        PayloadKind.VIDEO -> MessageType.VIDEO
        PayloadKind.VOICE -> MessageType.VOICE
        else -> MessageType.FILE
    }

    // --- Retry queue for contacts who were unreachable ---

    private suspend fun retryPendingLoop() {
        var interval = RETRY_INTERVAL_MS
        while (started) {
            delay(interval)
            // Event-driven flushes still run immediately on connect/peer events.
            // When the queue is empty, back off instead of querying Room every 15 s
            // forever in the background; pending work returns to the fast lane.
            val hasUnsent = runCatching { messageDao.findUnsent().isNotEmpty() }.getOrDefault(false)
            if (hasUnsent) {
                runCatching { retryPendingNow() }
                interval = RETRY_INTERVAL_MS
            } else {
                // Cleanup is independent of the outgoing queue and must never be
                // skipped just because there is no message to retry.
                runCatching { sweepStaleTransfers() }
                interval = IDLE_RETRY_INTERVAL_MS
            }
            runCatching { retryPendingRequests() }
        }
    }

    /**
     * Dials [contactId] in the background without sending anything - opening a chat
     * warms its peer, so the first message usually finds a live connection instead
     * of paying the multi-second I2P dial. No-op when already connected.
     */
    fun warmConnection(contactId: String) {
        if (connectionForSend(contactId) != null) return
        scope.launch {
            val contact = contactDao.find(contactId) ?: return@launch
            if (contact.contactId in blockedContactIds) return@launch
            dialMutexFor(contactId).withLock {
                if (connectionForSend(contactId) != null) return@withLock
                runCatching { dialAndRegister(contactId, contact.i2pDestination) }
            }
        }
    }

    /** Warms every member of [groupId] - a group send fans out, so its dials warm up the same way. */
    fun warmGroup(groupId: String) {
        scope.launch {
            runCatching { groupMemberDao.findMembers(groupId) }.getOrDefault(emptyList())
                .forEach { warmConnection(it.contactId) }
        }
    }

    /**
     * Cold-start killer: the moment I2P connects, dial the most recently active
     * 1:1 contacts in the background, so the user's first message finds live
     * sockets instead of paying a cold I2P dial (tunnel use plus lease lookup,
     * easily tens of seconds) on the send path. Capped small - this is a head
     * start, not a fan-out.
     */
    private fun warmRecentContacts() {
        scope.launch {
            val myId = identityKeyManager.contactId()
            val threads = runCatching { messageDao.recentThreadIds(WARMUP_CONTACTS) }.getOrDefault(emptyList())
                .filter { it != myId }
            threads.forEach { warmConnection(it) }
        }
    }

    private suspend fun heartbeatLoop() {
        while (started) {
            delay(HEARTBEAT_MS)
            // Only already-open connections: a ping must never dial, or every
            // heartbeat would wake every dead peer like a retry sweep. The ping
            // still carries the profile stamp, so it doubles as profile refresh.
            (outgoingConnections.keys + incomingConnections.keys).distinct().forEach { contactId ->
                if (connectionForSend(contactId) == null) return@forEach
                runCatching {
                    trySendPayload(contactId, ChatPayload(UUID.randomUUID().toString(), System.currentTimeMillis(), PayloadKind.PING))
                }
            }
        }
    }

    private suspend fun retryPendingNow() {
        // Overlapping sweeps would double-send everything; whoever is already
        // sweeping covers the newcomer, so a contended sweep just skips.
        if (!retryMutex.tryLock()) return
        try {
            sweepStaleTransfers()
            val unsent = messageDao.findUnsent()
            val activeIds = unsent.mapTo(mutableSetOf()) { it.messageId }
            retryAttempts.keys.retainAll(activeIds)
            retryNotBefore.keys.retainAll(activeIds)
            // Each thread gets its own bounded lane, so one dead peer or an
            // unbounded history cannot starve every other conversation.
            coroutineScope {
                unsent.groupBy { it.contactId }.values.map { lane ->
                    async {
                        for (message in lane.take(RETRY_LANE_LIMIT)) {
                            if (System.currentTimeMillis() < (retryNotBefore[message.messageId] ?: 0L)) continue
                            val delivered = retryMessage(message)
                            scheduleNextRetry(message.messageId)
                            if (!delivered) {
                                // Direct P2P to this thread is down right now - wake the
                                // peer(s) with an empty ntfy ping so their worker starts
                                // the service and the queue can flow. Rate-limited inside.
                                pingThread(lane.first().contactId)
                                break
                            }
                        }
                    }
                }.awaitAll()
            }
        } finally {
            retryMutex.unlock()
        }
    }

    private suspend fun scheduleNextRetry(messageId: String) {
        val current = messageDao.find(messageId)
        if (current == null || (current.deliveryState != DeliveryState.PENDING && current.deliveryState != DeliveryState.SENT)) {
            retryAttempts.remove(messageId)
            retryNotBefore.remove(messageId)
            return
        }
        val attempt = (retryAttempts[messageId] ?: 0) + 1
        retryAttempts[messageId] = attempt
        val base = when {
            current.deliveryState == DeliveryState.SENT && current.type != MessageType.TEXT -> MEDIA_ACK_RESOLICIT_MS
            current.deliveryState == DeliveryState.SENT -> ACK_RESOLICIT_MS
            else -> RETRY_INTERVAL_MS
        }
        val multiplier = 1L shl (attempt - 1).coerceIn(0, 4)
        val delayMs = (base * multiplier).coerceAtMost(RETRY_BACKOFF_MAX_MS)
        retryNotBefore[messageId] = System.currentTimeMillis() + delayMs
    }

    /** Wakes one thread's peer(s) after a failed retry sweep - a 1:1 thread pings its contact, a group thread pings every member. Never pings self. */
    private suspend fun pingThread(threadId: String) {
        if (groupDao.find(threadId) != null) {
            runCatching { groupMemberDao.findMembers(threadId) }.getOrDefault(emptyList())
                .forEach { member -> if (!isSelf(member.contactId)) pushPinger.maybePing(member.contactId) }
        } else if (!isSelf(threadId)) {
            pushPinger.maybePing(threadId)
        }
    }

    /** Pushes out everything waiting for one contact as soon as their HELLO proves reachability. */
    private suspend fun flushFor(contactId: String) = retryMutex.withLock {
        val pending = messageDao.findUnsent().filter { message ->
            message.contactId == contactId || (
                groupDao.find(message.contactId) != null &&
                    groupMemberDao.findMembers(message.contactId).any { it.contactId == contactId }
                )
        }.take(RETRY_LANE_LIMIT)
        for (message in pending) {
            if (!retryMessage(message)) break
            scheduleNextRetry(message.messageId)
        }
    }

    /**
     * Returns false only when the send actually failed against a peer we tried to
     * reach - the sweep then stops that thread's lane (the peer is down, later
     * messages would fail the same way). Anything settled or skipped (confirmed,
     * blocked, unknown, file gone) returns true so the lane keeps moving.
     */
    private suspend fun retryMessage(message: MessageEntity): Boolean {
        val age = System.currentTimeMillis() - message.timestamp
        // SENT but only briefly unacked: re-send the payload to solicit a fresh
        // receipt. A lost ack must never wedge the message at "sent" forever -
        // and re-sends are idempotent on the receiving side (same message id,
        // just another ack).
        val resolicit = message.deliveryState == DeliveryState.SENT && age > ACK_RESOLICIT_MS
        // Group threads live under the group id, not a contact id - resolving them as
        // contacts silently skipped every failed group message forever.
        if (groupDao.find(message.contactId) != null) {
            return retryGroupMessage(message.contactId, message)
        }
        val contact = contactDao.find(message.contactId)
        if (contact == null || contact.contactId in blockedContactIds) {
            messageDao.updateState(message.messageId, DeliveryState.FAILED)
            return true
        }
        val delivered = if (message.type == MessageType.TEXT) {
            trySendPayload(
                message.contactId,
                ChatPayload(
                    message.messageId,
                    message.timestamp,
                    PayloadKind.TEXT,
                    seq = message.seq,
                    batchId = message.batchId,
                    batchIndex = message.batchIndex,
                    batchTotal = message.batchTotal,
                    text = message.text,
                ),
            )
        } else {
            val file = message.mediaPath?.let { File(it) }?.takeIf { it.exists() && it.length() > 0 }
            if (file == null) {
                messageDao.updateState(message.messageId, DeliveryState.FAILED)
                true
            } else {
                resendMedia(message, file, contact.i2pDestination, groupId = null, toContactId = message.contactId)
            }
        }
        if (delivered && !resolicit) messageDao.updateState(message.messageId, DeliveryState.SENT)
        return delivered
    }

    private suspend fun retryGroupMessage(groupId: String, message: MessageEntity): Boolean {
        val resolicit = message.deliveryState == DeliveryState.SENT
        val members = groupMemberDao.findMembers(groupId)
        if (members.isEmpty()) {
            // Everyone left (or solo group) - nothing to send to, confirm locally.
            messageDao.updateState(message.messageId, DeliveryState.DELIVERED)
            return true
        }
        val delivered = if (message.type == MessageType.TEXT) {
            val payload = ChatPayload(
                message.messageId,
                message.timestamp,
                PayloadKind.TEXT,
                seq = message.seq,
                batchId = message.batchId,
                batchIndex = message.batchIndex,
                batchTotal = message.batchTotal,
                text = message.text,
                groupId = groupId,
            )
            coroutineScope {
                members.map { async { trySendPayload(it.contactId, payload) } }.awaitAll().any { it }
            }
        } else {
            val file = message.mediaPath?.let { File(it) }?.takeIf { it.exists() && it.length() > 0 }
            if (file == null) {
                messageDao.updateState(message.messageId, DeliveryState.FAILED)
                return true
            }
            coroutineScope {
                members.map { member ->
                    async {
                        val contact = contactDao.find(member.contactId) ?: return@async false
                        if (contact.contactId in blockedContactIds) return@async false
                        resendMedia(message, file, contact.i2pDestination, groupId = groupId, toContactId = member.contactId)
                    }
                }.awaitAll().any { it }
            }
        }
        if (delivered && !resolicit) messageDao.updateState(message.messageId, DeliveryState.SENT)
        return delivered
    }

    private suspend fun resendMedia(message: MessageEntity, sourceFile: File, i2pDestination: String, groupId: String?, toContactId: String): Boolean {
        // A retried media message reuses a fresh transfer id/key - the original attempt may have
        // partially landed on the peer's side, and re-keying is simpler and just as cheap as
        // trying to resume a specific byte offset.
        val transferId = UUID.randomUUID()
        val key = MediaCrypto.generateKey()
        val nonceSalt = MediaCrypto.generateNonceSalt()
        val size = sourceFile.length()
        val chunkCount = FileChunks.chunkCount(size, MediaCrypto.CHUNK_SIZE).coerceAtLeast(1)
        val control = ChatPayload(
            messageId = message.messageId,
            sentAt = message.timestamp,
            kind = when (message.type) {
                MessageType.IMAGE -> PayloadKind.IMAGE
                MessageType.VIDEO -> PayloadKind.VIDEO
                MessageType.VOICE -> PayloadKind.VOICE
                else -> PayloadKind.FILE
            },
            seq = message.seq,
            batchId = message.batchId,
            batchIndex = message.batchIndex,
            batchTotal = message.batchTotal,
            mediaMimeType = message.mediaMimeType,
            mediaFileName = message.mediaFileName,
            mediaSizeBytes = size,
            mediaDurationMs = message.mediaDurationMs,
            mediaTransferId = transferId.toString(),
            mediaKeyBase64 = Base64.encodeToString(key, Base64.NO_WRAP),
            mediaNonceSaltBase64 = Base64.encodeToString(nonceSalt, Base64.NO_WRAP),
            mediaChunkCount = chunkCount,
            groupId = groupId,
        )
        return runCatching {
            check(trySendPayload(toContactId, control))
            check(sendChunkStreamFromFile(toContactId, i2pDestination, transferId, key, nonceSalt, sourceFile, chunkCount))
        }.isSuccess
    }

    /** Confirms receipt back to the sender - this is what stops their spinner. Fire-and-forget: a lost receipt just means another retry cycle, never lost data. */
    /**
     * Confirms receipt back to the sender - this is what stops their spinner. Goes
     * out as a small burst: one lost ack used to wedge the sender's message at
     * "sent" even though it had arrived.
     */
    private fun sendDeliveredAck(contactId: String, ackForMessageId: String) {
        scope.launch {
            repeat(3) { attempt ->
                if (attempt > 0) delay(300)
                runCatching {
                    trySendPayload(
                        contactId,
                        ChatPayload(UUID.randomUUID().toString(), System.currentTimeMillis(), PayloadKind.DELIVERED_ACK, ackForMessageId = ackForMessageId),
                    )
                }
            }
        }
    }

    /** Drops transfers whose chunks stopped arriving mid-photo: closes the leaked file handle and deletes the partial file. */
    private fun sweepStaleTransfers() {
        val cutoff = System.currentTimeMillis() - STALE_TRANSFER_MS
        val staleIds = incomingTransfers.filterValues { it.startedAt < cutoff }.keys.toList()
        staleIds.forEach { id ->
            incomingTransfers.remove(id)?.let { transfer ->
                runCatching { transfer.out.close() }
                runCatching { transfer.outputFile.delete() }
                if (transfer.kind == PayloadKind.AVATAR) {
                    requestedAvatarHashes.remove(transfer.contactId)
                    localAvatarStamps.remove(transfer.contactId)
                }
            }
        }
        pendingChunks.entries.removeIf { (_, pending) -> pending.startedAt < cutoff }
    }

    // --- Connection handling ---

    private fun handleIncomingSocket(socket: Socket, viaLan: Boolean) {
        // stop() uses this same monitor. Registration, transport ownership
        // handoff and reader launch are atomic with its pending-socket snapshot;
        // a rejected socket is closed on IO outside the monitor.
        val launched = try {
            synchronized(this) {
                val lifecycle = lifecycleScope
                if (lifecycle == null || !lifecycle.isActive) {
                    if (viaLan) lanTransport.releaseAccepted(socket) else i2pTransport.releaseAccepted(socket)
                    false
                } else {
                    pendingSockets += socket
                    if (viaLan) lanTransport.releaseAccepted(socket) else i2pTransport.releaseAccepted(socket)
                    lifecycle.launch {
                        var fromContactId: String? = null
                        val connection = runCatching { P2pConnection(socket) }.getOrNull()
                        if (connection == null) {
                            // Socket was closed by stop() before we could wrap it.
                            pendingSockets -= socket
                            runCatching { socket.close() }
                            return@launch
                        }
                        try {
                            while (true) {
                                val bytes = connection.receiveCancellable()
                                if (bytes.isEmpty()) continue
                                when (bytes[0]) {
                                    FRAME_HELLO -> {
                                        val claimed = bytes.copyOfRange(1, bytes.size).decodeToString()
                                        // Over I2P the destination that dialled us is itself proof of identity.
                                        // A LAN socket proves nothing, so only honour the claim if mDNS actually
                                        // announced that contact at this address - see LanTransport.matchesDiscovered.
                                        val identityPlausible = !viaLan || lanTransport.matchesDiscovered(claimed, socket.inetAddress)
                                        if (!identityPlausible || claimed in blockedContactIds) return@launch
                                        fromContactId = claimed
                                        if (!registerIncoming(claimed, connection)) return@launch
                                        // They just proved reachable - flush anything waiting
                                        // for them instead of sitting until the retry tick, and
                                        // push our profile: they may have missed every broadcast
                                        // we sent while they were offline.
                                        scope.launch { runCatching { flushFor(claimed) } }
                                        sendProfileTo(claimed)
                                        syncGroupStateTo(claimed)
                                    }
                                    FRAME_MEDIA_CHUNK -> onMediaChunkReceived(bytes, fromContactId)
                                    FRAME_FRIEND_REQUEST -> handleFriendRequestFrame(bytes, fromContactId)
                                    FRAME_FRIEND_RESPONSE -> handleFriendResponseFrame(bytes, fromContactId)
                                    FRAME_MESSAGE, FRAME_PREKEY -> {
                                        val senderId = fromContactId ?: continue
                                        if (senderId in blockedContactIds) continue
                                        onEnvelopeReceived(senderId, bytes)
                                    }
                                }
                            }
                        } catch (_: Exception) {
                            // connection closed by peer, or network error - normal, nothing to do
                        } finally {
                            pendingSockets -= socket
                            fromContactId?.let { id ->
                                if (incomingConnections[id] === connection) incomingConnections.remove(id)
                            }
                            connection.close()
                        }
                    }
                    true
                }
            }
        } catch (_: Exception) {
            false
        }
        if (!launched) {
            pendingSockets -= socket
            scope.launch { runCatching { socket.close() } }
        }
    }

    private suspend fun readLoop(contactId: String, connection: P2pConnection) {
        try {
            while (true) {
                val bytes = connection.receiveCancellable()
                if (bytes.isEmpty()) continue
                when (bytes[0]) {
                    FRAME_MEDIA_CHUNK -> onMediaChunkReceived(bytes, contactId)
                    FRAME_FRIEND_RESPONSE -> handleFriendResponseFrame(bytes, contactId)
                    FRAME_MESSAGE, FRAME_PREKEY -> if (contactId !in blockedContactIds) onEnvelopeReceived(contactId, bytes)
                    else -> Unit
                }
            }
        } catch (_: Exception) {
            // normal on connection close
        } finally {
            if (outgoingConnections[contactId] === connection) outgoingConnections.remove(contactId)
            connection.close()
        }
    }

    private fun rejectLegacyCall(contactId: String, callId: String?) {
        if (callId == null) return
        scope.launch {
            runCatching {
                trySendPayload(
                    contactId,
                    ChatPayload(UUID.randomUUID().toString(), System.currentTimeMillis(), PayloadKind.CALL_REJECT, callId = callId),
                )
            }
        }
    }

    /** Pins the identity already vetted in the contact row; never trusts a new HELLO claim. */
    private suspend fun pinContactIdentity(contactId: String): Boolean {
        if (contactId == identityKeyManager.contactId()) return false
        val contact = contactDao.find(contactId) ?: return false
        val address = SignalProtocolAddress(contactId, 1)
        val existing = protocolStore.getIdentity(address)
        if (existing != null) return existing.serialize().contentEquals(contact.identityKeyBytes)
        protocolStore.saveIdentity(address, IdentityKey(contact.identityKeyBytes))
        return true
    }

    /** True for the direct thread, or when the sender belongs to the addressed group. */
    private suspend fun canReceiveThread(senderContactId: String, threadId: String): Boolean {
        if (senderContactId == identityKeyManager.contactId()) return false
        val group = groupDao.find(threadId)
        if (group != null) {
            return group.ownerId == senderContactId || groupMemberDao.findMembers(threadId).any { it.contactId == senderContactId }
        }
        return senderContactId == threadId
    }

    private suspend fun onEnvelopeReceived(contactId: String, bytes: ByteArray) {
        // Ordinary encrypted traffic is accepted only for an already trusted
        // contact. Friend handshake frames have their own authenticated paths;
        // this prevents an arbitrary HELLO claim from getting TOFU trust.
        if (!pinContactIdentity(contactId)) return
        val envelope = EncryptedEnvelope(isPreKeyMessage = bytes[0] == FRAME_PREKEY, ciphertext = bytes.copyOfRange(1, bytes.size))
        val plaintext = runCatching { cipherFor(contactId).decrypt(envelope) }.getOrNull() ?: return
        val payload = runCatching { json.decodeFromString(ChatPayload.serializer(), plaintext.decodeToString()) }.getOrNull() ?: return

        applySenderProfile(contactId, payload)

        when (payload.kind) {
            // Calls were removed because PCM-over-ratchet cannot work reliably on I2P.
            // Keep wire compatibility for one release: old peers get a explicit reject,
            // while all other legacy call packets are ignored instead of crashing.
            PayloadKind.CALL_OFFER -> rejectLegacyCall(contactId, payload.callId)
            PayloadKind.CALL_ANSWER, PayloadKind.CALL_REJECT, PayloadKind.CALL_HANGUP, PayloadKind.CALL_AUDIO -> Unit
            // Heartbeat: nothing to do - the profile stamp was already applied above.
            PayloadKind.PING -> Unit
            PayloadKind.IMAGE, PayloadKind.VIDEO, PayloadKind.VOICE, PayloadKind.FILE, PayloadKind.AVATAR -> scope.launch {
                if (!canReceiveThread(contactId, payload.groupId ?: contactId)) return@launch
                // A re-solicited control for a transfer that already finished just re-acks.
                if (messageDao.find(payload.messageId) == null) {
                    beginIncomingTransfer(contactId, payload)
                } else {
                    sendDeliveredAck(contactId, payload.messageId)
                }
            }
            PayloadKind.GROUP_INVITE -> scope.launch { handleGroupInvite(contactId, payload) }
            PayloadKind.GROUP_ROSTER_UPDATE -> scope.launch { handleGroupRosterUpdate(contactId, payload) }
            PayloadKind.GROUP_DELETE -> scope.launch { handleGroupDelete(contactId, payload) }
            PayloadKind.DELIVERED_ACK -> scope.launch {
                val messageId = payload.ackForMessageId ?: return@launch
                val message = messageDao.find(messageId) ?: return@launch
                if (canReceiveThread(contactId, message.contactId)) {
                    messageDao.updateState(messageId, DeliveryState.DELIVERED)
                }
            }
            // Legacy read receipts are ignored: seeing a message is local-only.
            PayloadKind.READ_ACK -> Unit
            PayloadKind.PROFILE_UPDATE -> scope.launch {
                val nickname = payload.profileNickname?.trim().orEmpty()
                val topic = payload.pushTopic?.takeIf { cz.kuclab.hertzchat.p2p.NtfyPing.isValidTopic(it) }
                if (nickname.isNotEmpty() || topic != null) {
                    contactDao.find(contactId)?.let { contact ->
                        contactDao.update(contact.copy(nickname = nickname.ifEmpty { contact.nickname }, pushTopic = topic ?: contact.pushTopic))
                    }
                }
            }
            PayloadKind.PROFILE_REQUEST -> sendProfileTo(contactId, force = true)
            PayloadKind.TEXT -> {
                val threadId = payload.groupId ?: contactId
                scope.launch {
                    if (!canReceiveThread(contactId, threadId)) return@launch
                    // Same dedup as media below: retried texts reuse the message id.
                    if (messageDao.find(payload.messageId) == null) {
                        val mentions = if (payload.groupId != null) resolveMentions(payload.groupId, payload.text.orEmpty()) else emptyList()
                        val entity = MessageEntity(
                            messageId = payload.messageId,
                            contactId = threadId,
                            fromMe = false,
                            type = MessageType.TEXT,
                            text = payload.text,
                            timestamp = payload.sentAt,
                            seq = payload.seq,
                            deliveryState = DeliveryState.DELIVERED,
                            senderContactId = if (payload.groupId != null) contactId else null,
                            mentionedContactIds = mentions.takeIf { it.isNotEmpty() }?.joinToString(","),
                            batchId = payload.batchId,
                            batchIndex = payload.batchIndex,
                            batchTotal = payload.batchTotal,
                        )
                        messageDao.upsert(entity)
                        _events.tryEmit(ChatServiceEvent.MessageReceived(threadId, entity))
                    }
                    sendDeliveredAck(contactId, payload.messageId)
                }
            }
            else -> Unit
        }
    }

    private fun handleFriendRequestFrame(bytes: ByteArray, expectedContactId: String?) {
        val request = runCatching {
            json.decodeFromString(FriendRequestPayload.serializer(), bytes.copyOfRange(1, bytes.size).decodeToString())
        }.getOrNull() ?: return
        val senderContactId = runCatching {
            identityKeyManager.contactIdFor(Base64.decode(request.identityKeyBase64, Base64.NO_WRAP))
        }.getOrNull() ?: return
        if (expectedContactId != senderContactId ||
            request.preKeyBundle.identityKeyBase64 != request.identityKeyBase64 ||
            senderContactId in blockedContactIds
        ) return
        val incoming = IncomingFriendRequest(senderContactId, request.nickname, request)
        scope.launch {
            // Vouched for by mutual membership in a group we already joined ourselves - no need to bother the user with a manual prompt for it.
            val viaKnownGroup = request.viaGroupId?.let { groupId ->
                groupDao.find(groupId) != null && groupMemberDao.findMembers(groupId).any { it.contactId == senderContactId }
            } == true
            val isSelf = senderContactId == identityKeyManager.contactId()
            if (isSelf) return@launch // The self row already exists; never re-upsert it through a handshake.
            val alreadyTrusted = contactDao.find(senderContactId) != null
            if (alreadyTrusted || settingsRepository.settings.first().autoAcceptFriendRequests || viaKnownGroup) {
                respondFriendRequest(incoming, true)
            } else {
                _incomingRequests.value = _incomingRequests.value.upsertIncomingRequest(incoming)
                _events.tryEmit(ChatServiceEvent.FriendRequestReceived(incoming))
            }
        }
    }

    private fun handleFriendResponseFrame(bytes: ByteArray, expectedContactId: String?) {
        val response = runCatching {
            json.decodeFromString(FriendResponsePayload.serializer(), bytes.copyOfRange(1, bytes.size).decodeToString())
        }.getOrNull() ?: return
        if (!response.accepted) return
        val senderContactId = runCatching {
            identityKeyManager.contactIdFor(Base64.decode(response.identityKeyBase64, Base64.NO_WRAP))
        }.getOrNull() ?: return
        // A response is meaningful only on the connection to the person we actually
        // asked, and only while that exact request is still pending. This prevents an
        // unsolicited frame from creating a trusted contact or replacing its destination.
        val pending = pendingRequestTarget(senderContactId) ?: return
        if (expectedContactId != senderContactId ||
            pending.identityKeyBase64 != response.identityKeyBase64 ||
            pending.i2pDestination != response.i2pDestination
        ) return
        val bundle = response.preKeyBundle ?: return
        if (bundle.identityKeyBase64 != response.identityKeyBase64) return

        scope.launch {
            runCatching {
                // Process the signed Signal bundle before trusting the contact row.
                // A forged bundle therefore cannot poison the contact list even when
                // the attacker knows a public Gerin ID.
                cipherFor(senderContactId).establishSessionFromBundle(bundle.toPreKeyBundle())
                addTrustedContact(senderContactId, response.nickname, response.identityKeyBase64, response.i2pDestination, response.pushTopic)
                _incomingRequests.value = _incomingRequests.value.withoutIncomingContact(senderContactId)
                forgetPendingRequest(senderContactId)
                sendProfileTo(senderContactId, force = true)
                requestProfile(senderContactId)
            }
        }
    }

    private fun frame(type: Byte, payload: ByteArray): ByteArray = byteArrayOf(type) + payload
}
