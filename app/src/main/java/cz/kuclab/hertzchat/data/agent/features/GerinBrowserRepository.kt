package cz.kuclab.hertzchat.data.agent.features

import cz.kuclab.hertzchat.data.agent.GerinAgentRepository
import cz.kuclab.hertzchat.network.agent.AgentApiException
import cz.kuclab.hertzchat.network.agent.AgentHandover
import cz.kuclab.hertzchat.network.agent.GerinHandoverJson
import cz.kuclab.hertzchat.network.agent.account.AccountBrowserStatus
import cz.kuclab.hertzchat.network.agent.account.AccountBrowserTabs
import cz.kuclab.hertzchat.network.agent.account.GerinAccountApi
import cz.kuclab.hertzchat.network.agent.account.GerinAccountContract
import cz.kuclab.hertzchat.network.agent.account.GerinBrowserJson
import cz.kuclab.hertzchat.network.agent.features.AgentScopeException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Browser takeover transport. Preview bytes stay off the UI thread; write
 * actions require gerin.agent.write. A 409 E_HANDOVER_INACTIVE means the
 * takeover already ended and is surfaced as [HandoverInactiveException].
 */
@Singleton
class GerinBrowserRepository internal constructor(
    private val sessionAccess: GerinFeatureSessionAccess,
    private val api: GerinAccountApi,
) {
    @Inject
    constructor(
        agentRepository: GerinAgentRepository,
        api: GerinAccountApi,
    ) : this(
        sessionAccess = agentRepository.asFeatureSessionAccess(),
        api = api,
    )

    suspend fun loadHandover(): AgentHandover? = sessionAccess.withFreshSession { session ->
        requireScope(session.scopes, GerinAccountContract.SCOPE_READ)
        api.getBrowserHandover(session.accessToken)
    }

    suspend fun loadPreview(sessionId: String): ByteArray? = sessionAccess.withFreshSession { session ->
        requireScope(session.scopes, GerinAccountContract.SCOPE_READ)
        api.getBrowserPreview(session.accessToken, sessionId)
    }

    suspend fun loadStatus(sessionId: String): AccountBrowserStatus = sessionAccess.withFreshSession { session ->
        requireScope(session.scopes, GerinAccountContract.SCOPE_READ)
        api.getBrowserStatus(session.accessToken, sessionId)
    }

    suspend fun loadTabs(sessionId: String): AccountBrowserTabs = sessionAccess.withFreshSession { session ->
        requireScope(session.scopes, GerinAccountContract.SCOPE_READ)
        api.getBrowserTabs(session.accessToken, sessionId)
    }

    suspend fun click(sessionId: String, x: Double, y: Double) {
        require(x in 0.0..1.0 && y in 0.0..1.0) { "Invalid click coordinates" }
        postInput(GerinBrowserJson.inputBody("click", sessionId, x = x, y = y))
    }

    suspend fun type(sessionId: String, text: String) {
        require(text.isNotEmpty() && text.length <= GerinAccountContract.MAX_BROWSER_INPUT_CHARS) {
            "Invalid typed text"
        }
        postInput(GerinBrowserJson.inputBody("type", sessionId, text = text))
    }

    suspend fun pressEnter(sessionId: String) {
        postInput(GerinBrowserJson.inputBody("press", sessionId, key = "Enter"))
    }

    suspend fun scroll(sessionId: String, dy: Int) {
        require(dy != 0) { "Invalid scroll" }
        postInput(GerinBrowserJson.inputBody("scroll", sessionId, dy = dy))
    }

    suspend fun selectTab(sessionId: String, index: Int) = postTab("select_tab", index, sessionId)

    suspend fun closeTab(sessionId: String, index: Int) = postTab("close_tab", index, sessionId)

    suspend fun finish(requestId: String, action: String) {
        sessionAccess.withFreshSession { session ->
            requireScope(session.scopes, GerinAccountContract.SCOPE_WRITE)
            try {
                api.postBrowserHandover(session.accessToken, requestId, action)
            } catch (error: AgentApiException) {
                if (error.httpStatus == 409 && error.code == GerinAccountContract.E_HANDOVER_INACTIVE) {
                    throw HandoverInactiveException()
                }
                throw error
            }
        }
    }

    private suspend fun postInput(body: String) {
        sessionAccess.withFreshSession { session ->
            requireScope(session.scopes, GerinAccountContract.SCOPE_WRITE)
            api.postBrowserInput(session.accessToken, body)
        }
    }

    private suspend fun postTab(action: String, index: Int, sessionId: String) {
        require(GerinHandoverJson.isValidHandoverSession(sessionId)) { "Invalid browser session" }
        sessionAccess.withFreshSession { session ->
            requireScope(session.scopes, GerinAccountContract.SCOPE_WRITE)
            api.postBrowserTab(session.accessToken, action, index, sessionId)
        }
    }

    private fun requireScope(scopes: Set<String>, scope: String) {
        if (scope !in scopes) throw AgentScopeException(scope)
    }
}

class HandoverInactiveException : RuntimeException("Handover is no longer active")
