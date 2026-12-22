package cz.kuclab.hertzchat.ui.chat

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.data.db.DeliveryState
import cz.kuclab.hertzchat.data.db.MessageEntity
import cz.kuclab.hertzchat.data.db.groupLogicalMessages
import cz.kuclab.hertzchat.data.db.MessageType
import cz.kuclab.hertzchat.data.model.PayloadKind
import cz.kuclab.hertzchat.media.VoiceRecorder
import cz.kuclab.hertzchat.ui.chatlist.isGerinContactId
import cz.kuclab.hertzchat.ui.common.AtomSpinner
import cz.kuclab.hertzchat.ui.common.rememberSharedAtomAngle
import cz.kuclab.hertzchat.ui.migration.rememberQrBitmapState
import cz.kuclab.hertzchat.ui.common.GlassMenu
import cz.kuclab.hertzchat.ui.common.GlassMenuItem
import cz.kuclab.hertzchat.ui.common.AttachmentMenu
import cz.kuclab.hertzchat.ui.common.ChatSearchBar
import cz.kuclab.hertzchat.ui.common.HoldToRecordButton
import cz.kuclab.hertzchat.ui.common.GlassAmbientBackground
import cz.kuclab.hertzchat.ui.common.GlassAvatar
import cz.kuclab.hertzchat.ui.common.GlassBar
import cz.kuclab.hertzchat.ui.common.GlassCircleButton
import cz.kuclab.hertzchat.ui.common.GlassPillButton
import cz.kuclab.hertzchat.ui.common.GlassSnackbarHost
import cz.kuclab.hertzchat.ui.common.GlassSurface
import cz.kuclab.hertzchat.ui.common.GlassTextButton
import cz.kuclab.hertzchat.ui.common.HertzAlertDialog
import cz.kuclab.hertzchat.ui.common.HertzGlass
import cz.kuclab.hertzchat.ui.common.HertzModalBottomSheet
import cz.kuclab.hertzchat.ui.common.MessageEntrance
import cz.kuclab.hertzchat.ui.common.ThreadInputBar
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzIcons
import cz.kuclab.hertzchat.ui.theme.HertzShapes
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.haze
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.sqrt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    contactId: String,
    onBack: () -> Unit,
    onOpenFile: (String) -> Unit,
    targetMessageId: String? = null,
    viewModel: ChatViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    val draft by viewModel.draft.collectAsState()
    val nickname by viewModel.contactNickname.collectAsState()
    val avatarPath by viewModel.contactAvatarPath.collectAsState()
    val contactQrText by viewModel.contactQrText.collectAsState()
    val contactQrLoading by viewModel.contactQrLoading.collectAsState()
    val pending by viewModel.pending.collectAsState()
    val context = LocalContext.current
    val density = LocalDensity.current

    var attachMenuOpen by remember { mutableStateOf(false) }
    var detailsOpen by remember { mutableStateOf(false) }
    var overflowOpen by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var matchIds by remember { mutableStateOf<List<String>>(emptyList()) }
    var matchPos by remember { mutableStateOf(0) }
    var composerHeightPx by remember { mutableIntStateOf(0) }

    var isRecording by remember { mutableStateOf(false) }
    var recordStartedAt by remember { mutableLongStateOf(0L) }
    var recordElapsed by remember { mutableLongStateOf(0L) }
    var recordLevel by remember { mutableFloatStateOf(0f) }
    var pendingVoice by remember { mutableStateOf<Pair<File, Long>?>(null) }
    val voiceRecorder = remember { VoiceRecorder(context) }
    DisposableEffect(viewModel, contactId) {
        viewModel.setThreadVisible(true)
        onDispose { viewModel.setThreadVisible(false) }
    }
    DisposableEffect(voiceRecorder) {
        onDispose {
            voiceRecorder.cancel()
            pendingVoice?.first?.let { runCatching { it.delete() } }
        }
    }

    val listState = rememberLazyListState()
    val hazeState = remember { HazeState() }
    // Messages newer than this animate in; history renders directly.
    val openedAt = remember { System.currentTimeMillis() }
    val showScrollDown by remember { derivedStateOf { listState.firstVisibleItemIndex > 2 } }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    // Single idempotent stop path: release, auto-stop and gesture-cancel all land
    // here, so a stuck or over-long recording can never wedge the UI.
    val endRecording = {
        if (isRecording) {
            isRecording = false
            recordLevel = 0f
            val clip = voiceRecorder.stop()
            if (clip != null && clip.second > 400) {
                pendingVoice = clip
            } else {
                clip?.first?.delete()
            }
        }
    }
    LaunchedEffect(isRecording) {
        while (isRecording) {
            recordElapsed = System.currentTimeMillis() - recordStartedAt
            // Perceptual curve - raw mic amplitude spends most of its life near
            // zero, the square root spreads it into a readable wave.
            recordLevel = sqrt((voiceRecorder.maxAmplitude() / 32767f).coerceIn(0f, 1f))
            if (recordElapsed > 120_000) {
                endRecording()
            } else {
                delay(100)
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.userNotice.collect { snackbar.showSnackbar(it) }
    }

    LaunchedEffect(searchQuery, searchOpen) {
        if (!searchOpen || searchQuery.isBlank()) {
            matchIds = emptyList()
            return@LaunchedEffect
        }
        delay(300)
        matchIds = viewModel.searchInChat(searchQuery).map { it.messageId }
        matchPos = 0
    }

    val displayGroups = remember(state.messages) { groupLogicalMessages(state.messages).asReversed() }
    var handledTargetMessageId by remember { mutableStateOf<String?>(null) }
    val hasPending = remember(displayGroups) {
        displayGroups.any { group ->
            group.items.any {
                it.fromMe && (it.deliveryState == DeliveryState.PENDING || it.deliveryState == DeliveryState.SENDING)
            }
        }
    }
    val sharedPendingAngle = rememberSharedAtomAngle(hasPending)

    // A notification can target one exact message, including one item in a batch.
    // Snap once it exists in the list; later incoming messages must not yank the
    // user away from that target again.
    LaunchedEffect(targetMessageId, displayGroups) {
        val target = targetMessageId ?: return@LaunchedEffect
        if (handledTargetMessageId == target) return@LaunchedEffect
        val displayIndex = displayGroups.indexOfFirst { group -> group.items.any { it.messageId == target } }
        if (displayIndex != -1) {
            listState.scrollToItem(displayIndex)
            handledTargetMessageId = target
        }
    }

    // Read state follows actual visible rows, not ViewModel creation. The
    // ViewModel additionally gates this on foreground + active-thread state.
    LaunchedEffect(listState, displayGroups) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.map { it.index } }.collect { visibleIndices ->
            val visibleIncoming = visibleIndices
                .mapNotNull { displayGroups.getOrNull(it) }
                .flatMap { it.items }
                .filter { !it.fromMe }
            viewModel.setVisibleIncomingMessages(visibleIncoming)
        }
    }

    LaunchedEffect(matchIds, matchPos, displayGroups) {
        val id = matchIds.getOrNull(matchPos) ?: return@LaunchedEffect
        val displayIndex = displayGroups.indexOfFirst { group -> group.items.any { it.messageId == id } }
        if (displayIndex != -1) listState.animateScrollToItem(displayIndex)
    }

    // Stick to the bottom while new messages land - sent or received - but only
    // when already there: index 0/1 means the newest message is on screen (a fresh
    // insert shifts the previous bottom to 1), anything further up stays put.
    LaunchedEffect(state.messages.size) {
        if (targetMessageId != null && handledTargetMessageId != targetMessageId) return@LaunchedEffect
        if (listState.firstVisibleItemIndex <= 1) listState.animateScrollToItem(0)
    }

    var editingImageUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var cameraOutputUri by remember { mutableStateOf<android.net.Uri?>(null) }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        if (success) {
            cameraOutputUri?.let { editingImageUri = it }
        } else {
            cameraOutputUri?.let { uri -> runCatching { context.contentResolver.delete(uri, null, null) } }
        }
        cameraOutputUri = null
    }
    val cameraFailed = {
        cameraOutputUri?.let { uri -> runCatching { context.contentResolver.delete(uri, null, null) } }
        cameraOutputUri = null
        scope.launch { snackbar.showSnackbar(context.getString(R.string.camera_permission_denied)) }
    }
    val cameraPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val uri = cameraOutputUri
        if (granted && uri != null) {
            if (runCatching { takePhoto.launch(uri) }.isFailure) cameraFailed()
        } else if (!granted) {
            cameraFailed()
        }
    }
    val launchCameraPhoto = {
        val uri = cz.kuclab.hertzchat.media.newCameraPhotoUri(context)
        cameraOutputUri = uri
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            if (runCatching { takePhoto.launch(uri) }.isFailure) cameraFailed()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        when {
            uris.isEmpty() -> Unit
            uris.size == 1 -> editingImageUri = uris.first()
            else -> viewModel.stageAttachments(uris, PayloadKind.IMAGE)
        }
    }
    val pickVideo = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        viewModel.stageAttachments(uris, PayloadKind.VIDEO)
    }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        viewModel.stageAttachments(uris, PayloadKind.FILE)
    }
    val micPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) scope.launch { snackbar.showSnackbar(context.getString(R.string.chat_mic_permission)) }
    }


    Scaffold { padding ->
        val threadMedia = remember(state.messages) {
            state.messages.filter { it.type == MessageType.IMAGE || it.type == MessageType.VIDEO }
        }
        val composerBottomPadding = if (composerHeightPx > 0) {
            with(density) { composerHeightPx.toDp() } + HertzDimensions.GridMedium
        } else if (pending.isEmpty()) {
            HertzDimensions.ComposerFallbackHeight
        } else {
            HertzDimensions.ComposerFallbackMaxHeight
        }
        // One IME owner for the whole thread: list and floating composer are
        // siblings inside this box, so neither stacks a second keyboard inset.
        Box(modifier = Modifier.fillMaxSize().padding(padding).imePadding()) {
            // Flat backdrop plus the thread; the floating bars above blur this
            // content behind themselves, so it scrolls underneath the frost.
            Box(modifier = Modifier.fillMaxSize().haze(hazeState, HertzGlass.hazeStyle())) {
                GlassAmbientBackground()
                // Reversed so the thread opens at the newest message and sticks there -
                // index 0 is always the bottom, which is also what the scroll-down
                // button and search jumps animate to.
                LazyColumn(
                    state = listState,
                    reverseLayout = true,
                    // The root Box owns the IME inset for both this list and
                    // the sibling composer; do not add a second one here.
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = HertzDimensions.ScreenPadding,
                        end = HertzDimensions.ScreenPadding,
                        top = HertzDimensions.BarContentTop,
                        bottom = composerBottomPadding,
                    ),
                    verticalArrangement = Arrangement.spacedBy(HertzDimensions.Grid),
                ) {
                items(displayGroups, key = { it.key }) { group ->
                    MessageEntrance(isNew = group.newest.timestamp > openedAt) {
                        LogicalMessageBubble(
                            group = group,
                            searchQuery = if (searchOpen) searchQuery else "",
                            currentMatchId = if (searchOpen) matchIds.getOrNull(matchPos) else null,
                            threadMedia = threadMedia,
                            animatePending = true,
                            pendingAngle = sharedPendingAngle,
                            onDownload = viewModel::downloadMessage,
                            onOpenFile = { onOpenFile(it.messageId) },
                        )
                    }
                }
            }
            }
            if (searchOpen) {
                ChatSearchBar(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    matchIndex = matchPos,
                    matchCount = matchIds.size,
                    onPrev = { if (matchIds.isNotEmpty()) matchPos = (matchPos - 1 + matchIds.size) % matchIds.size },
                    onNext = { if (matchIds.isNotEmpty()) matchPos = (matchPos + 1) % matchIds.size },
                    onClose = { searchOpen = false; searchQuery = "" },
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = HertzDimensions.Grid),
                    hazeState = hazeState,
                )
            } else {
                FloatingChatBar(
                    nickname = if (viewModel.isSelf) stringResource(R.string.chat_self_name_format, nickname) else nickname,
                    avatarPath = avatarPath,
                    onBack = onBack,
                    onOpenDetails = { detailsOpen = true },
                    overflowOpen = overflowOpen,
                    onOverflowChange = { overflowOpen = it },
                    onSearch = { searchOpen = true },
                    onClear = { confirmClear = true },
                    modifier = Modifier.align(Alignment.TopCenter),
                    hazeState = hazeState,
                )
            }
            // The composer floats over the thread like the top bar does - same
            // frosted island, messages scroll behind it.
            ThreadInputBar(
                draft = draft,
                onDraftChange = viewModel::onDraftChange,
                placeholder = stringResource(R.string.chat_message_placeholder),
                leading = {
                    Box {
                        GlassCircleButton(
                            icon = HertzIcons.Attach,
                            contentDescription = stringResource(R.string.chat_attach),
                            onClick = { attachMenuOpen = true },
                            size = HertzDimensions.TouchTarget,
                            visualSize = HertzDimensions.ComposerControlVisualSize,
                            iconSize = HertzDimensions.ComposerIconSize,
                            showFocusRing = false,
                        )
                        AttachmentMenu(
                            expanded = attachMenuOpen,
                            onDismissRequest = { attachMenuOpen = false },
                            onPickImage = { pickImage.launch("image/*") },
                            onPickVideo = { pickVideo.launch("video/*") },
                            onPickFile = { pickFile.launch("*/*") },
                            onTakePhoto = launchCameraPhoto,
                        )
                    }
                },
                attachments = pending,
                onRemoveAttachment = viewModel::removePending,
                isRecording = isRecording,
                recordElapsedMs = recordElapsed,
                recordLevel = recordLevel,
                pendingVoice = pendingVoice,
                onDeleteVoice = {
                    pendingVoice?.first?.delete()
                    pendingVoice = null
                },
                onSend = {
                    pendingVoice?.let { (file, duration) ->
                        viewModel.sendVoice(file, duration)
                        pendingVoice = null
                    } ?: viewModel.send()
                },
                micButton = {
                    HoldToRecordButton(
                        onPressStart = {
                            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                            if (!granted) {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                return@HoldToRecordButton false
                            }
                            val started = runCatching { voiceRecorder.start() }.isSuccess
                            if (started) {
                                recordStartedAt = System.currentTimeMillis()
                                recordElapsed = 0
                                isRecording = true
                            } else {
                                scope.launch { snackbar.showSnackbar(context.getString(R.string.chat_recording_failed)) }
                            }
                            started
                        },
                        onPressEnd = { endRecording() },
                    )
                },
                hazeState = hazeState,
                modifier = Modifier.align(Alignment.BottomCenter).onSizeChanged { composerHeightPx = it.height },
                scrollDownVisible = showScrollDown && !searchOpen && pending.isEmpty(),
                onScrollDown = { scope.launch { listState.scrollToItem(0) } },
            )
            // Transient results sit below the top bar, never over the composer.
            // The host is a plain overlay: outside the glass pill touches pass through.
            GlassSnackbarHost(
                hostState = snackbar,
                hazeState = hazeState,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = HertzDimensions.BarContentTop),
            )
        }
    }

    editingImageUri?.let { uri ->
        val quality by viewModel.imageJpegQuality.collectAsState()
        PhotoEditorDialog(
            source = PhotoSource.UriSource(uri),
            jpegQuality = quality,
            onCancel = { editingImageUri = null },
            onConfirm = { bytes ->
                viewModel.stageAttachment(bytes, "image/jpeg", PayloadKind.IMAGE, fileName = null)
                editingImageUri = null
            },
        )
    }

    if (confirmClear) {
        HertzAlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.chat_clear_title)) },
            text = { Text(stringResource(R.string.chat_clear_text)) },
            confirmButton = {
                GlassTextButton(text = stringResource(R.string.common_clear), onClick = { confirmClear = false; viewModel.clearChat() })
            },
            dismissButton = {
                GlassTextButton(text = stringResource(R.string.common_cancel), onClick = { confirmClear = false })
            },
        )
    }

    if (detailsOpen) {
        ContactDetailsSheet(
            nickname = if (viewModel.isSelf) stringResource(R.string.chat_self_name_format, nickname) else nickname,
            avatarPath = avatarPath,
            hertzId = viewModel.contactId,
            qrText = contactQrText,
            qrLoading = contactQrLoading,
            isSelf = viewModel.isSelf,
            onDismiss = { detailsOpen = false },
            onBlock = {
                detailsOpen = false
                viewModel.blockContact()
                onBack()
            },
        )
    }
}

