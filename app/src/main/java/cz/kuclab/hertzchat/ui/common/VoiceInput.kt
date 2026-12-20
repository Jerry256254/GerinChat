package cz.kuclab.hertzchat.ui.common

import android.media.MediaPlayer
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import cz.kuclab.hertzchat.ui.theme.HertzIcons
import cz.kuclab.hertzchat.ui.theme.HertzShapes
import java.io.File
import kotlinx.coroutines.delay

/**
 * The mic button inside the input pill: press-and-hold to record, release to stop.
 * Glass at rest, solid red the moment the press lands. Nothing is ever sent
 * automatically - the finished clip lands in the pill's preview, where it can be
 * played back, deleted, or sent.
 */
@Composable
fun HoldToRecordButton(
    onPressStart: () -> Boolean,
    onPressEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var held by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val fill = if (held) MaterialTheme.colorScheme.error else HertzGlass.fill()
    val iconTint = if (held) MaterialTheme.colorScheme.onError else HertzGlass.contentOnGlass()
    // A plain Box on purpose: nesting detectTapGestures around IconButton's own
    // clickable lets the inner clickable swallow the press, so holding the mic
    // silently did nothing. The single pointerInput here is the only consumer.
    // The held state is color-only - the button is never scaled or deformed.
    // The outer box and visible disc share the same 48dp target as attach/send.
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(48.dp)
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        if (onPressStart()) {
                            held = true
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            try {
                                tryAwaitRelease()
                            } finally {
                                // The press scope can be cancelled without a release
                                // (window focus lost, navigation) - the recorder must
                                // still stop, or it records forever in a stuck UI.
                                held = false
                                onPressEnd()
                            }
                        }
                    },
                )
            },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(48.dp)
                .clip(HertzShapes.Pill)
                .background(fill)
                .glassEdge(HertzShapes.Pill),
        ) {
            // Same 22dp as every other circle glyph - the 24dp default sat visibly
            // heavier than its attach/send siblings.
            Icon(HertzIcons.Mic, contentDescription = "Podrž pro nahrání hlasovky", tint = iconTint, modifier = Modifier.size(22.dp))
        }
    }
}

/**
 * The pill's center while the mic is held: audio strands streaming with the
 * live mic level, plus elapsed time and a hint that releasing stops (not
 * sends). Surface-less - the pill behind it is the surface.
 *
 * A single fixed-height row, deliberately shorter than the 48dp end targets:
 * the pill keeps the exact size it had before the press landed instead of
 * jumping taller the moment recording starts.
 */
