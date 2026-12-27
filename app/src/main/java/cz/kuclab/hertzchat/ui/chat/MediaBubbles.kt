package cz.kuclab.hertzchat.ui.chat

import android.media.MediaMetadataRetriever
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.data.db.MessageEntity
import cz.kuclab.hertzchat.data.db.MessageType
import cz.kuclab.hertzchat.ui.file.FilePreviewKind
import cz.kuclab.hertzchat.ui.file.filePreviewKind
import cz.kuclab.hertzchat.ui.common.ClearDialogWindowEffects
import cz.kuclab.hertzchat.ui.common.ExternalChromeBar
import cz.kuclab.hertzchat.ui.common.GlassAmbientBackground
import cz.kuclab.hertzchat.ui.common.GlassCircleButton
import cz.kuclab.hertzchat.ui.common.GlassSnackbarHost
import cz.kuclab.hertzchat.ui.common.HertzGlass
import cz.kuclab.hertzchat.ui.common.HertzScreenAppear
import cz.kuclab.hertzchat.ui.common.MediaViewerNoticeBus
import cz.kuclab.hertzchat.ui.common.Strands
import cz.kuclab.hertzchat.ui.common.glassClickable
import cz.kuclab.hertzchat.ui.common.glassEdge
import cz.kuclab.hertzchat.ui.common.glassFocusRing
import cz.kuclab.hertzchat.ui.common.glassPressAlpha
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzIcons
import cz.kuclab.hertzchat.ui.theme.HertzOnScrim
import cz.kuclab.hertzchat.ui.theme.HertzScrim
import cz.kuclab.hertzchat.ui.theme.HertzShapes
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.haze
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

