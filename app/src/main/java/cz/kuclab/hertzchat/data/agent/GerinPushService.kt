package cz.kuclab.hertzchat.data.agent

import cz.kuclab.hertzchat.network.agent.AgentPushContract
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import org.unifiedpush.android.connector.FailedReason
import org.unifiedpush.android.connector.PushService
import org.unifiedpush.android.connector.data.PushEndpoint
import org.unifiedpush.android.connector.data.PushMessage

/** Receives distributor callbacks; no long-lived socket is kept in this process. */
@AndroidEntryPoint
class GerinPushService : PushService() {
    @Inject lateinit var work: GerinPushWorkEnqueuer
    @Inject lateinit var oauthStore: GerinOAuthStore

    override fun onNewEndpoint(endpoint: PushEndpoint, instance: String) {
        val linkId = oauthStore.resolveLinkIdForInstance(instance) ?: return
        val url = AgentPushContract.validatedEndpoint(endpoint.url) ?: return
        work.endpoint(linkId, instance, url)
    }

    override fun onMessage(message: PushMessage, instance: String) {
        val linkId = oauthStore.resolveLinkIdForInstance(instance) ?: return
        if (AgentPushContract.parsePayload(message.content) == null) return
        // Reparse in the worker as well. Only the opaque JSON crosses this boundary;
        // message text is never placed in WorkManager input or logs.
        work.sync(linkId, String(message.content, Charsets.UTF_8))
    }

    override fun onRegistrationFailed(reason: FailedReason, instance: String) {
        val linkId = oauthStore.resolveLinkIdForInstance(instance) ?: return
        work.fallback(linkId)
    }

    override fun onUnregistered(instance: String) {
        val linkId = oauthStore.resolveLinkIdForInstance(instance) ?: return
        work.fallback(linkId)
    }
}
