package cz.kuclab.hertzchat.ui.chat

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.data.db.DeliveryState
import cz.kuclab.hertzchat.data.db.LogicalMessageGroup
import cz.kuclab.hertzchat.data.db.MessageEntity
import cz.kuclab.hertzchat.data.db.MessageType
import cz.kuclab.hertzchat.ui.common.AtomSpinner
import cz.kuclab.hertzchat.ui.common.CollapsibleMessageText
import cz.kuclab.hertzchat.ui.common.GlassAvatar
import cz.kuclab.hertzchat.ui.common.GlassSurface
import cz.kuclab.hertzchat.ui.common.HertzGlass
import cz.kuclab.hertzchat.ui.common.highlightQuery
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzShapes

/** Shared 1:1/group renderer. A batch is one bubble and one delivery state, not N independent rows. */
@Composable
fun LogicalMessageBubble(
    group: LogicalMessageGroup,
    showSender: Boolean = false,
    senderNickname: String? = null,
    senderAvatarPath: String? = null,
    searchQuery: String = "",
    currentMatchId: String? = null,
    threadMedia: List<MessageEntity> = emptyList(),
    onDownload: (MessageEntity) -> Unit = {},
    onOpenFile: (MessageEntity) -> Unit = {},
    animatePending: Boolean = true,
    pendingAngle: State<Float>? = null,
    onLongClick: (() -> Unit)? = null,
    /** Optional native renderer used only by the Gerin channel timeline. */
    textRenderer: (@Composable (MessageEntity) -> Unit)? = null,
) {
    val items = group.items
    val first = group.first
    val fromMe = first.fromMe
    val isCurrentMatch = currentMatchId != null && items.any { it.messageId == currentMatchId }
    val bubbleFill = when {
        isCurrentMatch -> HertzGlass.fillRaised()
        fromMe -> HertzGlass.bubbleMine()
        else -> HertzGlass.bubbleTheirs()
    }
    val textColor = when {
        isCurrentMatch -> HertzGlass.contentOnGlass()
        fromMe -> HertzGlass.contentOnGlass()
        else -> HertzGlass.contentOnGlass()
    }
    val bubbleShape = if (fromMe) HertzShapes.BubbleMine else HertzShapes.BubbleTheirs
    val isBatch = first.batchId != null || items.size > 1

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (fromMe) Alignment.End else Alignment.Start,
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            if (showSender && !fromMe) {
                GlassAvatar(
                    nickname = senderNickname.orEmpty(),
                    avatarPath = senderAvatarPath,
                    modifier = Modifier.padding(end = HertzDimensions.GridMedium),
                    size = HertzDimensions.AvatarSizeTiny,
                )
            }
            Column(horizontalAlignment = if (fromMe) Alignment.End else Alignment.Start) {
                if (showSender && !fromMe) {
                    Text(
                        senderNickname.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = HertzGlass.accentText(),
                        modifier = Modifier.padding(bottom = HertzDimensions.Grid),
                    )
                }
                if (isBatch) {
                    BatchBubble(
                        items = items,
                        fill = bubbleFill,
                        shape = bubbleShape,
                        textColor = textColor,
                        searchQuery = searchQuery,
                        onDownload = onDownload,
                        onOpenFile = onOpenFile,
                        onLongClick = onLongClick,
                        textRenderer = textRenderer,
                        fromMe = fromMe,
                    )
                } else {
                    SingleBubble(
                        message = first,
                        fill = bubbleFill,
                        shape = bubbleShape,
                        textColor = textColor,
                        searchQuery = searchQuery,
                        threadMedia = threadMedia,
                        onDownload = onDownload,
                        onOpenFile = onOpenFile,
                        onLongClick = onLongClick,
                        textRenderer = textRenderer,
                    )
                }
            }
        }
        DeliveryIndicator(items = items, fromMe = fromMe, animatePending = animatePending, pendingAngle = pendingAngle)
    }
}