@Composable
fun ImageBubble(
    message: MessageEntity,
    threadMedia: List<MessageEntity> = listOf(message),
    mediaIndex: Int = 0,
    onDownload: (MessageEntity) -> Unit = {},
    shape: Shape = HertzShapes.Media,
    showEdge: Boolean = true,
    modifier: Modifier = Modifier.size(HertzDimensions.MediaBubbleSize),
) {
    var showViewer by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val press = glassPressAlpha(interactionSource)
    Box(
        modifier = modifier
            .clip(shape)
            .glassClickable(interactionSource = interactionSource, onClick = { showViewer = true })
            .then(
                if (showEdge) Modifier.glassEdge(shape, interactionSource)
                else Modifier.glassFocusRing(shape, interactionSource),
            ),
    ) {
        AsyncImage(
            model = message.mediaPath,
            contentDescription = stringResource(R.string.common_image),
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        // Short glass press tint instead of the removed Material ripple; the
        // viewer still opens on release exactly as before. HertzOnScrim because
        // this surface is always the dark scrim family, in both themes.
        if (press > 0f) {
            Box(Modifier.matchParentSize().background(HertzOnScrim.copy(alpha = 0.08f * press), shape))
        }
        DownloadBadge(onClick = { onDownload(message) }, modifier = Modifier.align(Alignment.BottomEnd))
    }
    if (showViewer) {
        MediaViewerDialog(media = threadMedia, startIndex = mediaIndex, onDownload = onDownload, onDismiss = { showViewer = false })
    }
}

@Composable
fun VideoBubble(
    message: MessageEntity,
    threadMedia: List<MessageEntity> = listOf(message),
    mediaIndex: Int = 0,
    onDownload: (MessageEntity) -> Unit = {},
    shape: Shape = HertzShapes.Media,
    showEdge: Boolean = true,
    modifier: Modifier = Modifier.size(HertzDimensions.MediaBubbleSize),
) {
    var showPlayer by remember { mutableStateOf(false) }
    val frame = rememberVideoFrame(message.mediaPath)
    val interactionSource = remember { MutableInteractionSource() }
    val press = glassPressAlpha(interactionSource)
    Box(
        modifier = modifier
            .clip(shape)
            .background(HertzScrim)
            .glassClickable(interactionSource = interactionSource, onClick = { showPlayer = true })
            .then(
                if (showEdge) Modifier.glassEdge(shape, interactionSource)
                else Modifier.glassFocusRing(shape, interactionSource),
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (frame != null) {
            androidx.compose.foundation.Image(
                bitmap = frame,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(modifier = Modifier.fillMaxSize().background(HertzScrim.copy(alpha = 0.25f)))
        }
        // The bare stroke glyph would drown in a bright thumbnail - a dimmed
        // disc behind it keeps the play button readable on any frame.
        Box(
            modifier = Modifier.size(HertzDimensions.MediaActionContainerSize).background(HertzScrim.copy(alpha = 0.55f), HertzShapes.Pill),
            contentAlignment = Alignment.Center,
        ) {
            Icon(HertzIcons.Play, contentDescription = stringResource(R.string.media_play_video), tint = HertzOnScrim, modifier = Modifier.size(HertzDimensions.IconSizeMedium))
        }
        message.mediaDurationMs?.let { duration ->
            Text(
                formatVoiceDuration(duration),
                color = HertzOnScrim,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(HertzDimensions.GridMedium)
                    .background(HertzScrim.copy(alpha = 0.6f), HertzShapes.Small)
                    .padding(horizontal = HertzDimensions.GridMedium, vertical = HertzDimensions.Grid),
            )
        }
        // Same short press tint as the image bubble; the player still opens on
        // release. No Haze on this surface - it hosts external video frames.
        if (press > 0f) {
            Box(Modifier.matchParentSize().background(HertzOnScrim.copy(alpha = 0.08f * press), shape))
        }
        DownloadBadge(onClick = { onDownload(message) }, modifier = Modifier.align(Alignment.BottomEnd))
    }
    if (showPlayer) {
        MediaViewerDialog(media = threadMedia, startIndex = mediaIndex, onDownload = onDownload, onDismiss = { showPlayer = false })
    }
}

/**
 * Small round download button overlaid on media thumbnails. The clickable area is
 * the full 48dp accessibility minimum; only the visible disc stays small (36dp).
 * Press feedback is the shared glass tint on the disc - never the Material ripple.
 */
@Composable
private fun DownloadBadge(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interactionSource = remember { MutableInteractionSource() }
    val press = glassPressAlpha(interactionSource)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(HertzDimensions.TouchTarget)
            .clip(HertzShapes.Pill)
            .glassClickable(interactionSource = interactionSource, onClick = onClick),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(HertzDimensions.MediaActionIconSize)
                .background(HertzScrim.copy(alpha = 0.55f), HertzShapes.Pill)
                // Gentle press tint on the visible disc only: the 48dp touch
                // target stays invisible and the 36dp disc keeps its size.
                .background(HertzOnScrim.copy(alpha = 0.10f * press), HertzShapes.Pill)
                .glassEdge(HertzShapes.Pill, interactionSource),
        ) {
            Icon(HertzIcons.Download, contentDescription = stringResource(R.string.common_download), tint = HertzOnScrim, modifier = Modifier.size(HertzDimensions.IconSize))
        }
    }
}

@Composable
fun VoiceBubble(message: MessageEntity, onSurface: Color, accent: Color, onDownload: (MessageEntity) -> Unit = {}) {
    var isPlaying by remember { mutableStateOf(false) }
    var preparing by remember { mutableStateOf(false) }
    val player = remember(message.messageId) { android.media.MediaPlayer() }
    val level = playbackLevel(player, isPlaying)

    DisposableEffect(message.messageId) {
        // prepareAsync reports back through these listeners: playback starts in
        // onPrepared, so the click handler never blocks on a synchronous prepare().
        player.setOnPreparedListener {
            preparing = false
            runCatching { player.start() }
            isPlaying = true
        }
        player.setOnCompletionListener { isPlaying = false }
        player.setOnErrorListener { _, _, _ ->
            preparing = false
            isPlaying = false
            true
        }
        onDispose {
            runCatching { player.release() }
        }
    }

    // Both end controls keep a 48dp accessible target around a 22dp glyph.
    // A 12dp/4dp outer inset leaves enough width for the waveform; persistent
    // inner circles are gone and only keyboard focus draws a ring.
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(
            horizontal = HertzDimensions.GridLarge,
            vertical = HertzDimensions.GridMedium,
        ),
    ) {
        val playInteraction = remember { MutableInteractionSource() }
        val playPress = glassPressAlpha(playInteraction)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(HertzDimensions.TouchTarget)
                .glassClickable(
                    interactionSource = playInteraction,
                    onClick = {
                        // Logic unchanged: the icon state flips synchronously in
                        // the click, so play/pause feedback stays immediate.
                        if (isPlaying) {
                            runCatching { player.pause() }
                            isPlaying = false
                        } else if (!preparing) {
                            message.mediaPath?.let { path ->
                                preparing = true
                                runCatching {
                                    player.reset()
                                    player.setDataSource(path)
                                    player.prepareAsync()
                                }.onFailure { preparing = false }
                            }
                        }
                    },
                )
                .glassFocusRing(HertzShapes.Pill, playInteraction),
        ) {
            Icon(
                if (isPlaying) HertzIcons.Pause else HertzIcons.Play,
                contentDescription = if (isPlaying) stringResource(R.string.common_pause) else stringResource(R.string.common_play),
                tint = accent,
                modifier = Modifier.size(HertzDimensions.IconSize),
            )
            if (playPress > 0f) {
                Box(Modifier.matchParentSize().background(accent.copy(alpha = 0.10f * playPress), HertzShapes.Pill))
            }
        }
        // Mirrored 4 dp gaps keep the waveform optically centred between controls.
        Column(modifier = Modifier.padding(horizontal = HertzDimensions.Grid).weight(1f)) {
            Strands(
                level = level,
                color = accent,
                active = isPlaying,
                modifier = Modifier.fillMaxWidth().height(HertzDimensions.VoiceWaveHeight),
            )
            val seconds = ((message.mediaDurationMs ?: 0L) / 1000).toInt()
            Text(
                "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}",
                style = MaterialTheme.typography.labelSmall,
                color = onSurface.copy(alpha = 0.7f),
            )
        }
        val downloadInteraction = remember { MutableInteractionSource() }
        val downloadPress = glassPressAlpha(downloadInteraction)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(HertzDimensions.TouchTarget)
                .glassClickable(interactionSource = downloadInteraction, onClick = { onDownload(message) })
                .glassFocusRing(HertzShapes.Pill, downloadInteraction),
        ) {
            Icon(HertzIcons.Download, contentDescription = stringResource(R.string.media_download_voice), tint = accent, modifier = Modifier.size(HertzDimensions.IconSize))
            if (downloadPress > 0f) {
                Box(Modifier.matchParentSize().background(accent.copy(alpha = 0.10f * downloadPress), HertzShapes.Pill))
            }
        }
    }
}

