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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PersonRemove
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import cz.kuclab.hertzchat.data.db.DeliveryState
import cz.kuclab.hertzchat.data.db.MessageEntity
import cz.kuclab.hertzchat.data.db.groupLogicalMessages
import cz.kuclab.hertzchat.data.db.MessageType
import cz.kuclab.hertzchat.data.model.PayloadKind
import cz.kuclab.hertzchat.media.VoiceRecorder
import cz.kuclab.hertzchat.ui.chat.LogicalMessageBubble
import cz.kuclab.hertzchat.ui.chat.PhotoEditorDialog
import cz.kuclab.hertzchat.ui.chat.PhotoSource
import cz.kuclab.hertzchat.ui.common.GlassMenu
import cz.kuclab.hertzchat.ui.common.GlassMenuItem
import cz.kuclab.hertzchat.ui.common.AttachmentMenu
import cz.kuclab.hertzchat.ui.common.ChatSearchBar
import cz.kuclab.hertzchat.ui.common.HoldToRecordButton
import cz.kuclab.hertzchat.ui.common.GlassAmbientBackground
import cz.kuclab.hertzchat.ui.common.GlassAvatar
import cz.kuclab.hertzchat.ui.common.GlassCircleButton
import cz.kuclab.hertzchat.ui.common.GlassPillButton
import cz.kuclab.hertzchat.ui.common.GlassSnackbarHost
import cz.kuclab.hertzchat.ui.common.GlassSurface
import cz.kuclab.hertzchat.ui.common.GlassTextButton
import cz.kuclab.hertzchat.ui.common.HertzAlertDialog
import cz.kuclab.hertzchat.ui.common.HertzGlass
import cz.kuclab.hertzchat.ui.common.MessageEntrance
import cz.kuclab.hertzchat.ui.common.ThreadInputBar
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
fun GroupChatScreen(groupId: String, onBack: () -> Unit, onLeft: () -> Unit, onOpenFile: (String) -> Unit, viewModel: GroupChatViewModel = hiltViewModel()) {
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
    val voiceRecorder = remember { VoiceRecorder(context) }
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
    val animatedPendingKey = remember(displayGroups) {
        displayGroups.firstOrNull { group ->
            group.items.any {
                it.fromMe && (it.deliveryState == DeliveryState.PENDING || it.deliveryState == DeliveryState.SENDING)
            }
        }?.key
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
        if (!granted) scope.launch { snackbar.showSnackbar("Hlasové zprávy potřebují oprávnění k mikrofonu.") }
    }

    val nicknamesById = remember(members) { members.associate { it.contactId to it.nickname } }
    val avatarsById = remember(membersUi) { membersUi.associate { it.contactId to it.avatarPath } }


    Scaffold(
        snackbarHost = { GlassSnackbarHost(snackbar) },
    ) { padding ->
        val threadMedia = remember(messages) {
            messages.filter { it.type == MessageType.IMAGE || it.type == MessageType.VIDEO }
        }
        val mentionsVisible = mentionQuery != null && !isRecording && pendingVoice == null
        val mentionSheetHeight = with(density) { mentionSheetHeightPx.toDp() }
        val composerBottomPadding = if (composerHeightPx > 0) {
            with(density) { composerHeightPx.toDp() } + 8.dp
        } else {
            72.dp + (if (pending.isEmpty()) 0.dp else 84.dp)
        }
        val islandBottomPad = composerBottomPadding +
            (if (mentionsVisible) mentionSheetHeight else 0.dp)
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
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 92.dp, bottom = islandBottomPad),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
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
                            animatePending = group.key == animatedPendingKey,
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
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 4.dp),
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
                            shadowElevation = 8.dp,
                            hazeState = hazeState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp)
                                .padding(bottom = 8.dp)
                                .onSizeChanged { mentionSheetHeightPx = it.height },
                        ) {
                            Column(modifier = Modifier.padding(vertical = 4.dp)) {
                                suggestions.forEach { suggestion ->
                                    GlassSurface(
                                        shape = HertzShapes.Small,
                                        fill = Color.Transparent,
                                        shadowElevation = 0.dp,
                                        onClick = { viewModel.selectMention(suggestion) },
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text(
                                            "@" + suggestion.label,
                                            color = HertzGlass.contentOnGlass(),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 12.dp),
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
                    placeholder = "Zpráva, nebo @jméno",
                    leading = {
                        Box {
                            GlassCircleButton(
                                icon = HertzIcons.Attach,
                                contentDescription = "Přiložit",
                                onClick = { attachMenuOpen = true },
                                size = 48.dp,
                            )
                            AttachmentMenu(
                                expanded = attachMenuOpen,
                                onDismissRequest = { attachMenuOpen = false },
                                onPickImage = { pickImage.launch("image/*") },
                                onPickVideo = { pickVideo.launch("video/*") },
                                onPickFile = { pickFile.launch("*/*") },
                                onTakePhoto = {
                                    val uri = cz.kuclab.hertzchat.media.newCameraPhotoUri(context)
                                    cameraOutputUri = uri
                                    takePhoto.launch(uri)
                                },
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
                                    scope.launch { snackbar.showSnackbar("Nahrávání se nezdařilo.") }
                                }
                                started
                            },
                            onPressEnd = { endRecording() },
                        )
                    },
                    hazeState = hazeState,
                    modifier = Modifier.onSizeChanged { composerHeightPx = it.height },
                    scrollDownVisible = showScrollDown && !searchOpen && pending.isEmpty(),
                    onScrollDown = { scope.launch { listState.animateScrollToItem(0) } },
                )
            }
        }
    }

    if (membersDialogOpen) {
        HertzAlertDialog(
            onDismissRequest = { membersDialogOpen = false },
            title = { Text("Členové skupiny") },
            text = {
                Column {
                    membersUi.forEach { member ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                            GlassAvatar(
                                nickname = member.nickname,
                                avatarPath = member.avatarPath,
                                size = 36.dp,
                            )
                            Text(
                                if (member.isSelf) "Já" else member.nickname,
                                modifier = Modifier.padding(start = 10.dp).weight(1f),
                            )
                            if (isOwner && !member.isSelf) {
                                GlassCircleButton(
                                    icon = Icons.Filled.PersonRemove,
                                    contentDescription = "Odebrat ${member.nickname}",
                                    onClick = { viewModel.removeMember(member.contactId) },
                                    danger = true,
                                )
                            }
                        }
                    }
                    if (isOwner) {
                        GlassPillButton(
                            text = "Přidat člena",
                            onClick = { addMembersOpen = true },
                            filled = false,
                            icon = Icons.Filled.PersonAdd,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            },
            confirmButton = { GlassTextButton(text = "Zavřít", onClick = { membersDialogOpen = false }) },
        )
    }

    if (addMembersOpen) {
        var selected by remember { mutableStateOf(setOf<String>()) }
        HertzAlertDialog(
            onDismissRequest = { addMembersOpen = false },
            title = { Text("Přidat člena") },
            text = {
                if (addableContacts.isEmpty()) {
                    Text("Všechny tvoje kontakty jsou už ve skupině.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Column {
                        Text(
                            "Přidat lze jen vzájemné kontakty",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(bottom = 4.dp),
                        )
                        addableContacts.forEach { contact ->
                            GlassSurface(
                                shape = HertzShapes.Small,
                                fill = Color.Transparent,
                                shadowElevation = 0.dp,
                                onClick = {
                                    selected = if (contact.contactId in selected) selected - contact.contactId else selected + contact.contactId
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Checkbox(checked = contact.contactId in selected, onCheckedChange = null)
                                    Text(contact.nickname, modifier = Modifier.padding(start = 4.dp))
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                GlassTextButton(
                    text = "Přidat",
                    enabled = selected.isNotEmpty(),
                    onClick = { viewModel.addMembers(selected.toList()); addMembersOpen = false },
                )
            },
            dismissButton = { GlassTextButton(text = "Zrušit", onClick = { addMembersOpen = false }) },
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
            title = { Text("Vyčistit konverzaci?") },
            text = { Text("Smaže se celá historie zpráv v této skupině na tomto zařízení. Členství ve skupině zůstane.") },
            confirmButton = {
                GlassTextButton(text = "Vyčistit", onClick = { confirmClear = false; viewModel.clearChat() })
            },
            dismissButton = { GlassTextButton(text = "Zrušit", onClick = { confirmClear = false }) },
        )
    }

    if (confirmLeave) {
        HertzAlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text("Opustit skupinu?") },
            text = { Text("Místní historie zpráv této skupiny se smaže. Ostatní členové o tom nebudou automaticky informováni.") },
            confirmButton = {
                GlassTextButton(text = "Opustit", onClick = { confirmLeave = false; viewModel.leaveGroup(); onLeft() })
            },
            dismissButton = { GlassTextButton(text = "Zrušit", onClick = { confirmLeave = false }) },
        )
    }

    if (confirmDeleteGroup) {
        HertzAlertDialog(
            onDismissRequest = { confirmDeleteGroup = false },
            title = { Text("Smazat skupinu?") },
            text = { Text("Skupina se smaže tobě i všem členům včetně jejich historie. Členové, kteří jsou zrovna offline, o ni přijdou, jakmile se připojí. Tohle nejde vzít zpět.") },
            confirmButton = {
                GlassTextButton(
                    text = "Smazat",
                    destructive = true,
                    onClick = { confirmDeleteGroup = false; viewModel.deleteGroup(); onLeft() },
                )
            },
            dismissButton = { GlassTextButton(text = "Zrušit", onClick = { confirmDeleteGroup = false }) },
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
    // No statusBarsPadding: the Scaffold content padding already offsets for the
    // status bar, and adding it again is what used to push the bar too low.
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(top = 4.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlassCircleButton(
            icon = HertzIcons.Back,
            contentDescription = "Zpět",
            onClick = onBack,
            hazeState = hazeState,
        )
        GlassSurface(
            shape = HertzShapes.Pill,
            onClick = onMembers,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
            hazeState = hazeState,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        groupName.ifBlank { "Skupina" },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = HertzGlass.contentOnGlass(),
                        maxLines = 1,
                    )
                    Text(
                        "$memberCount členů",
                        style = MaterialTheme.typography.labelSmall,
                        color = HertzGlass.contentOnGlass().copy(alpha = 0.7f),
                    )
                }
            }
        }
        Box {
            GlassCircleButton(
                icon = HertzIcons.MoreVert,
                contentDescription = "Možnosti",
                onClick = { onOverflowChange(true) },
                hazeState = hazeState,
            )
            GlassMenu(expanded = overflowOpen, onDismissRequest = { onOverflowChange(false) }) {
                GlassMenuItem(
                    text = "Členové skupiny",
                    onClick = { onOverflowChange(false); onMembers() },
                )
                GlassMenuItem(
                    text = "Hledat v konverzaci",
                    onClick = { onOverflowChange(false); onSearch() },
                )
                GlassMenuItem(
                    text = "Vyčistit konverzaci",
                    destructive = true,
                    onClick = { onOverflowChange(false); onClear() },
                )
                GlassMenuItem(
                    text = "Opustit skupinu",
                    destructive = true,
                    onClick = { onOverflowChange(false); onLeave() },
                )
                if (isOwner) {
                    GlassMenuItem(
                        text = "Smazat skupinu",
                        destructive = true,
                        onClick = { onOverflowChange(false); onDeleteGroup() },
                    )
                }
            }
        }
    }
}
