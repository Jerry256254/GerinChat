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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import cz.kuclab.hertzchat.diagnostics.CrashReportDialog
import cz.kuclab.hertzchat.locale.LocalePrefs
import cz.kuclab.hertzchat.p2p.ActiveChatTracker
import cz.kuclab.hertzchat.p2p.P2pServiceStarter
import cz.kuclab.hertzchat.ui.navigation.HertzNavHost
import cz.kuclab.hertzchat.ui.navigation.NotificationTarget
import cz.kuclab.hertzchat.ui.navigation.toNotificationTarget
import cz.kuclab.hertzchat.ui.theme.HertzChatTheme
import cz.kuclab.hertzchat.ui.theme.applyHertzWindowTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var p2pServiceStarter: P2pServiceStarter
    @Inject lateinit var activeChatTracker: ActiveChatTracker

    private val notificationTarget = mutableStateOf<NotificationTarget?>(null)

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
        notificationTarget.value = intent.toNotificationTarget()
        setContent {
            HertzChatTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    HertzNavHost(
                        notificationTarget = notificationTarget.value,
                        onNotificationTargetHandled = { notificationTarget.value = null },
                    )
                    CrashReportDialog()
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // A regular class (not a data class) makes every tap a fresh state value,
        // even when the user taps the same notification while its chat is open.
        notificationTarget.value = intent.toNotificationTarget()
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
        lifecycleScope.launch { p2pServiceStarter.startIfReady() }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}