/**
 * Live playback level 0..1 tapped from the player's own audio session - the
 * bars above follow the actual samples, never a random generator. Without a
 * signal they rest at the deterministic low waveform from VoiceWaveform.
 */
@Composable
private fun playbackLevel(player: android.media.MediaPlayer, playing: Boolean): Float {
    var level by remember { mutableFloatStateOf(0f) }
    val vizHolder = remember { arrayOf<android.media.audiofx.Visualizer?>(null) }

    suspend fun ensureVisualizer() {
        if (vizHolder[0] != null) return
        vizHolder[0] = runCatching {
            val session = player.audioSessionId
            check(session != 0)
            android.media.audiofx.Visualizer(session).apply {
                captureSize = android.media.audiofx.Visualizer.getCaptureSizeRange()[1]
                setDataCaptureListener(
                    object : android.media.audiofx.Visualizer.OnDataCaptureListener {
                        override fun onWaveFormDataCapture(viz: android.media.audiofx.Visualizer?, bytes: ByteArray?, rate: Int) {
                            if (bytes == null || bytes.isEmpty()) return
                            var sum = 0.0
                            for (b in bytes) {
                                val sample = (b.toInt() and 0xFF) - 128
                                sum += sample * sample
                            }
                            val target = (kotlin.math.sqrt(sum / bytes.size) / 128.0).toFloat().coerceIn(0f, 1f)
                            // Fast attack, slow release - the waves punch with
                            // the voice and settle instead of flickering.
                            level = max(target, level * 0.88f)
                        }

                        override fun onFftDataCapture(viz: android.media.audiofx.Visualizer?, bytes: ByteArray?, rate: Int) = Unit
                    },
                    android.media.audiofx.Visualizer.getMaxCaptureRate() / 2,
                    true,
                    false,
                )
            }
        }.getOrNull()
    }

    androidx.compose.runtime.LaunchedEffect(playing) {
        if (playing) ensureVisualizer()
        runCatching { vizHolder[0]?.enabled = playing }
        if (!playing) level = 0f
    }
    DisposableEffect(player) {
        onDispose {
            runCatching {
                vizHolder[0]?.enabled = false
                vizHolder[0]?.release()
            }
            vizHolder[0] = null
        }
    }
    return level
}

