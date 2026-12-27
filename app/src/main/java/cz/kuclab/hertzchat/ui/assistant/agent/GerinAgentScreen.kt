package cz.kuclab.hertzchat.ui.assistant.agent

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import cz.kuclab.hertzchat.ui.common.GerinContactAvatar
import cz.kuclab.hertzchat.ui.common.HertzModalBottomSheet
import cz.kuclab.hertzchat.ui.theme.HertzMotion
import kotlin.math.sin
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.hilt.navigation.compose.hiltViewModel
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.data.agent.GerinAgentState
import cz.kuclab.hertzchat.data.agent.GerinAgentStatus
import cz.kuclab.hertzchat.data.db.hasPendingOutgoingMessages
import cz.kuclab.hertzchat.data.agent.currentStopJob
import cz.kuclab.hertzchat.data.model.PayloadKind
import cz.kuclab.hertzchat.network.agent.AgentAttachment
import cz.kuclab.hertzchat.network.agent.AgentJobDraft
import cz.kuclab.hertzchat.network.agent.AgentMessage
import cz.kuclab.hertzchat.network.agent.AgentOutgoingAttachment
import cz.kuclab.hertzchat.network.agent.AgentProgress
import cz.kuclab.hertzchat.network.agent.AgentTool
import cz.kuclab.hertzchat.network.agent.agentStopButtonEnabled
import cz.kuclab.hertzchat.network.agent.agentStopButtonVisible
import cz.kuclab.hertzchat.network.agent.features.AgentSpace
import cz.kuclab.hertzchat.network.agent.features.AgentSpaceAttachment
import cz.kuclab.hertzchat.network.agent.features.AgentStructuredContent
import cz.kuclab.hertzchat.network.agent.features.GerinPreviewContract
import cz.kuclab.hertzchat.network.agent.features.GerinSpaceCard
import cz.kuclab.hertzchat.network.agent.resolveAgentAttachmentMimeType
import cz.kuclab.hertzchat.ui.chat.LogicalMessageBubble
import cz.kuclab.hertzchat.ui.common.AppCard
import cz.kuclab.hertzchat.ui.common.GlassAmbientBackground
import cz.kuclab.hertzchat.ui.common.GlassBar
import cz.kuclab.hertzchat.ui.common.GlassCircleButton
import cz.kuclab.hertzchat.ui.common.GlassMenu
import cz.kuclab.hertzchat.ui.common.GlassMenuPlacement
import cz.kuclab.hertzchat.ui.common.GlassMenuHorizontal
import cz.kuclab.hertzchat.ui.common.GlassMenuVertical
import cz.kuclab.hertzchat.ui.common.GlassPillButton
import cz.kuclab.hertzchat.ui.common.GlassSnackbarHost
import cz.kuclab.hertzchat.ui.common.MarkdownText
import cz.kuclab.hertzchat.ui.common.GlassSurface
import cz.kuclab.hertzchat.ui.common.GlassTextButton
import cz.kuclab.hertzchat.ui.common.HertzAlertDialog
import cz.kuclab.hertzchat.ui.common.HertzGlass
import cz.kuclab.hertzchat.ui.common.PendingAttachment
import cz.kuclab.hertzchat.ui.common.ChatInputAttachButton
import cz.kuclab.hertzchat.ui.common.ChatInputSendButton
import cz.kuclab.hertzchat.ui.common.ThreadInputBar
import cz.kuclab.hertzchat.ui.common.rememberSharedAtomAngle
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzIcons
import cz.kuclab.hertzchat.ui.theme.HertzShapes
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.haze
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun GerinAgentScreen(
    onBack: () -> Unit,
    oauthCallback: Uri? = null,
    onOAuthCallbackHandled: () -> Unit = {},
    viewModel: GerinAgentViewModel = hiltViewModel(),
    featureViewModel: GerinFeaturesViewModel = hiltViewModel(),
    browserViewModel: GerinBrowserViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current
    val state by viewModel.state.collectAsState()
    val messages by viewModel.messages.collectAsState()
    val draft by viewModel.draft.collectAsState()
    val pending by viewModel.pending.collectAsState()
    val pendingTools by viewModel.pendingTools.collectAsState()
    val jobTyping by viewModel.jobTyping.collectAsState()
    val agentDrafts by viewModel.agentDrafts.collectAsState()
    val currentProgress by viewModel.progress.collectAsState()
    val serverActivityLabel by viewModel.activityLabel.collectAsState()
    val serverActivityStep by viewModel.activityStep.collectAsState()
    val activityTools by viewModel.activityTools.collectAsState()
    val authorizationUrl by viewModel.authorizationUrl.collectAsState()
    val activeFeature by featureViewModel.activeFeature.collectAsState()
    val spaces by featureViewModel.spaces.collectAsState()
    val spacesBusy by featureViewModel.spacesBusy.collectAsState()
    val spacesError by featureViewModel.spacesError.collectAsState()
    val manualHandover by browserViewModel.manualHandover.collectAsState()
    val liveHandoverKnown by browserViewModel.liveHandoverKnown.collectAsState()
    val finishedHandoverIds by browserViewModel.finishedHandoverIds.collectAsState()
    val rows = rememberGerinAgentMessageRows(messages, spaces)
    val latestHandoverMessageId = remember(rows) {
        rows.lastOrNull { row ->
            !row.message.fromMe && !row.message.deleted && !row.message.handoverJson.isNullOrBlank()
        }?.message?.messageId
    }
    val stopUnconfirmed = state.activeJobs.currentStopJob()?.stopUnconfirmed == true
    val channelActive = state.networkOnline && state.status == GerinAgentStatus.CONNECTED &&
        state.hasLink && !stopUnconfirmed && state.errorCode.isNullOrBlank()
    val effectiveActivityPhase = currentProgress?.phase
        ?: if (activityTools.any { it.value }) "using_tools" else null
    val activityPhase = gerinActivePhase(
        connected = state.networkOnline && state.status == GerinAgentStatus.CONNECTED,
        hasLink = state.hasLink,
        phase = effectiveActivityPhase,
        errorCode = state.errorCode,
        stopped = stopUnconfirmed,
    )
    val showTyping = (activityPhase != null && isGerinTypingPhase(effectiveActivityPhase)) ||
        (jobTyping && channelActive)
    val lastUserIndex = messages.indexOfLast { it.fromMe }
    val hasFinalAnswerAfterSend = lastUserIndex >= 0 &&
        messages.drop(lastUserIndex + 1).any { !it.fromMe && it.isFinal && !it.deleted }
    var retainedDrafts by remember { mutableStateOf(agentDrafts) }
    if (agentDrafts.isNotEmpty()) retainedDrafts = agentDrafts
    if (hasFinalAnswerAfterSend) retainedDrafts = emptyList()
    val visibleAgentDrafts = if (channelActive && !hasFinalAnswerAfterSend) {
        agentDrafts.ifEmpty { retainedDrafts }
    } else {
        emptyList()
    }
    val liveJobId = state.jobStreamJobId ?: state.activeJobs.currentStopJob()?.jobId
    var retainedLiveKey by remember { mutableStateOf(gerinLiveAnswerKey(liveJobId)) }
    if (liveJobId != null) retainedLiveKey = gerinLiveAnswerKey(liveJobId)
    val liveAnswerKey = retainedLiveKey
    val latestFinalAfterSend = if (hasFinalAnswerAfterSend) {
        messages.drop(lastUserIndex + 1).lastOrNull { !it.fromMe && it.isFinal && !it.deleted }
    } else {
        null
    }
    val showLiveAnswer = visibleAgentDrafts.isNotEmpty() || latestFinalAfterSend != null
    val listRows = remember(rows, latestFinalAfterSend?.messageId) {
        if (latestFinalAfterSend != null) {
            rows.filter { it.message.messageId != latestFinalAfterSend.messageId }
        } else {
            rows
        }
    }
    val typingSessionVisible = showTyping || visibleAgentDrafts.isNotEmpty()
    val typingJobId = state.jobStreamJobId ?: state.activeJobs.currentStopJob()?.jobId
    var retainedTypingSessionKey by remember { mutableStateOf<String?>(null) }
    val typingSessionKey = stableAgentTypingSessionKey(
        visible = typingSessionVisible,
        jobId = typingJobId,
        retainedKey = retainedTypingSessionKey,
    )
    LaunchedEffect(typingSessionVisible, typingJobId) {
        retainedTypingSessionKey = stableAgentTypingSessionKey(
            visible = typingSessionVisible,
            jobId = typingJobId,
            retainedKey = retainedTypingSessionKey,
        )
    }
    var doneMascotVisible by remember { mutableStateOf(false) }
    val mascotState = gerinMascotState(
        connected = state.networkOnline && state.status == GerinAgentStatus.CONNECTED,
        hasLink = state.hasLink,
        phase = effectiveActivityPhase,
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
    val scope = rememberCoroutineScope()
    val showScrollDown by remember {
        derivedStateOf { agentScrollDownVisible(listState.firstVisibleItemIndex) }
    }
    val hasPending = remember(rows) {
        hasPendingOutgoingMessages(rows.mapNotNull { it.group })
    }
    val sharedPendingAngle = rememberSharedAtomAngle(hasPending)
    val widgetLabels = gerinWidgetLabels()
    val previewLabels = gerinPreviewLabels()
    var chromeHeightPx by remember { mutableIntStateOf(0) }
    var composerHeightPx by remember { mutableIntStateOf(0) }
    var profileOpen by remember { mutableStateOf(false) }
    var attachMenuOpen by remember { mutableStateOf(false) }
    var confirmRevoke by remember { mutableStateOf(false) }
    var confirmResync by remember { mutableStateOf(false) }
    var previewTarget by remember { mutableStateOf<AgentPreviewTarget?>(null) }
    var takeoverHandover by remember { mutableStateOf<cz.kuclab.hertzchat.network.agent.AgentHandover?>(null) }
    var localViewer by remember { mutableStateOf<GerinAgentDownload?>(null) }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        viewModel.stageAttachments(uris)
    }

    BackHandler {
        when {
            localViewer != null -> localViewer = null
            previewTarget != null -> previewTarget = null
            attachMenuOpen -> attachMenuOpen = false
            activeFeature != null -> featureViewModel.close()
            profileOpen -> {
                profileOpen = false
                featureViewModel.closeAll()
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
            featureViewModel.prefetchAll()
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
    LaunchedEffect(viewModel, latestHandoverMessageId) {
        browserViewModel.refreshManualHandover()
    }
    LaunchedEffect(viewModel) {
        viewModel.noticeCodes.collect { code ->
            snackbar.showSnackbar(agentNoticeText(context, code))
        }
    }
    LaunchedEffect(viewModel) {
        viewModel.downloads.collect { download ->
            if (!download.openWhenReady) return@collect
            localViewer = download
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
    // Stick to the newest row only when already there. A fresh insert shifts
    // the previous bottom to index 1; reading history farther up stays put.
    LaunchedEffect(latestMessageId, typingSessionKey) {
        if (agentShouldFollowLatest(listState.firstVisibleItemIndex)) {
            listState.animateScrollToItem(0)
        }
    }
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    viewModel.startForeground()
                    featureViewModel.prefetchAll()
                    featureViewModel.refreshActive()
                    browserViewModel.refreshManualHandover()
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
                    reverseLayout = true,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = HertzDimensions.ScreenPadding,
                        end = HertzDimensions.ScreenPadding,
                        top = topSpace,
                        bottom = if (composerVisible) composerSpace else HertzDimensions.SectionSpace,
                    ),
                    verticalArrangement = Arrangement.spacedBy(HertzDimensions.ItemSpacing),
                ) {
                    // Index 0 is always the newest/bottom row, exactly as in
                    // ChatScreen and GroupChatScreen. Headers follow messages
                    // in this DSL so reverseLayout places them at the top.
                    if (showTyping && visibleAgentDrafts.isEmpty()) {
                        item(key = "agent-typing-${typingSessionKey ?: "channel"}") {
                            AgentTypingBubble()
                        }
                    }
                    if (showLiveAnswer) {
                        item(key = liveAnswerKey) {
                            LiveAnswerSlot(
                                draft = visibleAgentDrafts.lastOrNull(),
                                finalMessage = latestFinalAfterSend,
                                rows = rows,
                                sharedPendingAngle = sharedPendingAngle,
                                widgetLabels = widgetLabels,
                                onAttachment = { message, attachment, open ->
                                    when {
                                        !open -> viewModel.download(message, attachment, false)
                                        attachment.localPath != null -> viewModel.download(message, attachment, true)
                                        isPreviewableAttachment(attachment.fileName, attachment.mimeType) -> {
                                            previewTarget = AgentPreviewTarget(message, attachment)
                                        }
                                        else -> viewModel.download(message, attachment, true)
                                    }
                                },
                                onRetryOutbox = viewModel::retryOutbox,
                                onOpenSpace = { space ->
                                    if (!openPublicSpaceLink(context, space.url)) {
                                        viewModel.notifyAttachmentOpenFailed()
                                    }
                                },
                                onOpenStructuredSpace = { space ->
                                    if (!openPublicSpaceLink(context, space.url)) {
                                        viewModel.notifyAttachmentOpenFailed()
                                    }
                                },
                                onTakeOver = { handover -> takeoverHandover = handover },
                                latestHandoverMessageId = latestHandoverMessageId,
                                liveHandoverKnown = liveHandoverKnown,
                                liveHandover = manualHandover,
                                finishedHandoverIds = finishedHandoverIds,
                            )
                        }
                    }
                    items(listRows.asReversed(), key = { row -> row.message.messageId }) { row ->
                        AgentMessageRow(
                            row = row,
                            sharedPendingAngle = sharedPendingAngle,
                            widgetLabels = widgetLabels,
                            onAttachment = { message, attachment, open ->
                                when {
                                    !open -> viewModel.download(message, attachment, false)
                                    attachment.localPath != null -> viewModel.download(message, attachment, true)
                                    isPreviewableAttachment(attachment.fileName, attachment.mimeType) -> {
                                        previewTarget = AgentPreviewTarget(message, attachment)
                                    }
                                    else -> viewModel.download(message, attachment, true)
                                }
                            },
                            onRetryOutbox = viewModel::retryOutbox,
                            onOpenSpace = { space ->
                                if (!openPublicSpaceLink(context, space.url)) {
                                    viewModel.notifyAttachmentOpenFailed()
                                }
                            },
                            onOpenStructuredSpace = { space ->
                                if (!openPublicSpaceLink(context, space.url)) {
                                    viewModel.notifyAttachmentOpenFailed()
                                }
                            },
                            onTakeOver = { handover -> takeoverHandover = handover },
                            latestHandoverMessageId = latestHandoverMessageId,
                            liveHandoverKnown = liveHandoverKnown,
                            liveHandover = manualHandover,
                            finishedHandoverIds = finishedHandoverIds,
                        )
                    }
                    val bannerHandover = manualHandover?.takeIf { live ->
                        liveHandoverKnown && (live.id.isBlank() || live.id !in finishedHandoverIds)
                    }
                    val messageHandoverVisible = rows.any { row ->
                        val handover = cz.kuclab.hertzchat.network.agent.GerinHandoverJson.decode(row.message.handoverJson)
                        handover != null && handoverCardVisible(
                            messageHandover = handover,
                            messageId = row.message.messageId,
                            latestHandoverMessageId = latestHandoverMessageId,
                            liveKnown = liveHandoverKnown,
                            liveHandover = manualHandover,
                            finishedIds = finishedHandoverIds,
                        )
                    }
                    if (bannerHandover != null && takeoverHandover == null && !messageHandoverVisible) {
                        item(key = "handover-banner") {
                            GerinHandoverCard(
                                reason = bannerHandover.reason,
                                url = bannerHandover.url,
                                onTakeOver = { takeoverHandover = bannerHandover },
                            )
                        }
                    }
                    if (state.hasLink && messages.isEmpty() && rows.isEmpty() && state.status == GerinAgentStatus.CONNECTED) {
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
                    if (state.hasLink && state.status == GerinAgentStatus.CONNECTED &&
                        (state.historyHasMore || state.historyErrorCode != null)
                    ) {
                        item(key = "agent-history") {
                            AgentHistoryRow(
                                busy = state.historyBusy,
                                hasError = state.historyErrorCode != null,
                                onLoad = viewModel::backfillHistory,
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
                }
            }

            GlassBar(
                title = "Gerin",
                hazeState = hazeState,
                onBack = onBack,
                onTitleClick = { profileOpen = true },
                titleContent = {
                    val serverLabel = gerinActivityLabel(serverActivityLabel, currentProgress?.phase)
                    val activityLabel = when {
                        serverLabel != null -> serverLabel
                        activityPhase != null && !serverActivityStep.isNullOrBlank() -> serverActivityStep
                        activityPhase == "thinking" -> stringResource(R.string.gerin_agent_activity_thinking)
                        activityPhase == "using_tools" -> stringResource(R.string.gerin_agent_activity_using_tools)
                        activityPhase == "done" -> stringResource(R.string.gerin_agent_activity_done)
                        else -> null
                    }
                    // Gerin and the short activity stay left as requested; the
                    // transparent mascot sits slightly in from the right edge.
                    Row(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .fillMaxWidth()
                            .padding(horizontal = HertzDimensions.BarAvatarInset),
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
                            size = HertzDimensions.AvatarSizeSmall,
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
                    pendingTools = pendingTools,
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
                    onRemoveTool = viewModel::removePendingTool,
                    onToggleTool = viewModel::togglePendingTool,
                    spaces = spaces,
                    spacesBusy = spacesBusy,
                    spacesError = spacesError,
                    onLoadSpaces = featureViewModel::reloadSpaces,
                    scrollDownVisible = showScrollDown,
                    onScrollDown = {
                        scope.launch { listState.animateScrollToItem(0) }
                    },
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
                featureViewModel.closeAll()
            },
        ) {
            val featureEnter = HertzMotion.containerSpec<Float>()
            val featureExit = HertzMotion.overlayExitSpec<Float>()
            AnimatedContent(
                targetState = activeFeature,
                transitionSpec = {
                    (fadeIn(featureEnter) togetherWith fadeOut(featureExit))
                        .using(SizeTransform(clip = false) { _, _ -> snap() })
                },
                contentKey = { feature -> feature?.name ?: "profile" },
                label = "gerinProfileFeature",
            ) { feature ->
                if (feature == null) {
                    GerinProfileContent(
                        state = state,
                        mascotState = mascotState,
                        viewModel = featureViewModel,
                        onOpenFeature = featureViewModel::open,
                        onLogout = {
                            profileOpen = false
                            featureViewModel.closeAll()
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

    takeoverHandover?.let { handover ->
        LaunchedEffect(handover) { browserViewModel.open(handover) }
        GerinBrowserTakeoverScreen(
            viewModel = browserViewModel,
            onClosed = {
                takeoverHandover = null
                browserViewModel.closeLocal()
                browserViewModel.refreshManualHandover()
            },
        )
    }

    localViewer?.let { viewer ->
        cz.kuclab.hertzchat.ui.file.LocalFileViewerOverlay(
            file = viewer.file,
            mime = viewer.mimeType,
            name = viewer.fileName,
            onBack = { localViewer = null },
            onDownload = { viewModel.saveDownload(viewer) },
        )
    }

    if (previewTarget != null) {
        val target = previewTarget!!
        HertzModalBottomSheet(onDismissRequest = { previewTarget = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = HertzDimensions.ScreenPadding)
                    .padding(bottom = HertzDimensions.SectionSpace),
            ) {
                Text(
                    text = target.attachment.fileName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = HertzGlass.contentOnGlass(),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(bottom = HertzDimensions.GridMedium),
                )
                GerinFilePreviewPager(
                    fileId = target.attachment.attachmentId,
                    loadMeta = { fileId -> viewModel.previewMeta(fileId) },
                    loadPage = { fileId, page -> viewModel.previewPage(fileId, page) },
                    onOpenOriginal = {
                        previewTarget = null
                        viewModel.download(target.message, target.attachment, true)
                    },
                    labels = previewLabels,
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
    pendingTools: List<AgentTool>,
    state: GerinAgentState,
    hazeState: HazeState,
    attachMenuOpen: Boolean,
    onAttachMenuChange: (Boolean) -> Unit,
    onDraftChange: (String) -> Unit,
    onRemoveAttachment: (PendingAttachment) -> Unit,
    onPickFiles: (Array<String>) -> Unit,
    onSend: () -> Unit,
    onStopWork: (String) -> Unit,
    onRemoveTool: (AgentTool) -> Unit,
    onToggleTool: (AgentTool) -> Unit,
    spaces: List<AgentSpace>,
    spacesBusy: Boolean,
    spacesError: String?,
    onLoadSpaces: () -> Unit,
    scrollDownVisible: Boolean,
    onScrollDown: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var toolPage by remember { mutableStateOf(GerinToolMenuPage.ROOT) }
    LaunchedEffect(attachMenuOpen) {
        if (!attachMenuOpen) toolPage = GerinToolMenuPage.ROOT
    }
    val stopJob = state.activeJobs.currentStopJob()
    val unconfirmedJob = state.activeJobs.lastOrNull { it.stopUnconfirmed }
    val stopVisible = agentStopButtonVisible(
        jobId = stopJob?.jobId,
        jobState = stopJob?.state,
        stopUnconfirmed = stopJob?.stopUnconfirmed == true,
        composerEmpty = draft.isBlank() && pending.isEmpty() && pendingTools.isEmpty(),
    )
    val stopEnabled = agentStopButtonEnabled(
        networkOnline = state.networkOnline,
        connected = state.status == GerinAgentStatus.CONNECTED,
        stopInProgress = state.stopInProgress,
    )
    val canSend = draft.isNotBlank() || pending.isNotEmpty() || pendingTools.isNotEmpty()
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
        GerinSelectedToolChips(
            tools = pendingTools,
            onRemove = onRemoveTool,
            modifier = Modifier.padding(
                horizontal = HertzDimensions.BarHorizontalPadding,
                vertical = HertzDimensions.Grid,
            ),
        )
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
                        onDismissRequest = {
                            if (agentToolMenuShouldCloseOnDismiss(toolPage)) {
                                onAttachMenuChange(false)
                            } else {
                                toolPage = GerinToolMenuPage.ROOT
                            }
                        },
                        placement = GlassMenuPlacement(
                            horizontal = GlassMenuHorizontal.Start,
                            vertical = GlassMenuVertical.Above,
                        ),
                    ) {
                        GerinToolsPicker(
                            page = toolPage,
                            onPageChange = { toolPage = it },
                            selected = pendingTools,
                            spaces = spaces,
                            spacesBusy = spacesBusy,
                            spacesError = spacesError,
                            onToggle = onToggleTool,
                            onPickPhotos = {
                                onPickFiles(arrayOf("image/jpeg", "image/png", "image/webp", "image/gif"))
                            },
                            onPickFiles = { onPickFiles(state.limits.allowedMimeTypes.toTypedArray()) },
                            onLoadSpaces = onLoadSpaces,
                            onDismiss = { onAttachMenuChange(false) },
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
            trailingAction = {
                if (stopVisible && stopJob != null) {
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
                } else {
                    ChatInputSendButton(
                        onClick = onSend,
                        contentDescription = stringResource(R.string.common_send),
                        enabled = canSend,
                    )
                }
            },
            showMicrophone = false,
            hazeState = hazeState,
            scrollDownVisible = scrollDownVisible,
            onScrollDown = onScrollDown,
        )
    }
}

@Composable
private fun LiveAnswerSlot(
    draft: AgentJobDraft?,
    finalMessage: AgentMessage?,
    rows: List<GerinAgentMessageRow>,
    sharedPendingAngle: State<Float>,
    widgetLabels: GerinWidgetLabels,
    onAttachment: (AgentMessage, AgentAttachment, Boolean) -> Unit,
    onRetryOutbox: () -> Unit,
    onOpenSpace: (GerinSpaceCard) -> Unit,
    onOpenStructuredSpace: (AgentSpaceAttachment) -> Unit,
    onTakeOver: (cz.kuclab.hertzchat.network.agent.AgentHandover) -> Unit = {},
    latestHandoverMessageId: String? = null,
    liveHandoverKnown: Boolean = false,
    liveHandover: cz.kuclab.hertzchat.network.agent.AgentHandover? = null,
    finishedHandoverIds: Set<String> = emptySet(),
) {
    val draftRow = remember(draft) {
        draft?.let {
            gerinAgentMessageRows(
                listOf(
                    AgentMessage(
                        linkId = "",
                        messageId = it.id,
                        seq = Long.MAX_VALUE,
                        fromMe = false,
                        text = it.text,
                        createdAtEpochMs = 0L,
                        isFinal = true,
                    ),
                ),
            ).single()
        }
    }
    val mappedFinal = finalMessage?.let { message ->
        rows.firstOrNull { it.message.messageId == message.messageId }
    }
    val fallbackFinal = remember(finalMessage) {
        finalMessage?.let { gerinAgentMessageRows(listOf(it)).single() }
    }
    val liveRow = mappedFinal ?: fallbackFinal ?: draftRow ?: return
    val showingFinal = mappedFinal != null || fallbackFinal != null
    AgentMessageRow(
        row = liveRow,
        sharedPendingAngle = sharedPendingAngle,
        widgetLabels = widgetLabels,
        onAttachment = if (showingFinal) onAttachment else { _, _, _ -> },
        onRetryOutbox = if (showingFinal) onRetryOutbox else ({}),
        onOpenSpace = if (showingFinal) onOpenSpace else ({}),
        onOpenStructuredSpace = if (showingFinal) onOpenStructuredSpace else ({}),
        onTakeOver = if (showingFinal) onTakeOver else ({}),
        latestHandoverMessageId = latestHandoverMessageId,
        liveHandoverKnown = liveHandoverKnown,
        liveHandover = liveHandover,
        finishedHandoverIds = finishedHandoverIds,
    )
}

@Composable
private fun AgentMessageRow(
    row: GerinAgentMessageRow,
    sharedPendingAngle: State<Float>,
    widgetLabels: GerinWidgetLabels,
    onAttachment: (AgentMessage, AgentAttachment, Boolean) -> Unit,
    onRetryOutbox: () -> Unit,
    onOpenSpace: (GerinSpaceCard) -> Unit,
    onOpenStructuredSpace: (AgentSpaceAttachment) -> Unit,
    onTakeOver: (cz.kuclab.hertzchat.network.agent.AgentHandover) -> Unit = {},
    latestHandoverMessageId: String? = null,
    liveHandoverKnown: Boolean = false,
    liveHandover: cz.kuclab.hertzchat.network.agent.AgentHandover? = null,
    finishedHandoverIds: Set<String> = emptySet(),
) {
    val message = row.message
    val structuredContent = row.structuredContent
    Column(modifier = Modifier.fillMaxWidth()) {
        val group = row.group
        if (message.deleted || (group == null && message.handoverJson.isNullOrBlank())) {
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
        } else if (group != null) {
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
                textRenderer = if (!message.fromMe) {
                    { entity ->
                        GerinStructuredContentView(
                            content = structuredContent,
                            rawText = entity.text.orEmpty(),
                            labels = widgetLabels,
                        )
                    }
                } else {
                    null
                },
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
        row.structuredSpaces.forEach { space ->
            GerinStructuredSpaceCard(
                space = space,
                labels = widgetLabels,
                onOpen = if (space.canOpen) {
                    { onOpenStructuredSpace(space) }
                } else {
                    null
                },
                modifier = Modifier
                    .align(Alignment.Start)
                    .fillMaxWidth(0.88f)
                    .padding(top = HertzDimensions.GridMedium),
            )
        }
        if (message.tools.isNotEmpty()) {
            AgentReadOnlyToolChips(
                tools = message.tools,
                modifier = Modifier
                    .align(Alignment.Start)
                    .padding(top = HertzDimensions.GridMedium),
            )
        }
        val handover = remember(message.handoverJson) {
            cz.kuclab.hertzchat.network.agent.GerinHandoverJson.decode(message.handoverJson)
        }
        if (handover != null && !message.fromMe && !message.deleted && handoverCardVisible(
                messageHandover = handover,
                messageId = message.messageId,
                latestHandoverMessageId = latestHandoverMessageId,
                liveKnown = liveHandoverKnown,
                liveHandover = liveHandover,
                finishedIds = finishedHandoverIds,
            )
        ) {
            GerinHandoverCard(
                reason = handover.reason,
                url = handover.url,
                onTakeOver = { onTakeOver(handover) },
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
            horizontalArrangement = Arrangement.spacedBy(HertzDimensions.GridLarge),
        ) {
            Box(
                modifier = Modifier
                    .size(HertzDimensions.ControlVisualSize)
                    .clip(HertzShapes.Control)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f), HertzShapes.Control),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    HertzIcons.Spaces,
                    contentDescription = null,
                    tint = HertzGlass.accentText(),
                    modifier = Modifier.size(HertzDimensions.IconSize),
                )
            }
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
                modifier = Modifier.size(HertzDimensions.IconSize),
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
        "HISTORY_FAILED" -> R.string.gerin_agent_notice_history_failed
        "HISTORY_CONFLICT" -> R.string.gerin_agent_notice_history_conflict
        else -> R.string.gerin_agent_notice_generic
    },
)

/** One attachment targeted by the in-app preview sheet. */
private data class AgentPreviewTarget(
    val message: AgentMessage,
    val attachment: AgentAttachment,
)

/**
 * True when the server can render a native page preview for this attachment.
 * Detects by filename extension as well as resolved MIME because PPTX and
 * legacy Office files may arrive as application/octet-stream.
 */
private fun isPreviewableAttachment(fileName: String, mimeType: String): Boolean {
    val extension = fileName.substringAfterLast('.', "").lowercase()
    if (extension in GerinPreviewContract.SUPPORTED_TYPES) return true
    return when (resolveAgentAttachmentMimeType(fileName, mimeType)) {
        "application/pdf" -> true
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> true
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" -> true
        "application/vnd.openxmlformats-officedocument.presentationml.presentation" -> true
        "application/msword" -> true
        "application/vnd.ms-excel" -> true
        "application/vnd.ms-powerpoint" -> true
        else -> false
    }
}

/** Widget labels wired from string resources for the structured content renderer. */
@Composable
private fun gerinWidgetLabels(): GerinWidgetLabels = GerinWidgetLabels(
    spaceSection = stringResource(R.string.gerin_widget_space_section),
    spacePublic = stringResource(R.string.gerin_widget_space_public),
    spacePrivate = stringResource(R.string.gerin_widget_space_private),
    openSpace = stringResource(R.string.gerin_widget_open_space),
    emptyCard = stringResource(R.string.gerin_widget_empty_card),
    emptyTasks = stringResource(R.string.gerin_widget_empty_tasks),
    emptyChart = stringResource(R.string.gerin_widget_empty_chart),
    emptyProsCons = stringResource(R.string.gerin_widget_empty_pros_cons),
    pros = stringResource(R.string.gerin_widget_pros),
    cons = stringResource(R.string.gerin_widget_cons),
)

/** Preview viewer labels wired from string resources. */
@Composable
private fun gerinPreviewLabels(): GerinPreviewLabels {
    val context = LocalContext.current
    return GerinPreviewLabels(
        loading = stringResource(R.string.gerin_preview_loading),
        retry = stringResource(R.string.common_retry),
        openOriginal = stringResource(R.string.gerin_preview_open_original),
        previousPage = stringResource(R.string.gerin_preview_previous_page),
        nextPage = stringResource(R.string.gerin_preview_next_page),
        errorText = { code -> previewErrorText(context, code) },
        pageIndicator = { current, total ->
            context.getString(R.string.gerin_preview_page_indicator, current, total)
        },
    )
}

/** Maps a stable preview error code to a human-readable message. */
private fun previewErrorText(context: Context, code: String): String = context.getString(
    when (code) {
        GerinPreviewContract.ERROR_TOO_LARGE -> R.string.gerin_preview_error_too_large
        GerinPreviewContract.ERROR_UNSUPPORTED -> R.string.gerin_preview_error_unsupported
        GerinPreviewContract.ERROR_FAILED -> R.string.gerin_preview_error_failed
        GerinPreviewContract.ERROR_PAGE_NOT_FOUND -> R.string.gerin_preview_error_page_not_found
        GerinPreviewContract.ERROR_FILE_NOT_FOUND -> R.string.gerin_preview_error_file_not_found
        GerinPreviewContract.ERROR_SCOPE_DENIED -> R.string.gerin_preview_error_scope_denied
        GerinPreviewContract.ERROR_DECODE -> R.string.gerin_preview_error_decode
        "NOT_PAIRED" -> R.string.gerin_preview_error_not_paired
        "PREVIEW_CONTRACT_ERROR" -> R.string.gerin_preview_error_contract
        "PREVIEW_INVALID_REQUEST" -> R.string.gerin_preview_error_invalid_request
        "PREVIEW_NETWORK_ERROR" -> R.string.gerin_preview_error_network
        else -> R.string.gerin_preview_error_generic
    },
)

/** Small load-older-messages / retry row shown above the message list. */
@Composable
private fun AgentHistoryRow(
    busy: Boolean,
    hasError: Boolean,
    onLoad: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (hasError) {
            Text(
                text = stringResource(R.string.gerin_history_error),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.weight(1f),
            )
        }
        GlassTextButton(
            text = stringResource(
                if (hasError) R.string.common_retry else R.string.gerin_history_load_more
            ),
            onClick = onLoad,
            enabled = !busy,
        )
    }
}

/** Tool chips echoed on a received agent message. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AgentReadOnlyToolChips(
    tools: List<AgentTool>,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = stringResource(R.string.gerin_message_tools_label),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(HertzDimensions.GridMedium),
            verticalArrangement = Arrangement.spacedBy(HertzDimensions.GridMedium),
            modifier = Modifier.padding(top = HertzDimensions.Grid),
        ) {
            tools.forEach { tool ->
                GlassSurface(
                    shape = HertzShapes.Pill,
                    fill = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                    shadowElevation = HertzDimensions.NoElevation,
                ) {
                    Row(
                        modifier = Modifier.padding(
                            horizontal = HertzDimensions.GridLarge,
                            vertical = HertzDimensions.GridMedium,
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(HertzDimensions.GridMedium),
                    ) {
                        Icon(
                            imageVector = when (tool.type) {
                                "space" -> HertzIcons.Spaces
                                "office" -> HertzIcons.Office
                                "video" -> HertzIcons.Video
                                else -> HertzIcons.MiniApps
                            },
                            contentDescription = null,
                            tint = HertzGlass.contentOnGlass(),
                            modifier = Modifier.size(HertzDimensions.ControlIconSize),
                        )
                        Text(
                            text = tool.name,
                            style = MaterialTheme.typography.labelMedium,
                            color = HertzGlass.contentOnGlass(),
                        )
                    }
                }
            }
        }
    }
}
