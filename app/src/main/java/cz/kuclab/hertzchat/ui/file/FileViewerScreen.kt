package cz.kuclab.hertzchat.ui.file

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.ui.common.AtomSpinner
import cz.kuclab.hertzchat.ui.common.GlassAmbientBackground
import cz.kuclab.hertzchat.ui.common.GlassBar
import cz.kuclab.hertzchat.ui.common.GlassCircleButton
import cz.kuclab.hertzchat.ui.common.GlassPillButton
import cz.kuclab.hertzchat.ui.common.GlassSnackbarHost
import cz.kuclab.hertzchat.ui.common.GlassSurface
import cz.kuclab.hertzchat.ui.common.HertzGlass
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzIcons
import cz.kuclab.hertzchat.ui.theme.HertzMotion
import cz.kuclab.hertzchat.ui.theme.HertzShapes
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.haze
import coil.compose.AsyncImage
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Caps the IO read and the single vertical-scroll Text composition. A 50MB log must
 * never become a 50MB Text; 128 kB also bounds the one-time main-thread measure of
 * a large monospace document instead of allowing the old 512 kB layout spike.
 */
private const val MAX_TEXT_PREVIEW_BYTES = 128 * 1024

private fun isPreviewableText(mimeType: String?, name: String): Boolean {
    if (mimeType?.startsWith("text/") == true) return true
    if (mimeType == "application/json") return true
    val lower = name.lowercase()
    return listOf(".txt", ".md", ".markdown", ".json", ".csv", ".log", ".xml", ".yml", ".yaml", ".ini", ".cfg", ".conf", ".srt", ".vtt").any { lower.endsWith(it) }
}

private fun isPdf(mimeType: String?, name: String): Boolean =
    mimeType == "application/pdf" || name.lowercase().endsWith(".pdf")

/** Result of the off-main-thread existence probe for one media path. */
private data class FileProbe(val path: String?, val file: File?)

/**
 * Probes [path] on [Dispatchers.IO]; File.exists() must never run in composition.
 * Null means the probe for the current path is still in flight, so the screen can
 * keep its spinner instead of flashing "missing" for a file that actually exists.
 */
@Composable
private fun rememberFileProbe(path: String?): FileProbe? {
    val probe by produceState<FileProbe?>(null, path) {
        value = null
        value = withContext(Dispatchers.IO) {
            FileProbe(path, path?.let { File(it) }?.takeIf { it.exists() })
        }
    }
    // A result computed for a previous path says nothing about the current one.
    return probe?.takeIf { it.path == path }
}

