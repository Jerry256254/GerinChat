package cz.kuclab.hertzchat.ui.assistant

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import cz.kuclab.hertzchat.R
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
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzIcons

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
    val density = LocalDensity.current
    var chromeHeightPx by remember { mutableIntStateOf(0) }

    var permissionDialog by remember { mutableStateOf<GerinPermissionRequest?>(null) }
    var permissionAwaitingResult by remember { mutableStateOf<GerinPermissionRequest?>(null) }
    var jsDialog by remember { mutableStateOf<GerinJsDialogRequest?>(null) }
    var jsInput by remember { mutableStateOf("") }
    var clearConfirm by remember { mutableStateOf(false) }
    var gerinMenuOpen by remember { mutableStateOf(false) }

    val fileChooser = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        controller.completeFileChooser(result.resultCode, result.data)
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { _ ->
        val pending = permissionAwaitingResult
        permissionAwaitingResult = null
        if (pending != null) {
            // The launcher returns only newly requested permissions. Recheck the
            // complete set so an already granted camera/mic is not accidentally denied.
            val granted = pending.permissions.all {
                ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
            }
            controller.respondPermission(pending, granted)
        }
    }

    LaunchedEffect(controller, version) { controller.ensureLoaded() }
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
            controller.invalidatePendingCallbacks()
            controller.cancelPendingRequests()
            controller.pause()
        }
    }

    val navigateBack = {
        controller.invalidatePendingCallbacks()
        if (webView.canGoBack()) webView.goBack() else onBack()
    }
    BackHandler(onBack = navigateBack)

    Scaffold { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding).imePadding()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = with(density) { chromeHeightPx.toDp() }),
            ) {
                key(version) {
                    AndroidView(factory = { webView }, modifier = Modifier.fillMaxSize())
                }
                if (loading && error == null) {
                    HertzLinearProgressIndicator(
                        progress = progress,
                        modifier = Modifier.align(Alignment.TopCenter),
                    )
                }
                if (error != null) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(HertzDimensions.DialogPadding),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        // Long locale strings and vendor error descriptions scroll instead
                        // of pushing the retry action off screen; short errors stay centered.
                        Column(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                stringResource(R.string.gerin_load_error, error.orEmpty()),
                                style = MaterialTheme.typography.bodyMedium,
                                color = HertzGlass.contentOnGlass(),
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        GlassSurface(
                            onClick = { controller.reload() },
                            modifier = Modifier.padding(top = HertzDimensions.GridXLarge),
                        ) {
                            Text(
                                stringResource(R.string.gerin_retry),
                                modifier = Modifier.padding(
                                    horizontal = HertzDimensions.GridXLarge,
                                    vertical = HertzDimensions.RowSpacing,
                                ),
                            )
                        }
                    }
                }
            }
            ExternalChromeBar(
                title = "Gerin",
                onBack = onBack,
                backContentDescription = stringResource(R.string.common_close),
                backIcon = HertzIcons.Close,
                actions = {
                    Box {
                        GlassCircleButton(
                            icon = HertzIcons.MoreVert,
                            contentDescription = stringResource(R.string.gerin_menu_content_desc),
                            onClick = { clearConfirm = false; gerinMenuOpen = true },
                            onScrim = true,
                        )
                        GlassMenu(
                            expanded = gerinMenuOpen,
                            onDismissRequest = { gerinMenuOpen = false },
                        ) {
                            GlassMenuItem(text = stringResource(R.string.gerin_menu_reload), onClick = { gerinMenuOpen = false; controller.reload() })
                            GlassMenuItem(
                                text = stringResource(R.string.gerin_menu_clear_data),
                                destructive = true,
                                onClick = { gerinMenuOpen = false; clearConfirm = true },
                            )
                        }
                    }
                },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .onSizeChanged { chromeHeightPx = it.height },
            )
            // WebView is an external surface, so Haze must never wrap it. This
            // host uses only its own bounded activity snapshot blur instead.
            GlassSnackbarHost(
                hostState = snackbar,
                internalBlur = true,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(
                        top = with(density) { chromeHeightPx.toDp() } + HertzDimensions.GridMedium,
                    ),
            )
        }
    }

    permissionDialog?.let { pending ->
        HertzAlertDialog(
            onDismissRequest = {
                controller.respondPermission(pending, false)
                permissionDialog = null
            },
            title = { Text(stringResource(R.string.gerin_permission_title)) },
            text = {
                Column {
                    Text(stringResource(R.string.gerin_permission_message, permissionLabel(pending.permissions)))
                }
            },
            confirmButton = {
                GlassTextButton(
                    text = stringResource(R.string.gerin_permission_allow),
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
                    text = stringResource(R.string.gerin_permission_deny),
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
                            modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.RowSpacing),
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
                        text = stringResource(R.string.gerin_cancel),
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
            title = { Text(stringResource(R.string.gerin_clear_confirm_title)) },
            text = {
                Column {
                    Text(stringResource(R.string.gerin_clear_confirm_message))
                }
            },
            confirmButton = {
                GlassTextButton(
                    text = stringResource(R.string.gerin_clear_confirm_button),
                    destructive = true,
                    onClick = {
                        clearConfirm = false
                        controller.clearSiteData()
                    },
                )
            },
            dismissButton = {
                GlassTextButton(text = stringResource(R.string.gerin_cancel), onClick = { clearConfirm = false })
            },
        )
    }
}

@Composable
private fun permissionLabel(permissions: Array<String>): String = when {
    permissions.contains(Manifest.permission.CAMERA) && permissions.contains(Manifest.permission.RECORD_AUDIO) ->
        stringResource(R.string.gerin_permission_camera_mic)
    permissions.contains(Manifest.permission.CAMERA) -> stringResource(R.string.gerin_permission_camera)
    permissions.contains(Manifest.permission.RECORD_AUDIO) -> stringResource(R.string.gerin_permission_mic)
    else -> stringResource(R.string.gerin_permission_generic)
}