/**
 * The fullscreen gallery: swipe horizontally through every photo/video of the thread,
 * pinch or double-tap to zoom photos, videos play inline with controls, and anything
 * can be saved to the device from the top bar.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MediaViewerDialog(
    media: List<MessageEntity>,
    startIndex: Int,
    onDownload: (MessageEntity) -> Unit,
    onDismiss: () -> Unit,
) {
    if (media.isEmpty()) return
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        ClearDialogWindowEffects()
        val snackbar = remember { SnackbarHostState() }
        LaunchedEffect(Unit) {
            MediaViewerNoticeBus.notices.collect { snackbar.showSnackbar(it) }
        }
        val pagerState = rememberPagerState(initialPage = startIndex.coerceIn(media.indices), pageCount = { media.size })
        val hazeStates = remember(media) { mutableMapOf<Int, HazeState>() }
        val blurChrome = media.getOrNull(pagerState.settledPage)?.type?.let { it != MessageType.VIDEO } == true
        val activeHazeState = if (blurChrome) {
            hazeStates.getOrPut(pagerState.settledPage) { HazeState() }
        } else {
            null
        }
        HertzScreenAppear(Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize().background(HertzScrim)) {
            // Never wrap the mixed pager in Haze: video pages host PlayerView.
            // Each ordinary Compose photo page owns one source/state; chrome uses
            // only the settled page, so swipes never stack two frost passes.
            HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
                val item = media[page]
                when (item.type) {
                    MessageType.VIDEO -> ViewerVideoPage(
                        path = item.mediaPath,
                        active = pagerState.currentPage == page,
                    )
                    else -> ViewerImagePage(
                        path = item.mediaPath,
                        hazeState = hazeStates.getOrPut(page) { HazeState() },
                    )
                }
            }
            ExternalChromeBar(
                title = if (media.size > 1) "${pagerState.currentPage + 1} / ${media.size}" else stringResource(R.string.media_viewer_title),
                onBack = onDismiss,
                backContentDescription = stringResource(R.string.common_close),
                backIcon = HertzIcons.Close,
                hazeState = activeHazeState,
                onScrim = activeHazeState == null,
                actions = {
                    GlassCircleButton(
                        icon = HertzIcons.Download,
                        contentDescription = stringResource(R.string.common_download),
                        onClick = { media.getOrNull(pagerState.currentPage)?.let(onDownload) },
                        hazeState = activeHazeState,
                        onScrim = activeHazeState == null,
                    )
                },
                modifier = Modifier.align(Alignment.TopCenter),
            )
            GlassSnackbarHost(
                hostState = snackbar,
                internalBlur = true,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = HertzDimensions.BarContentTop),
            )
        }
        }
    }
}

/** Long-side cap for the fullscreen viewer's bounded image decode. */
private const val VIEWER_IMAGE_MAX_PX = 1280