/**
 * The built-in, offline file viewer: images, video, audio, text, PDFs and a
 * local Office text extract render in-app. Other types offer download or
 * "open in another app". Nothing leaves the device to preview.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileViewerScreen(onBack: () -> Unit, viewModel: FileViewerViewModel = hiltViewModel()) {
    val message by viewModel.message.collectAsState()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.notice.collect { snackbar.showSnackbar(it) }
    }

    val path = message?.mediaPath
    val probe = rememberFileProbe(path)
    // Paint the local file on the first frame. The probe only replaces it when
    // the path is actually gone, instead of holding a spinner for the disk check.
    val optimistic = remember(path) { path?.let(::File) }
    val file = if (probe != null) probe.file else optimistic
    val name = message?.mediaFileName ?: path?.let { File(it).name } ?: stringResource(R.string.file_default_name)
    val mime = message?.mediaMimeType
    val missing = message != null && (path == null || (probe != null && probe.file == null))

    LocalFileViewerScaffold(
        name = name,
        file = file,
        mime = mime,
        waiting = message == null,
        missing = missing,
        snackbar = snackbar,
        onBack = onBack,
        onDownload = if (file != null) viewModel::download else null,
    )
}

@Composable
fun LocalFileViewerOverlay(
    file: File,
    mime: String?,
    name: String,
    onBack: () -> Unit,
    onDownload: (() -> Unit)?,
) {
    LocalFileViewerScaffold(
        name = name,
        file = file,
        mime = mime,
        waiting = false,
        missing = false,
        snackbar = remember { SnackbarHostState() },
        onBack = onBack,
        onDownload = onDownload,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LocalFileViewerScaffold(
    name: String,
    file: File?,
    mime: String?,
    waiting: Boolean,
    missing: Boolean,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
    onDownload: (() -> Unit)?,
) {
    val hazeState = remember { HazeState() }
    Scaffold { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (file != null && filePreviewKind(mime, name) == FilePreviewKind.PDF) {
                PdfPreview(file = file, hazeState = hazeState)
            } else {
                Box(modifier = Modifier.fillMaxSize().haze(hazeState, HertzGlass.hazeStyle())) {
                    GlassAmbientBackground()
                    when {
                        waiting -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            AtomSpinner(color = MaterialTheme.colorScheme.primary, size = HertzDimensions.SpinnerSizeLarge)
                        }
                        missing || file == null -> UnsupportedContent(
                            name = name,
                            reason = stringResource(R.string.file_missing),
                            onOpenExternal = null,
                            onDownload = null,
                        )
                        else -> LocalFilePreview(file = file, mime = mime, name = name, onDownload = onDownload)
                    }
                }
            }
            GlassBar(
                title = name,
                hazeState = hazeState,
                onBack = onBack,
                actions = {
                    if (file != null && onDownload != null) {
                        GlassCircleButton(
                            icon = HertzIcons.Download,
                            contentDescription = stringResource(R.string.file_download),
                            onClick = onDownload,
                            hazeState = hazeState,
                        )
                    }
                },
                modifier = Modifier.align(Alignment.TopCenter),
            )
            GlassSnackbarHost(
                hostState = snackbar,
                hazeState = hazeState,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = HertzDimensions.BarContentTop),
            )
        }
    }
}

@Composable
internal fun LocalFilePreview(
    file: File,
    mime: String?,
    name: String,
    onDownload: (() -> Unit)?,
) {
    val context = LocalContext.current
    when (filePreviewKind(mime, name)) {
        FilePreviewKind.IMAGE -> {
            val request = remember(file) {
                coil.request.ImageRequest.Builder(context)
                    .data(file)
                    .size(coil.size.Size(1280, 1280))
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = name,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(top = HertzDimensions.BarContentTop),
            )
        }
        FilePreviewKind.VIDEO, FilePreviewKind.AUDIO -> LocalMediaPreview(file)
        FilePreviewKind.PDF -> PdfPreview(file = file, hazeState = remember { HazeState() })
        FilePreviewKind.TEXT -> TextPreview(file = file)
        FilePreviewKind.OFFICE -> {
            val extracted by produceState<Pair<Boolean, String?>>(false to null, file, name) {
                value = true to withContext(Dispatchers.IO) { extractOfficePreviewText(file, name) }
            }
            val (ready, text) = extracted
            when {
                !ready -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    AtomSpinner(color = MaterialTheme.colorScheme.primary, size = HertzDimensions.SpinnerSizeLarge)
                }
                text.isNullOrBlank() -> UnsupportedContent(
                    name = name,
                    reason = stringResource(R.string.file_office_fallback),
                    onOpenExternal = { openFileExternally(context, file, mime, name) },
                    onDownload = onDownload,
                )
                else -> TextPreview(file = file, overrideText = text)
            }
        }
        FilePreviewKind.OTHER -> UnsupportedContent(
            name = name,
            reason = stringResource(R.string.file_unsupported_reason),
            onOpenExternal = { openFileExternally(context, file, mime, name) },
            onDownload = onDownload,
        )
    }
}

@Composable
private fun LocalMediaPreview(file: File) {
    val context = LocalContext.current
    val player = remember(file) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(file.toURI().toString()))
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(player) {
        onDispose { player.release() }
    }
    AndroidView(
        factory = { PlayerView(it).apply { this.player = player } },
        modifier = Modifier.fillMaxSize().padding(top = HertzDimensions.BarContentTop),
    )
}

private fun openFileExternally(context: android.content.Context, file: File, mime: String?, name: String) {
    runCatching {
        val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime ?: "*/*")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, name))
    }
}

