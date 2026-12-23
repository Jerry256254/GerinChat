package cz.kuclab.hertzchat.ui.assistant.agent

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import cz.kuclab.hertzchat.ui.common.GerinContactAvatar
import cz.kuclab.hertzchat.ui.common.GerinMascotState
import cz.kuclab.hertzchat.ui.common.HertzModalBottomSheet
import cz.kuclab.hertzchat.ui.theme.GerinPalette
import cz.kuclab.hertzchat.ui.theme.HertzMotion
import kotlin.math.sin
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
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
import cz.kuclab.hertzchat.data.agent.currentStopJob
import cz.kuclab.hertzchat.data.model.PayloadKind
import cz.kuclab.hertzchat.network.agent.AgentAttachment
import cz.kuclab.hertzchat.network.agent.AgentMessage
import cz.kuclab.hertzchat.network.agent.AgentOutgoingAttachment
import cz.kuclab.hertzchat.network.agent.AgentProgress
import cz.kuclab.hertzchat.network.agent.agentStopButtonEnabled
import cz.kuclab.hertzchat.network.agent.agentStopButtonVisible
import cz.kuclab.hertzchat.network.agent.features.GerinSpaceCard
import cz.kuclab.hertzchat.ui.chat.LogicalMessageBubble
import cz.kuclab.hertzchat.ui.common.AppCard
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
import cz.kuclab.hertzchat.ui.common.GlassTextButton
import cz.kuclab.hertzchat.ui.common.HertzAlertDialog
import cz.kuclab.hertzchat.ui.common.HertzGlass
import cz.kuclab.hertzchat.ui.common.PendingAttachment
import cz.kuclab.hertzchat.ui.common.ChatInputAttachButton
import cz.kuclab.hertzchat.ui.common.ThreadInputBar
import cz.kuclab.hertzchat.ui.common.rememberSharedAtomAngle
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzIcons
import cz.kuclab.hertzchat.ui.theme.HertzShapes
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.haze
import java.io.File
import kotlinx.coroutines.delay

