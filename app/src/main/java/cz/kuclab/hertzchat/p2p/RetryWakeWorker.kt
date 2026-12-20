package cz.kuclab.hertzchat.p2p

import android.content.Context
import android.os.Build
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import cz.kuclab.hertzchat.crypto.IdentityKeyManager
import cz.kuclab.hertzchat.data.repository.SettingsRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import javax.inject.Provider
import kotlinx.coroutines.flow.first

/** Periodic safety net; it never provisions an identity or opens the DB without one. */
@HiltWorker
class RetryWakeWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val identityKeyManager: IdentityKeyManager,
    private val pushPingerProvider: Provider<PushPinger>,
    private val settingsRepository: SettingsRepository,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        if (!identityKeyManager.hasIdentity) return Result.success()
        // A periodic row must never resurrect a connection the user switched off.
        if (!settingsRepository.settings.first().discoverable) return Result.success()
        // Someone may have pinged our ntfy topic while we were dead - check
        // first so a real wake-up isn't mistaken for a routine restart.
        runCatching { pushPingerProvider.get().pollForPings() }
        val intent = android.content.Intent(applicationContext, P2pForegroundService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            applicationContext.startForegroundService(intent)
        } else {
            applicationContext.startService(intent)
        }
        return Result.success()
    }
}