@Composable
private fun TextPreview(file: File, overrideText: String? = null) {
    var text by remember(file, overrideText) { mutableStateOf(overrideText) }
    var truncated by remember(file, overrideText) { mutableStateOf(false) }
    LaunchedEffect(file, overrideText) {
        if (overrideText != null) {
            text = overrideText
            truncated = false
            return@LaunchedEffect
        }
        withContext(Dispatchers.IO) {
            // Capped read: opening a huge log must not load the whole file into RAM.
            val buf = ByteArray(MAX_TEXT_PREVIEW_BYTES + 1)
            var read = 0
            runCatching {
                file.inputStream().use { input ->
                    while (read < buf.size) {
                        val n = input.read(buf, read, buf.size - read)
                        if (n < 0) break
                        read += n
                    }
                }
            }
            truncated = read > MAX_TEXT_PREVIEW_BYTES
            text = buf.copyOf(minOf(read, MAX_TEXT_PREVIEW_BYTES)).toString(Charsets.UTF_8)
        }
    }
    val content = text
    if (content == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            AtomSpinner(color = MaterialTheme.colorScheme.primary, size = HertzDimensions.SpinnerSizeLarge)
        }
    } else {
        // One item per line so the first screen lays out the visible rows only.
        // A single 128 KiB Text used to measure the whole document before anything
        // appeared. Pinch still scales the column.
        val lines = remember(content) { previewTextLines(content) }
        var textScale by remember(file) { mutableFloatStateOf(1f) }
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(scaleX = textScale, scaleY = textScale)
                .pointerInput(file) {
                    detectTransformGestures { _, _, zoom, _ ->
                        textScale = (textScale * zoom).coerceIn(1f, 4f)
                    }
                },
            contentPadding = PaddingValues(
                start = HertzDimensions.GridXLarge,
                end = HertzDimensions.GridXLarge,
                top = HertzDimensions.BarContentTop,
                bottom = HertzDimensions.GridXLarge,
            ),
        ) {
            if (truncated) {
                item {
                    Text(
                        stringResource(R.string.file_preview_truncated, MAX_TEXT_PREVIEW_BYTES / 1024),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = HertzDimensions.GridMedium),
                    )
                }
            }
            items(lines.size) { index ->
                Text(
                    lines[index],
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** Splits a preview into lines without dropping blank rows. */
internal fun previewTextLines(text: String): List<String> =
    if (text.isEmpty()) listOf("") else text.split('\n')

/**
 * Every PdfRenderer native call (open, page render, close) is funneled through this
 * single-threaded dispatcher: off the main thread, and serialized so a close can
 * never race an in-flight page render.
 */
@OptIn(ExperimentalCoroutinesApi::class)
private val pdfDispatcher: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1)
private val pdfCloseScope = CoroutineScope(SupervisorJob() + pdfDispatcher)

/** Hard per-side cap for a rendered PDF page bitmap. */
private const val MAX_PDF_BITMAP_PX = 2048

/** Owns a [PdfRenderer] and the descriptor it was opened from; [close] releases both. */
private class OpenPdf(val renderer: PdfRenderer, val pageCount: Int, private val descriptor: ParcelFileDescriptor) {
    fun close() {
        runCatching { renderer.close() }
        runCatching { descriptor.close() }
    }
}

/** Opens [file] on the caller's thread; returns null on any failure. */
private fun openPdf(file: File): OpenPdf? = runCatching {
    val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    try {
        val renderer = PdfRenderer(descriptor)
        OpenPdf(renderer, renderer.pageCount, descriptor)
    } catch (t: Throwable) {
        // The constructor failed, so the renderer never took ownership of the
        // descriptor - close it here or it leaks.
        runCatching { descriptor.close() }
        throw t
    }
}.getOrNull()

@Composable
private fun PdfPreview(file: File, hazeState: HazeState) {
    val context = LocalContext.current
    var pageCount by remember(file) { mutableIntStateOf(0) }
    var pageIndex by remember(file) { mutableIntStateOf(0) }
    var bitmap by remember(file) { mutableStateOf<Bitmap?>(null) }
    var failed by remember(file) { mutableStateOf(false) }

    // Open the renderer off the main thread - PdfRenderer's constructor parses the
    // file and must not run synchronously in composition. NonCancellable so a
    // disposal mid-open still delivers the handle to the finally below instead of
    // leaking the descriptor.
    val openState = produceState<OpenPdf?>(null, file) {
        val open = withContext(NonCancellable + pdfDispatcher) { openPdf(file) }
        if (open == null) {
            failed = true
            return@produceState
        }
        value = open
        pageCount = open.pageCount
        awaitDispose {
            // Close renderer + descriptor on disposal, serialized against any
            // in-flight page render without blocking the main thread.
            pdfCloseScope.launch { open.close() }
        }
    }
    val open = openState.value

    // Recycle the previous page's bitmap only once it has left the composition, so
    // a frame still being drawn never touches a recycled bitmap.
    val shownBitmap = bitmap
    DisposableEffect(shownBitmap) {
        onDispose { shownBitmap?.let { runCatching { it.recycle() } } }
    }

    LaunchedEffect(open, pageIndex) {
        val current = open
        // null means "still opening" or "failed to open" - the failed flag and the
        // spinner below distinguish those; there is nothing to render either way.
        if (current == null) return@LaunchedEffect
        val rendered = withContext(pdfDispatcher) {
            runCatching {
                current.renderer.openPage(pageIndex.coerceIn(0, current.pageCount - 1)).use { page ->
                    // Bounded to the display size with 2x headroom for pinch zoom and
                    // a hard per-side cap - the old fixed 3x raster could OOM on huge pages.
                    val metrics = context.resources.displayMetrics
                    val maxWidth = (metrics.widthPixels * 2).coerceAtMost(MAX_PDF_BITMAP_PX)
                    val maxHeight = (metrics.heightPixels * 2).coerceAtMost(MAX_PDF_BITMAP_PX)
                    val scale = minOf(maxWidth / page.width.toFloat(), maxHeight / page.height.toFloat())
                    val width = (page.width * scale).toInt().coerceIn(1, maxWidth)
                    val height = (page.height * scale).toInt().coerceIn(1, maxHeight)
                    Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bmp ->
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    }
                }
            }.getOrNull()
        }
        if (rendered == null) {
            failed = true
        } else {
            bitmap = rendered
        }
    }

    // Double-tap zoom uses the shared container spec (an instant cut with reduced
    // motion); pinch remains direct manipulation through snapTo.
    val pdfScale = remember(file, pageIndex) { Animatable(1f) }
    val pdfOffsetX = remember(file, pageIndex) { Animatable(0f) }
    val pdfOffsetY = remember(file, pageIndex) { Animatable(0f) }
    val pdfZoomSpec = HertzMotion.containerSpec<Float>()
    val pdfZoomScope = rememberCoroutineScope()

    Box(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize().haze(hazeState, HertzGlass.hazeStyle())) {
            GlassAmbientBackground()
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                when {
                failed -> Text(stringResource(R.string.file_pdf_open_failed), color = MaterialTheme.colorScheme.onSurfaceVariant)
                bitmap == null -> AtomSpinner(color = MaterialTheme.colorScheme.primary, size = HertzDimensions.SpinnerSizeLarge)
                else -> Image(
                    bitmap = bitmap!!.asImageBitmap(),
                    contentDescription = stringResource(R.string.file_pdf_page_content_desc, pageIndex + 1),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(HertzDimensions.GridMedium)
                        .graphicsLayer {
                            scaleX = pdfScale.value
                            scaleY = pdfScale.value
                            translationX = pdfOffsetX.value
                            translationY = pdfOffsetY.value
                        }
                        .pointerInput(file, pageIndex) {
                            detectTapGestures(
                                onDoubleTap = {
                                    pdfZoomScope.launch {
                                        if (pdfScale.value > 1f) {
                                            launch { pdfScale.animateTo(1f, pdfZoomSpec) }
                                            launch { pdfOffsetX.animateTo(0f, pdfZoomSpec) }
                                            launch { pdfOffsetY.animateTo(0f, pdfZoomSpec) }
                                        } else {
                                            pdfScale.animateTo(2.5f, pdfZoomSpec)
                                        }
                                    }
                                },
                            )
                        }
                        .pointerInput(file, pageIndex) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                pdfZoomScope.launch {
                                    val next = (pdfScale.value * zoom).coerceIn(1f, 4f)
                                    pdfScale.snapTo(next)
                                    if (next == 1f) {
                                        pdfOffsetX.snapTo(0f)
                                        pdfOffsetY.snapTo(0f)
                                    } else {
                                        // Bounded pan: the page can't be pushed clean off screen.
                                        val bound = 1200f * next
                                        pdfOffsetX.snapTo((pdfOffsetX.value + pan.x).coerceIn(-bound, bound))
                                        pdfOffsetY.snapTo((pdfOffsetY.value + pan.y).coerceIn(-bound, bound))
                                    }
                                }
                            }
                        },
                )
                }
            }
        }
        if (pageCount > 1) {
            GlassSurface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = HertzDimensions.ScreenPadding, vertical = HertzDimensions.GridMedium),
                shape = HertzShapes.Pill,
                hazeState = hazeState,
                shadowElevation = HertzDimensions.FloatingElevation,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = HertzDimensions.GridMedium, vertical = HertzDimensions.Grid),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassCircleButton(
                        icon = HertzIcons.ChevronLeft,
                        contentDescription = stringResource(R.string.file_pdf_previous_page),
                        onClick = { pageIndex = (pageIndex - 1 + pageCount) % pageCount },
                        enabled = bitmap != null,
                    )
                    Text(
                        "${pageIndex + 1} / $pageCount",
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = HertzDimensions.GridMedium),
                    )
                    GlassCircleButton(
                        icon = HertzIcons.ChevronRight,
                        contentDescription = stringResource(R.string.file_pdf_next_page),
                        onClick = { pageIndex = (pageIndex + 1) % pageCount },
                        enabled = bitmap != null,
                    )
                }
            }
        }
    }
}

