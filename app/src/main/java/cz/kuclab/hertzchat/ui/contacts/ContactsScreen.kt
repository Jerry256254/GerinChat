package cz.kuclab.hertzchat.ui.contacts

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import cz.kuclab.hertzchat.ui.common.AppCard
import cz.kuclab.hertzchat.ui.common.AtomSpinner
import cz.kuclab.hertzchat.ui.common.ExternalChromeBar
import cz.kuclab.hertzchat.ui.common.GlassAmbientBackground
import cz.kuclab.hertzchat.ui.common.GlassAvatar
import cz.kuclab.hertzchat.ui.common.GlassBar
import cz.kuclab.hertzchat.ui.common.GlassPillButton
import cz.kuclab.hertzchat.ui.common.GlassSurface
import cz.kuclab.hertzchat.ui.common.GlassTextButton
import cz.kuclab.hertzchat.ui.common.HertzAlertDialog
import cz.kuclab.hertzchat.ui.common.HertzGlass
import cz.kuclab.hertzchat.ui.common.HertzTextField
import cz.kuclab.hertzchat.ui.migration.QrCodeScannerAnalyzer
import cz.kuclab.hertzchat.ui.migration.qrAnalysisResolutionSelector
import cz.kuclab.hertzchat.ui.theme.HertzIcons
import cz.kuclab.hertzchat.ui.theme.HertzOnScrim
import cz.kuclab.hertzchat.ui.theme.HertzScrim
import cz.kuclab.hertzchat.ui.theme.HertzShapes
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.haze
import java.util.concurrent.Executors
import kotlinx.coroutines.delay

@Composable
fun ContactsScreen(
    onBack: () -> Unit,
    onOpenChat: (String) -> Unit,
    viewModel: ContactsViewModel = hiltViewModel(),
) {
    val addError by viewModel.addError.collectAsState()
    val addSuccess by viewModel.addSuccess.collectAsState()
    val addInfo by viewModel.addInfo.collectAsState()
    val addSending by viewModel.addSending.collectAsState()
    val contacts by viewModel.contacts.collectAsState()
    val blocked by viewModel.blockedContacts.collectAsState()

    var pastedId by remember { mutableStateOf("") }
    var scannerOpen by remember { mutableStateOf(false) }
    var createGroupOpen by remember { mutableStateOf(false) }
    var contactSearch by remember { mutableStateOf("") }
    val visibleContacts = remember(contacts, contactSearch) {
        if (contactSearch.isBlank()) contacts
        else contacts.filter { it.nickname.contains(contactSearch, ignoreCase = true) }
    }

    LaunchedEffect(addSuccess) {
        if (addSuccess) {
            delay(2500)
            viewModel.clearAddSuccess()
        }
    }
    LaunchedEffect(addInfo) {
        if (addInfo != null) {
            delay(3500)
            viewModel.clearAddInfo()
        }
    }

    val hazeState = remember { HazeState() }
    Scaffold { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding).imePadding()) {
        Box(modifier = Modifier.fillMaxSize().haze(hazeState, HertzGlass.hazeStyle())) {
        GlassAmbientBackground()
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 92.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                AppCard {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Text("Přidat kontakt", fontWeight = FontWeight.SemiBold)
                        androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(top = 8.dp))
                        GlassPillButton(
                            text = "Naskenovat QR kód přítele",
                            icon = Icons.Filled.QrCodeScanner,
                            filled = false,
                            onClick = { scannerOpen = true },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        HertzTextField(
                            value = pastedId,
                            onValueChange = { pastedId = it },
                            label = { Text("nebo sem vlož jeho Gerin ID") },
                            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        )
                        GlassPillButton(
                            text = "Odeslat žádost o přátelství",
                            onClick = { viewModel.addByHertzId(pastedId); pastedId = "" },
                            enabled = pastedId.isNotBlank(),
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        )

                        if (addSending) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                                AtomSpinner(color = MaterialTheme.colorScheme.primary, size = 18.dp)
                                Text("  Odesílá se žádost…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (addSuccess) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                                Icon(HertzIcons.Check, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
                                Text("  Žádost odeslána", color = MaterialTheme.colorScheme.secondary)
                            }
                        }
                        addInfo?.let {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                                Icon(HertzIcons.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                Text("  $it", color = HertzGlass.accentText())
                            }
                        }
                        addError?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp)) }
                    }
                }
            }

            item {
                AppCard {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Text("Moje kontakty", fontWeight = FontWeight.SemiBold)
                        HertzTextField(
                            value = contactSearch,
                            onValueChange = { contactSearch = it },
                            label = { Text("Hledat kontakt") },
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        )
                        if (visibleContacts.isEmpty()) {
                            Text(
                                if (contacts.isEmpty()) "Zatím tu nikoho nemáš - přidej si přítele výše." else "Nikdo takový tu není.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 12.dp),
                            )
                        }
                    }
                }
            }

            // One lazy item per contact (stable key) instead of a forEach inside a
            // single list item - long lists no longer compose all rows at once.
            items(visibleContacts, key = { it.contactId }) { contact ->
                AppCard(onClick = { onOpenChat(contact.contactId) }) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GlassAvatar(
                            nickname = contact.nickname,
                            avatarPath = contact.avatarPath,
                            size = 44.dp,
                        )
                        Text(
                            contact.nickname,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(start = 12.dp),
                        )
                    }
                }
            }

            item {
                GlassPillButton(
                    text = "Vytvořit skupinu",
                    icon = Icons.Filled.Groups,
                    filled = false,
                    onClick = { createGroupOpen = true },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (contacts.isEmpty()) {
                    Text(
                        "Můžeš vytvořit i skupinu jen pro sebe - členy přidáš později.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                }
            }

            if (blocked.isNotEmpty()) {
                item {
                    Text(
                        "Blokované kontakty",
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(start = 4.dp, top = 8.dp),
                    )
                }
                items(blocked, key = { it.contactId }) { contact ->
                    AppCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 20.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(contact.nickname, modifier = Modifier.weight(1f))
                            GlassTextButton(
                                text = "Odblokovat",
                                onClick = { viewModel.unblock(contact.contactId) },
                            )
                        }
                    }
                }
            }

        }
        }
        GlassBar(title = "Kontakty", hazeState = hazeState, onBack = onBack, modifier = Modifier.align(Alignment.TopCenter))
        }
    }

    if (scannerOpen) {
        QrScannerDialog(
            onDismiss = { scannerOpen = false },
            onScanned = { text -> scannerOpen = false; viewModel.addByHertzId(text) },
        )
    }

    if (createGroupOpen) {
        CreateGroupDialog(
            contacts = contacts,
            onDismiss = { createGroupOpen = false },
            onCreate = { name, ids -> viewModel.createGroup(name, ids); createGroupOpen = false },
        )
    }
}

