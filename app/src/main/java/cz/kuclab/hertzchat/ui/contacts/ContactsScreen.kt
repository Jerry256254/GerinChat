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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.ui.chatlist.GERIN_CONTACT_ID
import cz.kuclab.hertzchat.ui.common.AppCard
import cz.kuclab.hertzchat.ui.common.AtomSpinner
import cz.kuclab.hertzchat.ui.common.ExternalChromeBar
import cz.kuclab.hertzchat.ui.common.GerinContactAvatar
import cz.kuclab.hertzchat.ui.common.GlassAmbientBackground
import cz.kuclab.hertzchat.ui.common.GlassAvatar
import cz.kuclab.hertzchat.ui.common.GlassBar
import cz.kuclab.hertzchat.ui.common.GlassCheckbox
import cz.kuclab.hertzchat.ui.common.GlassPillButton
import cz.kuclab.hertzchat.ui.common.GlassSurface
import cz.kuclab.hertzchat.ui.common.GlassTextButton
import cz.kuclab.hertzchat.ui.common.HertzAlertDialog
import cz.kuclab.hertzchat.ui.common.HertzGlass
import cz.kuclab.hertzchat.ui.common.HertzTextField
import cz.kuclab.hertzchat.ui.migration.QrCodeScannerAnalyzer
import cz.kuclab.hertzchat.ui.migration.qrAnalysisResolutionSelector
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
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
    onOpenGerin: () -> Unit,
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
    // The permanent Gerin assistant contact is a UI-only row: it is deliberately
    // NOT part of ContactsViewModel.contacts, so CreateGroupDialog can never pick
    // it as a group member. It filters by the same search field as real contacts.
    val gerinName = stringResource(R.string.settings_section_assistant)
    val gerinVisible = remember(gerinName, contactSearch) {
        contactSearch.isBlank() || gerinName.contains(contactSearch, ignoreCase = true)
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
            contentPadding = PaddingValues(
                start = HertzDimensions.ScreenPadding,
                end = HertzDimensions.ScreenPadding,
                top = HertzDimensions.BarContentTop,
                bottom = HertzDimensions.ScreenPadding,
            ),
            verticalArrangement = Arrangement.spacedBy(HertzDimensions.RowSpacing),
        ) {
            item {
                AppCard {
                    Column(modifier = Modifier.padding(HertzDimensions.GridXXLarge)) {
                        Text(stringResource(R.string.contacts_add_title), fontWeight = FontWeight.SemiBold)
                        Spacer(modifier = Modifier.height(HertzDimensions.GridMedium))
                        GlassPillButton(
                            text = stringResource(R.string.contacts_scan_qr),
                            icon = Icons.Filled.QrCodeScanner,
                            filled = false,
                            onClick = { scannerOpen = true },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        HertzTextField(
                            value = pastedId,
                            onValueChange = { pastedId = it },
                            label = { Text(stringResource(R.string.contacts_paste_id_label)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridLarge),
                        )
                        GlassPillButton(
                            text = stringResource(R.string.contacts_send_request),
                            onClick = { viewModel.addByHertzId(pastedId); pastedId = "" },
                            enabled = pastedId.isNotBlank(),
                            modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridMedium),
                        )

                        if (addSending) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridMedium)) {
                                AtomSpinner(color = MaterialTheme.colorScheme.primary, size = HertzDimensions.IconSizeSmall)
                                Text(
                                    stringResource(R.string.contacts_sending),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = HertzDimensions.GridMedium).weight(1f),
                                )
                            }
                        }
                        if (addSuccess) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridMedium)) {
                                Icon(HertzIcons.Check, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(HertzDimensions.IconSizeSmall))
                                Text(
                                    stringResource(R.string.contacts_request_sent),
                                    color = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.padding(start = HertzDimensions.GridMedium).weight(1f),
                                )
                            }
                        }
                        addInfo?.let {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridMedium)) {
                                Icon(HertzIcons.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(HertzDimensions.IconSizeSmall))
                                Text(
                                    it,
                                    color = HertzGlass.accentText(),
                                    modifier = Modifier.padding(start = HertzDimensions.GridMedium).weight(1f),
                                )
                            }
                        }
                        addError?.let {
                            Text(
                                it,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridMedium),
                            )
                        }
                    }
                }
            }

            item {
                AppCard {
                    Column(modifier = Modifier.padding(HertzDimensions.GridXXLarge)) {
                        Text(stringResource(R.string.contacts_my_contacts), fontWeight = FontWeight.SemiBold)
                        HertzTextField(
                            value = contactSearch,
                            onValueChange = { contactSearch = it },
                            label = { Text(stringResource(R.string.contacts_search_label)) },
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridLarge),
                        )
                        if (visibleContacts.isEmpty()) {
                            Text(
                                stringResource(
                                    if (contacts.isEmpty()) R.string.contacts_empty else R.string.contacts_no_results,
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridLarge),
                            )
                        }
                    }
                }
            }

            // The permanent Gerin row leads the contact list; it opens the Gerin
            // WebView route, not a chat thread.
            if (gerinVisible) {
                item(key = GERIN_CONTACT_ID) {
                    AppCard(onClick = onOpenGerin) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = HertzDimensions.GridXLarge, vertical = HertzDimensions.GridMedium),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GerinContactAvatar(
                                size = HertzDimensions.AvatarSize,
                                contentDescription = gerinName,
                            )
                            Column(modifier = Modifier.padding(start = HertzDimensions.GridLarge).weight(1f)) {
                                Text(
                                    gerinName,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    stringResource(R.string.gerin_contact_subtitle),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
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
                            .padding(horizontal = HertzDimensions.GridXLarge, vertical = HertzDimensions.GridMedium),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GlassAvatar(
                            nickname = contact.nickname,
                            avatarPath = contact.avatarPath,
                            size = HertzDimensions.AvatarSize,
                        )
                        Text(
                            contact.nickname,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = HertzDimensions.GridLarge).weight(1f),
                        )
                    }
                }
            }

            item {
                GlassPillButton(
                    text = stringResource(R.string.group_create_title),
                    icon = Icons.Filled.Groups,
                    filled = false,
                    onClick = { createGroupOpen = true },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (contacts.isEmpty()) {
                    Text(
                        stringResource(R.string.group_create_solo_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridMedium),
                    )
                }
            }

            if (blocked.isNotEmpty()) {
                item {
                    Text(
                        stringResource(R.string.contacts_blocked_title),
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(start = HertzDimensions.Grid, top = HertzDimensions.GridMedium),
                    )
                }
                items(blocked, key = { it.contactId }) { contact ->
                    AppCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = HertzDimensions.GridXXLarge, end = HertzDimensions.GridMedium, top = HertzDimensions.Grid, bottom = HertzDimensions.Grid),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                contact.nickname,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(end = HertzDimensions.GridMedium),
                            )
                            GlassTextButton(
                                text = stringResource(R.string.settings_unblock),
                                onClick = { viewModel.unblock(contact.contactId) },
                            )
                        }
                    }
                }
            }

        }
        }
        GlassBar(title = stringResource(R.string.contacts_title), hazeState = hazeState, onBack = onBack, modifier = Modifier.align(Alignment.TopCenter))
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
                .padding(vertical = HertzDimensions.GridXLarge),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ExternalChromeBar(
                title = stringResource(R.string.qr_scanner_title),
                onBack = onDismiss,
                backContentDescription = stringResource(R.string.common_close),
                backIcon = HertzIcons.Close,
            )
            if (!hasPermission) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(HertzDimensions.SectionSpaceLarge),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        Icons.Filled.QrCodeScanner,
                        contentDescription = null,
                        modifier = Modifier.size(HertzDimensions.IconSizeXLarge),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        stringResource(R.string.qr_scanner_permission_rationale),
                        style = MaterialTheme.typography.bodyMedium,
                        color = HertzOnScrim,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridXLarge, bottom = HertzDimensions.GridXXLarge),
                    )
                    GlassPillButton(
                        text = stringResource(R.string.qr_scanner_permission_button),
                        onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(HertzDimensions.GridXXLarge)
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
                                        if (!disposed) cameraError = ctx.getString(R.string.qr_scanner_camera_error)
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
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = HertzDimensions.SectionSpaceLarge, vertical = HertzDimensions.GridMedium),
                    )
                }
                Text(
                    stringResource(R.string.qr_scanner_hint),
                    color = HertzOnScrim.copy(alpha = 0.85f),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = HertzDimensions.SectionSpaceLarge),
                )
                if (camera?.cameraInfo?.hasFlashUnit() == true) {
                    GlassPillButton(
                        text = stringResource(if (torchOn) R.string.qr_scanner_torch_off else R.string.qr_scanner_torch_on),
                        icon = if (torchOn) Icons.Filled.FlashlightOff else Icons.Filled.FlashlightOn,
                        onClick = {
                            torchOn = !torchOn
                            camera?.cameraControl?.enableTorch(torchOn)
                        },
                        modifier = Modifier.padding(top = HertzDimensions.GridLarge, bottom = HertzDimensions.GridMedium),
                    )
                } else {
                    Spacer(modifier = Modifier.height(HertzDimensions.GridXLarge))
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
        val stroke = HertzDimensions.ViewfinderStrokeWidth.toPx()
        val color = HertzOnScrim
        val round = HertzDimensions.GridMedium.toPx()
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
    // Cap the member list against the screen height so the dialog buttons stay
    // reachable at large font scales instead of being pushed off-screen.
    val maxListHeight = (LocalConfiguration.current.screenHeightDp * 0.3f).dp

    HertzAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.group_create_title)) },
        text = {
            Column {
                HertzTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.group_create_name_label)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                Text(
                    stringResource(R.string.group_mutual_contacts_only),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = HertzDimensions.GridLarge, bottom = HertzDimensions.Grid),
                )
                if (contacts.isEmpty()) {
                    Text(
                        stringResource(R.string.group_create_solo_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = HertzDimensions.GridMedium),
                    )
                } else {
                    // Height-bounded lazy list: the dialog stays small and scrolls
                    // the members instead of growing past the screen with many contacts.
                    LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = maxListHeight)) {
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
                                fill = Color.Transparent,
                                showEdge = false,
                                shadowElevation = HertzDimensions.NoElevation,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = HertzDimensions.GridMedium, vertical = HertzDimensions.Grid),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    GlassCheckbox(
                                        checked = contact.contactId in selected.value,
                                        onCheckedChange = null,
                                        contentDescription = contact.nickname,
                                    )
                                    Text(
                                        contact.nickname,
                                        modifier = Modifier.padding(start = HertzDimensions.Grid).weight(1f),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            GlassTextButton(
                text = stringResource(R.string.group_create_confirm),
                onClick = { onCreate(name, selected.value.toList()) },
                enabled = name.isNotBlank(),
            )
        },
        dismissButton = { GlassTextButton(text = stringResource(R.string.group_create_cancel), onClick = onDismiss) },
    )
}
