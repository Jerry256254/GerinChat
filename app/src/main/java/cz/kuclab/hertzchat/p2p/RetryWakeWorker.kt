package cz.kuclab.hertzchat.p2p

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import javax.inject.Provider

/** Periodic safety net; it never provisions an identity or opens the DB without one. */
@HiltWorker
class RetryWakeWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val pushPingerProvider: Provider<PushPinger>,
    private val p2pServiceStarter: P2pServiceStarter,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        // A live service already owns retries, heartbeats and incoming sockets.
        // Do not duplicate its network/database work from a periodic worker.
        if (P2pForegroundService.isRunning) return Result.success()
        // Do not open the protocol store or create a push topic without an identity.
        if (!p2pServiceStarter.isReady()) return Result.success()
        // Someone may have pinged our ntfy topic while we were dead - check
        // first so a real wake-up isn't mistaken for a routine restart.
        runCatching { pushPingerProvider.get().pollForPings() }
        // The shared gate also handles Android 12+ background FGS rejections;
        // a periodic worker must never crash the process when no exemption applies.
        p2pServiceStarter.startIfReady()
        return Result.success()
    }
}
