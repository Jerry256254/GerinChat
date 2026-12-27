package cz.kuclab.hertzchat.ui.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzIcons
import cz.kuclab.hertzchat.ui.theme.HertzMotion
import cz.kuclab.hertzchat.ui.theme.HertzShapes
import dev.chrisbanes.haze.HazeState
import java.io.File

/**
 * The shared message composer for 1:1 and group threads: one floating glass
 * island (same frosted material as the top bar) with messages scrolling
 * behind it. The row is fully symmetric - a 48dp touch target on each end
 * (attach left, send/mic right) around a smaller visual circle, with the text
 * in the middle. The island is 56dp tall: 48dp touch targets stay fixed around
 * 40dp visual discs, with a 4dp touch inset (8dp visual inset) from the pill. Only the
 * center swaps between the text field, the recording indicator and the voice preview; the action slot is the same
 * composition in every mode, so a press-and-hold recording survives the
 * center swapping underneath the finger instead of being disposed mid-press.
 *
 * The two end circles never move: they sit at the island's bottom edge, so a
 * growing paragraph pushes the island's top up while the buttons stay exactly
 * where the thumb expects them. Only the text center rides vertically.
 */
@Composable
fun ThreadInputBar(
    draft: String,
    onDraftChange: (String) -> Unit,
    placeholder: String,
    leading: (@Composable () -> Unit)?,
    attachments: List<PendingAttachment>,
    onRemoveAttachment: (PendingAttachment) -> Unit,
    isRecording: Boolean,
    recordElapsedMs: Long,
    recordLevel: Float,
    pendingVoice: Pair<File, Long>?,
    onDeleteVoice: () -> Unit,
    onSend: () -> Unit,
    micButton: @Composable () -> Unit,
    /** Optional host-specific action (Gerin Stop); null preserves the shared send/mic behavior. */
    trailingAction: (@Composable () -> Unit)? = null,
    /** Agent channels are text/file only; existing P2P threads keep the microphone default. */
    showMicrophone: Boolean = true,
    hazeState: HazeState? = null,
    modifier: Modifier = Modifier,
    scrollDownVisible: Boolean = false,
    onScrollDown: (() -> Unit)? = null,
) {
    val canSend = pendingVoice != null || draft.isNotBlank() || attachments.isNotEmpty()
    val textMode = pendingVoice == null && !isRecording
    val voiceMode = !textMode
    // The field keeps its own interaction source for text semantics and the cursor.
    // The island deliberately does not consume it: touching to type must not recolor
    // or thicken the composer's resting hairline.
    val fieldInteractionSource = remember { MutableInteractionSource() }
    // A lone line is a pill; a paragraph becomes a rounded sheet instead of a
    // stretched broken sausage - the radius stays fixed while the island grows.
    val islandShape = if (textMode && isSheetIsland(draft)) {
        HertzShapes.InputSheet
    } else {
        HertzShapes.Pill
    }
    // No navigationBarsPadding: both host screens sit inside Scaffold content,
    // which already offsets for the nav bar - adding it again floated the whole
    // island a nav-bar-height above the thread's bottom clearance and the newest
    // message hid underneath it, unreachable by scrolling.
    // IME inset is owned once by the host thread's root Box, not here and
    // again on the LazyColumn; this keeps the island and list in lockstep.
    Column(modifier = modifier.fillMaxWidth()) {
        PendingAttachmentsTray(
            attachments = attachments,
            onRemove = onRemoveAttachment,
            modifier = Modifier.padding(
                bottom = if (attachments.isEmpty()) HertzDimensions.NoSpace else HertzDimensions.GridMedium,
            ),
        )
        // The scroll-down dot lives in this column (not in a Scaffold FAB slot),
        // so it rides exactly above the send circle using the same measured
        // center geometry, and lifts with the island above the keyboard.
        AnimatedVisibility(
            visible = scrollDownVisible && onScrollDown != null,
            enter = fadeIn(animationSpec = HertzMotion.overlayEnterSpec()) +
                expandVertically(animationSpec = HertzMotion.overlayEnterSpec(), expandFrom = Alignment.Bottom),
            exit = fadeOut(animationSpec = HertzMotion.overlayExitSpec()) +
                shrinkVertically(animationSpec = HertzMotion.overlayExitSpec(), shrinkTowards = Alignment.Bottom),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        end = composerScrollDownEndPadding(),
                        bottom = HertzDimensions.BarVerticalPadding,
                    ),
                horizontalArrangement = Arrangement.End,
            ) {
                GlassCircleButton(
                    icon = HertzIcons.ScrollDown,
                    contentDescription = stringResource(R.string.common_scroll_down),
                    onClick = { onScrollDown?.invoke() },
                    size = HertzDimensions.TouchTarget,
                    hazeState = hazeState,
                )
            }
        }
        GlassSurface(
            shape = islandShape,
            fill = HertzGlass.fillPinned(),
            // The island changes height immediately with the text. Animating a
            // blurred container would re-render Haze on every frame and can move
            // the action buttons under the finger; continuity comes from the
            // fixed end slots and the shared container motion elsewhere.
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = HertzDimensions.BarHorizontalPadding)
                .padding(bottom = HertzDimensions.BarVerticalPadding),
            hazeState = hazeState,
        ) {
            Row(
                // The 48dp targets and 4dp vertical inset fill the 56dp island;
                // smaller visual discs stay centered without moving the hit areas.
                modifier = Modifier
                    .heightIn(min = HertzDimensions.ComposerBarHeight)
                    .padding(
                        horizontal = HertzDimensions.ComposerRowHorizontalPadding,
                        vertical = HertzDimensions.Grid,
                    ),
                verticalAlignment = Alignment.Bottom,
            ) {
                if (!voiceMode) {
                    if (leading != null) {
                        Box(modifier = Modifier.size(HertzDimensions.TouchTarget), contentAlignment = Alignment.Center) {
                            leading()
                        }
                    } else {
                        Box(modifier = Modifier.size(HertzDimensions.GridMedium))
                    }
                }
                // Outer padding shrinks by 4dp and this inner gap grows by 4dp:
                // side icons move outward while the text keeps its exact position.
                // The only child that stays centered: the circles around it are
                // bottom-anchored, so this override keeps single-line text sitting
                // in the pill's middle while paragraphs fill the grown sheet.
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .align(Alignment.CenterVertically)
                        .padding(start = if (voiceMode) HertzDimensions.GridMedium else HertzDimensions.GridLarge),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    // The field stays composed (and focused) in every mode - it is
                    // only hidden, never removed - so recording with the keyboard
                    // open doesn't drop the keyboard or jump the layout mid-press.
                    // The overlay covers it fully, so stray taps can't land in it.
                    BasicTextField(
                        value = draft,
                        onValueChange = { onDraftChange(capitalizeChatDraft(it)) },
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = HertzDimensions.Grid)
                            .alpha(if (textMode) 1f else 0f),
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = HertzGlass.contentOnGlass(),
                        ),
                        // Keep the empty focused composer identical to its resting
                        // placeholder. A visible caret appears only after typing.
                        cursorBrush = SolidColor(
                            if (draft.isEmpty()) Color.Transparent else HertzGlass.contentOnGlass(),
                        ),
                        maxLines = 5,
                        interactionSource = fieldInteractionSource,
                        decorationBox = { innerTextField ->
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                if (draft.isEmpty()) {
                                    Text(
                                        placeholder,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = HertzGlass.contentOnGlass().copy(alpha = 0.55f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Start,
                                    )
                                }
                                innerTextField()
                            }
                        },
                    )
                    when {
                        pendingVoice != null -> VoicePreviewContent(
                            file = pendingVoice.first,
                            durationMs = pendingVoice.second,
                            onDelete = onDeleteVoice,
                        )
                        isRecording -> VoiceRecordingContent(elapsedMs = recordElapsedMs, level = recordLevel)
                    }
                }
                Box(
                    modifier = Modifier
                        .padding(start = HertzDimensions.GridLarge)
                        .size(HertzDimensions.TouchTarget),
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        trailingAction != null -> trailingAction()
                        canSend || !showMicrophone -> ChatInputSendButton(
                            onClick = onSend,
                            contentDescription = stringResource(R.string.common_send),
                            enabled = canSend,
                        )
                        else -> micButton()
                    }
                }
            }
        }
    }
}