@Composable
fun GerinAgentScreen(
    onBack: () -> Unit,
    oauthCallback: Uri? = null,
    onOAuthCallbackHandled: () -> Unit = {},
    viewModel: GerinAgentViewModel = hiltViewModel(),
    featureViewModel: GerinFeaturesViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current
    val state by viewModel.state.collectAsState()
    val messages by viewModel.messages.collectAsState()
    val draft by viewModel.draft.collectAsState()
    val pending by viewModel.pending.collectAsState()
    val authorizationUrl by viewModel.authorizationUrl.collectAsState()
    val activeFeature by featureViewModel.activeFeature.collectAsState()
    val spaces by featureViewModel.spaces.collectAsState()
    val rows = remember(messages, spaces) { gerinAgentMessageRows(messages, spaces) }
    val currentProgress = state.progress
    val stopUnconfirmed = state.activeJobs.currentStopJob()?.stopUnconfirmed == true
    val activityPhase = gerinActivePhase(
        connected = state.networkOnline && state.status == GerinAgentStatus.CONNECTED,
        hasLink = state.hasLink,
        phase = currentProgress?.phase,
        errorCode = state.errorCode,
        stopped = stopUnconfirmed,
    )
    val showTyping = activityPhase != null && isGerinTypingPhase(currentProgress?.phase)
    var doneMascotVisible by remember { mutableStateOf(false) }
    val mascotState = gerinMascotState(
        connected = state.networkOnline && state.status == GerinAgentStatus.CONNECTED,
        hasLink = state.hasLink,
        phase = currentProgress?.phase,
        errorCode = state.errorCode,
        stopped = stopUnconfirmed,
        doneMessageVisible = doneMascotVisible,
    )
    val latestMessageId = rows.lastOrNull()?.message?.messageId
    var previousMessageId by remember { mutableStateOf(latestMessageId) }
    var hasRowsSnapshot by remember { mutableStateOf(rows.isNotEmpty()) }
    val snackbar = remember { SnackbarHostState() }
    val hazeState = remember { HazeState() }
    val listState = rememberLazyListState()
    val sharedPendingAngle = rememberSharedAtomAngle(
        enabled = state.networkOnline && state.status == GerinAgentStatus.CONNECTED &&
            (showTyping || currentProgress?.phase == "waiting_for_user"),
    )
    var chromeHeightPx by remember { mutableIntStateOf(0) }
    var composerHeightPx by remember { mutableIntStateOf(0) }
    var profileOpen by remember { mutableStateOf(false) }
    var attachMenuOpen by remember { mutableStateOf(false) }
    var confirmRevoke by remember { mutableStateOf(false) }
    var confirmResync by remember { mutableStateOf(false) }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        viewModel.stageAttachments(uris)
    }

    BackHandler {
        when {
            activeFeature != null -> featureViewModel.close()
            profileOpen -> {
                profileOpen = false
                featureViewModel.close()
            }
            else -> onBack()
        }
    }
    LaunchedEffect(state.hasLink, state.status) {
        if (!state.hasLink || state.status == GerinAgentStatus.REVOKED ||
            state.status == GerinAgentStatus.PAIRING
        ) {
            featureViewModel.clearPrivateFeatureState()
        } else if (state.status == GerinAgentStatus.CONNECTED) {
            featureViewModel.ensureSpacesLoaded()
        }
    }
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
    LaunchedEffect(latestMessageId) {
        val previous = previousMessageId
        if (!hasRowsSnapshot) {
            if (latestMessageId == null) return@LaunchedEffect
            hasRowsSnapshot = true
            previousMessageId = latestMessageId
            return@LaunchedEffect
        }
        previousMessageId = latestMessageId
        val latest = rows.lastOrNull()?.message
        if (latest != null && latest.messageId != previous && !latest.fromMe &&
            latest.isFinal && !latest.deleted
        ) {
            doneMascotVisible = true
            try {
                delay(1_200L)
            } finally {
                doneMascotVisible = false
            }
        }
    }
    LaunchedEffect(latestMessageId, showTyping) {
        val layout = listState.layoutInfo
        val lastIndex = layout.totalItemsCount - 1
        val lastVisibleIndex = layout.visibleItemsInfo.lastOrNull()?.index
        if (lastIndex >= 0 && (lastVisibleIndex == null || lastVisibleIndex >= lastIndex - 2)) {
            listState.scrollToItem(lastIndex)
        }
    }
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    viewModel.startForeground()
                    featureViewModel.ensureSpacesLoaded()
                }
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
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = HertzDimensions.ScreenPadding,
                        end = HertzDimensions.ScreenPadding,
                        top = topSpace,
                        bottom = if (composerVisible) composerSpace else HertzDimensions.SectionSpace,
                    ),
                    verticalArrangement = Arrangement.spacedBy(HertzDimensions.ItemSpacing),
                ) {
                    if (state.status in setOf(
                            GerinAgentStatus.NOT_PAIRED,
                            GerinAgentStatus.PAIRING,
                            GerinAgentStatus.REVOKED,
                        )
                    ) {
                        item(key = "agent-state") {
                            AgentDisclosureCard(
                                state = state,
                                onConnect = viewModel::beginPairing,
                                onCancelPairing = viewModel::cancelPairing,
                            )
                        }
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
                    if (state.hasLink && rows.isEmpty() && state.status == GerinAgentStatus.CONNECTED) {
                        item(key = "agent-empty") {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(HertzDimensions.GridXXLarge),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    stringResource(R.string.gerin_agent_empty),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.Center,
                                )
                                Text(
                                    stringResource(R.string.gerin_agent_empty_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(top = HertzDimensions.GridMedium),
                                )
                            }
                        }
                    }
                    items(rows, key = { row -> row.message.messageId }) { row ->
                        AgentMessageRow(
                            row = row,
                            sharedPendingAngle = sharedPendingAngle,
                            onAttachment = { message, attachment, open ->
                                viewModel.download(message, attachment, open)
                            },
                            onRetryOutbox = viewModel::retryOutbox,
                            onOpenSpace = { space ->
                                if (!openPublicSpaceLink(context, space.url)) {
                                    viewModel.notifyAttachmentOpenFailed()
                                }
                            },
                        )
                    }
                    if (showTyping) {
                        item(key = "agent-typing") {
                            AgentTypingBubble()
                        }
                    }
                }
            }

            GlassBar(
                title = "Gerin",
                hazeState = hazeState,
                onBack = onBack,
                onTitleClick = { profileOpen = true },
                titleContent = {
                    val activityLabel = when (activityPhase) {
                        "thinking" -> stringResource(R.string.gerin_agent_activity_thinking)
                        "using_tools" -> stringResource(R.string.gerin_agent_activity_using_tools)
                        "done" -> stringResource(R.string.gerin_agent_activity_done)
                        else -> null
                    }
                    // Gerin and the short activity stay left as requested; the
                    // transparent mascot sits slightly in from the right edge.
                    Row(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .fillMaxWidth()
                            .padding(start = HertzDimensions.GridXLarge)
                            .padding(end = HertzDimensions.GridMedium),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (activityLabel == null) {
                                "Gerin"
                            } else {
                                stringResource(R.string.gerin_agent_activity_format, activityLabel)
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = HertzGlass.contentOnGlass(),
                            textAlign = TextAlign.Start,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = HertzDimensions.GridMedium),
                        )
                        GerinContactAvatar(
                            size = HertzDimensions.TouchTarget,
                            contentDescription = stringResource(R.string.gerin_agent_profile_open),
                            state = mascotState,
                            onClick = { profileOpen = true },
                        )
                    }
                },
                modifier = Modifier.align(Alignment.TopCenter).onSizeChanged { chromeHeightPx = it.height },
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
                    onStopWork = viewModel::stopWork,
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
                    stringResource(R.string.gerin_agent_logout),
                    onClick = { confirmRevoke = false; viewModel.revoke() },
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

    if (profileOpen) {
        HertzModalBottomSheet(
            onDismissRequest = {
                profileOpen = false
                featureViewModel.close()
            },
        ) {
            val feature = activeFeature
            if (feature == null) {
                GerinProfileContent(
                    state = state,
                    mascotState = mascotState,
                    onOpenFeature = featureViewModel::open,
                    onLogout = {
                        profileOpen = false
                        featureViewModel.close()
                        confirmRevoke = true
                    },
                )
            } else {
                GerinFeatureContent(
                    feature = feature,
                    viewModel = featureViewModel,
                    onBack = featureViewModel::close,
                )
            }
        }
    }
}