@Composable
private fun QrScannerDialog(onDismiss: () -> Unit, onScanned: (String) -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasPermission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> hasPermission = granted }
    var camera by remember { mutableStateOf<androidx.camera.core.Camera?>(null) }
    var torchOn by remember { mutableStateOf(false) }
    // The analyzer executor is remembered (not created inside the AndroidView
    // factory) so it can be shut down when the dialog leaves composition -
    // otherwise every scan session leaked a thread and kept the camera bound.
    val analyzerExecutor = remember { Executors.newSingleThreadExecutor() }
    val analyzer = remember {
        ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setResolutionSelector(qrAnalysisResolutionSelector())
            .build()
            .also { it.setAnalyzer(analyzerExecutor, QrCodeScannerAnalyzer { text -> onScanned(text) }) }
    }
    var cameraProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var disposed by remember(analyzer, analyzerExecutor) { mutableStateOf(false) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    DisposableEffect(analyzer, analyzerExecutor) {
        disposed = false
        onDispose {
            // The future can complete after disposal; its listener checks this flag
            // before binding so a closed scanner cannot resurrect the camera.
            disposed = true
            runCatching { cameraProvider?.unbindAll() }
            runCatching { analyzer.clearAnalyzer() }
            analyzerExecutor.shutdown()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(HertzScrim)
                .padding(vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ExternalChromeBar(
                title = "Naskenovat QR kód",
                onBack = onDismiss,
                backContentDescription = "Zavřít",
                backIcon = HertzIcons.Close,
            )
            if (!hasPermission) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        Icons.Filled.QrCodeScanner,
                        contentDescription = null,
                        modifier = Modifier.size(56.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        "Pro naskenování QR kódu potřebujeme přístup k fotoaparátu",
                        style = MaterialTheme.typography.bodyMedium,
                        color = HertzOnScrim,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.padding(top = 16.dp, bottom = 20.dp),
                    )
                    GlassPillButton(
                        text = "Povolit fotoaparát",
                        onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(20.dp)
                        .clip(HertzShapes.Dialog),
                ) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            val previewView = PreviewView(ctx)
                            val providerFuture = ProcessCameraProvider.getInstance(ctx)
                            providerFuture.addListener({
                                if (!disposed) {
                                    runCatching {
                                        val provider = providerFuture.get()
                                        cameraProvider = provider
                                        val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
                                        provider.unbindAll()
                                        camera = provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analyzer)
                                    }.onFailure {
                                        if (!disposed) cameraError = "Fotoaparát se nepodařilo spustit. Zavři skener a zkus to znovu."
                                    }
                                }
                            }, ContextCompat.getMainExecutor(ctx))
                            previewView
                        },
                    )
                    ViewfinderOverlay(modifier = Modifier.fillMaxSize())
                }
                cameraError?.let {
                    Text(
                        it,
                        color = HertzGlass.accentText(),
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 32.dp, vertical = 8.dp),
                    )
                }
                Text(
                    "Namiř na Gerin ID QR kód přítele",
                    color = HertzOnScrim.copy(alpha = 0.85f),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 32.dp),
                )
                if (camera?.cameraInfo?.hasFlashUnit() == true) {
                    GlassPillButton(
                        text = if (torchOn) "Zhasnout světlo" else "Rozsvítit světlo",
                        icon = if (torchOn) Icons.Filled.FlashlightOff else Icons.Filled.FlashlightOn,
                        onClick = {
                            torchOn = !torchOn
                            camera?.cameraControl?.enableTorch(torchOn)
                        },
                        modifier = Modifier.padding(top = 12.dp, bottom = 8.dp),
                    )
                } else {
                    androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(bottom = 16.dp))
                }
            }
        }
    }
}

