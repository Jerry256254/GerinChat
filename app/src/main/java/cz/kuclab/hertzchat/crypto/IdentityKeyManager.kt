package cz.kuclab.hertzchat.crypto

import android.content.Context
import android.util.Base64
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import cz.kuclab.hertzchat.data.db.AppDatabase
import cz.kuclab.hertzchat.data.db.KyberPreKeyEntity
import cz.kuclab.hertzchat.data.db.PreKeyEntity
import cz.kuclab.hertzchat.data.db.SignedPreKeyEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlin.random.Random
import org.signal.libsignal.protocol.IdentityKeyPair
import org.signal.libsignal.protocol.ecc.ECKeyPair
import org.signal.libsignal.protocol.kem.KEMKeyPair
import org.signal.libsignal.protocol.kem.KEMKeyType
import org.signal.libsignal.protocol.state.KyberPreKeyRecord
import org.signal.libsignal.protocol.state.PreKeyBundle
import org.signal.libsignal.protocol.state.PreKeyRecord
import org.signal.libsignal.protocol.state.SignedPreKeyRecord

private const val PREFS_NAME = "hertzchat_identity_prefs"
private const val KEY_IDENTITY_KEYPAIR = "identity_keypair"
private const val KEY_REGISTRATION_ID = "registration_id"
private const val KEY_NICKNAME = "nickname"
private const val KEY_I2P_PRIVATE_KEY = "i2p_private_key"
private const val KEY_I2P_DESTINATION = "i2p_destination"
private const val KEY_DELETED_GROUPS = "deleted_group_ids"
private const val KEY_PENDING_REQUESTS = "pending_friend_requests"
private const val DATABASE_NAME = "hertzchat.db"

private const val ONE_TIME_PREKEY_COUNT = 100
private const val ONE_TIME_PREKEY_LOW_WATERMARK = 20

/**
 * Owns the device-bound cryptographic identity. Reads never mint a replacement:
 * only explicit fresh onboarding may create one, and inconsistent state fails closed.
 */
