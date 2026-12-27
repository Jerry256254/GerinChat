package cz.kuclab.hertzchat.ui.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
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

/** Staged attachments as compact pills that wrap onto the next row when needed. */
@OptIn(ExperimentalLayoutApi::class)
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
            FlowRow(
                modifier = modifier
                    .fillMaxWidth()
                    .padding(horizontal = HertzDimensions.BarHorizontalPadding),
                horizontalArrangement = Arrangement.spacedBy(HertzDimensions.ControlGap),
                verticalArrangement = Arrangement.spacedBy(HertzDimensions.ControlGap),
            ) {
                shown.forEach { attachment ->
                    HertzListAppear {
                        HertzCompactPill(
                            text = attachment.fileName?.takeIf { it.isNotBlank() }
                                ?: stringResource(R.string.common_file),
                            leading = {
                                when (attachment.kind) {
                                    PayloadKind.IMAGE -> AsyncImage(
                                        model = attachment.file,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(HertzDimensions.CompactPillThumb)
                                            .clip(HertzShapes.Pill),
                                    )
                                    PayloadKind.VIDEO -> Icon(
                                        HertzIcons.Video,
                                        contentDescription = null,
                                        tint = HertzGlass.contentOnGlass(),
                                        modifier = Modifier.size(HertzDimensions.CompactPillIcon),
                                    )
                                    else -> Icon(
                                        HertzIcons.Files,
                                        contentDescription = null,
                                        tint = HertzGlass.contentOnGlass(),
                                        modifier = Modifier.size(HertzDimensions.CompactPillIcon),
                                    )
                                }
                            },
                            trailingIcon = HertzIcons.Close,
                            trailingDescription = stringResource(R.string.attachment_remove),
                            onTrailingClick = { onRemove(attachment) },
                            fill = HertzGlass.fillPinned(),
                        )
                    }
                }
            }
        }
    }
}