@Composable
fun VoiceRecordingContent(elapsedMs: Long, level: Float, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().height(32.dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Strands(
            level = level,
            color = MaterialTheme.colorScheme.error,
            // At rest the infinite phase stops: when the mic picks up no signal the
            // level sits at zero and the strands hold the static level-driven
            // waveform. endRecording() zeroes the level too, so the strands are
            // guaranteed to stop the moment recording ends, not drift forever.
            active = level > 0f,
            modifier = Modifier.weight(1f).height(24.dp),
        )
        Text(
            "${formatVoiceDuration(elapsedMs)} (pusť)",
            style = MaterialTheme.typography.labelSmall,
            color = HertzGlass.contentOnGlass().copy(alpha = 0.7f),
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

/**
 * The recorded-but-unsent clip as the pill's center: play/pause with scrub, the
 * duration, and delete. Surface-less - the pill behind it is the surface, and
 * sending stays on the pill's send button beside this preview.
 *
 * Capped at exactly the 48dp end targets: both controls are glass clickable
 * Boxes (shared no-ripple clickable, short press tint, instant focus ring) so
 * their accessible target stays 48dp around a smaller glyph, and the
 * row never exceeds the island's 48dp minimum. The slider keeps its own 48dp
 * target without stretching the island.
 */
@Composable
fun VoicePreviewContent(
    file: File,
    durationMs: Long,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val player = remember(file) { MediaPlayer() }
    var isPlaying by remember { mutableStateOf(false) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var prepared by remember { mutableStateOf(false) }
    var preparing by remember { mutableStateOf(false) }

    DisposableEffect(file) {
        // prepareAsync reports through these listeners: the click handler never
        // blocks on a synchronous prepare(), and playback starts in onPrepared.
        player.setOnPreparedListener {
            prepared = true
            preparing = false
            runCatching {
                player.seekTo(positionMs.toInt().coerceAtMost(durationMs.toInt()))
                player.start()
            }
            isPlaying = true
        }
        player.setOnCompletionListener {
            isPlaying = false
            positionMs = 0L
        }
        player.setOnErrorListener { _, _, _ ->
            prepared = false
            preparing = false
            isPlaying = false
            positionMs = 0L
            true
        }
        onDispose {
            runCatching { player.release() }
        }
    }

    LaunchedEffect(isPlaying) {
        while (isPlaying) {
            positionMs = runCatching { player.currentPosition.toLong() }.getOrDefault(positionMs)
            delay(200)
        }
    }

    fun toggle() {
        if (isPlaying) {
            runCatching { player.pause() }
            isPlaying = false
        } else if (prepared) {
            runCatching {
                player.seekTo(positionMs.toInt().coerceAtMost(durationMs.toInt()))
                player.start()
            }
            isPlaying = true
        } else if (!preparing) {
            // First play of this clip: prepare asynchronously on the player's own
            // thread; onPrepared seeks to the scrub position and starts playback.
            preparing = true
            runCatching {
                player.reset()
                player.setDataSource(file.absolutePath)
                player.prepareAsync()
            }.onFailure {
                preparing = false
            }
        }
    }

    Row(
        modifier = modifier.fillMaxWidth().height(48.dp).padding(end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val deleteInteraction = remember { MutableInteractionSource() }
        val deletePress = glassPressAlpha(deleteInteraction)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(48.dp)
                .clip(HertzShapes.Pill)
                .glassClickable(
                    interactionSource = deleteInteraction,
                    onClick = {
                        if (isPlaying) {
                            runCatching { player.pause() }
                            isPlaying = false
                        }
                        onDelete()
                    },
                )
                .glassEdge(HertzShapes.Pill, deleteInteraction),
        ) {
            Icon(
                HertzIcons.Delete,
                contentDescription = "Smazat nahrávku",
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(20.dp),
            )
            if (deletePress > 0f) {
                Box(Modifier.matchParentSize().background(HertzGlass.contentOnGlass().copy(alpha = 0.10f * deletePress), HertzShapes.Pill))
            }
        }
        val playInteraction = remember { MutableInteractionSource() }
        val playPress = glassPressAlpha(playInteraction)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(48.dp)
                .clip(HertzShapes.Pill)
                .glassClickable(interactionSource = playInteraction, onClick = { toggle() })
                .glassEdge(HertzShapes.Pill, playInteraction),
        ) {
            Icon(
                if (isPlaying) HertzIcons.Pause else HertzIcons.Play,
                contentDescription = if (isPlaying) "Pozastavit" else "Přehrát",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
            if (playPress > 0f) {
                Box(Modifier.matchParentSize().background(HertzGlass.contentOnGlass().copy(alpha = 0.10f * playPress), HertzShapes.Pill))
            }
        }
        Slider(
            value = positionMs.toFloat().coerceIn(0f, durationMs.toFloat().coerceAtLeast(1f)),
            onValueChange = {
                positionMs = it.toLong()
                if (prepared) runCatching { player.seekTo(it.toInt()) }
            },
            valueRange = 0f..durationMs.toFloat().coerceAtLeast(1f),
            modifier = Modifier.weight(1f),
        )
        Text(
            formatVoiceDuration(durationMs),
            style = MaterialTheme.typography.labelSmall,
            color = HertzGlass.contentOnGlass().copy(alpha = 0.7f),
            modifier = Modifier.padding(horizontal = 8.dp),
        )
    }
}

fun formatVoiceDuration(ms: Long): String {
    val seconds = (ms / 1000).toInt()
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}
