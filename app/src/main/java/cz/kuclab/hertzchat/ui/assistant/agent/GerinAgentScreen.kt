package cz.kuclab.hertzchat.ui.assistant.agent

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.hilt.navigation.compose.hiltViewModel
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.data.agent.GerinAgentState
import cz.kuclab.hertzchat.data.agent.GerinAgentStatus
import cz.kuclab.hertzchat.data.model.PayloadKind
import cz.kuclab.hertzchat.network.agent.AgentAttachment
import cz.kuclab.hertzchat.network.agent.AgentMessage
import cz.kuclab.hertzchat.network.agent.AgentOutgoingAttachment
import cz.kuclab.hertzchat.network.agent.AgentProgress
import cz.kuclab.hertzchat.ui.assistant.GERIN_FILES_URL
import cz.kuclab.hertzchat.ui.assistant.GERIN_GALLERY_URL
import cz.kuclab.hertzchat.ui.assistant.GERIN_SPACES_URL
import cz.kuclab.hertzchat.ui.assistant.GERIN_URL
import cz.kuclab.hertzchat.ui.chat.LogicalMessageBubble
import cz.kuclab.hertzchat.ui.common.AtomSpinner
import cz.kuclab.hertzchat.ui.common.AppCard
import cz.kuclab.hertzchat.ui.common.GerinContactAvatar
import cz.kuclab.hertzchat.ui.common.GlassAmbientBackground
import cz.kuclab.hertzchat.ui.common.GlassBar
import cz.kuclab.hertzchat.ui.common.GlassCircleButton
import cz.kuclab.hertzchat.ui.common.GlassMenu
import cz.kuclab.hertzchat.ui.common.GlassMenuItem
import cz.kuclab.hertzchat.ui.common.GlassMenuPlacement
import cz.kuclab.hertzchat.ui.common.GlassMenuHorizontal
import cz.kuclab.hertzchat.ui.common.GlassMenuVertical
import cz.kuclab.hertzchat.ui.common.GlassPillButton
import cz.kuclab.hertzchat.ui.common.GlassSnackbarHost
import cz.kuclab.hertzchat.ui.common.GlassSurface
import cz.kuclab.hertzchat.ui.common.GlassSwitch
import cz.kuclab.hertzchat.ui.common.GlassTextButton
import cz.kuclab.hertzchat.ui.common.HertzAlertDialog
import cz.kuclab.hertzchat.ui.common.HertzGlass
import cz.kuclab.hertzchat.ui.common.PendingAttachment
import cz.kuclab.hertzchat.ui.common.ThreadInputBar
import cz.kuclab.hertzchat.ui.common.rememberSharedAtomAngle
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzIcons
import cz.kuclab.hertzchat.ui.theme.HertzShapes
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.haze
import java.io.File