/**
 * True once the draft outgrows a pill: an explicit line break, or enough
 * characters to wrap past two lines on a phone. Pure so the threshold stays
 * pinned by IslandShapeTest.
 */
internal fun isSheetIsland(draft: String): Boolean = draft.contains('\n') || draft.length > 60

/**
 * Sentence capitalization for the shared message composer. The first letter and
 * the first letter after `.`, `!`, `?` or a line break are uppercased. Length is
 * preserved so the caret does not jump while typing.
 */
internal fun capitalizeChatDraft(text: String, locale: java.util.Locale = java.util.Locale.getDefault()): String {
    if (text.isEmpty()) return text
    val chars = text.toCharArray()
    var capitalizeNext = true
    var changed = false
    for (index in chars.indices) {
        val current = chars[index]
        when {
            capitalizeNext && current.isLetter() -> {
                val titled = current.titlecase(locale)
                if (titled.length == 1 && titled[0] != current) {
                    chars[index] = titled[0]
                    changed = true
                }
                capitalizeNext = false
            }
            current == '.' || current == '!' || current == '?' || current == '\n' -> capitalizeNext = true
            !current.isWhitespace() && current != '"' && current != '\'' && current != '«' &&
                current != '(' && current != '„' && current != '“' -> capitalizeNext = false
        }
    }
    return if (changed) String(chars) else text
}

/** Distance from the screen edge to a composer side icon's logical touch center. */
internal fun composerSideIconCenterFromEdge(rowHorizontalPadding: Dp): Dp =
    HertzDimensions.BarHorizontalPadding + rowHorizontalPadding + HertzDimensions.TouchTarget / 2

/** Keeps scroll-down exactly above send after the side icons move outward. */
internal fun composerScrollDownEndPadding(): Dp =
    composerSideIconCenterFromEdge(HertzDimensions.ComposerRowHorizontalPadding) -
        HertzDimensions.TouchTarget / 2