/** Rounded-corner brackets marking the scan area over the camera preview. */
@Composable
private fun ViewfinderOverlay(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val side = size.minDimension * 0.68f
        val left = (size.width - side) / 2f
        val top = (size.height - side) / 2f
        val arm = side * 0.14f
        val stroke = 5.dp.toPx()
        val color = HertzOnScrim
        val round = 8.dp.toPx()
        // Dim everything outside the frame so the eye goes to the code.
        drawRect(
            HertzScrim.copy(alpha = 0.45f),
            topLeft = androidx.compose.ui.geometry.Offset(0f, 0f),
            size = androidx.compose.ui.geometry.Size(size.width, top),
        )
        drawRect(
            HertzScrim.copy(alpha = 0.45f),
            topLeft = androidx.compose.ui.geometry.Offset(0f, top + side),
            size = androidx.compose.ui.geometry.Size(size.width, size.height - top - side),
        )
        drawRect(
            HertzScrim.copy(alpha = 0.45f),
            topLeft = androidx.compose.ui.geometry.Offset(0f, top),
            size = androidx.compose.ui.geometry.Size(left, side),
        )
        drawRect(
            HertzScrim.copy(alpha = 0.45f),
            topLeft = androidx.compose.ui.geometry.Offset(left + side, top),
            size = androidx.compose.ui.geometry.Size(size.width - left - side, side),
        )
        fun corner(x: Float, y: Float, dx: Float, dy: Float) {
            drawLine(color, androidx.compose.ui.geometry.Offset(x, y + dy * round), androidx.compose.ui.geometry.Offset(x, y + dy * arm), strokeWidth = stroke, cap = StrokeCap.Round)
            drawLine(color, androidx.compose.ui.geometry.Offset(x + dx * round, y), androidx.compose.ui.geometry.Offset(x + dx * arm, y), strokeWidth = stroke, cap = StrokeCap.Round)
        }
        corner(left, top, 1f, 1f)
        corner(left + side, top, -1f, 1f)
        corner(left, top + side, 1f, -1f)
        corner(left + side, top + side, -1f, -1f)
    }
}

@Composable
private fun CreateGroupDialog(
    contacts: List<cz.kuclab.hertzchat.data.db.ContactEntity>,
    onDismiss: () -> Unit,
    onCreate: (String, List<String>) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    val selected = remember { mutableStateOf(setOf<String>()) }

    HertzAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Vytvořit skupinu") },
        text = {
            Column {
                HertzTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Název skupiny") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                Text(
                    "Vyber kontakty (skupina funguje jen mezi vzájemnými kontakty) - nebo nikoho a členy přidej později",
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                )
                // Height-bounded lazy list: the dialog stays small and scrolls
                // the members instead of growing past the screen with many contacts.
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp)) {
                    items(contacts, key = { it.contactId }) { contact ->
                        GlassSurface(
                            onClick = {
                                selected.value = if (contact.contactId in selected.value) {
                                    selected.value - contact.contactId
                                } else {
                                    selected.value + contact.contactId
                                }
                            },
                            shape = HertzShapes.Small,
                            shadowElevation = 0.dp,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(checked = contact.contactId in selected.value, onCheckedChange = null)
                                Text(contact.nickname, modifier = Modifier.padding(start = 4.dp))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            GlassTextButton(
                text = "Vytvořit",
                onClick = { onCreate(name, selected.value.toList()) },
                enabled = name.isNotBlank(),
            )
        },
        dismissButton = { GlassTextButton(text = "Zrušit", onClick = onDismiss) },
    )
}