@Composable
fun GerinAgentScreen(
    onBack: () -> Unit,
    onOpenWeb: (String) -> Unit,
    oauthCallback: Uri? = null,
    onOAuthCallbackHandled: () -> Unit = {},
    viewModel: GerinAgentViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current
    val state by viewModel.state.collectAsState()
    val messages by viewModel.messages.collectAsState()
    val draft by viewModel.draft.collectAsState()
    val pending by viewModel.pending.collectAsState()
    val authorizationUrl by viewModel.authorizationUrl.collectAsState()
    val rows = remember(messages) { gerinAgentMessageRows(messages) }
    val snackbar = remember { SnackbarHostState() }
    val hazeState = remember { HazeState() }
    val sharedPendingAngle = rememberSharedAtomAngle(
        enabled = state.busy || state.progress?.phase in setOf("thinking", "using_tools", "waiting_for_user"),
    )
    var chromeHeightPx by remember { mutableIntStateOf(0) }
    var composerHeightPx by remember { mutableIntStateOf(0) }
    var menuOpen by remember { mutableStateOf(false) }
    var attachMenuOpen by remember { mutableStateOf(false) }
    var confirmRevoke by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmResync by remember { mutableStateOf(false) }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        viewModel.stageAttachments(uris)
    }

    BackHandler(onBack = onBack)
    LaunchedEffect(oauthCallback) {
        if (oauthCallback != null) {
            viewModel.handleCallback(oauthCallback)
            onOAuthCallbackHandled()
        }
    }
    LaunchedEffect(authorizationUrl) {
        val url = authorizationUrl ?: return@LaunchedEffect
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (error: Throwable) {
            snackbar.showSnackbar(context.getString(R.string.gerin_agent_notice_pairing_failed))
            viewModel.cancelPairing()
        }
        viewModel.authorizationLaunched()
    }
    LaunchedEffect(viewModel) {
        viewModel.noticeCodes.collect { code ->
            snackbar.showSnackbar(agentNoticeText(context, code))
        }
    }
    LaunchedEffect(viewModel) {
        viewModel.downloads.collect { download ->
            if (!download.openWhenReady) return@collect
            try {
                val uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    download.file,
                )
                val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                    setDataAndType(uri, download.mimeType)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(intent, download.fileName))
            } catch (error: Throwable) {
                snackbar.showSnackbar(context.getString(R.string.gerin_agent_download_failed))
            }
        }
    }
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewModel.startForeground()
                Lifecycle.Event.ON_PAUSE -> viewModel.stopForeground()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.stopForeground()
        }
    }

    val topSpace = if (chromeHeightPx == 0) {
        HertzDimensions.BarContentTop
    } else {
        with(density) { chromeHeightPx.toDp() } + HertzDimensions.GridMedium
    }
    val composerSpace = if (composerHeightPx == 0) {
        HertzDimensions.ComposerFallbackHeight
    } else {
        with(density) { composerHeightPx.toDp() }
    } + HertzDimensions.SectionSpace
    val composerVisible = state.hasLink && state.status != GerinAgentStatus.REVOKED &&
        state.status != GerinAgentStatus.CURSOR_EXPIRED && state.status != GerinAgentStatus.PAIRING &&
        state.status != GerinAgentStatus.NOT_PAIRED

    Scaffold { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding).imePadding()) {
            Box(modifier = Modifier.fillMaxSize().haze(hazeState, HertzGlass.hazeStyle())) {
                GlassAmbientBackground()
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = HertzDimensions.ScreenPadding,
                        end = HertzDimensions.ScreenPadding,
                        top = topSpace,
                        bottom = if (composerVisible) composerSpace else HertzDimensions.SectionSpace,
                    ),
                    verticalArrangement = Arrangement.spacedBy(HertzDimensions.ItemSpacing),
                ) {
                    item(key = "agent-disclosure") {
                        AgentDisclosureCard(
                            state = state,
                            sharedPendingAngle = sharedPendingAngle,
                            onConnect = viewModel::beginPairing,
                            onCancelPairing = viewModel::cancelPairing,
                            onRetry = viewModel::retrySync,
                            onResync = { confirmResync = true },
                            onRevoke = { confirmRevoke = true },
                            onDeleteHistory = { confirmDelete = true },
                            onNotifyChange = viewModel::setNotifyEnabled,
                        )
                    }
                    if (state.status == GerinAgentStatus.CURSOR_EXPIRED) {
                        item(key = "agent-cursor-expired") {
                            AgentCursorExpiredCard(
                                state = state,
                                onResync = { confirmResync = true },
                                onRepair = viewModel::beginPairing,
                            )
                        }
                    }
                    if (state.hasLink && rows.isEmpty() && state.status != GerinAgentStatus.PAIRING) {
                        item(key = "agent-empty") {
                            Text(
                                stringResource(R.string.gerin_agent_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(HertzDimensions.GridXLarge),
                            )
                        }
                    }
                    items(rows, key = { row -> "${row.message.linkId}:${row.message.messageId}" }) { row ->
                        AgentMessageRow(
                            row = row,
                            sharedPendingAngle = sharedPendingAngle,
                            onAttachment = { message, attachment, open ->
                                viewModel.download(message, attachment, open)
                            },
                            onRetryOutbox = viewModel::retryOutbox,
                        )
                    }
                }
            }

            GlassBar(
                title = "Gerin",
                hazeState = hazeState,
                onBack = onBack,
                modifier = Modifier.align(Alignment.TopCenter).onSizeChanged { chromeHeightPx = it.height },
                actions = {
                    Box {
                        GlassCircleButton(
                            icon = HertzIcons.MoreVert,
                            contentDescription = stringResource(R.string.gerin_menu_content_desc),
                            onClick = { menuOpen = true },
                            hazeState = hazeState,
                        )
                        GlassMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            GlassMenuItem(
                                text = stringResource(R.string.gerin_agent_spaces),
                                onClick = { menuOpen = false; onOpenWeb(GERIN_SPACES_URL) },
                            )
                            GlassMenuItem(
                                text = stringResource(R.string.gerin_agent_gallery),
                                onClick = { menuOpen = false; onOpenWeb(GERIN_GALLERY_URL) },
                            )
                            GlassMenuItem(
                                text = stringResource(R.string.gerin_agent_files),
                                onClick = { menuOpen = false; onOpenWeb(GERIN_FILES_URL) },
                            )
                            GlassMenuItem(
                                text = stringResource(R.string.gerin_agent_open_web),
                                onClick = { menuOpen = false; onOpenWeb(GERIN_URL) },
                            )
                            if (state.hasLink && state.status != GerinAgentStatus.REVOKED) {
                                GlassMenuItem(
                                    text = stringResource(R.string.gerin_agent_revoke),
                                    destructive = true,
                                    onClick = { menuOpen = false; confirmRevoke = true },
                                )
                            }
                        }
                    }
                },
            )

            if (composerVisible) {
                AgentComposer(
                    draft = draft,
                    pending = pending,
                    state = state,
                    hazeState = hazeState,
                    attachMenuOpen = attachMenuOpen,
                    onAttachMenuChange = { attachMenuOpen = it },
                    onDraftChange = viewModel::onDraftChange,
                    onRemoveAttachment = { attachment ->
                        pending.firstOrNull { it.path == attachment.file.absolutePath }?.let(viewModel::removePending)
                    },
                    onPickFiles = { mimeTypes -> filePicker.launch(mimeTypes) },
                    onSend = viewModel::send,
                    modifier = Modifier.align(Alignment.BottomCenter).onSizeChanged { composerHeightPx = it.height },
                )
            }
            GlassSnackbarHost(
                hostState = snackbar,
                hazeState = hazeState,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = topSpace),
            )
        }
    }

    if (confirmRevoke) {
        HertzAlertDialog(
            onDismissRequest = { confirmRevoke = false },
            title = { Text(stringResource(R.string.gerin_agent_revoke_confirm_title)) },
            text = { Text(stringResource(R.string.gerin_agent_revoke_confirm_body)) },
            dismissButton = {
                GlassTextButton(stringResource(R.string.common_cancel), onClick = { confirmRevoke = false })
            },
            confirmButton = {
                GlassPillButton(
                    stringResource(R.string.gerin_agent_revoke),
                    onClick = { confirmRevoke = false; viewModel.revoke() },
                    destructive = true,
                )
            },
        )
    }
    if (confirmDelete) {
        HertzAlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.gerin_agent_delete_confirm_title)) },
            text = { Text(stringResource(R.string.gerin_agent_delete_confirm_body)) },
            dismissButton = {
                GlassTextButton(stringResource(R.string.common_cancel), onClick = { confirmDelete = false })
            },
            confirmButton = {
                GlassPillButton(
                    stringResource(R.string.common_delete),
                    onClick = { confirmDelete = false; viewModel.deleteLocalHistory() },
                    destructive = true,
                )
            },
        )
    }
    if (confirmResync) {
        HertzAlertDialog(
            onDismissRequest = { confirmResync = false },
            title = { Text(stringResource(R.string.gerin_agent_resync_confirm_title)) },
            text = { Text(stringResource(R.string.gerin_agent_resync_confirm_body)) },
            dismissButton = {
                GlassTextButton(stringResource(R.string.common_cancel), onClick = { confirmResync = false })
            },
            confirmButton = {
                GlassPillButton(
                    stringResource(R.string.gerin_agent_resync),
                    onClick = { confirmResync = false; viewModel.resyncConfirmed() },
                )
            },
        )
    }
}

