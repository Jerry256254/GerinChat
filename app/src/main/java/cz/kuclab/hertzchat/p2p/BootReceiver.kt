package cz.kuclab.hertzchat.p2p

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import cz.kuclab.hertzchat.crypto.IdentityKeyManager
import cz.kuclab.hertzchat.data.agent.GerinNtfyFallbackStarter
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import javax.inject.Provider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Starts a warm P2P service after reboot only when identity and the user's reachability toggle both allow it. */
@AndroidEntryPoint
class BootReceiver : BroadcastReceiver() {

    @Inject lateinit var p2pServiceStarter: P2pServiceStarter
    @Inject lateinit var identityKeyManager: IdentityKeyManager
    @Inject lateinit var ntfyFallbackStarterProvider: Provider<GerinNtfyFallbackStarter>

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                p2pServiceStarter.startIfReady()
                if (identityKeyManager.hasIdentity) {
                    ntfyFallbackStarterProvider.get().startIfReady()
                }
            } finally {
                pending.finish()
            }
        }
    }
}
