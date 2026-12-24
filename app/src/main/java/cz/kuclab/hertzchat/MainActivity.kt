package cz.kuclab.hertzchat

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import cz.kuclab.hertzchat.data.agent.GerinAgentNotifier
import cz.kuclab.hertzchat.crypto.IdentityKeyManager
import cz.kuclab.hertzchat.data.agent.GerinPushRegistrar
import cz.kuclab.hertzchat.data.agent.isGerinOAuthCallback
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
import javax.inject.Provider
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private class GerinOAuthIntent(val uri: Uri)

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var p2pServiceStarter: P2pServiceStarter
    @Inject lateinit var activeChatTracker: ActiveChatTracker
    @Inject lateinit var identityKeyManager: IdentityKeyManager
    @Inject lateinit var gerinPushRegistrarProvider: Provider<GerinPushRegistrar>

    private val notificationTarget = mutableStateOf<NotificationTarget?>(null)
    private val gerinOAuthCallback = mutableStateOf<GerinOAuthIntent?>(null)
    private val openGerinAgent = mutableStateOf(false)
    private var composeFocusManager: FocusManager? = null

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
        val openAgent = intent.action == GerinAgentNotifier.ACTION_OPEN_GERIN_AGENT
        openGerinAgent.value = openAgent
        val oauthCallback = if (openAgent) false else handleGerinOAuthIntent(intent)
        notificationTarget.value = if (oauthCallback || openAgent) null else intent.toNotificationTarget()
        setContent {
            HertzChatTheme {
                val focusManager = LocalFocusManager.current
                SideEffect { composeFocusManager = focusManager }
                Surface(modifier = Modifier.fillMaxSize()) {
                    HertzNavHost(
                        notificationTarget = notificationTarget.value,
                        onNotificationTargetHandled = { notificationTarget.value = null },
                        gerinOAuthCallback = gerinOAuthCallback.value?.uri,
                        onGerinOAuthCallbackHandled = { gerinOAuthCallback.value = null },
                        openGerinAgent = openGerinAgent.value,
                        onOpenGerinAgentHandled = { openGerinAgent.value = false },
                    )
                    CrashReportDialog()
                }
            }
        }
        lifecycleScope.launch {
            if (!identityKeyManager.hasIdentity) return@launch
            val registrar = gerinPushRegistrarProvider.get()
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                registrar.agentState()
                    .map { it.hasLink && it.notifyEnabled }
                    .distinctUntilChanged()
                    .collect {
                        registrar.registerIfNeeded(this@MainActivity)
                    }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // A regular class (not a data class) makes every tap a fresh state value,
        // even when the user taps the same notification while its chat is open.
        val openAgent = intent.action == GerinAgentNotifier.ACTION_OPEN_GERIN_AGENT
        openGerinAgent.value = openAgent
        val oauthCallback = if (openAgent) false else handleGerinOAuthIntent(intent)
        notificationTarget.value = if (oauthCallback || openAgent) null else intent.toNotificationTarget()
    }

    /** Removes the code-bearing data from the activity intent after handoff. */
    private fun handleGerinOAuthIntent(intent: Intent): Boolean {
        val uri = intent.data ?: return false
        if (!isGerinOAuthCallback(uri)) return false
        gerinOAuthCallback.value = GerinOAuthIntent(uri)
        intent.data = null
        return true
    }

    override fun onResume() {
        super.onResume()
        startP2pServiceIfReady()
        activeChatTracker.appInForeground.value = true
    }

    override fun onPause() {
        // Compose 1.6.x can re-enter CursorAnchorInfoController from Android's
        // isActive() while an IME is starting. Close the Compose input session
        // before the framework pause, so a later layout pass sees it as closed
        // instead of dereferencing invalidated cursor-anchor state.
        runCatching { composeFocusManager?.clearFocus(force = true) }
        runCatching { currentFocus?.clearFocus() }
        runCatching {
            val inputMethodManager = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            inputMethodManager.hideSoftInputFromWindow(window.decorView.windowToken, 0)
        }
        super.onPause()
        // The Compose tree stays composed while paused; this only tells MessageNotifier
        // that the user is no longer looking at the visible thread.
        activeChatTracker.appInForeground.value = false
    }

    override fun onDestroy() {
        composeFocusManager = null
        super.onDestroy()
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
