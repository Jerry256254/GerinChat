package cz.kuclab.hertzchat

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import cz.kuclab.hertzchat.crypto.IdentityKeyManager
import cz.kuclab.hertzchat.data.repository.SettingsRepository
import cz.kuclab.hertzchat.diagnostics.CrashReportDialog
import cz.kuclab.hertzchat.locale.LocalePrefs
import cz.kuclab.hertzchat.p2p.ActiveChatTracker
import cz.kuclab.hertzchat.p2p.P2pForegroundService
import cz.kuclab.hertzchat.ui.navigation.HertzNavHost
import cz.kuclab.hertzchat.ui.theme.HertzChatTheme
import cz.kuclab.hertzchat.ui.theme.applyHertzWindowTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var identityKeyManager: IdentityKeyManager
    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var activeChatTracker: ActiveChatTracker

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* denied means no system notifications */ }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocalePrefs.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.Theme_HertzChat)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        applyHertzWindowTheme(this)
        requestNotificationPermissionIfNeeded()
        setContent {
            HertzChatTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    HertzNavHost()
                    CrashReportDialog()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        startP2pServiceIfReady()
        activeChatTracker.appInForeground.value = true
    }

    override fun onPause() {
        super.onPause()
        // The Compose tree stays composed while paused; this only tells MessageNotifier
        // that the user is no longer looking at the visible thread.
        activeChatTracker.appInForeground.value = false
    }

    private fun startP2pServiceIfReady() {
        lifecycleScope.launch {
            val ready = withContext(Dispatchers.IO) { identityKeyManager.hasIdentity }
            if (!ready) return@launch
            val discoverable = withContext(Dispatchers.IO) {
                settingsRepository.settings.first().discoverable
            }
            if (!discoverable) return@launch
            val intent = Intent(this@MainActivity, P2pForegroundService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}
