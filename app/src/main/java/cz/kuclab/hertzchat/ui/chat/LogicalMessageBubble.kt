package cz.kuclab.hertzchat.ui.chat

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
import cz.kuclab.hertzchat.ui.theme.HertzIcons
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
                    modifier = Modifier.padding(end = 4.dp),
                    size = 20.dp,
                )
            }
            Column {
                if (showSender && !fromMe) {
                    Text(
                        senderNickname.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = HertzGlass.accentText(),
                        modifier = Modifier.padding(start = 4.dp, bottom = 2.dp),
                    )
                }
                Box(
                    modifier = Modifier.fillMaxWidth(0.8f),
                    contentAlignment = if (fromMe) Alignment.CenterEnd else Alignment.CenterStart,
                ) {
                    if (isBatch) {
                        BatchBubble(
                            items = items,
                            fill = bubbleFill,
                            shape = bubbleShape,
                            textColor = textColor,
                            searchQuery = searchQuery,
                            onDownload = onDownload,
                            onOpenFile = onOpenFile,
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
                        )
                    }
                }
            }
        }
        DeliveryIndicator(items = items, fromMe = fromMe, animatePending = animatePending)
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
) {
    when (message.type) {
        MessageType.TEXT -> GlassSurface(
            shape = shape,
            fill = fill,
            shadowElevation = 0.dp,
            modifier = Modifier.widthIn(
                min = HertzDimensions.MessageBubbleMinWidth,
                max = HertzDimensions.MessageBubbleMaxWidth,
            ),
        ) {
            val pad = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
            if (searchQuery.isBlank()) {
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
            shadowElevation = 0.dp,
            modifier = Modifier
                .widthIn(
                    min = HertzDimensions.AttachmentBubbleMinWidth,
                    max = HertzDimensions.MessageBubbleMaxWidth,
                )
                .fillMaxWidth(),
        ) {
            VoiceBubble(message, onSurface = textColor, accent = textColor, onDownload = onDownload)
        }
        MessageType.FILE -> GlassSurface(
            shape = shape,
            fill = fill,
            shadowElevation = 0.dp,
            modifier = Modifier
                .widthIn(
                    min = HertzDimensions.AttachmentBubbleMinWidth,
                    max = HertzDimensions.MessageBubbleMaxWidth,
                )
                .fillMaxWidth(),
        ) {
            FileBubble(message, onSurface = textColor, onOpenFile = onOpenFile, onDownload = onDownload)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BatchBubble(
    items: List<MessageEntity>,
    fill: Color,
    shape: androidx.compose.ui.graphics.Shape,
    textColor: Color,
    searchQuery: String,
    onDownload: (MessageEntity) -> Unit,
    onOpenFile: (MessageEntity) -> Unit,
) {
    val media = items.filter { it.type == MessageType.IMAGE || it.type == MessageType.VIDEO }
    val textItems = items.filter { it.type == MessageType.TEXT && !it.text.isNullOrBlank() }
    val other = items.filter { it.type == MessageType.VOICE || it.type == MessageType.FILE }
    GlassSurface(
        shape = shape,
        fill = fill,
        shadowElevation = 0.dp,
        modifier = Modifier.widthIn(
            min = HertzDimensions.MessageBubbleMinWidth,
            max = HertzDimensions.MessageBubbleMaxWidth,
        ),
    ) {
        Column(modifier = Modifier.padding(if (media.isEmpty()) 0.dp else 6.dp)) {
            if (media.isNotEmpty()) {
                val pagerState = rememberPagerState(pageCount = { media.size })
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.size(HertzDimensions.MediaBubbleSize),
                    pageSpacing = 8.dp,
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
                                modifier = Modifier.fillMaxSize(),
                            )
                            MessageType.VIDEO -> VideoBubble(
                                message = message,
                                threadMedia = media,
                                mediaIndex = page,
                                onDownload = onDownload,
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
                        modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp),
                    )
                }
            }
            textItems.forEach { message ->
                val pad = Modifier.padding(horizontal = 14.dp, vertical = if (media.isEmpty()) 9.dp else 6.dp)
                if (searchQuery.isBlank()) {
                    CollapsibleMessageText(message.text.orEmpty(), color = textColor, modifier = pad)
                } else {
                    Text(highlightQuery(message.text.orEmpty(), searchQuery), color = textColor, modifier = pad)
                }
            }
            other.forEach { message ->
                when (message.type) {
                    MessageType.VOICE -> VoiceBubble(message, textColor, textColor, onDownload)
                    MessageType.FILE -> FileBubble(message, textColor, onOpenFile, onDownload)
                    else -> Unit
                }
            }
        }
    }
}

@Composable
private fun DeliveryIndicator(items: List<MessageEntity>, fromMe: Boolean, animatePending: Boolean) {
    if (!fromMe) return
    val state = when {
        items.any { it.deliveryState == DeliveryState.PENDING || it.deliveryState == DeliveryState.SENDING } -> DeliveryState.PENDING
        items.any { it.deliveryState == DeliveryState.SENT } -> DeliveryState.SENT
        items.any { it.deliveryState == DeliveryState.FAILED } -> DeliveryState.FAILED
        items.all { it.deliveryState == DeliveryState.READ } -> DeliveryState.READ
        else -> DeliveryState.DELIVERED
    }
    val modifier = Modifier.padding(top = 3.dp, bottom = 1.dp, end = 10.dp)
    when (state) {
        DeliveryState.PENDING, DeliveryState.SENDING -> AtomSpinner(
            color = HertzGlass.contentOnGlass().copy(alpha = 0.65f),
            size = 16.dp,
            modifier = modifier,
            animated = animatePending,
        )
        DeliveryState.SENT -> Icon(
            HertzIcons.Check,
            contentDescription = "Odesláno",
            tint = HertzGlass.contentOnGlass().copy(alpha = 0.65f),
            modifier = modifier.size(15.dp),
        )
        DeliveryState.DELIVERED, DeliveryState.READ -> Icon(
            HertzIcons.DoneAll,
            contentDescription = if (state == DeliveryState.READ) "Přečteno" else "Doručeno",
            tint = if (state == DeliveryState.READ) MaterialTheme.colorScheme.primary
            else HertzGlass.contentOnGlass().copy(alpha = 0.65f),
            modifier = modifier.size(16.dp),
        )
        DeliveryState.FAILED -> Icon(
            HertzIcons.ErrorOutline,
            contentDescription = "Odeslání se nezdařilo",
            tint = MaterialTheme.colorScheme.error,
            modifier = modifier.size(16.dp),
        )
    }
}