@Composable
private fun FloatingChatBar(
    nickname: String,
    avatarPath: String?,
    onBack: () -> Unit,
    onOpenDetails: () -> Unit,
    overflowOpen: Boolean,
    onOverflowChange: (Boolean) -> Unit,
    onSearch: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState,
) {
    GlassBar(
        title = nickname,
        hazeState = hazeState,
        modifier = modifier,
        onBack = onBack,
        onTitleClick = onOpenDetails,
        titleContent = {
            Row(
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth()
                    .padding(horizontal = HertzDimensions.GridMedium),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassAvatar(
                    nickname = nickname,
                    avatarPath = avatarPath,
                    size = HertzDimensions.AvatarSizeSmall,
                )
                Text(
                    nickname,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = HertzDimensions.GridMedium),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = HertzGlass.contentOnGlass(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        actions = {
            Box {
                GlassCircleButton(
                    icon = HertzIcons.MoreVert,
                    contentDescription = stringResource(R.string.chat_options),
                    onClick = { onOverflowChange(true) },
                    hazeState = hazeState,
                )
                GlassMenu(expanded = overflowOpen, onDismissRequest = { onOverflowChange(false) }) {
                    GlassMenuItem(
                        text = stringResource(R.string.chat_menu_search),
                        onClick = { onOverflowChange(false); onSearch() },
                    )
                    GlassMenuItem(
                        text = stringResource(R.string.chat_menu_clear),
                        destructive = true,
                        onClick = { onOverflowChange(false); onClear() },
                    )
                }
            }
        },
    )
}

@Composable
private fun ContactDetailsSheet(
    nickname: String,
    avatarPath: String?,
    hertzId: String,
    qrText: String?,
    qrLoading: Boolean,
    isSelf: Boolean,
    onDismiss: () -> Unit,
    onBlock: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    HertzModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = HertzDimensions.ScreenPadding, vertical = HertzDimensions.GridLarge)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(HertzDimensions.GridLarge),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(HertzDimensions.GridLarge),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassAvatar(
                    nickname = nickname,
                    avatarPath = avatarPath,
                    size = HertzDimensions.AvatarSizeLarge,
                )
                Text(
                    nickname,
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                GlassCircleButton(
                    icon = HertzIcons.Close,
                    contentDescription = stringResource(R.string.common_close),
                    onClick = onDismiss,
                    visualSize = HertzDimensions.ControlVisualSize,
                    iconSize = HertzDimensions.ControlIconSize,
                )
            }

            GlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = HertzShapes.Card,
                shadowElevation = HertzDimensions.NoElevation,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(HertzDimensions.CardPadding),
                    horizontalArrangement = Arrangement.spacedBy(HertzDimensions.ControlGap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        hertzId,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    GlassCircleButton(
                        icon = HertzIcons.Copy,
                        contentDescription = stringResource(R.string.profile_copy_id),
                        onClick = { qrText?.let { clipboard.setText(AnnotatedString(it)) } },
                        enabled = qrText != null,
                        visualSize = HertzDimensions.ControlVisualSize,
                        iconSize = HertzDimensions.ControlIconSize,
                    )
                    if (!isSelf && !isGerinContactId(hertzId)) {
                        GlassCircleButton(
                            icon = HertzIcons.Block,
                            contentDescription = stringResource(R.string.chat_block_contact),
                            onClick = onBlock,
                            contentColor = MaterialTheme.colorScheme.error,
                            visualSize = HertzDimensions.ControlVisualSize,
                            iconSize = HertzDimensions.ControlIconSize,
                        )
                    }
                }
            }

            GlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = HertzShapes.Card,
                shadowElevation = HertzDimensions.NoElevation,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(HertzDimensions.CardPadding),
                    horizontalArrangement = Arrangement.spacedBy(HertzDimensions.GridLarge),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val qrState = rememberQrBitmapState(qrText)
                    val showSpinner = qrLoading || qrState.loading
                    val bitmap = qrState.bitmap
                    val message = when {
                        showSpinner -> R.string.migration_qr_preparing
                        bitmap != null -> R.string.chat_qr_scan_hint
                        else -> R.string.qr_unavailable
                    }
                    Box(
                        modifier = Modifier.size(HertzDimensions.QrCodeSizeCompact),
                        contentAlignment = Alignment.Center,
                    ) {
                        when {
                            showSpinner -> AtomSpinner(
                                color = MaterialTheme.colorScheme.primary,
                                size = HertzDimensions.SpinnerSizeMedium,
                            )
                            bitmap != null -> Image(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = stringResource(R.string.chat_qr_code_description),
                                modifier = Modifier.fillMaxSize(),
                            )
                            else -> Icon(
                                HertzIcons.ErrorOutline,
                                contentDescription = stringResource(R.string.qr_unavailable),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(HertzDimensions.IconSizeLarge),
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(HertzDimensions.GridMedium),
                    ) {
                        Text(
                            stringResource(R.string.chat_qr_code_description),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            stringResource(message),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