@Composable
private fun AgentDisclosureCard(
    state: GerinAgentState,
    onConnect: () -> Unit,
    onCancelPairing: () -> Unit,
) {
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(HertzDimensions.CardPadding)) {
            Text(
                stringResource(
                    when (state.status) {
                        GerinAgentStatus.PAIRING -> R.string.gerin_agent_pairing_title
                        GerinAgentStatus.REVOKED -> R.string.gerin_agent_revoked
                        else -> R.string.gerin_agent_not_paired_title
                    },
                ),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            AgentStateActions(
                state = state,
                onConnect = onConnect,
                onCancelPairing = onCancelPairing,
            )
        }
    }
}

@Composable
private fun AgentStateActions(
    state: GerinAgentState,
    onConnect: () -> Unit,
    onCancelPairing: () -> Unit,
) {
    when (state.status) {
        GerinAgentStatus.NOT_PAIRED, GerinAgentStatus.REVOKED -> {
            Text(
                stringResource(R.string.gerin_agent_not_paired_body),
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
        else -> Unit
    }
}

@Composable
private fun AgentCursorExpiredCard(state: GerinAgentState, onResync: () -> Unit, onRepair: () -> Unit) {
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(HertzDimensions.CardPadding)) {
            Text(
                stringResource(R.string.gerin_agent_cursor_expired),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.error,
            )
            Text(
                stringResource(R.string.gerin_agent_cursor_expired_body),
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
    onStopWork: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val stopJob = state.activeJobs.currentStopJob()
    val unconfirmedJob = state.activeJobs.lastOrNull { it.stopUnconfirmed }
    val stopVisible = agentStopButtonVisible(
        jobId = stopJob?.jobId,
        jobState = stopJob?.state,
        stopUnconfirmed = stopJob?.stopUnconfirmed == true,
        composerEmpty = draft.isBlank() && pending.isEmpty(),
    )
    val stopEnabled = agentStopButtonEnabled(
        networkOnline = state.networkOnline,
        connected = state.status == GerinAgentStatus.CONNECTED,
        stopInProgress = state.stopInProgress,
    )
    val pendingUi = pending.map { attachment ->
        PendingAttachment(
            file = File(attachment.path),
            mimeType = attachment.mimeType,
            kind = if (attachment.mimeType.startsWith("image/")) PayloadKind.IMAGE else PayloadKind.FILE,
            fileName = attachment.fileName,
        )
    }
    Column(modifier = modifier) {
        if (unconfirmedJob != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = HertzDimensions.BarHorizontalPadding,
                        vertical = HertzDimensions.Grid,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(HertzDimensions.GridMedium),
            ) {
                Text(
                    text = stringResource(R.string.gerin_agent_stop_unconfirmed_label),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f),
                )
                GlassTextButton(
                    text = stringResource(R.string.gerin_agent_stop_retry),
                    onClick = { onStopWork(unconfirmedJob.jobId) },
                    enabled = stopEnabled,
                    destructive = true,
                )
            }
        }
        ThreadInputBar(
            draft = draft,
            onDraftChange = onDraftChange,
            placeholder = stringResource(R.string.gerin_agent_message_placeholder),
            leading = {
                Box {
                    ChatInputAttachButton(
                        contentDescription = stringResource(R.string.chat_attach),
                        onClick = { onAttachMenuChange(true) },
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
            trailingAction = if (stopVisible && stopJob != null) {
                {
                    GlassCircleButton(
                        icon = HertzIcons.Stop,
                        contentDescription = stringResource(
                            if (stopJob.stopUnconfirmed) {
                                R.string.gerin_agent_stop_retry
                            } else {
                                R.string.gerin_agent_stop_work
                            },
                        ),
                        onClick = { onStopWork(stopJob.jobId) },
                        enabled = stopEnabled,
                        danger = true,
                        size = HertzDimensions.TouchTarget,
                        visualSize = HertzDimensions.ComposerControlVisualSize,
                        iconSize = HertzDimensions.ComposerIconSize,
                        showFocusRing = false,
                    )
                }
            } else {
                null
            },
            showMicrophone = false,
            hazeState = hazeState,
        )
    }
}

@Composable
private fun AgentMessageRow(
    row: GerinAgentMessageRow,
    sharedPendingAngle: Float,
    onAttachment: (AgentMessage, AgentAttachment, Boolean) -> Unit,
    onRetryOutbox: () -> Unit,
    onOpenSpace: (GerinSpaceCard) -> Unit,
) {
    val message = row.message
    Column(modifier = Modifier.fillMaxWidth()) {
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
        row.spaceCards.forEach { space ->
            GerinMessageSpaceCard(
                space = space,
                onClick = { onOpenSpace(space) },
                modifier = Modifier
                    .align(Alignment.Start)
                    .fillMaxWidth(0.88f)
                    .padding(top = HertzDimensions.GridMedium),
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
                if (message.retryAvailable) {
                    GlassTextButton(
                        stringResource(R.string.common_retry),
                        onClick = onRetryOutbox,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun GerinMessageSpaceCard(
    space: GerinSpaceCard,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AppCard(modifier = modifier, onClick = onClick) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(HertzDimensions.CardPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.gerin_agent_spaces),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = space.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = HertzDimensions.Grid),
                )
            }
            Icon(
                HertzIcons.ChevronRight,
                contentDescription = stringResource(R.string.gerin_feature_open),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(start = HertzDimensions.GridMedium)
                    .size(HertzDimensions.IconSize),
            )
        }
    }
}

@Composable
private fun GerinProfileContent(
    state: GerinAgentState,
    mascotState: GerinMascotState,
    onOpenFeature: (GerinFeature) -> Unit,
    onLogout: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.86f)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = HertzDimensions.GridXXLarge)
            .padding(bottom = HertzDimensions.SectionSpace),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            GerinContactAvatar(
                size = HertzDimensions.DetailsAvatarSize,
                contentDescription = null,
                state = mascotState,
            )
            Text(
                "Gerin",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = HertzDimensions.GridLarge),
            )
            if (!state.accountLabel.isNullOrBlank()) {
                Text(
                    state.accountLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = HertzDimensions.Grid),
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = HertzDimensions.GridXXLarge),
            horizontalArrangement = Arrangement.spacedBy(HertzDimensions.RowSpacing),
        ) {
            GerinProfileTile(
                modifier = Modifier.weight(1f),
                title = stringResource(R.string.gerin_agent_soul),
                startColor = GerinPalette.SoulTileStart,
                endColor = GerinPalette.SoulTileEnd,
                onClick = { onOpenFeature(GerinFeature.SOUL) },
            )
            GerinProfileTile(
                modifier = Modifier.weight(1f),
                title = stringResource(R.string.gerin_agent_memory),
                startColor = GerinPalette.MemoryTileStart,
                endColor = GerinPalette.MemoryTileEnd,
                onClick = { onOpenFeature(GerinFeature.MEMORY) },
            )
        }
        GerinProfileActionCard(
            title = stringResource(R.string.gerin_agent_spaces),
            onClick = { onOpenFeature(GerinFeature.SPACES) },
            modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridXLarge),
        )
        GerinProfileActionCard(
            title = stringResource(R.string.gerin_files_title),
            onClick = { onOpenFeature(GerinFeature.FILES) },
            modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridMedium),
        )
        GerinProfileActionCard(
            title = stringResource(R.string.gerin_gallery_title),
            onClick = { onOpenFeature(GerinFeature.GALLERY) },
            modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridMedium),
        )
        GerinProfileActionCard(
            title = stringResource(R.string.gerin_devices_title),
            onClick = { onOpenFeature(GerinFeature.DEVICES) },
            modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridMedium),
        )
        GerinProfileActionCard(
            title = stringResource(R.string.gerin_agent_password_manager),
            onClick = { onOpenFeature(GerinFeature.VAULT) },
            modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridMedium),
        )
        GlassPillButton(
            text = stringResource(R.string.gerin_agent_logout),
            onClick = onLogout,
            modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridXLarge),
            filled = false,
            destructive = true,
        )
    }
}

