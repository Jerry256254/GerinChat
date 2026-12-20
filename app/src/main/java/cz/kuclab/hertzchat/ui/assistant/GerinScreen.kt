package cz.kuclab.hertzchat.ui.assistant

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import cz.kuclab.hertzchat.ui.common.ExternalChromeBar
import cz.kuclab.hertzchat.ui.common.GlassCircleButton
import cz.kuclab.hertzchat.ui.common.GlassMenu
import cz.kuclab.hertzchat.ui.common.GlassMenuItem
import cz.kuclab.hertzchat.ui.common.GlassSnackbarHost
import cz.kuclab.hertzchat.ui.common.GlassSurface
import cz.kuclab.hertzchat.ui.common.GlassTextButton
import cz.kuclab.hertzchat.ui.common.HertzAlertDialog
import cz.kuclab.hertzchat.ui.common.HertzGlass
import cz.kuclab.hertzchat.ui.common.HertzLinearProgressIndicator
import cz.kuclab.hertzchat.ui.common.HertzTextField
import cz.kuclab.hertzchat.ui.theme.HertzIcons
import kotlinx.coroutines.launch

@Composable
fun GerinScreen(controller: GerinWebViewController, onBack: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val version by controller.version.collectAsState()
    val loading by controller.loading.collectAsState()
    val progress by controller.progress.collectAsState()
    val error by controller.error.collectAsState()
    val webView = remember(controller, version) { controller.view() }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var permissionDialog by remember { mutableStateOf<GerinPermissionRequest?>(null) }
    var permissionAwaitingResult by remember { mutableStateOf<GerinPermissionRequest?>(null) }
    var jsDialog by remember { mutableStateOf<GerinJsDialogRequest?>(null) }
    var jsInput by remember { mutableStateOf("") }
    var clearConfirm by remember { mutableStateOf(false) }
    var gerinMenuOpen by remember { mutableStateOf(false) }

    val fileChooser = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        controller.completeFileChooser(result.resultCode, result.data)
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        val pending = permissionAwaitingResult
        permissionAwaitingResult = null
        if (pending != null) {
            val granted = grants.size == pending.permissions.size && grants.all { it.value }
            controller.respondPermission(pending, granted)
        }
    }

    LaunchedEffect(controller) { controller.ensureLoaded() }
    LaunchedEffect(controller) { controller.fileChooserRequests.collect { fileChooser.launch(it) } }
    LaunchedEffect(controller) { controller.permissionRequests.collect { permissionDialog = it } }
    LaunchedEffect(controller) { controller.jsDialogRequests.collect { request -> jsInput = request.defaultValue; jsDialog = request } }
    LaunchedEffect(controller) { controller.notices.collect { snackbar.showSnackbar(it) } }

    DisposableEffect(controller, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> controller.resume()
                Lifecycle.Event.ON_PAUSE -> controller.pause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            controller.cancelPendingRequests()
            controller.pause()
        }
    }

    val navigateBack = {
        if (webView.canGoBack()) webView.goBack() else onBack()
    }
    BackHandler(onBack = navigateBack)

    Scaffold(snackbarHost = { GlassSnackbarHost(snackbar) }) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding).imePadding()) {
            Box(modifier = Modifier.fillMaxSize().padding(top = 68.dp)) {
                AndroidView(factory = { webView }, modifier = Modifier.fillMaxSize())
                if (loading && error == null) {
                    HertzLinearProgressIndicator(
                        progress = progress,
                        modifier = Modifier.align(Alignment.TopCenter),
                    )
                }
                if (error != null) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            "Gerin se nepodařilo načíst. Zkontroluj připojení a zkus to znovu.\n${error}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = HertzGlass.contentOnGlass(),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 64.dp),
                        )
                        GlassSurface(
                            onClick = { controller.reload() },
                            modifier = Modifier.padding(top = 16.dp),
                        ) {
                            Text("Zkusit znovu", modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
                        }
                    }
                }
            }
            ExternalChromeBar(
                title = "Gerin",
                onBack = navigateBack,
                actions = {
                    GlassCircleButton(
                        icon = Icons.Filled.Refresh,
                        contentDescription = "Obnovit",
                        onClick = { controller.reload() },
                        onScrim = true,
                    )
                    Box {
                        GlassCircleButton(
                            icon = HertzIcons.MoreVert,
                            contentDescription = "Možnosti Gerinu",
                            onClick = { clearConfirm = false; gerinMenuOpen = true },
                            onScrim = true,
                        )
                        GlassMenu(expanded = gerinMenuOpen, onDismissRequest = { gerinMenuOpen = false }) {
                            GlassMenuItem(text = "Obnovit", onClick = { gerinMenuOpen = false; controller.reload() })
                            GlassMenuItem(
                                text = "Vymazat data webu",
                                destructive = true,
                                onClick = { gerinMenuOpen = false; clearConfirm = true },
                            )
                        }
                    }
                },
                modifier = Modifier.align(Alignment.TopCenter),
            )
        }
    }

    permissionDialog?.let { pending ->
        HertzAlertDialog(
            onDismissRequest = {
                controller.respondPermission(pending, false)
                permissionDialog = null
            },
            title = { Text("Přístup pro Gerin") },
            text = {
                Column {
                    Text("Web heygerin.com žádá o ${permissionLabel(pending.permissions)}. Povolíš přístup jen pro tuto službu?")
                }
            },
            confirmButton = {
                GlassTextButton(
                    text = "Povolit",
                    onClick = {
                        val missing = pending.permissions.filter {
                            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
                        }
                        permissionDialog = null
                        if (missing.isEmpty()) {
                            controller.respondPermission(pending, true)
                        } else {
                            permissionAwaitingResult = pending
                            permissionLauncher.launch(missing.toTypedArray())
                        }
                    },
                )
            },
            dismissButton = {
                GlassTextButton(
                    text = "Zamítnout",
                    onClick = {
                        controller.respondPermission(pending, false)
                        permissionDialog = null
                    },
                )
            },
        )
    }

    jsDialog?.let { pending ->
        HertzAlertDialog(
            onDismissRequest = {
                controller.respondJsDialog(pending, false)
                jsDialog = null
            },
            title = { Text("Gerin") },
            text = {
                Column {
                    Text(pending.message)
                    if (pending.kind == GerinJsDialogKind.PROMPT) {
                        HertzTextField(
                            value = jsInput,
                            onValueChange = { jsInput = it },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        )
                    }
                }
            },
            confirmButton = {
                GlassTextButton(
                    text = "OK",
                    onClick = {
                        controller.respondJsDialog(pending, true, jsInput)
                        jsDialog = null
                    },
                )
            },
            dismissButton = {
                if (pending.kind != GerinJsDialogKind.ALERT) {
                    GlassTextButton(
                        text = "Zrušit",
                        onClick = {
                            controller.respondJsDialog(pending, false)
                            jsDialog = null
                        },
                    )
                }
            },
        )
    }

    if (clearConfirm) {
        HertzAlertDialog(
            onDismissRequest = { clearConfirm = false },
            title = { Text("Vymazat data webu Gerin?") },
            text = {
                Column {
                    Text("Odstraní se cookies, localStorage a mezipaměť webů v této appce (Gerin i případné přihlášení přes Google). Budeš se muset znovu přihlásit. Chaty Gerin Chat to neovlivní.")
                }
            },
            confirmButton = {
                GlassTextButton(
                    text = "Vymazat",
                    destructive = true,
                    onClick = {
                        clearConfirm = false
                        controller.clearSiteData()
                    },
                )
            },
            dismissButton = {
                GlassTextButton(text = "Zrušit", onClick = { clearConfirm = false })
            },
        )
    }
}

private fun permissionLabel(permissions: Array<String>): String = when {
    permissions.contains(Manifest.permission.CAMERA) && permissions.contains(Manifest.permission.RECORD_AUDIO) -> "kameru a mikrofon"
    permissions.contains(Manifest.permission.CAMERA) -> "kameru"
    permissions.contains(Manifest.permission.RECORD_AUDIO) -> "mikrofon"
    else -> "požadovaná oprávnění"
}