@Composable
private fun AgentDisclosureCard(
    state: GerinAgentState,
    sharedPendingAngle: Float,
    onConnect: () -> Unit,
    onCancelPairing: () -> Unit,
    onRetry: () -> Unit,
    onResync: () -> Unit,
    onRevoke: () -> Unit,
    onDeleteHistory: () -> Unit,
    onNotifyChange: (Boolean) -> Unit,
) {
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(HertzDimensions.CardPadding)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GerinContactAvatar(size = HertzDimensions.AvatarSize, contentDescription = "Gerin")
                Column(modifier = Modifier.padding(start = HertzDimensions.GridLarge).weight(1f)) {
                    Text(
                        stringResource(R.string.gerin_agent_cloud_badge),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = HertzGlass.accentText(),
                    )
                    Text(
                        agentStatusText(state.status),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (state.busy || state.progress?.phase in setOf("thinking", "using_tools", "waiting_for_user")) {
                    AtomSpinner(
                        color = HertzGlass.accentText(),
                        angleOverride = sharedPendingAngle,
                        animated = false,
                        size = HertzDimensions.IconSizeMedium,
                    )
                }
            }
            Text(
                stringResource(R.string.gerin_agent_cloud_disclosure),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = HertzDimensions.GridLarge),
            )
            if (!state.accountLabel.isNullOrBlank()) {
                Text(
                    stringResource(R.string.gerin_agent_account, state.accountLabel),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = HertzDimensions.GridMedium),
                )
            }
            if (state.progress != null && state.progress.phase != "done") {
                Text(
                    agentProgressText(state.progress),
                    style = MaterialTheme.typography.bodyMedium,
                    color = HertzGlass.contentOnGlass(),
                    modifier = Modifier.padding(top = HertzDimensions.GridMedium),
                )
            }
            if (state.hasLink) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridLarge),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.gerin_agent_notify_title),
                            style = MaterialTheme.typography.labelLarge,
                        )
                        Text(
                            stringResource(R.string.gerin_agent_notify_subtitle),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    GlassSwitch(
                        checked = state.notifyEnabled,
                        onCheckedChange = onNotifyChange,
                        contentDescription = stringResource(R.string.gerin_agent_notify_title),
                        enabled = state.status == GerinAgentStatus.CONNECTED || state.status == GerinAgentStatus.OFFLINE,
                    )
                }
            }
            AgentStateActions(
                state = state,
                onConnect = onConnect,
                onCancelPairing = onCancelPairing,
                onRetry = onRetry,
                onResync = onResync,
                onRevoke = onRevoke,
                onDeleteHistory = onDeleteHistory,
            )
        }
    }
}