@Composable
private fun UnsupportedContent(name: String, reason: String, onOpenExternal: (() -> Unit)?, onDownload: (() -> Unit)?) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(
                start = HertzDimensions.ScreenPadding,
                end = HertzDimensions.ScreenPadding,
                bottom = HertzDimensions.ScreenPadding,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // The icon/name/reason block scrolls under the glass bar when a long
        // locale string needs it; actions stay visible at the bottom.
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(top = HertzDimensions.BarContentTop),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                Icons.AutoMirrored.Filled.InsertDriveFile,
                contentDescription = null,
                modifier = Modifier.size(HertzDimensions.IconSizeXLarge),
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(
                name,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = HertzDimensions.GridXLarge),
            )
            Text(
                reason,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = HertzDimensions.GridMedium, bottom = HertzDimensions.GridXLarge),
            )
        }
        if (onDownload != null) {
            GlassPillButton(
                text = stringResource(R.string.file_download),
                onClick = onDownload,
                icon = HertzIcons.Download,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (onOpenExternal != null) {
            GlassPillButton(
                text = stringResource(R.string.file_open_external),
                onClick = onOpenExternal,
                icon = Icons.AutoMirrored.Filled.OpenInNew,
                filled = false,
                modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridMedium),
            )
        }
    }
}
