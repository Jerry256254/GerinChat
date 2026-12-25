package cz.kuclab.hertzchat.data.agent

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import cz.kuclab.hertzchat.network.agent.AgentPushContract
import cz.kuclab.hertzchat.network.agent.AgentSession
import cz.kuclab.hertzchat.network.agent.GerinAgentContract
import cz.kuclab.hertzchat.network.agent.isValidAgentLinkId
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

private const val AGENT_PREFS = "gerin_agent_oauth_prefs"
private const val KEY_ACCESS = "access_token"
private const val KEY_REFRESH = "refresh_token"
private const val KEY_EXPIRES = "expires_at_ms"
private const val KEY_LINK = "link_id"
private const val KEY_CONVERSATION = "conversation_id"
private const val KEY_BASELINE = "baseline_seq"
private const val KEY_SCOPES = "scopes"
private const val KEY_PENDING_VERIFIER = "pending_verifier"
private const val KEY_PENDING_STATE = "pending_state"
private const val KEY_PENDING_INTENT = "pending_pairing_intent"
private const val KEY_PENDING_CREATED = "pending_created_at_ms"
private const val KEY_PENDING_VAULT = "pending_vault_requested"
private const val KEY_ACTIVE_JOBS_LINK = "active_jobs_link_id"
private const val KEY_ACTIVE_JOBS_JSON = "active_jobs_json"
private const val KEY_TERMINATED_JOBS_LINK = "terminated_jobs_link_id"
private const val KEY_TERMINATED_JOBS_JSON = "terminated_jobs_json"

private fun pushEndpointKey(linkId: String) = "unifiedpush_endpoint_$linkId"
private fun pushInstanceKey(linkId: String) = "unifiedpush_instance_$linkId"
private fun pushAttemptedKey(linkId: String) = "unifiedpush_attempted_$linkId"
private fun pushAttemptedAtKey(linkId: String) = "unifiedpush_attempted_at_$linkId"
private fun pushUserDisabledKey(linkId: String) = "notify_user_disabled_$linkId"
private fun pushNtfyServerKey(linkId: String) = "notify_ntfy_server_$linkId"
private fun pushEventsKey(linkId: String) = "notify_handled_events_$linkId"
private fun historyBackfilledKey(linkId: String) = "history_backfilled_$linkId"
private fun pushStateKeys(linkId: String) = listOf(
    pushEndpointKey(linkId),
    pushInstanceKey(linkId),
    pushAttemptedKey(linkId),
    pushAttemptedAtKey(linkId),
    pushUserDisabledKey(linkId),
    pushNtfyServerKey(linkId),
    pushEventsKey(linkId),
)

data class AgentUnifiedPushRegistration(
    val linkId: String,
    val endpoint: String,
    val instance: String,
)

data class PendingAgentPairing(
    val verifier: String,
    val state: String,
    val pairingIntentId: String,
    val createdAtEpochMs: Long,
    val vaultRequested: Boolean = false,
)

/**
 * Tokens and the in-flight PKCE verifier live only in this Keystore-backed
 * encrypted prefs file. They are never written to Room, DataStore, URL logs or WebView.
 */
@Singleton
class GerinOAuthStore @Inject constructor(@ApplicationContext context: Context) {
    private val appContext = context.applicationContext

