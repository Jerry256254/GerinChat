package cz.kuclab.hertzchat.ui.groupchat

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PersonRemove
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.data.db.DeliveryState
import cz.kuclab.hertzchat.data.db.MessageEntity
import cz.kuclab.hertzchat.data.db.groupLogicalMessages
import cz.kuclab.hertzchat.data.db.MessageType
import cz.kuclab.hertzchat.data.model.PayloadKind
import cz.kuclab.hertzchat.media.VoiceRecorder
import cz.kuclab.hertzchat.ui.chat.LogicalMessageBubble
import cz.kuclab.hertzchat.ui.chat.PhotoEditorDialog
import cz.kuclab.hertzchat.ui.chat.PhotoSource
import cz.kuclab.hertzchat.ui.common.rememberSharedAtomAngle
import cz.kuclab.hertzchat.ui.common.GlassMenu
import cz.kuclab.hertzchat.ui.common.GlassMenuItem
import cz.kuclab.hertzchat.ui.common.AttachmentMenu
import cz.kuclab.hertzchat.ui.common.ChatSearchBar
import cz.kuclab.hertzchat.ui.common.HoldToRecordButton
import cz.kuclab.hertzchat.ui.common.GlassAmbientBackground
import cz.kuclab.hertzchat.ui.common.GlassAvatar
import cz.kuclab.hertzchat.ui.common.GlassBar
import cz.kuclab.hertzchat.ui.common.GlassCheckbox
import cz.kuclab.hertzchat.ui.common.GlassCircleButton
import cz.kuclab.hertzchat.ui.common.GlassPillButton
import cz.kuclab.hertzchat.ui.common.GlassSnackbarHost
import cz.kuclab.hertzchat.ui.common.GlassSurface
import cz.kuclab.hertzchat.ui.common.GlassTextButton
import cz.kuclab.hertzchat.ui.common.HertzAlertDialog
import cz.kuclab.hertzchat.ui.common.HertzGlass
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
fun GroupChatScreen(
    groupId: String,
    onBack: () -> Unit,
    onLeft: () -> Unit,
    onOpenFile: (String) -> Unit,
    targetMessageId: String? = null,
    viewModel: GroupChatViewModel = hiltViewModel(),
) {
    val groupName by viewModel.groupName.collectAsState()
    val members by viewModel.members.collectAsState()
    val membersUi by viewModel.membersUi.collectAsState()
    val isOwner by viewModel.isOwner.collectAsState()
    val addableContacts by viewModel.addableContacts.collectAsState()
    val messages by viewModel.messages.collectAsState()
    val draft by viewModel.draft.collectAsState()
    val pending by viewModel.pending.collectAsState()
    val mentionQuery by viewModel.mentionQuery.collectAsState()
    var menuOpen by remember { mutableStateOf(false) }
    var membersDialogOpen by remember { mutableStateOf(false) }
    var addMembersOpen by remember { mutableStateOf(false) }
    var confirmLeave by remember { mutableStateOf(false) }
    var confirmDeleteGroup by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var matchIds by remember { mutableStateOf<List<String>>(emptyList()) }
    var matchPos by remember { mutableStateOf(0) }
    var attachMenuOpen by remember { mutableStateOf(false) }
    var mentionSheetHeightPx by remember { mutableIntStateOf(0) }
    var composerHeightPx by remember { mutableIntStateOf(0) }

    var isRecording by remember { mutableStateOf(false) }
    var recordStartedAt by remember { mutableLongStateOf(0L) }
    var recordElapsed by remember { mutableLongStateOf(0L) }
    var recordLevel by remember { mutableFloatStateOf(0f) }
    var pendingVoice by remember { mutableStateOf<Pair<File, Long>?>(null) }

    val context = LocalContext.current
    val density = LocalDensity.current
    val dialogListMaxHeight = (LocalConfiguration.current.screenHeightDp * 0.3f).dp
    val voiceRecorder = remember { VoiceRecorder(context) }
    DisposableEffect(viewModel, groupId) {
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

    val displayGroups = remember(messages) { groupLogicalMessages(messages).asReversed() }
    var handledTargetMessageId by remember { mutableStateOf<String?>(null) }
    val hasPending = remember(displayGroups) {
        displayGroups.any { group ->
            group.items.any {
                it.fromMe && (it.deliveryState == DeliveryState.PENDING || it.deliveryState == DeliveryState.SENDING)
            }
        }
    }
    val sharedPendingAngle = rememberSharedAtomAngle(hasPending)

    LaunchedEffect(targetMessageId, displayGroups) {
        val target = targetMessageId ?: return@LaunchedEffect
        if (handledTargetMessageId == target) return@LaunchedEffect
        val displayIndex = displayGroups.indexOfFirst { group -> group.items.any { it.messageId == target } }
        if (displayIndex != -1) {
            listState.scrollToItem(displayIndex)
            handledTargetMessageId = target
        }
    }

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
    LaunchedEffect(messages.size) {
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
        if (!granted) scope.launch { snackbar.showSnackbar(context.getString(R.string.group_mic_permission)) }
    }

    val nicknamesById = remember(members) { members.associate { it.contactId to it.nickname } }
    val avatarsById = remember(membersUi) { membersUi.associate { it.contactId to it.avatarPath } }


    Scaffold { padding ->
        val threadMedia = remember(messages) {
            messages.filter { it.type == MessageType.IMAGE || it.type == MessageType.VIDEO }
        }
        val mentionsVisible = mentionQuery != null && !isRecording && pendingVoice == null
        val mentionSheetHeight = with(density) { mentionSheetHeightPx.toDp() }
        val composerBottomPadding = if (composerHeightPx > 0) {
            with(density) { composerHeightPx.toDp() } + HertzDimensions.GridMedium
        } else {
            HertzDimensions.ComposerFallbackHeight +
                (if (pending.isEmpty()) HertzDimensions.NoSpace else HertzDimensions.ComposerAttachmentsFallback)
        }
        val islandBottomPad = composerBottomPadding +
            (if (mentionsVisible) mentionSheetHeight else HertzDimensions.NoSpace)
        // One IME owner for the whole thread: list and floating composer are
        // siblings inside this box, so neither stacks a second keyboard inset.
        Box(modifier = Modifier.fillMaxSize().padding(padding).imePadding()) {
            // Flat backdrop plus the thread; the floating bars above blur this
            // content behind themselves, so it scrolls underneath the frost.
            Box(modifier = Modifier.fillMaxSize().haze(hazeState, HertzGlass.hazeStyle())) {
                GlassAmbientBackground()
                LazyColumn(
                    state = listState,
                    reverseLayout = true,
                    // Same as 1:1: the root Box owns the single IME inset for
                    // this list and its sibling composer.
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = HertzDimensions.ScreenPadding,
                        end = HertzDimensions.ScreenPadding,
                        top = HertzDimensions.BarContentTop,
                        bottom = islandBottomPad,
                    ),
                    verticalArrangement = Arrangement.spacedBy(HertzDimensions.Grid),
                ) {
                items(displayGroups, key = { it.key }) { group ->
                    MessageEntrance(isNew = group.newest.timestamp > openedAt) {
                        val senderId = group.first.senderContactId
                        LogicalMessageBubble(
                            group = group,
                            showSender = true,
                            senderNickname = senderId?.let { nicknamesById[it] },
                            senderAvatarPath = senderId?.let { avatarsById[it] },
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
                FloatingGroupBar(
                    groupName = groupName,
                    memberCount = members.size + 1,
                    onBack = onBack,
                    onMembers = { membersDialogOpen = true },
                    overflowOpen = menuOpen,
                    onOverflowChange = { menuOpen = it },
                    onSearch = { searchOpen = true },
                    onClear = { confirmClear = true },
                    onLeave = { confirmLeave = true },
                    isOwner = isOwner,
                    onDeleteGroup = { confirmDeleteGroup = true },
                    modifier = Modifier.align(Alignment.TopCenter),
                    hazeState = hazeState,
                )
            }
            // The composer floats over the thread like the top bar does - same
            // frosted island, messages scroll behind it.
            Column(modifier = Modifier.align(Alignment.BottomCenter)) {
                if (mentionQuery != null && !isRecording && pendingVoice == null) {
                    val suggestions = viewModel.mentionSuggestions()
                    if (suggestions.isNotEmpty()) {
                        GlassSurface(
                            shape = HertzShapes.Card,
                            shadowElevation = HertzDimensions.FloatingElevation,
                            hazeState = hazeState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = HertzDimensions.GridLarge)
                                .padding(bottom = HertzDimensions.GridMedium)
                                .onSizeChanged { mentionSheetHeightPx = it.height },
                        ) {
                            Column(modifier = Modifier.padding(vertical = HertzDimensions.Grid)) {
                                suggestions.forEach { suggestion ->
                                    GlassSurface(
                                        shape = HertzShapes.Small,
                                        fill = Color.Transparent,
                                        shadowElevation = HertzDimensions.NoElevation,
                                        onClick = { viewModel.selectMention(suggestion) },
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text(
                                            "@" + suggestion.label,
                                            color = HertzGlass.contentOnGlass(),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = HertzDimensions.GridXLarge, vertical = HertzDimensions.GridLarge),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                ThreadInputBar(
                    draft = draft,
                    onDraftChange = viewModel::onDraftChange,
                    placeholder = stringResource(R.string.group_message_placeholder),
                    leading = {
                        Box {
                            GlassCircleButton(
                                icon = HertzIcons.Attach,
                                contentDescription = stringResource(R.string.group_attach),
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
                                    scope.launch { snackbar.showSnackbar(context.getString(R.string.group_recording_failed)) }
                                }
                                started
                            },
                            onPressEnd = { endRecording() },
                        )
                    },
                    hazeState = hazeState,
                    modifier = Modifier.onSizeChanged { composerHeightPx = it.height },
                    scrollDownVisible = showScrollDown && !searchOpen && pending.isEmpty(),
                    onScrollDown = { scope.launch { listState.scrollToItem(0) } },
                )
            }
            GlassSnackbarHost(
                hostState = snackbar,
                hazeState = hazeState,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = HertzDimensions.BarContentTop),
            )
        }
    }

    if (membersDialogOpen) {
        HertzAlertDialog(
            onDismissRequest = { membersDialogOpen = false },
            title = { Text(stringResource(R.string.group_members_title)) },
            text = {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = dialogListMaxHeight),
                ) {
                    items(membersUi, key = { it.contactId }) { member ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = HertzDimensions.GridMedium),
                        ) {
                            GlassAvatar(
                                nickname = member.nickname,
                                avatarPath = member.avatarPath,
                                size = HertzDimensions.AvatarSizeSmall,
                            )
                            Text(
                                if (member.isSelf) stringResource(R.string.group_self) else member.nickname,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(start = HertzDimensions.GridMedium).weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (isOwner && !member.isSelf) {
                                GlassCircleButton(
                                    icon = Icons.Filled.PersonRemove,
                                    contentDescription = stringResource(R.string.group_remove_member_format, member.nickname),
                                    onClick = { viewModel.removeMember(member.contactId) },
                                    danger = true,
                                    visualSize = HertzDimensions.ControlVisualSize,
                                    iconSize = HertzDimensions.ControlIconSize,
                                )
                            }
                        }
                    }
                }
            },
            dismissButton = {
                if (isOwner) {
                    GlassPillButton(
                        text = stringResource(R.string.group_add_member),
                        onClick = { addMembersOpen = true },
                        filled = false,
                        icon = Icons.Filled.PersonAdd,
                    )
                }
            },
            confirmButton = { GlassTextButton(text = stringResource(R.string.common_close), onClick = { membersDialogOpen = false }) },
        )
    }

    if (addMembersOpen) {
        var selected by remember { mutableStateOf(setOf<String>()) }
        HertzAlertDialog(
            onDismissRequest = { addMembersOpen = false },
            title = { Text(stringResource(R.string.group_add_member)) },
            text = {
                if (addableContacts.isEmpty()) {
                    Text(stringResource(R.string.group_all_contacts_in), color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Column {
                        Text(
                            stringResource(R.string.group_mutual_contacts_only),
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(bottom = HertzDimensions.Grid),
                        )
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = dialogListMaxHeight),
                        ) {
                            items(addableContacts, key = { it.contactId }) { contact ->
                                GlassSurface(
                                    shape = HertzShapes.Small,
                                    fill = Color.Transparent,
                                    showEdge = false,
                                    shadowElevation = HertzDimensions.NoElevation,
                                    onClick = {
                                        selected = if (contact.contactId in selected) selected - contact.contactId else selected + contact.contactId
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = HertzDimensions.Grid),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        GlassCheckbox(
                                            checked = contact.contactId in selected,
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
                    text = stringResource(R.string.common_add),
                    enabled = selected.isNotEmpty(),
                    onClick = { viewModel.addMembers(selected.toList()); addMembersOpen = false },
                )
            },
            dismissButton = { GlassTextButton(text = stringResource(R.string.common_cancel), onClick = { addMembersOpen = false }) },
        )
    }

    editingImageUri?.let { uri ->
        PhotoEditorDialog(
            source = PhotoSource.UriSource(uri),
            jpegQuality = 85,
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
            title = { Text(stringResource(R.string.group_clear_title)) },
            text = { Text(stringResource(R.string.group_clear_text)) },
            confirmButton = {
                GlassTextButton(text = stringResource(R.string.common_clear), onClick = { confirmClear = false; viewModel.clearChat() })
            },
            dismissButton = { GlassTextButton(text = stringResource(R.string.common_cancel), onClick = { confirmClear = false }) },
        )
    }

    if (confirmLeave) {
        HertzAlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text(stringResource(R.string.group_leave_title)) },
            text = { Text(stringResource(R.string.group_leave_text)) },
            confirmButton = {
                GlassTextButton(text = stringResource(R.string.common_leave), onClick = { confirmLeave = false; viewModel.leaveGroup(); onLeft() })
            },
            dismissButton = { GlassTextButton(text = stringResource(R.string.common_cancel), onClick = { confirmLeave = false }) },
        )
    }

    if (confirmDeleteGroup) {
        HertzAlertDialog(
            onDismissRequest = { confirmDeleteGroup = false },
            title = { Text(stringResource(R.string.group_delete_title)) },
            text = { Text(stringResource(R.string.group_delete_text)) },
            confirmButton = {
                GlassTextButton(
                    text = stringResource(R.string.common_delete),
                    destructive = true,
                    onClick = { confirmDeleteGroup = false; viewModel.deleteGroup(); onLeft() },
                )
            },
            dismissButton = { GlassTextButton(text = stringResource(R.string.common_cancel), onClick = { confirmDeleteGroup = false }) },
        )
    }
}

@Composable
private fun FloatingGroupBar(
    groupName: String,
    memberCount: Int,
    onBack: () -> Unit,
    onMembers: () -> Unit,
    overflowOpen: Boolean,
    onOverflowChange: (Boolean) -> Unit,
    onSearch: () -> Unit,
    onClear: () -> Unit,
    onLeave: () -> Unit,
    isOwner: Boolean,
    onDeleteGroup: () -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState,
) {
    val nameFallback = stringResource(R.string.group_name_fallback)
    GlassBar(
        title = groupName.ifBlank { nameFallback },
        hazeState = hazeState,
        modifier = modifier,
        onBack = onBack,
        onTitleClick = onMembers,
        titleContent = {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth()
                    .padding(horizontal = HertzDimensions.GridXLarge),
            ) {
                Text(
                    groupName.ifBlank { nameFallback },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = HertzGlass.contentOnGlass(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    pluralStringResource(R.plurals.group_member_count, memberCount, memberCount),
                    style = MaterialTheme.typography.labelSmall,
                    color = HertzGlass.contentOnGlass().copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        actions = {
            Box {
                GlassCircleButton(
                    icon = HertzIcons.MoreVert,
                    contentDescription = stringResource(R.string.group_options),
                    onClick = { onOverflowChange(true) },
                    hazeState = hazeState,
                )
                GlassMenu(expanded = overflowOpen, onDismissRequest = { onOverflowChange(false) }) {
                    GlassMenuItem(
                        text = stringResource(R.string.group_members_title),
                        onClick = { onOverflowChange(false); onMembers() },
                    )
                    GlassMenuItem(
                        text = stringResource(R.string.group_menu_search),
                        onClick = { onOverflowChange(false); onSearch() },
                    )
                    GlassMenuItem(
                        text = stringResource(R.string.group_menu_clear),
                        destructive = true,
                        onClick = { onOverflowChange(false); onClear() },
                    )
                    GlassMenuItem(
                        text = stringResource(R.string.group_menu_leave),
                        destructive = true,
                        onClick = { onOverflowChange(false); onLeave() },
                    )
                    if (isOwner) {
                        GlassMenuItem(
                            text = stringResource(R.string.group_menu_delete),
                            destructive = true,
                            onClick = { onOverflowChange(false); onDeleteGroup() },
                        )
                    }
                }
            }
        },
    )
}