@Composable
private fun ViewerImagePage(path: String?, hazeState: HazeState) {
    val context = LocalContext.current
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    // Bounded decode, not Size.ORIGINAL: a 48MP photo would otherwise decode in
    // full (~200MB) just to fill a phone screen. A square 1280px target lets Coil
    // downsample any large photo to a sane bitmap while staying crisp on screen
    // and through the 2.5x double-tap zoom. Bubble thumbnails stay downsampled
    // separately by AsyncImage's own view-size resolver.
    val request = remember(path) {
        coil.request.ImageRequest.Builder(context)
            .data(path)
            .size(coil.size.Size(VIEWER_IMAGE_MAX_PX, VIEWER_IMAGE_MAX_PX))
            .build()
    }
    Box(modifier = Modifier.fillMaxSize().haze(hazeState, HertzGlass.hazeStyle())) {
        GlassAmbientBackground()
        AsyncImage(
            model = request,
            contentDescription = stringResource(R.string.media_fullscreen_image),
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offsetX,
                    translationY = offsetY,
                )
                .pointerInput(Unit) {
                    detectTapGestures(
                        onDoubleTap = {
                            if (scale > 1f) {
                                scale = 1f; offsetX = 0f; offsetY = 0f
                            } else {
                                scale = 2.5f
                            }
                        },
                    )
                }
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        scale = max(1f, min(scale * zoom, 5f))
                        if (scale == 1f) {
                            offsetX = 0f; offsetY = 0f
                        } else {
                            offsetX += pan.x; offsetY += pan.y
                        }
                    }
                },
        )
    }
}

@Composable
private fun ViewerVideoPage(path: String?, active: Boolean) {
    val context = LocalContext.current
    // Keyed by path and disposed by player, so swiping a page off screen (or the
    // dialog closing) always releases its ExoPlayer - no leaked players holding
    // decoders and audio focus in the background.
    val exoPlayer = remember(path) {
        ExoPlayer.Builder(context).build().apply {
            path?.let { setMediaItem(MediaItem.fromUri(File(it).toURI().toString())) }
            prepare()
        }
    }
    DisposableEffect(exoPlayer) {
        onDispose { exoPlayer.release() }
    }
    androidx.compose.runtime.LaunchedEffect(active) {
        exoPlayer.playWhenReady = active
        if (!active) exoPlayer.pause()
    }
    AndroidView(
        factory = { PlayerView(it).apply { player = exoPlayer } },
        modifier = Modifier.fillMaxSize(),
    )
}

/**
 * A representative frame of a local video file, decoded once per bubble for the
 * thumbnail. One second in, not at zero - time-zero is a black/blank frame on most
 * encodings. Capped at 720px on the long side: plenty sharp for a 220dp thumbnail,
 * far lighter than a full 4K frame.
 *
 * The decode runs on [Dispatchers.IO] inside [produceState] - MediaMetadataRetriever
 * must never run synchronously in composition. The state stays null while loading
 * and on any error, so the bubble simply shows its play button over black until
 * the frame arrives.
 */
