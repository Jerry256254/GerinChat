package cz.kuclab.hertzchat.ui.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import coil.compose.AsyncImage
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.data.model.PayloadKind
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzIcons
import cz.kuclab.hertzchat.ui.theme.HertzMotion
import cz.kuclab.hertzchat.ui.theme.HertzShapes
import java.io.File

/** One staged attachment: picked (or photographed) but not sent yet - it only goes out with the send button. */
data class PendingAttachment(
    /** Staged bytes live in a temp file rather than in memory - a photo burst must not blow the heap. */
    val file: File,
    val mimeType: String,
    val kind: PayloadKind,
    val fileName: String?,
)

/** Horizontal staged attachments with an unclipped, 48 dp remove target. */
@Composable
fun PendingAttachmentsTray(
    attachments: List<PendingAttachment>,
    onRemove: (PendingAttachment) -> Unit,
    modifier: Modifier = Modifier,
) {
    var shown by remember { mutableStateOf(attachments) }
    SideEffect {
        if (attachments.isNotEmpty()) shown = attachments
    }
    AnimatedVisibility(
        visible = attachments.isNotEmpty(),
        enter = fadeIn(animationSpec = HertzMotion.overlayEnterSpec()) +
            expandVertically(animationSpec = HertzMotion.overlayEnterSpec(), expandFrom = Alignment.Bottom),
        exit = fadeOut(animationSpec = HertzMotion.overlayExitSpec()) +
            shrinkVertically(animationSpec = HertzMotion.overlayExitSpec(), shrinkTowards = Alignment.Bottom),
    ) {
    HertzListHost {
    androidx.compose.foundation.lazy.LazyRow(
        modifier = modifier.fillMaxWidth().padding(horizontal = HertzDimensions.BarHorizontalPadding),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(HertzDimensions.ControlGap),
    ) {
        items(shown, key = { it.file.absolutePath }) { attachment ->
            Box(modifier = hertzAnimateItem()) {
            HertzListAppear {
            Box(modifier = Modifier.size(HertzDimensions.AttachmentThumbnailSize)) {
                // Only the thumbnail is clipped. The remove control is a sibling,
                // so the rounded image frame can never cut off its icon or hit box.
                GlassSurface(
                    modifier = Modifier.matchParentSize(),
                    shape = HertzShapes.Media,
                    shadowElevation = HertzDimensions.NoElevation,
                ) {
                    when (attachment.kind) {
                        PayloadKind.IMAGE -> AsyncImage(
                            model = attachment.file,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.matchParentSize().clip(HertzShapes.Media),
                        )
                        PayloadKind.VIDEO -> {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.matchParentSize()) {
                                Icon(Icons.Filled.Videocam, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                        else -> {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.matchParentSize()) {
                                Icon(Icons.AutoMirrored.Filled.InsertDriveFile, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                            }
                        }
                    }
                    if (attachment.kind == PayloadKind.VIDEO) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.matchParentSize()) {
                            Icon(HertzIcons.Play, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                    }
                    if (attachment.kind != PayloadKind.IMAGE) {
                        Text(
                            attachment.fileName?.take(10) ?: "",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = HertzDimensions.Grid),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                val removeInteraction = remember { MutableInteractionSource() }
                val removePress = glassPressAlpha(removeInteraction)
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(HertzDimensions.TouchTarget)
                        .glassClickable(
                            interactionSource = removeInteraction,
                            onClick = { onRemove(attachment) },
                        ),
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(HertzDimensions.Grid)
                            .size(HertzDimensions.GridXXLarge)
                            .clip(HertzShapes.Pill)
                            .background(MaterialTheme.colorScheme.error)
                            .background(
                                HertzGlass.contentOnGlass().copy(alpha = 0.15f * removePress),
                                HertzShapes.Pill,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            HertzIcons.Close,
                            contentDescription = stringResource(R.string.attachment_remove),
                            tint = MaterialTheme.colorScheme.onError,
                            modifier = Modifier.size(HertzDimensions.IconSizeSmall),
                        )
                    }
                }
            }
            }
            }
        }
    }
    }
    }
}
