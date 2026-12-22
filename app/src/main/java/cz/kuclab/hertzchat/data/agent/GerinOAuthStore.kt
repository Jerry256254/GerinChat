package cz.kuclab.hertzchat.data.agent

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import cz.kuclab.hertzchat.network.agent.AgentSession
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
        val written = prefs.edit()
            .remove(KEY_ACCESS)
            .remove(KEY_REFRESH)
            .remove(KEY_EXPIRES)
            .remove(KEY_LINK)
            .remove(KEY_CONVERSATION)
            .remove(KEY_BASELINE)
            .remove(KEY_SCOPES)
            .remove(KEY_ACTIVE_JOBS_LINK)
            .remove(KEY_ACTIVE_JOBS_JSON)
            .commit()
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