@Singleton
class IdentityKeyManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val databaseProvider: Provider<AppDatabase>,
) {
    private val database: AppDatabase by lazy { databaseProvider.get() }
    private val identityLock = Any()
    private val preKeyLock = Any()

    private val prefs by lazy {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    @Volatile private var cachedIdentity: IdentityKeyPair? = null
    @Volatile private var cachedRegistrationId: Int? = null
    @Volatile private var cachedNickname: String? = null

    val hasIdentity: Boolean
        get() = identityStatus() == IdentityStatus.READY

    fun identityStatus(): IdentityStatus = synchronized(identityLock) {
        runCatching { identityStatusLocked() }.getOrDefault(IdentityStatus.UNREADABLE)
    }

    /** Must be called with [identityLock] held. Never generates or repairs identity fields. */
    private fun identityStatusLocked(): IdentityStatus {
        // Import is fresh-only and creation is single-flight, so a verified process-local
        // identity cannot be replaced behind our back. Restart always clears this cache.
        if (cachedIdentity != null && cachedRegistrationId != null && cachedNickname != null) {
            return IdentityStatus.READY
        }
        val stored = prefs.getString(KEY_IDENTITY_KEYPAIR, null)
        val registration = prefs.getInt(KEY_REGISTRATION_ID, 0)
        val storedNickname = prefs.getString(KEY_NICKNAME, null)
        val decoded = stored?.let { value ->
            runCatching { IdentityKeyPair(Base64.decode(value, Base64.NO_WRAP)) }.getOrNull()
        }
        if (decoded != null) cachedIdentity = decoded
        val auxiliaryData = listOf(
            KEY_I2P_PRIVATE_KEY,
            KEY_I2P_DESTINATION,
            KEY_DELETED_GROUPS,
            KEY_PENDING_REQUESTS,
        ).any { prefs.contains(it) }
        val status = classifyIdentityState(
            keyPresent = stored != null,
            keyValid = decoded != null,
            registrationId = registration,
            nickname = storedNickname,
            hasAuxiliaryData = auxiliaryData,
            databaseExists = context.getDatabasePath(DATABASE_NAME).exists(),
        )
        if (status == IdentityStatus.READY) {
            cachedRegistrationId = registration
            cachedNickname = storedNickname
        }
        return status
    }

    /** Must be called with [identityLock] held. */
    private fun requireReadyLocked() {
        when (identityStatusLocked()) {
            IdentityStatus.READY -> Unit
            IdentityStatus.MISSING -> throw IdentityMissingException()
            IdentityStatus.UNREADABLE -> throw IdentityUnreadableException()
        }
    }

    var nickname: String
        get() = synchronized(identityLock) {
            requireReadyLocked()
            cachedNickname ?: throw IdentityUnreadableException("Nickname is missing")
        }
        set(value) {
            val clean = value.trim()
            require(clean.isNotBlank()) { "Nickname must not be blank" }
            synchronized(identityLock) {
                requireReadyLocked()
                check(prefs.edit().putString(KEY_NICKNAME, clean).commit()) { "Could not persist nickname" }
                cachedNickname = clean
            }
        }

    /** Read-only after provisioning. A missing key is an error, never a reason to generate another. */
    fun identityKeyPair(): IdentityKeyPair = synchronized(identityLock) {
        requireReadyLocked()
        cachedIdentity ?: throw IdentityUnreadableException("Identity key is missing")
    }

    fun registrationId(): Int = synchronized(identityLock) {
        requireReadyLocked()
        cachedRegistrationId ?: throw IdentityUnreadableException("Registration id is missing")
    }

    /** Stable, shareable contact ID derived from the public identity key. */
    fun contactId(): String = contactIdFor(identityKeyPair().publicKey.serialize())

    var i2pPrivateKey: String
        get() = synchronized(identityLock) { prefs.getString(KEY_I2P_PRIVATE_KEY, "") ?: "" }
        set(value) = synchronized(identityLock) {
            requireReadyLocked()
            check(prefs.edit().putString(KEY_I2P_PRIVATE_KEY, value).commit()) { "Could not persist I2P private key" }
        }

    var i2pDestination: String
        get() = synchronized(identityLock) { prefs.getString(KEY_I2P_DESTINATION, "") ?: "" }
        set(value) = synchronized(identityLock) {
            requireReadyLocked()
            check(prefs.edit().putString(KEY_I2P_DESTINATION, value).commit()) { "Could not persist I2P destination" }
        }

    var deletedGroupIds: Set<String>
        get() = synchronized(identityLock) { prefs.getStringSet(KEY_DELETED_GROUPS, emptySet()) ?: emptySet() }
        set(value) = synchronized(identityLock) {
            check(prefs.edit().putStringSet(KEY_DELETED_GROUPS, value.take(50).toSet()).commit()) {
                "Could not persist deleted group ids"
            }
        }

    var pendingFriendRequests: Set<String>
        get() = synchronized(identityLock) { prefs.getStringSet(KEY_PENDING_REQUESTS, emptySet()) ?: emptySet() }
        set(value) = synchronized(identityLock) {
            check(prefs.edit().putStringSet(KEY_PENDING_REQUESTS, value.take(50).toSet()).commit()) {
                "Could not persist pending friend requests"
            }
        }

    fun contactIdFor(identityKeyBytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(identityKeyBytes)
        return Base64.encodeToString(digest.copyOfRange(0, 16), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    /** The only fresh-identity creation path. Existing or inconsistent state is never overwritten. */
    fun createIdentityAndPreKeys(chosenNickname: String?) {
        synchronized(identityLock) {
            when (identityStatusLocked()) {
                IdentityStatus.READY -> Unit // A concurrent creator won; keep its identity.
                IdentityStatus.UNREADABLE -> throw IdentityUnreadableException()
                IdentityStatus.MISSING -> {
                    val pair = IdentityKeyPair.generate()
                    val registration = Random.nextInt(1, 16384)
                    val name = chosenNickname?.trim()?.takeIf { it.isNotBlank() }
                        ?: AnonymousNicknameGenerator.generate()
                    check(
                        prefs.edit()
                            .putString(KEY_IDENTITY_KEYPAIR, Base64.encodeToString(pair.serialize(), Base64.NO_WRAP))
                            .putInt(KEY_REGISTRATION_ID, registration)
                            .putString(KEY_NICKNAME, name)
                            .remove(KEY_I2P_PRIVATE_KEY)
                            .remove(KEY_I2P_DESTINATION)
                            .remove(KEY_DELETED_GROUPS)
                            .remove(KEY_PENDING_REQUESTS)
                            .commit(),
                    ) { "Could not persist new identity" }
                    cachedIdentity = pair
                    cachedRegistrationId = registration
                    cachedNickname = name
                }
            }
        }
        ensurePreKeys()
    }

    /** Provisions missing prekeys for an already valid identity; never creates identity fields. */
    fun ensurePreKeys() = synchronized(preKeyLock) { ensurePreKeysLocked() }

    /** Must be called with [preKeyLock] held. */
    private fun ensurePreKeysLocked() {
        identityKeyPair()
        registrationId()
        nickname
        topUpOneTimePreKeysIfNeeded()
        ensureSignedPreKey()
        ensureKyberPreKey()
    }

    private fun topUpOneTimePreKeysIfNeeded() {
        val dao = database.preKeyDao()
        if (dao.count() >= ONE_TIME_PREKEY_LOW_WATERMARK) return
        var nextId = (dao.maxId() ?: 0) + 1
        repeat(ONE_TIME_PREKEY_COUNT) {
            val keyPair = ECKeyPair.generate()
            dao.upsert(PreKeyEntity(nextId, PreKeyRecord(nextId, keyPair).serialize()))
            nextId++
        }
    }

    private fun ensureSignedPreKey() {
        val dao = database.signedPreKeyDao()
        if (dao.findAll().isNotEmpty()) return
        val identity = identityKeyPair()
        val keyPair = ECKeyPair.generate()
        val signature = identity.privateKey.calculateSignature(keyPair.publicKey.serialize())
        val id = 1
        dao.upsert(SignedPreKeyEntity(id, SignedPreKeyRecord(id, System.currentTimeMillis(), keyPair, signature).serialize()))
    }

    private fun ensureKyberPreKey() {
        val dao = database.kyberPreKeyDao()
        if (dao.findAll().isNotEmpty()) return
        val identity = identityKeyPair()
        val keyPair = KEMKeyPair.generate(KEMKeyType.KYBER_1024)
        val signature = identity.privateKey.calculateSignature(keyPair.publicKey.serialize())
        val id = 1
        dao.upsert(KyberPreKeyEntity(id, KyberPreKeyRecord(id, System.currentTimeMillis(), keyPair, signature).serialize()))
    }

    /** Builds a bundle only for an existing identity, with provisioning and reads serialized. */
    fun currentPreKeyBundle(deviceId: Int = 1): PreKeyBundle = synchronized(preKeyLock) {
        ensurePreKeysLocked()
        val preKeyDao = database.preKeyDao()
        val signedPreKey = database.signedPreKeyDao().findAll().first()
        val kyberPreKey = database.kyberPreKeyDao().findAll().first()
        val oneTime = preKeyDao.maxId()?.let { preKeyDao.find(it) }
        val signedRecord = SignedPreKeyRecord(signedPreKey.record)
        val kyberRecord = KyberPreKeyRecord(kyberPreKey.record)
        val oneTimeRecord = oneTime?.let { PreKeyRecord(it.record) }
        PreKeyBundle(
            registrationId(),
            deviceId,
            oneTimeRecord?.id ?: PreKeyBundle.NULL_PRE_KEY_ID,
            oneTimeRecord?.keyPair?.publicKey,
            signedRecord.id,
            signedRecord.keyPair.publicKey,
            signedRecord.signature,
            identityKeyPair().publicKey,
            kyberRecord.id,
            kyberRecord.keyPair.publicKey,
            kyberRecord.signature,
        )
    }

    /** Exports a complete, immediately importable identity; an unfinished I2P key is rejected. */
    fun exportIdentityJson(): String = synchronized(identityLock) {
        requireReadyLocked()
        val i2pKey = prefs.getString(KEY_I2P_PRIVATE_KEY, "").orEmpty()
        check(i2pKey.isNotBlank()) { "I2P identity key is not ready yet" }
        org.json.JSONObject()
            .put("identityKeyPair", Base64.encodeToString(identityKeyPair().serialize(), Base64.NO_WRAP))
            .put("registrationId", registrationId())
            .put("nickname", nickname)
            .put("i2pPrivateKey", i2pKey)
            .toString()
    }

    /**
     * Imports only into a confirmed fresh, database-free installation. This prevents a new
     * keypair from being paired with old sessions, signed prekeys or protocol singletons.
     */
    fun importIdentityJson(json: String) {
        val obj = org.json.JSONObject(json)
        val imported = IdentityKeyPair(Base64.decode(obj.getString("identityKeyPair"), Base64.NO_WRAP))
        val registration = obj.getInt("registrationId")
        val name = obj.getString("nickname").trim()
        val i2pKey = obj.getString("i2pPrivateKey")
        require(registration > 0 && name.isNotBlank() && i2pKey.isNotBlank()) { "Incomplete identity export" }
        synchronized(identityLock) {
            check(identityStatusLocked() == IdentityStatus.MISSING) {
                "Identity import is allowed only on a fresh installation"
            }
            check(!context.getDatabasePath(DATABASE_NAME).exists()) { "Existing database must not be paired with an imported identity" }
            check(
                prefs.edit()
                    .putString(KEY_IDENTITY_KEYPAIR, Base64.encodeToString(imported.serialize(), Base64.NO_WRAP))
                    .putInt(KEY_REGISTRATION_ID, registration)
                    .putString(KEY_NICKNAME, name)
                    .putString(KEY_I2P_PRIVATE_KEY, i2pKey)
                    .remove(KEY_I2P_DESTINATION)
                    .remove(KEY_DELETED_GROUPS)
                    .remove(KEY_PENDING_REQUESTS)
                    .commit(),
            ) { "Could not persist imported identity" }
            cachedIdentity = imported
            cachedRegistrationId = registration
            cachedNickname = name
        }
    }
}
