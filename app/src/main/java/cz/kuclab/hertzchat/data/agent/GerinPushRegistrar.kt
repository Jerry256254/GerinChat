package cz.kuclab.hertzchat.data.agent

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import cz.kuclab.hertzchat.crypto.IdentityKeyManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.unifiedpush.android.connector.UnifiedPush

/** Activity-scoped distributor selection; repository/work callbacks never open UI. */
@Singleton
class GerinPushRegistrar @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: GerinAgentRepository,
    private val ntfyFallback: GerinNtfyFallbackStarter,
    private val identityKeyManager: IdentityKeyManager,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val inFlightLock = Any()
    private var inFlightLink: String? = null

    private fun tryBeginRegistration(linkId: String): Boolean = synchronized(inFlightLock) {
        if (inFlightLink == linkId) {
            false
        } else {
            inFlightLink = linkId
            true
        }
    }

    private fun clearInFlightRegistration(linkId: String) = synchronized(inFlightLock) {
        if (inFlightLink == linkId) inFlightLink = null
    }

    fun agentState(): StateFlow<GerinAgentState> = repository.state

    fun registerIfNeeded(activity: ComponentActivity) {
        scope.launch {
            if (!identityKeyManager.hasIdentity) {
                ntfyFallback.sync(null)
                return@launch
            }
            val state = try {
                repository.pushUiState()
            } catch (error: IllegalStateException) {
                null
            } ?: return@launch
            ntfyFallback.sync(state)
            if (!state.enabled) return@launch
            if (state.unifiedPushAttempted && !state.unifiedPushRegistered) {
                // An attempted distributor callback is not a transport. Never leave
                // the link without a delivery path during the attempt-expiry window.
                if (needsNtfyFallbackDuringPushAttempt(
                        enabled = state.enabled,
                        unifiedPushAttempted = state.unifiedPushAttempted,
                        unifiedPushRegistered = state.unifiedPushRegistered,
                        hasNtfyTopic = state.ntfyTopic != null,
                    )
                ) {
                    scope.launch {
                        runCatching { repository.registerNtfyFallback(state.linkId) }
                    }
                }
                return@launch
            }

            val linkId = state.linkId
            if (!tryBeginRegistration(linkId)) return@launch
            val instance = try {
                repository.ensureUnifiedPushInstance(linkId)
            } catch (error: Exception) {
                clearInFlightRegistration(linkId)
                return@launch
            }
            try {
                repository.markUnifiedPushAttempted(linkId)
            } catch (error: Exception) {
                clearInFlightRegistration(linkId)
                return@launch
            }

            var callbackReceived = false
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_DESTROY && !callbackReceived) {
                    callbackReceived = true
                    clearInFlightRegistration(linkId)
                    scope.launch {
                        runCatching { repository.resetUnifiedPushAttempt(linkId) }
                    }
                }
            }

            activity.runOnUiThread {
                if (activity.lifecycle.currentState == Lifecycle.State.DESTROYED) {
                    if (!callbackReceived) {
                        callbackReceived = true
                        clearInFlightRegistration(linkId)
                        scope.launch { runCatching { repository.resetUnifiedPushAttempt(linkId) } }
                    }
                    return@runOnUiThread
                }
                activity.lifecycle.addObserver(observer)
                try {
                    UnifiedPush.tryUseCurrentOrDefaultDistributor(activity) { selected ->
                        if (callbackReceived) return@tryUseCurrentOrDefaultDistributor
                        callbackReceived = true
                        activity.lifecycle.removeObserver(observer)
                        clearInFlightRegistration(linkId)
                        if (selected) {
                            val registered = runCatching {
                                UnifiedPush.register(
                                    context,
                                    instance,
                                    messageForDistributor = "Gerin Chat",
                                )
                                true
                            }.getOrDefault(false)
                            if (!registered && !state.unifiedPushRegistered) {
                                scope.launch {
                                    runCatching { repository.registerNtfyFallback(linkId) }
                                }
                            }
                        } else {
                            scope.launch {
                                runCatching {
                                    repository.registerNtfyFallback(
                                        linkId,
                                        disableUnified = state.unifiedPushRegistered,
                                    )
                                }
                            }
                        }
                    }
                } catch (error: Exception) {
                    activity.lifecycle.removeObserver(observer)
                    callbackReceived = true
                    clearInFlightRegistration(linkId)
                    scope.launch {
                        runCatching { repository.resetUnifiedPushAttempt(linkId) }
                        runCatching { repository.registerNtfyFallback(linkId) }
                    }
                }
            }
        }
    }
}
