package cz.kuclab.hertzchat.p2p

import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import cz.kuclab.hertzchat.crypto.IdentityKeyManager
import cz.kuclab.hertzchat.data.repository.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

internal fun shouldStartP2pService(hasIdentity: Boolean, discoverable: Boolean): Boolean =
    hasIdentity && discoverable

/** Starts the router service only after both identity and reachability are ready. */
@Singleton
class P2pServiceStarter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val identityKeyManager: IdentityKeyManager,
    private val settingsRepository: SettingsRepository,
) {
    private suspend fun readiness(): Boolean {
        val hasIdentity = identityKeyManager.hasIdentity
        val discoverable = settingsRepository.settings.first().discoverable
        return shouldStartP2pService(hasIdentity, discoverable)
    }

    /** Used by background work before it touches the protocol store or polls ntfy. */
    suspend fun isReady(): Boolean = withContext(Dispatchers.IO) {
        try {
            readiness()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.w(TAG, "P2P readiness check failed", error)
            false
        }
    }

    suspend fun startIfReady(): Unit = withContext(Dispatchers.IO) {
        try {
            if (!readiness()) return@withContext
            val intent = Intent(context, P2pForegroundService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            // DataStore can be transiently unavailable during restore and Android
            // 12+ can reject a background FGS start. Neither may crash the UI/worker.
            Log.w(TAG, "P2P service start deferred", error)
        }
    }

    private companion object {
        const val TAG = "P2pServiceStarter"
    }
}
