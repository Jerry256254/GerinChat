package cz.kuclab.hertzchat.p2p

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import cz.kuclab.hertzchat.crypto.IdentityKeyManager
import cz.kuclab.hertzchat.data.repository.SettingsRepository
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Starts a warm P2P service after reboot only when identity and the user's reachability toggle both allow it. */
@AndroidEntryPoint
class BootReceiver : BroadcastReceiver() {

    @Inject lateinit var identityKeyManager: IdentityKeyManager
    @Inject lateinit var settingsRepository: SettingsRepository

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (!identityKeyManager.hasIdentity) return@launch
                if (!settingsRepository.settings.first().discoverable) return@launch
                runCatching {
                    val service = Intent(context, P2pForegroundService::class.java)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        context.startForegroundService(service)
                    } else {
                        context.startService(service)
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }
}