@Composable
private fun AgentStateActions(
    state: GerinAgentState,
    onConnect: () -> Unit,
    onCancelPairing: () -> Unit,
    onRetry: () -> Unit,
    onResync: () -> Unit,
    onRevoke: () -> Unit,
    onDeleteHistory: () -> Unit,
) {
    when (state.status) {
        GerinAgentStatus.NOT_PAIRED -> {
            Text(
                stringResource(
                    if (state.hasLink) R.string.gerin_agent_local_history_note else R.string.gerin_agent_not_paired_body,
                ),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = HertzDimensions.GridLarge),
            )
            GlassPillButton(
                text = stringResource(
                    if (state.hasLink) R.string.gerin_agent_repair else R.string.gerin_agent_connect,
                ),
                onClick = onConnect,
                modifier = Modifier.padding(top = HertzDimensions.GridLarge),
            )
        }
        GerinAgentStatus.PAIRING -> {
            Text(
                stringResource(R.string.gerin_agent_pairing_body),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = HertzDimensions.GridLarge),
            )
            Column(modifier = Modifier.padding(top = HertzDimensions.GridMedium)) {
                GlassTextButton(
                    stringResource(R.string.common_cancel),
                    onClick = onCancelPairing,
                    modifier = Modifier.fillMaxWidth(),
                )
                GlassPillButton(
                    stringResource(R.string.common_retry),
                    onClick = onConnect,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        GerinAgentStatus.OFFLINE -> {
            Text(
                stringResource(R.string.gerin_agent_offline),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = HertzDimensions.GridLarge),
            )
            GlassTextButton(
                text = stringResource(R.string.common_retry),
                onClick = onRetry,
                modifier = Modifier.padding(top = HertzDimensions.GridMedium),
            )
        }
        GerinAgentStatus.REVOKED -> {
            Text(
                stringResource(R.string.gerin_agent_local_history_note),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = HertzDimensions.GridLarge),
            )
            Column(modifier = Modifier.padding(top = HertzDimensions.GridMedium)) {
                GlassPillButton(
                    stringResource(R.string.gerin_agent_repair),
                    onClick = onConnect,
                    modifier = Modifier.fillMaxWidth(),
                )
                GlassTextButton(
                    stringResource(R.string.gerin_agent_delete_history),
                    onClick = onDeleteHistory,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        GerinAgentStatus.CURSOR_EXPIRED -> Unit
        GerinAgentStatus.CONNECTED -> Unit
    }
}

@Composable
private fun AgentCursorExpiredCard(state: GerinAgentState, onResync: () -> Unit, onRepair: () -> Unit) {
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(HertzDimensions.CardPadding)) {
            val contractBlocked = state.errorCode != "CURSOR_EXPIRED"
            Text(
                stringResource(
                    if (contractBlocked) R.string.gerin_agent_sync_blocked else R.string.gerin_agent_cursor_expired,
                ),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.error,
            )
            Text(
                if (contractBlocked) {
                    stringResource(R.string.gerin_agent_sync_blocked_body)
                } else {
                    stringResource(
                        R.string.gerin_agent_cursor_expired_body,
                        state.oldestSeq?.toString() ?: "?",
                        state.latestSeq?.toString() ?: "?",
                    )
                },
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = HertzDimensions.GridMedium),
            )
            Column(modifier = Modifier.padding(top = HertzDimensions.GridLarge)) {
                GlassPillButton(
                    stringResource(R.string.gerin_agent_resync),
                    onClick = onResync,
                    modifier = Modifier.fillMaxWidth(),
                )
                GlassTextButton(
                    stringResource(R.string.gerin_agent_repair),
                    onClick = onRepair,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun AgentComposer(
    draft: String,
    pending: List<AgentOutgoingAttachment>,
    state: GerinAgentState,
    hazeState: HazeState,
    attachMenuOpen: Boolean,
    onAttachMenuChange: (Boolean) -> Unit,
    onDraftChange: (String) -> Unit,
    onRemoveAttachment: (PendingAttachment) -> Unit,
    onPickFiles: (Array<String>) -> Unit,
    onSend: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pendingUi = pending.map { attachment ->
        PendingAttachment(
            file = File(attachment.path),
            mimeType = attachment.mimeType,
            kind = if (attachment.mimeType.startsWith("image/")) PayloadKind.IMAGE else PayloadKind.FILE,
            fileName = attachment.fileName,
        )
    }
    ThreadInputBar(
        draft = draft,
        onDraftChange = onDraftChange,
        placeholder = stringResource(R.string.gerin_agent_message_placeholder),
        leading = {
            Box {
                GlassCircleButton(
                    icon = HertzIcons.Attach,
                    contentDescription = stringResource(R.string.chat_attach),
                    onClick = { onAttachMenuChange(true) },
                    size = HertzDimensions.TouchTarget,
                    visualSize = HertzDimensions.ComposerControlVisualSize,
                    iconSize = HertzDimensions.ComposerIconSize,
                    showFocusRing = false,
                    hazeState = hazeState,
                )
                GlassMenu(
                    expanded = attachMenuOpen,
                    onDismissRequest = { onAttachMenuChange(false) },
                    placement = GlassMenuPlacement(
                        horizontal = GlassMenuHorizontal.Start,
                        vertical = GlassMenuVertical.Above,
                    ),
                ) {
                    GlassMenuItem(
                        text = stringResource(R.string.common_image),
                        onClick = {
                            onAttachMenuChange(false)
                            onPickFiles(arrayOf("image/jpeg", "image/png", "image/webp", "image/gif"))
                        },
                    )
                    GlassMenuItem(
                        text = stringResource(R.string.common_file),
                        onClick = {
                            onAttachMenuChange(false)
                            onPickFiles(state.limits.allowedMimeTypes.toTypedArray())
                        },
                    )
                }
            }
        },
        attachments = pendingUi,
        onRemoveAttachment = onRemoveAttachment,
        isRecording = false,
        recordElapsedMs = 0L,
        recordLevel = 0f,
        pendingVoice = null,
        onDeleteVoice = {},
        onSend = onSend,
        micButton = {},
        showMicrophone = false,
        hazeState = hazeState,
        modifier = modifier,
    )
}

@Composable
private fun AgentMessageRow(
    row: GerinAgentMessageRow,
    sharedPendingAngle: Float,
    onAttachment: (AgentMessage, AgentAttachment, Boolean) -> Unit,
    onRetryOutbox: () -> Unit,
) {
    val message = row.message
    Column(modifier = Modifier.fillMaxWidth()) {
        if (message.replyToOrigin == "web") {
            Text(
                stringResource(R.string.gerin_agent_reply_web),
                style = MaterialTheme.typography.labelSmall,
                color = HertzGlass.accentText(),
                modifier = Modifier.padding(bottom = HertzDimensions.Grid),
            )
        }
        val group = row.group
        if (group == null) {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = if (message.fromMe) Alignment.CenterEnd else Alignment.CenterStart,
            ) {
                GlassSurface(
                    shape = if (message.fromMe) HertzShapes.BubbleMine else HertzShapes.BubbleTheirs,
                    fill = if (message.fromMe) HertzGlass.bubbleMine() else HertzGlass.bubbleTheirs(),
                    shadowElevation = HertzDimensions.NoElevation,
                ) {
                    Text(
                        stringResource(R.string.gerin_agent_message_deleted),
                        style = MaterialTheme.typography.bodyMedium,
                        color = HertzGlass.contentOnGlass(),
                        modifier = Modifier.padding(
                            horizontal = HertzDimensions.GridXLarge,
                            vertical = HertzDimensions.GridMedium,
                        ),
                    )
                }
            }
        } else {
            LogicalMessageBubble(
                group = group,
                threadMedia = group.items.filter {
                    it.type == cz.kuclab.hertzchat.data.db.MessageType.IMAGE ||
                        it.type == cz.kuclab.hertzchat.data.db.MessageType.VIDEO
                },
                onDownload = { entity ->
                    message.attachments.firstOrNull { it.attachmentId == entity.messageId }?.let {
                        onAttachment(message, it, false)
                    }
                },
                onOpenFile = { entity ->
                    message.attachments.firstOrNull { it.attachmentId == entity.messageId }?.let {
                        onAttachment(message, it, true)
                    }
                },
                animatePending = false,
                pendingAngle = sharedPendingAngle,
            )
        }
        if (message.deliveryState == cz.kuclab.hertzchat.network.agent.AgentDeliveryState.FAILED) {
            Column {
                Text(
                    stringResource(R.string.gerin_agent_send_failed),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.fillMaxWidth(),
                )
                GlassTextButton(
                    stringResource(R.string.common_retry),
                    onClick = onRetryOutbox,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun agentStatusText(status: GerinAgentStatus): String = stringResource(
    when (status) {
        GerinAgentStatus.NOT_PAIRED -> R.string.gerin_agent_not_paired_title
        GerinAgentStatus.PAIRING -> R.string.gerin_agent_pairing_title
        GerinAgentStatus.CONNECTED -> R.string.gerin_agent_connected
        GerinAgentStatus.OFFLINE -> R.string.gerin_agent_offline
        GerinAgentStatus.REVOKED -> R.string.gerin_agent_revoked
        GerinAgentStatus.CURSOR_EXPIRED -> R.string.gerin_agent_cursor_expired
    },
)

@Composable
private fun agentProgressText(progress: AgentProgress): String {
    val phase = stringResource(
        when (progress.phase) {
            "thinking" -> R.string.gerin_agent_progress_thinking
            "using_tools" -> R.string.gerin_agent_progress_tools
            "waiting_for_user" -> R.string.gerin_agent_progress_waiting
            else -> R.string.gerin_agent_progress_done
        },
    )
    return if (progress.tool == null) phase else "$phase · ${progress.tool}"
}

fun agentNoticeText(context: Context, code: String): String = context.getString(
    when (code) {
        "ATTACHMENT_REJECTED" -> R.string.gerin_agent_attachment_rejected
        "TOO_MANY_ATTACHMENTS" -> R.string.gerin_agent_notice_too_many
        "DOWNLOAD_FAILED" -> R.string.gerin_agent_download_failed
        "DOWNLOAD_SAVED" -> R.string.gerin_agent_download_saved
        "PAIRING_FAILED", "PAIRING_DENIED" -> R.string.gerin_agent_notice_pairing_failed
        "NOTIFY_SETUP_FAILED" -> R.string.gerin_agent_notice_notify_failed
        "INPUT_REQUIRED_UNSUPPORTED" -> R.string.gerin_agent_notice_input_required
        "LOCAL_HISTORY_DELETED" -> R.string.gerin_agent_notice_local_deleted
        "REVOKE_SERVER_FAILED" -> R.string.gerin_agent_notice_revoke_server_failed
        "E_LINK_REVOKED", "invalid_grant" -> R.string.gerin_agent_notice_revoked
        "CURSOR_EXPIRED" -> R.string.gerin_agent_notice_cursor
        else -> R.string.gerin_agent_notice_generic
    },
)
