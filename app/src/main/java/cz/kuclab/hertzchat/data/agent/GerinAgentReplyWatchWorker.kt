package cz.kuclab.hertzchat.data.agent

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import cz.kuclab.hertzchat.crypto.IdentityKeyManager
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit
import javax.inject.Provider
import kotlinx.coroutines.delay

/**
 * Short-lived catch-up after a user send or when leaving an active Gerin job.
 * Push remains the primary wake path; this worker closes the gap when the app
 * is backgrounded and a reply would otherwise wait for the 15-minute safety net.
 */
@HiltWorker
class GerinAgentReplyWatchWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val identityKeyManager: IdentityKeyManager,
    private val repositoryProvider: Provider<GerinAgentRepository>,
    private val notifierProvider: Provider<GerinAgentNotifier>,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (!identityKeyManager.hasIdentity) return Result.success()
        val repository = repositoryProvider.get()
        val hasSession = try {
            repository.hasSession()
        } catch (error: IllegalStateException) {
            return Result.success()
        }
        if (!hasSession) return Result.success()
        val notifier = notifierProvider.get()
        val deadline = System.currentTimeMillis() + WATCH_WINDOW_MS
        while (System.currentTimeMillis() < deadline) {
            if (!repository.isForeground) {
                val result = try {
                    repository.backgroundSync()
                } catch (error: Exception) {
                    return if (runAttemptCount >= 3) Result.success() else Result.retry()
                }
                val posted = notifier.notify(result.messages)
                repository.markNotified(result.messages, posted)
                result.deletedMessages.forEach(notifier::cancel)
                if (result.messages.isNotEmpty()) return Result.success()
            } else if (repository.state.value.activeJobs.isEmpty() &&
                repository.messages.value.any { !it.fromMe && it.isFinal }
            ) {
                return Result.success()
            }
            delay(WATCH_INTERVAL_MS)
        }
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "gerin_agent_reply_watch"
        private const val WATCH_WINDOW_MS = 3L * 60L * 1000L
        private const val WATCH_INTERVAL_MS = 4_000L

        fun schedule(context: Context) {
            val request = OneTimeWorkRequestBuilder<GerinAgentReplyWatchWorker>()
                .setConstraints(
                    Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build(),
                )
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15L, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request,
            )
        }
    }
}