@Composable
private fun SingleBubble(
    message: MessageEntity,
    fill: Color,
    shape: androidx.compose.ui.graphics.Shape,
    textColor: Color,
    searchQuery: String,
    threadMedia: List<MessageEntity>,
    onDownload: (MessageEntity) -> Unit,
    onOpenFile: (MessageEntity) -> Unit,
    onLongClick: (() -> Unit)? = null,
    textRenderer: (@Composable (MessageEntity) -> Unit)? = null,
) {
    when (message.type) {
        MessageType.TEXT -> GlassSurface(
            shape = shape,
            fill = fill,
            shadowElevation = HertzDimensions.NoElevation,
            onLongClick = onLongClick,
            modifier = Modifier.widthIn(
                min = singleBubbleMinWidth(message.type),
                max = HertzDimensions.MessageBubbleMaxWidth,
            ),
        ) {
            val pad = Modifier.padding(horizontal = HertzDimensions.GridXLarge, vertical = HertzDimensions.GridMedium)
            if (textRenderer != null) {
                Box(modifier = pad) { textRenderer(message) }
            } else if (searchQuery.isBlank()) {
                CollapsibleMessageText(message.text.orEmpty(), color = textColor, modifier = pad)
            } else {
                Text(highlightQuery(message.text.orEmpty(), searchQuery), color = textColor, modifier = pad)
            }
        }
        MessageType.IMAGE -> ImageBubble(
            message = message,
            threadMedia = threadMedia.ifEmpty { listOf(message) },
            mediaIndex = threadMedia.indexOfFirst { it.messageId == message.messageId }.coerceAtLeast(0),
            onDownload = onDownload,
        )
        MessageType.VIDEO -> VideoBubble(
            message = message,
            threadMedia = threadMedia.ifEmpty { listOf(message) },
            mediaIndex = threadMedia.indexOfFirst { it.messageId == message.messageId }.coerceAtLeast(0),
            onDownload = onDownload,
        )
        MessageType.VOICE -> GlassSurface(
            shape = shape,
            fill = fill,
            shadowElevation = HertzDimensions.NoElevation,
            modifier = Modifier.widthIn(
                min = singleBubbleMinWidth(message.type),
                max = HertzDimensions.MessageBubbleMaxWidth,
            ),
        ) {
            VoiceBubble(message, onSurface = textColor, accent = textColor, onDownload = onDownload)
        }
        MessageType.FILE -> FileBubble(
            message = message,
            onSurface = textColor,
            onOpenFile = onOpenFile,
            onDownload = onDownload,
            fill = fill,
            onLongClick = onLongClick,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun BatchBubble(
    items: List<MessageEntity>,
    fill: Color,
    shape: androidx.compose.ui.graphics.Shape,
    textColor: Color,
    searchQuery: String,
    onDownload: (MessageEntity) -> Unit,
    onOpenFile: (MessageEntity) -> Unit,
    onLongClick: (() -> Unit)? = null,
    textRenderer: (@Composable (MessageEntity) -> Unit)? = null,
    fromMe: Boolean = false,
) {
    val media = items.filter { it.type == MessageType.IMAGE || it.type == MessageType.VIDEO }
    val textItems = items.filter {
        it.type == MessageType.TEXT && (textRenderer != null || !it.text.isNullOrBlank())
    }
    val files = items.filter { it.type == MessageType.FILE }
    val voices = items.filter { it.type == MessageType.VOICE }
    val filesOnly = media.isEmpty() && textItems.isEmpty() && voices.isEmpty() && files.isNotEmpty()
    if (filesOnly) {
        FilePillRow(
            files = files,
            fill = fill,
            textColor = textColor,
            fromMe = fromMe,
            onDownload = onDownload,
            onOpenFile = onOpenFile,
            onLongClick = onLongClick,
        )
        return
    }
    GlassSurface(
        shape = shape,
        fill = fill,
        shadowElevation = HertzDimensions.NoElevation,
        onLongClick = onLongClick,
        modifier = Modifier.widthIn(
            min = batchBubbleMinWidth(
                hasMedia = media.isNotEmpty(),
                hasText = textItems.isNotEmpty(),
                hasAttachments = files.isNotEmpty() || voices.isNotEmpty(),
            ),
            max = HertzDimensions.MessageBubbleMaxWidth,
        ),
    ) {
        Column {
            if (media.isNotEmpty()) {
                Column(modifier = Modifier.padding(HertzDimensions.GridMedium)) {
                    val pagerState = rememberPagerState(pageCount = { media.size })
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.size(HertzDimensions.MediaBubbleSize),
                        pageSpacing = HertzDimensions.GridMedium,
                    ) { page ->
                        val message = media[page]
                        // The page, not a fixed-size child, owns the available size.
                        // This prevents pageSpacing from clipping a 220dp thumbnail.
                        Box(modifier = Modifier.fillMaxSize()) {
                            when (message.type) {
                                MessageType.IMAGE -> ImageBubble(
                                    message = message,
                                    threadMedia = media,
                                    mediaIndex = page,
                                    onDownload = onDownload,
                                    shape = HertzShapes.CardInner,
                                    showEdge = false,
                                    modifier = Modifier.fillMaxSize(),
                                )
                                MessageType.VIDEO -> VideoBubble(
                                    message = message,
                                    threadMedia = media,
                                    mediaIndex = page,
                                    onDownload = onDownload,
                                    shape = HertzShapes.CardInner,
                                    showEdge = false,
                                    modifier = Modifier.fillMaxSize(),
                                )
                                else -> Unit
                            }
                        }
                    }
                    if (media.size > 1) {
                        Text(
                            "${pagerState.currentPage + 1}/${media.size}",
                            style = MaterialTheme.typography.labelSmall,
                            color = textColor.copy(alpha = 0.75f),
                            modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = HertzDimensions.Grid),
                        )
                    }
                }
            }
            textItems.forEach { message ->
                val pad = Modifier.padding(horizontal = HertzDimensions.GridXLarge, vertical = HertzDimensions.GridMedium)
                if (textRenderer != null) {
                    Box(modifier = pad) { textRenderer(message) }
                } else if (searchQuery.isBlank()) {
                    CollapsibleMessageText(message.text.orEmpty(), color = textColor, modifier = pad)
                } else {
                    Text(highlightQuery(message.text.orEmpty(), searchQuery), color = textColor, modifier = pad)
                }
            }
            voices.forEach { message ->
                VoiceBubble(message, textColor, textColor, onDownload)
            }
            if (files.isNotEmpty()) {
                FilePillRow(
                    files = files,
                    fill = textColor.copy(alpha = 0.12f),
                    textColor = textColor,
                    fromMe = fromMe,
                    onDownload = onDownload,
                    onOpenFile = onOpenFile,
                    onLongClick = onLongClick,
                    modifier = Modifier.padding(HertzDimensions.GridMedium),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilePillRow(
    files: List<MessageEntity>,
    fill: Color,
    textColor: Color,
    fromMe: Boolean,
    onDownload: (MessageEntity) -> Unit,
    onOpenFile: (MessageEntity) -> Unit,
    onLongClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier.widthIn(max = HertzDimensions.MessageBubbleMaxWidth),
        horizontalArrangement = Arrangement.spacedBy(
            HertzDimensions.ControlGap,
            if (fromMe) Alignment.End else Alignment.Start,
        ),
        verticalArrangement = Arrangement.spacedBy(HertzDimensions.ControlGap),
    ) {
        files.forEach { message ->
            FileBubble(
                message = message,
                onSurface = textColor,
                onOpenFile = onOpenFile,
                onDownload = onDownload,
                fill = fill,
                onLongClick = onLongClick,
            )
        }
    }
}

internal fun singleBubbleMinWidth(type: MessageType): Dp =
    if (type == MessageType.VOICE) {
        HertzDimensions.AttachmentBubbleMinWidth
    } else {
        HertzDimensions.MessageBubbleMinWidth
    }

internal fun batchBubbleMinWidth(hasMedia: Boolean, hasText: Boolean, hasAttachments: Boolean): Dp =
    if (!hasMedia && !hasText && hasAttachments) {
        HertzDimensions.MessageBubbleMinWidth
    } else {
        HertzDimensions.MessageBubbleMinWidth
    }

internal fun privateDeliveryState(items: List<MessageEntity>): DeliveryState = when {
    items.any { it.deliveryState == DeliveryState.PENDING || it.deliveryState == DeliveryState.SENDING } -> DeliveryState.PENDING
    items.any { it.deliveryState == DeliveryState.FAILED } -> DeliveryState.FAILED
    else -> DeliveryState.SENT
}

internal fun deliveryIndicatorVisible(state: DeliveryState): Boolean =
    state == DeliveryState.PENDING || state == DeliveryState.SENDING

@Composable
private fun DeliveryIndicator(items: List<MessageEntity>, fromMe: Boolean, animatePending: Boolean, pendingAngle: State<Float>?) {
    if (!fromMe) return
    val state = privateDeliveryState(items)
    // Privacy and visual calm: no sent, delivered, read or failed glyphs.
    // Only active work gets an indicator, and every other state consumes no space.
    if (!deliveryIndicatorVisible(state)) return
    val description = stringResource(R.string.message_sending)
    AtomSpinner(
        color = HertzGlass.contentOnGlass().copy(alpha = 0.65f),
        size = HertzDimensions.IconSizeSmall,
        modifier = Modifier
            .padding(top = HertzDimensions.Grid, bottom = HertzDimensions.Grid)
            .semantics { contentDescription = description },
        animated = animatePending,
        angleOverride = pendingAngle,
    )
}