@Composable
private fun rememberVideoFrame(path: String?): ImageBitmap? {
    return produceState<ImageBitmap?>(null, path) {
        value = null
        if (path == null) return@produceState
        value = withContext(Dispatchers.IO) {
            runCatching {
                MediaMetadataRetriever().use { retriever ->
                    retriever.setDataSource(path)
                    val frame = retriever.getFrameAtTime(1_000_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        ?: retriever.getFrameAtTime(0)
                        ?: return@use null
                    val longSide = max(frame.width, frame.height)
                    val capped = if (longSide <= VIDEO_FRAME_MAX_PX) {
                        frame
                    } else {
                        // createScaledBitmap returns a new bitmap here (the dimensions
                        // always differ), so the source is recycled in all outcomes -
                        // also when the scale itself throws.
                        val scale = VIDEO_FRAME_MAX_PX / longSide.toFloat()
                        val w = (frame.width * scale).toInt().coerceAtLeast(1)
                        val h = (frame.height * scale).toInt().coerceAtLeast(1)
                        try {
                            android.graphics.Bitmap.createScaledBitmap(frame, w, h, true)
                        } finally {
                            frame.recycle()
                        }
                    }
                    capped.asImageBitmap()
                }
            }.getOrNull()
        }
    }.value
}

/** Long-side cap for decoded video thumbnails. */
private const val VIDEO_FRAME_MAX_PX = 720

/**
 * A received/sent arbitrary file: name, size, tap to preview in the built-in viewer,
 * and an explicit download button. Files the viewer can't render still offer "open in
 * another app" from the viewer screen itself.
 */
@Composable
fun FileBubble(
    message: MessageEntity,
    onSurface: Color,
    onOpenFile: (MessageEntity) -> Unit = {},
    onDownload: (MessageEntity) -> Unit = {},
) {
    val file = message.mediaPath?.let { File(it) }
    val name = message.mediaFileName ?: file?.name ?: stringResource(R.string.common_file)
    val fileSize by produceState<Long?>(
        initialValue = null,
        key1 = message.messageId,
        key2 = message.mediaPath,
    ) {
        value = withContext(Dispatchers.IO) {
            file?.takeIf { it.exists() }?.length()
        }
    }

    // Same feedback language as the GlassMenuItem rows: no ripple, a short tint
    // while held and an instant focus ring; the viewer still opens on release.
    val interactionSource = remember { MutableInteractionSource() }
    val press = glassPressAlpha(interactionSource)
    val kind = filePreviewKind(message.mediaMimeType, name)
    Row(
        modifier = Modifier
            .background(onSurface.copy(alpha = 0.08f * press), HertzShapes.Small)
            .glassClickable(interactionSource = interactionSource, onClick = { onOpenFile(message) })
            .glassEdge(HertzShapes.Small, interactionSource)
            .padding(
                start = HertzDimensions.GridLarge,
                end = HertzDimensions.GridMedium,
                top = HertzDimensions.GridMedium,
                bottom = HertzDimensions.GridMedium,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(HertzDimensions.ControlVisualSize)
                .background(onSurface.copy(alpha = 0.12f), HertzShapes.Control),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                when (kind) {
                    FilePreviewKind.IMAGE -> HertzIcons.Photos
                    FilePreviewKind.VIDEO -> HertzIcons.Video
                    FilePreviewKind.OFFICE, FilePreviewKind.TEXT, FilePreviewKind.PDF -> HertzIcons.Office
                    else -> HertzIcons.File
                },
                contentDescription = null,
                tint = onSurface,
                modifier = Modifier.size(HertzDimensions.IconSize),
            )
        }
        Column(modifier = Modifier.padding(horizontal = HertzDimensions.GridMedium).weight(1f)) {
            Text(
                name,
                color = onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium,
            )
            fileSize?.let { bytes ->
                Text(
                    formatFileSize(bytes),
                    color = onSurface.copy(alpha = 0.7f),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
        val downloadInteraction = remember { MutableInteractionSource() }
        val downloadPress = glassPressAlpha(downloadInteraction)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(HertzDimensions.TouchTarget)
                .glassClickable(interactionSource = downloadInteraction, onClick = { onDownload(message) }),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(HertzDimensions.ControlVisualSize)
                    .background(onSurface.copy(alpha = 0.12f), HertzShapes.Pill)
                    .then(
                        if (downloadPress > 0f) {
                            Modifier.background(onSurface.copy(alpha = 0.10f * downloadPress), HertzShapes.Pill)
                        } else {
                            Modifier
                        },
                    ),
            ) {
                Icon(
                    HertzIcons.Download,
                    contentDescription = stringResource(R.string.media_download_file),
                    tint = onSurface,
                    modifier = Modifier.size(HertzDimensions.ControlIconSize),
                )
            }
        }
    }
}

private fun formatFileSize(bytes: Long): String = when {
    bytes >= 1024L * 1024 * 1024 -> String.format("%.1f GB", bytes / (1024.0 * 1024 * 1024))
    bytes >= 1024L * 1024 -> String.format("%.1f MB", bytes / (1024.0 * 1024))
    bytes >= 1024L -> String.format("%.0f kB", bytes / 1024.0)
    else -> "$bytes B"
}

private fun formatVoiceDuration(ms: Long): String {
    val seconds = (ms / 1000).toInt()
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}