@Composable
private fun GerinProfileTile(
    modifier: Modifier = Modifier,
    title: String,
    startColor: Long,
    endColor: Long,
    onClick: () -> Unit,
) {
    val tileColor = Color(GerinPalette.OnProfileTile)
    GlassSurface(
        modifier = modifier.heightIn(min = HertzDimensions.ProfileTileMinHeight),
        shape = HertzShapes.Card,
        fill = Color.Transparent,
        shadowElevation = HertzDimensions.NoElevation,
        onClick = onClick,
    ) {
        Box(
            Modifier.matchParentSize().background(
                Brush.linearGradient(listOf(Color(startColor), Color(endColor))),
                HertzShapes.Card,
            ),
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(HertzDimensions.CardPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = tileColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    stringResource(R.string.gerin_agent_handle_with_care),
                    style = MaterialTheme.typography.labelSmall,
                    color = tileColor.copy(alpha = 0.88f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = HertzDimensions.Grid),
                )
            }
            Icon(
                HertzIcons.ChevronRight,
                contentDescription = null,
                tint = tileColor,
                modifier = Modifier
                    .padding(start = HertzDimensions.GridMedium)
                    .size(HertzDimensions.ProfileTileIconSize),
            )
        }
    }
}

@Composable
private fun GerinProfileActionCard(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AppCard(modifier = modifier, onClick = onClick) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(HertzDimensions.CardPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                HertzIcons.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(start = HertzDimensions.GridMedium)
                    .size(HertzDimensions.IconSize),
            )
        }
    }
}

