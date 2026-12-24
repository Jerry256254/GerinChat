package cz.kuclab.hertzchat.data.agent

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import cz.kuclab.hertzchat.crypto.IdentityKeyManager
import cz.kuclab.hertzchat.network.agent.AgentApiException
import cz.kuclab.hertzchat.network.agent.AgentContractException
import cz.kuclab.hertzchat.network.agent.AgentPushContract
import cz.kuclab.hertzchat.network.agent.isValidAgentLinkId
import dagger.assisted.Assisted
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

private const val PUSH_ACTION = "action"
private const val PUSH_LINK = "linkId"
private const val PUSH_INSTANCE = "instance"
private const val PUSH_ENDPOINT = "endpoint"
private const val PUSH_PAYLOAD = "payload"
private const val ACTION_ENDPOINT = "endpoint"
private const val ACTION_FALLBACK = "fallback"
private const val ACTION_SYNC = "sync"
private const val ACTION_WAKE = "wake"

@Singleton
class GerinPushWorkEnqueuer @Inject constructor(@ApplicationContext context: Context) {
    private val appContext = context.applicationContext

    fun endpoint(linkId: String, instance: String, endpoint: String) {
        require(AgentPushContract.isValidInstanceForLink(instance, linkId))
        require(AgentPushContract.validatedEndpoint(endpoint) != null)
        enqueueRegistration(
            linkId,
            workDataOf(
                PUSH_ACTION to ACTION_ENDPOINT,
                PUSH_LINK to linkId,
                PUSH_INSTANCE to instance,
                PUSH_ENDPOINT to endpoint,
            ),
        )
    }

    fun fallback(linkId: String) {
        enqueueRegistration(
            linkId,
            workDataOf(PUSH_ACTION to ACTION_FALLBACK, PUSH_LINK to linkId),
        )
    }

    fun sync(linkId: String, opaquePayload: String) {
        require(AgentPushContract.parsePayload(opaquePayload.toByteArray()) != null)
        enqueueSync(linkId, ACTION_SYNC, opaquePayload)
    }

    fun wake(linkId: String, opaquePayload: String) {
        val action = if (AgentPushContract.parsePayload(opaquePayload.toByteArray()) != null) {
            ACTION_SYNC
        } else {
            ACTION_WAKE
        }
        enqueueSync(linkId, action, opaquePayload)
    }

    private fun enqueueSync(linkId: String, action: String, opaquePayload: String) {
        val request = OneTimeWorkRequestBuilder<GerinPushWorker>()
            .setInputData(
                workDataOf(
                    PUSH_ACTION to action,
                    PUSH_LINK to linkId,
                    PUSH_PAYLOAD to opaquePayload,
                ),
            )
            .setConstraints(networkConstraints())
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30L, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(appContext).enqueueUniqueWork(
            "gerin_agent_push_sync_$linkId",
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    private fun enqueueRegistration(linkId: String, data: androidx.work.Data) {
        val request = OneTimeWorkRequestBuilder<GerinPushWorker>()
            .setInputData(data)
            .setConstraints(networkConstraints())
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30L, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(appContext).enqueueUniqueWork(
            "gerin_agent_push_registration_$linkId",
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    private fun networkConstraints(): Constraints =
        Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
}

@HiltWorker
class GerinPushWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val identityKeyManager: IdentityKeyManager,
    private val repositoryProvider: Provider<GerinAgentRepository>,
    private val notifierProvider: Provider<GerinAgentNotifier>,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (!identityKeyManager.hasIdentity) return Result.success()
        val linkId = inputData.getString(PUSH_LINK)?.takeIf(::isValidAgentLinkId)
            ?: return Result.success()
        val repository = repositoryProvider.get()
        val hasSession = try {
            repository.hasSession()
        } catch (error: IllegalStateException) {
            return Result.success()
        }
        if (!hasSession) return Result.success()
        return try {
            when (inputData.getString(PUSH_ACTION)) {
                ACTION_ENDPOINT -> {
                    val instance = inputData.getString(PUSH_INSTANCE).orEmpty()
                    val endpoint = inputData.getString(PUSH_ENDPOINT).orEmpty()
                    repository.registerUnifiedPushEndpoint(linkId, instance, endpoint)
                    Result.success()
                }
                ACTION_FALLBACK -> {
                    repository.registerNtfyFallback(linkId, disableUnified = true)
                    Result.success()
                }
                ACTION_SYNC -> {
                    val raw = inputData.getString(PUSH_PAYLOAD).orEmpty()
                    val payload = AgentPushContract.parsePayload(raw.toByteArray())
                        ?: return Result.success()
                    deliver(repository, linkId, repository.backgroundSyncForPush(linkId, payload), payload.eventId)
                    Result.success()
                }
                ACTION_WAKE -> {
                    deliver(repository, linkId, repository.backgroundSyncForWake(linkId), null)
                    Result.success()
                }
                else -> Result.success()
            }
        } catch (error: NotPairedException) {
            Result.success()
        } catch (error: IllegalArgumentException) {
            Result.success()
        } catch (error: IllegalStateException) {
            Result.success()
        } catch (error: AgentApiException) {
            if (error.code in setOf("E_LINK_REVOKED", "invalid_grant", "E_REFRESH_REUSED", "E_REFRESH_TOKEN_REUSED")) {
                Result.success()
            } else if (runAttemptCount >= 5) {
                // Cursor-based catch-up makes dropping a stale wake safe; the
                // next push or periodic sync remains eligible.
                Result.success()
            } else {
                Result.retry()
            }
        } catch (error: AgentContractException) {
            Result.success()
        } catch (error: Exception) {
            if (runAttemptCount >= 5) Result.success() else Result.retry()
        }
    }

    private suspend fun deliver(
        repository: GerinAgentRepository,
        linkId: String,
        result: AgentBackgroundSyncResult,
        eventId: String?,
    ) {
        if (result.linkId != linkId) return
        val notifier = notifierProvider.get()
        val posted = notifier.notify(result.messages)
        repository.markNotified(result.messages, posted)
        result.deletedMessages.forEach(notifier::cancel)
        if (result.errorEvent != null && eventId != null) {
            notifier.notifyError(linkId, eventId)
        }
        if (eventId != null) {
            // Only a completed sync/notification path is deduped. Failures
            // above retry and remain eligible for the next wake.
            repository.markPushEventHandled(linkId, eventId)
        }
    }
}