    private val prefs by lazy {
        val masterKey = MasterKey.Builder(appContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            appContext,
            AGENT_PREFS,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    @Synchronized
    fun loadSession(): AgentSession? {
        if (!prefs.contains(KEY_ACCESS) && !prefs.contains(KEY_REFRESH) && !prefs.contains(KEY_LINK)) return null
        val access = prefs.getString(KEY_ACCESS, null)
        val refresh = prefs.getString(KEY_REFRESH, null)
        val link = prefs.getString(KEY_LINK, null)
        val conversation = prefs.getString(KEY_CONVERSATION, null)
        if (access.isNullOrBlank() || refresh.isNullOrBlank() || link.isNullOrBlank() || conversation.isNullOrBlank()) {
            throw IllegalStateException("Incomplete Gerin agent session; refusing to repair it silently")
        }
        return AgentSession(
            accessToken = access,
            refreshToken = refresh,
            expiresAtEpochMs = prefs.getLong(KEY_EXPIRES, 0L),
            linkId = link,
            conversationId = conversation,
            baselineSeq = prefs.getLong(KEY_BASELINE, 0L),
            scopes = prefs.getString(KEY_SCOPES, "").orEmpty()
                .split(' ')
                .filter { it.isNotBlank() }
                .toCollection(linkedSetOf()),
        )
    }

    @Synchronized
    fun saveSession(session: AgentSession) {
        val written = prefs.edit()
            .putString(KEY_ACCESS, session.accessToken)
            .putString(KEY_REFRESH, session.refreshToken)
            .putLong(KEY_EXPIRES, session.expiresAtEpochMs)
            .putString(KEY_LINK, session.linkId)
            .putString(KEY_CONVERSATION, session.conversationId)
            .putLong(KEY_BASELINE, session.baselineSeq)
            .putString(KEY_SCOPES, session.scopes.joinToString(" "))
            .commit()
        check(written) { "Could not persist Gerin agent session" }
    }

    @Synchronized
    fun clearSession() {
        val revokedLink = prefs.getString(KEY_LINK, null)
        val editor = prefs.edit()
            .remove(KEY_ACCESS)
            .remove(KEY_REFRESH)
            .remove(KEY_EXPIRES)
            .remove(KEY_LINK)
            .remove(KEY_CONVERSATION)
            .remove(KEY_BASELINE)
            .remove(KEY_SCOPES)
            .remove(KEY_ACTIVE_JOBS_LINK)
            .remove(KEY_ACTIVE_JOBS_JSON)
            .remove(KEY_TERMINATED_JOBS_LINK)
            .remove(KEY_TERMINATED_JOBS_JSON)
        if (revokedLink != null) {
            pushStateKeys(revokedLink).forEach(editor::remove)
            editor.remove(historyBackfilledKey(revokedLink))
        }
        val written = editor.commit()
        check(written) { "Could not clear Gerin agent session" }
    }

    @Synchronized
    fun savePending(pairing: PendingAgentPairing) {
        val written = prefs.edit()
            .putString(KEY_PENDING_VERIFIER, pairing.verifier)
            .putString(KEY_PENDING_STATE, pairing.state)
            .putString(KEY_PENDING_INTENT, pairing.pairingIntentId)
            .putLong(KEY_PENDING_CREATED, pairing.createdAtEpochMs)
            .putBoolean(KEY_PENDING_VAULT, pairing.vaultRequested)
            .commit()
        check(written) { "Could not persist Gerin pairing state" }
    }

    @Synchronized
    fun loadPending(): PendingAgentPairing? {
        if (!prefs.contains(KEY_PENDING_VERIFIER) && !prefs.contains(KEY_PENDING_STATE)) return null
        val verifier = prefs.getString(KEY_PENDING_VERIFIER, null)
        val state = prefs.getString(KEY_PENDING_STATE, null)
        val intent = prefs.getString(KEY_PENDING_INTENT, null)
        if (verifier.isNullOrBlank() || state.isNullOrBlank() || intent.isNullOrBlank()) {
            throw IllegalStateException("Incomplete Gerin pairing state")
        }
        return PendingAgentPairing(
            verifier = verifier,
            state = state,
            pairingIntentId = intent,
            createdAtEpochMs = prefs.getLong(KEY_PENDING_CREATED, 0L),
            vaultRequested = prefs.getBoolean(KEY_PENDING_VAULT, false),
        )
    }

    /** Opaque per-job metadata only; this avoids a Room migration and survives reconnects. */
    @Synchronized
    fun saveActiveJobs(linkId: String, jobs: List<ActiveAgentJob>) {
        if (jobs.isEmpty()) {
            clearActiveJobs()
            return
        }
        if (jobs.any { it.linkId != linkId }) throw IllegalArgumentException("Active job link mismatch")
        val encoded = ActiveAgentJobCodec.encode(jobs)
        val written = prefs.edit()
            .putString(KEY_ACTIVE_JOBS_LINK, linkId)
            .putString(KEY_ACTIVE_JOBS_JSON, encoded)
            .commit()
        check(written) { "Could not persist active Gerin jobs" }
    }

    @Synchronized
    fun loadActiveJobs(linkId: String): List<ActiveAgentJob> {
        val storedLink = prefs.getString(KEY_ACTIVE_JOBS_LINK, null) ?: return emptyList()
        val encoded = prefs.getString(KEY_ACTIVE_JOBS_JSON, null)
        if (storedLink != linkId || encoded == null) {
            clearActiveJobs()
            return emptyList()
        }
        // Preserve damaged metadata and surface the error instead of silently
        // dropping a retry or an active job. Revoking the link clears it explicitly.
        return ActiveAgentJobCodec.decode(linkId, encoded)
    }

    @Synchronized
    fun clearActiveJobs() {
        val written = prefs.edit()
            .remove(KEY_ACTIVE_JOBS_LINK)
            .remove(KEY_ACTIVE_JOBS_JSON)
            .commit()
        check(written) { "Could not clear active Gerin jobs" }
    }

    /** Terminal job tombstones prevent a stale GET /jobs from reviving typing after final. */
    @Synchronized
    fun saveTerminatedJobs(linkId: String, jobIds: Set<String>) {
        if (jobIds.isEmpty()) {
            clearTerminatedJobs()
            return
        }
        val encoded = AgentTerminatedJobCodec.encode(jobIds)
        val written = prefs.edit()
            .putString(KEY_TERMINATED_JOBS_LINK, linkId)
            .putString(KEY_TERMINATED_JOBS_JSON, encoded)
            .commit()
        check(written) { "Could not persist terminated Gerin jobs" }
    }

    @Synchronized
    fun loadTerminatedJobs(linkId: String): Set<String> {
        val storedLink = prefs.getString(KEY_TERMINATED_JOBS_LINK, null) ?: return emptySet()
        if (storedLink != linkId) return emptySet()
        val encoded = prefs.getString(KEY_TERMINATED_JOBS_JSON, null) ?: return emptySet()
        return AgentTerminatedJobCodec.decode(encoded)
    }

    @Synchronized
    fun clearTerminatedJobs() {
        val written = prefs.edit()
            .remove(KEY_TERMINATED_JOBS_LINK)
            .remove(KEY_TERMINATED_JOBS_JSON)
            .commit()
        check(written) { "Could not clear terminated Gerin jobs" }
    }

    @Synchronized
    fun saveUnifiedPushRegistration(registration: AgentUnifiedPushRegistration) {
        require(AgentPushContract.isValidInstanceForLink(registration.instance, registration.linkId))
        val endpoint = AgentPushContract.validatedEndpoint(registration.endpoint)
            ?: throw IllegalArgumentException("Invalid UnifiedPush endpoint")
        val written = prefs.edit()
            .putString(pushEndpointKey(registration.linkId), endpoint)
            .putString(pushInstanceKey(registration.linkId), registration.instance)
            .putBoolean(pushAttemptedKey(registration.linkId), true)
            .putLong(pushAttemptedAtKey(registration.linkId), System.currentTimeMillis())
            .commit()
        check(written) { "Could not persist UnifiedPush registration" }
    }

    @Synchronized
    fun loadUnifiedPushRegistration(linkId: String): AgentUnifiedPushRegistration? {
        val endpoint = prefs.getString(pushEndpointKey(linkId), null) ?: return null
        val instance = prefs.getString(pushInstanceKey(linkId), null)
            ?: throw IllegalStateException("Incomplete UnifiedPush registration")
        val validEndpoint = AgentPushContract.validatedEndpoint(endpoint)
            ?: throw IllegalStateException("Invalid stored UnifiedPush endpoint")
        if (!AgentPushContract.isValidInstanceForLink(instance, linkId)) {
            throw IllegalStateException("UnifiedPush instance belongs to another link")
        }
        return AgentUnifiedPushRegistration(linkId, validEndpoint, instance)
    }

    /** Returns the stored routing identity, rotating legacy predictable instances once. */
    @Synchronized
    fun ensureUnifiedPushInstance(linkId: String): String {
        val existing = prefs.getString(pushInstanceKey(linkId), null)
        if (existing != null && AgentPushContract.isValidInstanceForLink(existing, linkId) &&
            existing != AgentPushContract.instanceForLink(linkId)
        ) {
            return existing
        }
        val created = AgentPushContract.newInstanceForLink(linkId)
        val written = prefs.edit().putString(pushInstanceKey(linkId), created).commit()
        check(written) { "Could not persist UnifiedPush instance" }
        return created
    }

    @Synchronized
    fun loadUnifiedPushInstance(linkId: String): String? {
        val stored = prefs.getString(pushInstanceKey(linkId), null) ?: return null
        if (!AgentPushContract.isValidInstanceForLink(stored, linkId)) {
            throw IllegalStateException("UnifiedPush instance belongs to another link")
        }
        return stored
    }

    /** Only the exact instance persisted for the current link may enter push callbacks. */
    @Synchronized
    fun resolveLinkIdForInstance(instance: String): String? {
        val linkId = prefs.getString(KEY_LINK, null)?.takeIf(::isValidAgentLinkId) ?: return null
        val expected = prefs.getString(pushInstanceKey(linkId), null) ?: return null
        return linkId.takeIf { expected == instance && AgentPushContract.isValidInstanceForLink(instance, linkId) }
    }

    /** Clears the endpoint but retains the routing identity for late distributor callbacks. */
    @Synchronized
    fun clearUnifiedPushRegistration(linkId: String) {
        val written = prefs.edit().remove(pushEndpointKey(linkId)).commit()
        check(written) { "Could not clear UnifiedPush registration" }
    }

    @Synchronized
    fun setUnifiedPushAttempted(linkId: String, attempted: Boolean) {
        val editor = prefs.edit().putBoolean(pushAttemptedKey(linkId), attempted)
        if (attempted) {
            editor.putLong(pushAttemptedAtKey(linkId), System.currentTimeMillis())
        } else {
            editor.remove(pushAttemptedAtKey(linkId))
        }
        val written = editor.commit()
        check(written) { "Could not persist UnifiedPush attempt state" }
    }

    @Synchronized
    fun isUnifiedPushAttempted(linkId: String): Boolean {
        if (!prefs.getBoolean(pushAttemptedKey(linkId), false)) return false
        val attemptedAt = prefs.getLong(pushAttemptedAtKey(linkId), 0L)
        return AgentPushContract.isUnifiedPushAttemptCurrent(
            attemptedAtEpochMs = attemptedAt,
            nowEpochMs = System.currentTimeMillis(),
        )
    }

    @Synchronized
    fun setPushUserDisabled(linkId: String, disabled: Boolean) {
        val written = prefs.edit().putBoolean(pushUserDisabledKey(linkId), disabled).commit()
        check(written) { "Could not persist notification preference" }
    }

    @Synchronized
    fun isPushUserDisabled(linkId: String): Boolean =
        prefs.getBoolean(pushUserDisabledKey(linkId), false)

    /**
     * True once a full history backfill completed for this link. Guards the
     * automatic backfill on app open: the Room cache is shown stale immediately
     * and cursor sync keeps it current, so the full server download only runs
     * when this link never finished one (first open after pairing or an
     * interrupted backfill).
     */
    @Synchronized
    fun isHistoryBackfilled(linkId: String): Boolean =
        prefs.getBoolean(historyBackfilledKey(linkId), false)

    @Synchronized
    fun markHistoryBackfilled(linkId: String) {
        val written = prefs.edit().putBoolean(historyBackfilledKey(linkId), true).commit()
        check(written) { "Could not persist history backfill marker" }
    }

    @Synchronized
    fun saveNtfyServer(linkId: String, server: String) {
        val valid = AgentPushContract.validatedNtfyServer(server)
            ?: throw IllegalArgumentException("Invalid ntfy server")
        val written = prefs.edit().putString(pushNtfyServerKey(linkId), valid).commit()
        check(written) { "Could not persist agent ntfy server" }
    }

    @Synchronized
    fun loadNtfyServer(linkId: String): String {
        val stored = prefs.getString(pushNtfyServerKey(linkId), null)
            ?: return GerinAgentContract.DEFAULT_NTFY_SERVER
        return AgentPushContract.validatedNtfyServer(stored)
            ?: throw IllegalStateException("Invalid stored agent ntfy server")
    }

    @Synchronized
    fun isPushEventHandled(linkId: String, eventId: String): Boolean {
        if (!isValidAgentPushEventId(eventId)) return false
        val stored = prefs.getString(pushEventsKey(linkId), null) ?: return false
        return eventId in AgentPushEventCodec.decode(stored)
    }

    @Synchronized
    fun markPushEventHandled(linkId: String, eventId: String) {
        val existing = prefs.getString(pushEventsKey(linkId), null)
            ?.let(AgentPushEventCodec::decode)
            .orEmpty()
        val updated = AgentPushEventCodec.append(existing, eventId)
        val written = prefs.edit()
            .putString(pushEventsKey(linkId), AgentPushEventCodec.encode(updated))
            .commit()
        check(written) { "Could not persist Gerin push dedupe state" }
    }

    @Synchronized
    fun clearPushState(linkId: String) {
        val editor = prefs.edit()
        pushStateKeys(linkId).forEach(editor::remove)
        val written = editor.commit()
        check(written) { "Could not clear Gerin push state" }
    }

    @Synchronized
    fun clearPending() {
        prefs.edit()
            .remove(KEY_PENDING_VERIFIER)
            .remove(KEY_PENDING_STATE)
            .remove(KEY_PENDING_INTENT)
            .remove(KEY_PENDING_CREATED)
            .remove(KEY_PENDING_VAULT)
            .commit()
    }
}