@Composable
private fun AgentTypingBubble() {
    val description = stringResource(R.string.gerin_agent_progress_thinking)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = description },
        contentAlignment = Alignment.CenterStart,
    ) {
        GlassSurface(
            shape = HertzShapes.BubbleTheirs,
            fill = HertzGlass.bubbleTheirs(),
            shadowElevation = HertzDimensions.NoElevation,
            modifier = Modifier
                .widthIn(min = HertzDimensions.TypingBubbleMinWidth)
                .height(HertzDimensions.ControlHeight),
        ) {
            Box(Modifier.matchParentSize(), contentAlignment = Alignment.Center) {
                if (HertzMotion.reduced) {
                    AgentTypingDots(0f)
                } else {
                    AnimatedAgentTypingDots()
                }
            }
        }
    }
}

@Composable
private fun AnimatedAgentTypingDots() {
    val transition = rememberInfiniteTransition(label = "gerinTyping")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(HertzMotion.TYPING_MS, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "gerinTypingPhase",
    )
    AgentTypingDots(phase)
}

@Composable
private fun AgentTypingDots(phase: Float) {
    Row(
        modifier = Modifier.padding(horizontal = HertzDimensions.GridXLarge),
        horizontalArrangement = Arrangement.spacedBy(HertzDimensions.TypingDotGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(3) { index ->
            val angle = phase * 2.0 * Math.PI + index * 2.0 * Math.PI / 3.0
            val wave = (sin(angle).toFloat() + 1f) / 2f
            Box(
                Modifier
                    .size(HertzDimensions.TypingDotSize)
                    .clip(HertzShapes.Pill)
                    .background(HertzGlass.contentOnGlass().copy(alpha = 0.35f + 0.65f * wave)),
            )
        }
    }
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
        "REVOKE_SERVER_FAILED" -> R.string.gerin_agent_notice_revoke_server_failed
        "STOP_CONFIRMED" -> R.string.gerin_agent_notice_stop_confirmed
        "STOP_UNCONFIRMED", "E_AGENT_STOP_FAILED" -> R.string.gerin_agent_notice_stop_unconfirmed
        "STOP_ALREADY_STOPPED" -> R.string.gerin_agent_notice_stop_already_stopped
        "STOP_ALREADY_TERMINAL" -> R.string.gerin_agent_notice_stop_terminal
        "STOP_NOT_FOUND", "E_JOB_NOT_FOUND" -> R.string.gerin_agent_notice_stop_not_found
        "E_LINK_REVOKED", "invalid_grant" -> R.string.gerin_agent_notice_revoked
        "CURSOR_EXPIRED" -> R.string.gerin_agent_notice_cursor
        else -> R.string.gerin_agent_notice_generic
    },
)
