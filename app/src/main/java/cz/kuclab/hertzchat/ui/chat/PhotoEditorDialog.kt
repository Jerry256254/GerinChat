package cz.kuclab.hertzchat.ui.chat

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.media.ImageEditor
import cz.kuclab.hertzchat.ui.common.AtomSpinner
import cz.kuclab.hertzchat.ui.common.ClearDialogWindowEffects
import cz.kuclab.hertzchat.ui.common.ExternalChromeBar
import cz.kuclab.hertzchat.ui.common.GlassCircleButton
import cz.kuclab.hertzchat.ui.common.GlassSlider
import cz.kuclab.hertzchat.ui.common.GlassSurface
import cz.kuclab.hertzchat.ui.common.HertzGlass
import cz.kuclab.hertzchat.ui.common.HertzScreenAppear
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzDrawColors
import cz.kuclab.hertzchat.ui.theme.HertzDrawRed
import cz.kuclab.hertzchat.ui.theme.HertzIcons
import cz.kuclab.hertzchat.ui.theme.HertzOnScrim
import cz.kuclab.hertzchat.ui.theme.HertzScrim
import cz.kuclab.hertzchat.ui.theme.HertzShapes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Where the photo came from - gallery/attachment (Uri) or the in-app camera (bytes). */
sealed interface PhotoSource {
    data class UriSource(val uri: Uri) : PhotoSource
    data class BytesSource(val bytes: ByteArray) : PhotoSource {
        override fun equals(other: Any?): Boolean = other is BytesSource && bytes.contentEquals(other.bytes)
        override fun hashCode(): Int = bytes.contentHashCode()
    }
}

private data class AspectOption(val label: String, val ratio: Float?)

/** Ratio labels ("1:1" etc.) are universal technical literals; translatable labels are resolved in the composable. */

private enum class EditorTool { CROP, DRAW, CENSOR }

/** Longest side the interactive preview decodes at; export uses a separate bounded window below 4096 px. */
private const val PREVIEW_MAX_SIDE_PX = 1024

/**
 * The in-progress finger stroke. Points and the preview path are mutated in
 * place - O(1) per move event, never `points + point` list copies - and a
 * version counter drives Compose redraws, so a drag allocates nothing per
 * event. Coordinates are bitmap pixels of the current edit base.
 */
private class LiveStroke {
    val points = mutableListOf<Offset>()
    var path: Path = Path()
        private set
    var color: Color = HertzDrawRed
        private set
    var widthPx: Float = 24f
        private set
    var kind: StrokeKind = StrokeKind.DRAW
        private set
    var version by mutableIntStateOf(0)
        private set

    /** Read from the draw phase: the [version] read subscribes Compose to edits. */
    val isActive: Boolean
        get() {
            version
            return points.isNotEmpty()
        }

    fun start(point: Offset, strokeColor: Color, strokeWidthPx: Float, strokeKind: StrokeKind) {
        points.clear()
        points.add(point)
        path = Path().apply { moveTo(point.x, point.y) }
        color = strokeColor
        widthPx = strokeWidthPx
        kind = strokeKind
        version++
    }

    fun addPoint(point: Offset) {
        points.add(point)
        path.lineTo(point.x, point.y)
        version++
    }

    /** Ends the stroke; single-point taps are discarded, as before. */
    fun finish(): EditorStroke? {
        val committed = if (points.size > 1) EditorStroke(points.toList(), color, widthPx, kind) else null
        clear()
        return committed
    }

    fun clear() {
        points.clear()
        path = Path()
        version++
    }
}

/**
 * The photo editor every outgoing picture passes through: an interactive crop
 * rectangle (drag to move, corners/edges to resize, optional aspect lock) + rotate,
 * freehand drawing, and a mosaic censor brush. Confirms staged JPEG bytes into the
 * message input tray - it never sends anything itself.
 *
 * No bitmap work runs on the main thread: the preview is a bounded decode
 * ([PREVIEW_MAX_SIDE_PX]) rotated and cropped on Dispatchers.Default, committed
 * strokes bake incrementally into one mutable canvas, and confirm re-decodes a
 * bounded export bitmap on Dispatchers.Default, scales the preview-space edits up
 * and JPEG-encodes there, delivering the bytes back on main. The export pipeline
 * lives in [exportEditedJpeg].
 */
@Composable
fun PhotoEditorDialog(source: PhotoSource, jpegQuality: Int = 70, onCancel: () -> Unit, onConfirm: (ByteArray) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tool by remember(source) { mutableStateOf(EditorTool.CROP) }
    var rotationDegrees by remember(source) { mutableFloatStateOf(0f) }
    var selectedAspect by remember(source) { mutableStateOf<Float?>(null) }
    var strokes by remember(source) { mutableStateOf<List<EditorStroke>>(emptyList()) }
    var drawColor by remember(source) { mutableStateOf(HertzDrawRed) }
    var brushWidth by remember(source) { mutableFloatStateOf(24f) }
    /** Interactive crop rectangle in rotated-preview pixels; null means no crop. */
    var cropRectBmp by remember(source) { mutableStateOf<Rect?>(null) }

    // --- Bitmaps. Every decode/rotate/crop/bake below runs off the main thread. ---
    /** Bounded decode of the source; null while loading. */
    var decodedPreview by remember(source) { mutableStateOf<Bitmap?>(null) }
    /** The preview rotated by [rotationDegrees]; null while loading. */
    var rotatedPreview by remember(source) { mutableStateOf<Bitmap?>(null) }
    var rotationInFlight by remember(source) { mutableStateOf(false) }
    /** The clean base strokes are recorded against (rotated + cropped preview). */
    var strokeBase by remember(source) { mutableStateOf<Bitmap?>(null) }
    /** (rotationDegrees, cropRect) [strokeBase] was built from. */
    var strokeBaseKey by remember(source) { mutableStateOf<Pair<Float, Rect?>?>(null) }
    /** Mutable copy of [strokeBase] that committed strokes bake into incrementally. */
    var workingBitmap by remember(source) { mutableStateOf<Bitmap?>(null) }
    /** Bumps whenever [workingBitmap] pixels change, forcing a fresh ImageBitmap wrapper. */
    var workingVersion by remember(source) { mutableIntStateOf(0) }
    val workingCanvas = remember(workingBitmap) { workingBitmap?.let { android.graphics.Canvas(it) } }

    var exporting by remember(source) { mutableStateOf(false) }
    var exportError by remember(source) { mutableStateOf(false) }
    var exportJob by remember(source) { mutableStateOf<Job?>(null) }

    /** Serializes every background mutation of the working bitmap. */
    val bakeMutex = remember(source) { Mutex() }
    val liveStroke = remember(source) { LiveStroke() }

    // Bounded preview decode off main; an unreadable source cancels the editor,
    // exactly like the old synchronous decode did.
    LaunchedEffect(source) {
        val decoded = withContext(Dispatchers.IO) { decodeBoundedBitmap(context, source, PREVIEW_MAX_SIDE_PX) }
        if (decoded == null) onCancel() else decodedPreview = decoded
    }

    // Rotation re-derives the rotated preview off main, then re-seeds the crop
    // rectangle from the aspect choice (rotation swaps the dimensions the
    // rectangle lives in, so any stored rect is re-seeded on every rotation).
    LaunchedEffect(decodedPreview, rotationDegrees) {
        val decoded = decodedPreview ?: return@LaunchedEffect
        val rotated = withContext(Dispatchers.Default) { ImageEditor.rotate(decoded, rotationDegrees) }
        rotatedPreview = rotated
        cropRectBmp = defaultEditorCropRect(rotated.width, rotated.height, selectedAspect)
        rotationInFlight = false
    }

    // The base strokes live in only changes on explicit actions: leaving crop
    // mode applies the rectangle, and the rotation/aspect/drag handlers clear
    // strokes themselves. While the crop rectangle is being dragged the base
    // stays untouched - re-cutting a bitmap every drag frame would churn
    // megabytes. A crop-mode round trip with an unchanged rectangle keeps the
    // base (and the strokes) as-is.
    LaunchedEffect(rotatedPreview, cropRectBmp, tool) {
        val rotated = rotatedPreview ?: return@LaunchedEffect
        if (tool == EditorTool.CROP) return@LaunchedEffect
        val rect = cropRectBmp
        val key = rotationDegrees to rect
        if (strokeBaseKey == key && strokeBase != null && workingBitmap != null) return@LaunchedEffect
        val (newBase, freshWorking) = withContext(Dispatchers.Default) {
            val base = if (rect == null) rotated else ImageEditor.cropToRect(rotated, rect.toAndroidRect())
            base to (base.copy(Bitmap.Config.ARGB_8888, true) ?: base)
        }
        strokeBase = newBase
        workingBitmap = freshWorking
        strokeBaseKey = key
        strokes = emptyList()
        workingVersion++
    }

    val rotated = rotatedPreview
    /** True when the working bitmap matches the current rotation/crop - strokes can be drawn and trusted. */
    val baseReady = rotated != null && strokeBase != null && workingBitmap != null &&
        strokeBaseKey == (rotationDegrees to cropRectBmp)
    val confirmEnabled = rotated != null && cropRectBmp != null && !rotationInFlight && !exporting

    /** Appends a finished stroke and bakes JUST it into the working canvas, off main. */
    fun commitStroke(finished: EditorStroke) {
        val prior = strokes
        strokes = prior + finished
        val base = strokeBase
        val target = workingBitmap
        val canvas = workingCanvas
        if (base == null || target == null || canvas == null) return
        // Incremental baking is exact except for a draw stroke landing under
        // existing censor mosaic (censors always bake on top) - that rare case
        // rebakes every stroke into a fresh copy instead, still off main.
        val mustRebake = finished.kind == StrokeKind.DRAW && prior.any { it.kind == StrokeKind.CENSOR }
        scope.launch {
            val result = withContext(Dispatchers.Default) {
                bakeMutex.withLock {
                    when {
                        strokeBase !== base || workingBitmap !== target -> null
                        mustRebake -> rebakeWorking(base, strokes)
                        else -> {
                            bakeStroke(canvas, base, finished)
                            target
                        }
                    }
                }
            }
            if (result != null) {
                if (result !== target) workingBitmap = result
                workingVersion++
            }
        }
    }

    /** Full-res export off main; the bytes come back here on main via [onConfirm]. */
    fun startExport() {
        val rotatedNow = rotatedPreview ?: return
        if (exporting || rotationInFlight) return
        if (liveStroke.points.isNotEmpty()) return // finger still down - let the stroke finish first
        exporting = true
        exportError = false
        val rect = cropRectBmp
        val rotation = rotationDegrees
        val currentStrokes = strokes
        exportJob = scope.launch {
            val result = withContext(Dispatchers.Default) {
                runCatching { exportEditedJpeg(context, source, rotation, rect, rotatedNow, currentStrokes, jpegQuality) }
            }
            exporting = false
            result.fold(
                onSuccess = { bytes -> onConfirm(bytes) },
                onFailure = { exportError = true },
            )
        }
    }

    fun cancelEditor() {
        exportJob?.cancel()
        onCancel()
    }

    val aspectOriginalLabel = stringResource(R.string.editor_aspect_original)
    val aspectFreeLabel = stringResource(R.string.editor_aspect_free)
    val aspectOptions = remember(aspectOriginalLabel, aspectFreeLabel) {
        listOf(
            AspectOption(aspectOriginalLabel, null),
            AspectOption(aspectFreeLabel, -1f),
            AspectOption("1:1", 1f),
            AspectOption("4:3", 4f / 3f),
            AspectOption("16:9", 16f / 9f),
        )
    }

    Dialog(onDismissRequest = { cancelEditor() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        ClearDialogWindowEffects()
        HertzScreenAppear(Modifier.fillMaxSize()) {
        // Full-screen like the media viewer and avatar crop: chrome sits on the
        // same 16 dp grid as every other screen, without a nested dialog frame.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(HertzScrim),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(bottom = HertzDimensions.ScreenPadding),
            ) {
            ExternalChromeBar(
                title = stringResource(R.string.editor_title),
                onBack = { cancelEditor() },
                backContentDescription = stringResource(R.string.common_cancel),
                onScrim = true,
                actions = {
                    if (exporting) {
                        GlassSurface(
                            shape = HertzShapes.Pill,
                            fill = HertzGlass.fillPinned(),
                            shadowElevation = HertzDimensions.NoElevation,
                            modifier = Modifier.size(HertzDimensions.TouchTarget),
                        ) {
                            AtomSpinner(
                                color = HertzOnScrim,
                                size = HertzDimensions.IconSize,
                                modifier = Modifier.align(Alignment.Center),
                            )
                        }
                    } else {
                        GlassCircleButton(
                            icon = HertzIcons.Check,
                            contentDescription = stringResource(R.string.common_save),
                            onClick = { startExport() },
                            accent = true,
                            enabled = confirmEnabled,
                        )
                    }
                },
            )

            if (exportError) {
                Text(
                    stringResource(R.string.editor_export_failed),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = HertzDimensions.BarHorizontalPadding,
                            end = HertzDimensions.BarHorizontalPadding,
                            top = HertzDimensions.GridMedium,
                        ),
                )
            }

            if (rotated == null) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    AtomSpinner(color = HertzOnScrim, size = HertzDimensions.SpinnerSizeLarge)
                }
            } else {
                // Crop mode shows the pre-crop photo under the interactive
                // rectangle; draw/censor modes show the working bitmap strokes
                // land on (the plain rotated photo while a base rebuild runs).
                val displayBitmap = if (tool == EditorTool.CROP || !baseReady) rotated else workingBitmap
                val displayImage = remember(displayBitmap, workingVersion) { displayBitmap?.asImageBitmap() }
                if (displayImage != null) {
                    PhotoCanvas(
                        bitmap = displayImage,
                        liveStroke = liveStroke,
                        drawEnabled = tool != EditorTool.CROP && baseReady && !exporting,
                        onStrokeStart = { point ->
                            val kind = if (tool == EditorTool.CENSOR) StrokeKind.CENSOR else StrokeKind.DRAW
                            val color = if (tool == EditorTool.CENSOR) HertzScrim else drawColor
                            liveStroke.start(point, color, brushWidth, kind)
                        },
                        onStrokeMove = { point -> liveStroke.addPoint(point) },
                        onStrokeEnd = { liveStroke.finish()?.let { commitStroke(it) } },
                        cropRect = cropRectBmp.takeIf { tool == EditorTool.CROP },
                        cropAspect = selectedAspect,
                        onCropRectChange = { cropRectBmp = it },
                        cropEnabled = !exporting && !rotationInFlight,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(HertzDimensions.ScreenPadding),
                    )
                }

                if (tool == EditorTool.CROP) {
                    if (strokes.isNotEmpty()) {
                        Text(
                            stringResource(R.string.editor_crop_strokes_warning),
                            color = HertzOnScrim,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = HertzDimensions.BarHorizontalPadding,
                                    end = HertzDimensions.BarHorizontalPadding,
                                    bottom = HertzDimensions.GridMedium,
                                ),
                        )
                    }
                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .horizontalScroll(rememberScrollState())
                                .widthIn(min = maxWidth)
                                .padding(
                                    horizontal = HertzDimensions.BarHorizontalPadding,
                                    vertical = HertzDimensions.GridMedium,
                                ),
                            horizontalArrangement = Arrangement.spacedBy(
                                HertzDimensions.ControlGap,
                                Alignment.CenterHorizontally,
                            ),
                        ) {
                            aspectOptions.forEach { option ->
                                val selected = selectedAspect == option.ratio
                                GlassSurface(
                                    onClick = {
                                        if (!exporting && !rotationInFlight) {
                                            selectedAspect = option.ratio
                                            cropRectBmp = defaultEditorCropRect(
                                                rotated.width,
                                                rotated.height,
                                                option.ratio,
                                            )
                                        }
                                    },
                                    enabled = !exporting && !rotationInFlight,
                                    shape = HertzShapes.Pill,
                                    fill = if (selected) HertzGlass.fillRaised() else HertzGlass.fill(),
                                    shadowElevation = HertzDimensions.NoElevation,
                                    modifier = Modifier.defaultMinSize(
                                        minWidth = HertzDimensions.TouchTarget,
                                        minHeight = HertzDimensions.TouchTarget,
                                    ),
                                ) {
                                    Text(
                                        option.label,
                                        color = if (selected) HertzGlass.accentText() else HertzOnScrim,
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier
                                            .align(Alignment.Center)
                                            .padding(horizontal = HertzDimensions.GridLarge),
                                    )
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = HertzDimensions.BarHorizontalPadding),
                        horizontalArrangement = Arrangement.spacedBy(
                            HertzDimensions.ControlGap,
                            Alignment.CenterHorizontally,
                        ),
                    ) {
                        GlassCircleButton(
                            icon = Icons.AutoMirrored.Filled.RotateLeft,
                            contentDescription = stringResource(R.string.editor_rotate_left),
                            onClick = {
                                rotationInFlight = true
                                rotationDegrees -= 90f
                            },
                            enabled = !exporting,
                            onScrim = true,
                        )
                        GlassCircleButton(
                            icon = Icons.AutoMirrored.Filled.RotateRight,
                            contentDescription = stringResource(R.string.editor_rotate_right),
                            onClick = {
                                rotationInFlight = true
                                rotationDegrees += 90f
                            },
                            enabled = !exporting,
                            onScrim = true,
                        )
                    }
                } else {
                    if (tool == EditorTool.DRAW) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(
                                    horizontal = HertzDimensions.BarHorizontalPadding,
                                    vertical = HertzDimensions.GridMedium,
                                ),
                            horizontalArrangement = Arrangement.spacedBy(
                                HertzDimensions.ControlGap,
                                Alignment.CenterHorizontally,
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            HertzDrawColors.forEach { color ->
                                val selected = drawColor == color
                                GlassSurface(
                                    onClick = { drawColor = color },
                                    enabled = !exporting,
                                    shape = HertzShapes.Pill,
                                    fill = Color.Transparent,
                                    shadowElevation = HertzDimensions.NoElevation,
                                    modifier = Modifier.size(HertzDimensions.TouchTarget),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.Center)
                                            .size(HertzDimensions.ColorSwatchSize)
                                            .clip(HertzShapes.Pill)
                                            .background(color)
                                            .then(if (selected) Modifier.border(HertzDimensions.FocusRing, HertzOnScrim, HertzShapes.Pill) else Modifier),
                                    )
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = HertzDimensions.BarHorizontalPadding),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(HertzDimensions.ControlGap),
                    ) {
                        Text(
                            if (tool == EditorTool.CENSOR) stringResource(R.string.editor_size) else stringResource(R.string.editor_brush),
                            color = HertzOnScrim,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(0.8f),
                        )
                        GlassSlider(
                            value = brushWidth,
                            onValueChange = { brushWidth = it },
                            valueRange = 8f..120f,
                            enabled = !exporting,
                            contentDescription = stringResource(R.string.editor_brush_size),
                            modifier = Modifier.weight(1.4f),
                        )
                        GlassCircleButton(
                            icon = Icons.AutoMirrored.Filled.Undo,
                            contentDescription = stringResource(R.string.common_undo),
                            onClick = {
                                if (strokes.isNotEmpty() && !exporting) {
                                    strokes = strokes.dropLast(1)
                                    // Undo rebakes the remaining strokes into a fresh
                                    // mutable copy of the clean base - explicit user
                                    // action, so the rebake runs off main. The latest
                                    // strokes are read inside the mutex, so rapid
                                    // undos converge on the same result.
                                    scope.launch {
                                        val fresh = withContext(Dispatchers.Default) {
                                            bakeMutex.withLock {
                                                strokeBase?.let { base -> rebakeWorking(base, strokes) }
                                            }
                                        }
                                        if (fresh != null) {
                                            workingBitmap = fresh
                                            workingVersion++
                                        }
                                    }
                                }
                            },
                            enabled = strokes.isNotEmpty() && !exporting,
                            onScrim = true,
                        )
                    }
                }
            }

            // One frosted tool pill instead of loose icons - and no duplicate
            // bottom buttons, the top bar already confirms and cancels.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = HertzDimensions.BarHorizontalPadding,
                        end = HertzDimensions.BarHorizontalPadding,
                        top = HertzDimensions.GridMedium,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(HertzDimensions.ControlGap),
                ) {
                    ToolButton(
                        Icons.Filled.Crop,
                        stringResource(R.string.editor_tool_crop),
                        tool == EditorTool.CROP,
                        onClick = { if (!exporting && !rotationInFlight) tool = EditorTool.CROP },
                        modifier = Modifier.weight(1f),
                    )
                    ToolButton(
                        Icons.Filled.Brush,
                        stringResource(R.string.editor_tool_draw),
                        tool == EditorTool.DRAW,
                        onClick = { if (!exporting && !rotationInFlight) tool = EditorTool.DRAW },
                        modifier = Modifier.weight(1f),
                    )
                    ToolButton(
                        Icons.Filled.GridOn,
                        stringResource(R.string.editor_tool_censor),
                        tool == EditorTool.CENSOR,
                        onClick = { if (!exporting && !rotationInFlight) tool = EditorTool.CENSOR },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            }
        }
        }
    }
}

@Composable
private fun ToolButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val contentColor = if (selected) HertzGlass.accentText() else HertzOnScrim
    GlassSurface(
        onClick = onClick,
        modifier = modifier.defaultMinSize(minHeight = HertzDimensions.ToolButtonHeight),
        shape = HertzShapes.Pill,
        fill = if (selected) HertzGlass.fillRaised() else HertzGlass.fill(),
        shadowElevation = HertzDimensions.NoElevation,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = HertzDimensions.GridMedium),
        ) {
            Icon(
                icon,
                contentDescription = label,
                tint = contentColor,
                modifier = Modifier.size(HertzDimensions.IconSize),
            )
            Text(
                label,
                color = contentColor,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}

/**
 * The photo with a touch layer: drags become strokes in bitmap coordinates (ContentScale.Fit
 * letterboxing is accounted for), and the in-progress stroke previews live on top.
 * In crop mode the same layer hosts the interactive crop rectangle instead.
 */
@Composable
private fun PhotoCanvas(
    bitmap: androidx.compose.ui.graphics.ImageBitmap,
    liveStroke: LiveStroke,
    drawEnabled: Boolean,
    onStrokeStart: (Offset) -> Unit,
    onStrokeMove: (Offset) -> Unit,
    onStrokeEnd: () -> Unit,
    cropRect: Rect?,
    cropAspect: Float?,
    onCropRectChange: (Rect) -> Unit,
    cropEnabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    BoxWithConstraints(modifier = modifier) {
        val boxWpx = with(density) { maxWidth.toPx() }
        val boxHpx = with(density) { maxHeight.toPx() }
        val bmpW = bitmap.width.toFloat()
        val bmpH = bitmap.height.toFloat()
        val fitScale = minOf(boxWpx / bmpW, boxHpx / bmpH)
        val dispW = bmpW * fitScale
        val dispH = bmpH * fitScale
        val offX = (boxWpx - dispW) / 2f
        val offY = (boxHpx - dispH) / 2f

        fun toBitmap(touch: Offset): Offset =
            Offset(((touch.x - offX) / fitScale).coerceIn(0f, bmpW), ((touch.y - offY) / fitScale).coerceIn(0f, bmpH))

        // Read through a ref: re-keying the gesture detector on every rectangle
        // change would restart (and kill) the drag in progress.
        val latestCropRect by androidx.compose.runtime.rememberUpdatedState(cropRect)
        val latestOnCropChange by androidx.compose.runtime.rememberUpdatedState(onCropRectChange)
        val cropActive = cropRect != null && cropEnabled

        Image(
            bitmap = bitmap,
            contentDescription = stringResource(R.string.editor_preview_description),
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(drawEnabled, fitScale, offX, offY) {
                    if (!drawEnabled) return@pointerInput
                    detectDragGestures(
                        onDragStart = { onStrokeStart(toBitmap(it)) },
                        onDrag = { change, _ -> onStrokeMove(toBitmap(change.position)) },
                        onDragEnd = onStrokeEnd,
                        onDragCancel = onStrokeEnd,
                    )
                }
                .pointerInput(cropActive, fitScale, offX, offY, cropAspect, bmpW, bmpH) {
                    if (!cropActive) return@pointerInput
                    var drag: CropDrag? = null
                    val slop = with(density) { HertzDimensions.SectionSpace.toPx() }
                    detectDragGestures(
                        onDragStart = { start ->
                            drag = latestCropRect?.let { classifyCropGrab(start, it, fitScale, offX, offY, slop, (cropAspect ?: 0f) > 0f) }
                        },
                        onDrag = { _, amount ->
                            val rect = latestCropRect ?: return@detectDragGestures
                            val mode = drag ?: return@detectDragGestures
                            val next = applyCropDrag(rect, mode, amount / fitScale, cropAspect, bmpW, bmpH)
                            if (next != rect) latestOnCropChange(next)
                        },
                        onDragEnd = { drag = null },
                        onDragCancel = { drag = null },
                    )
                },
        ) {
            // Live stroke preview. isActive reads the version state here in the
            // draw phase, so every added point redraws without a recomposition
            // and without re-copying the point list. Hidden whenever drawing is
            // disabled (crop mode, base rebuild, export) - same guard the old
            // code had with liveStroke.takeIf { tool != CROP }.
            if (drawEnabled && liveStroke.isActive) {
                // Censor previews as a dark translucent band; the mosaic itself bakes on release.
                val previewColor = if (liveStroke.kind == StrokeKind.CENSOR) HertzScrim.copy(alpha = 0.75f) else liveStroke.color
                // The path is kept in bitmap pixels; the transform maps it onto the
                // letterboxed display rect and scales the stroke width with it.
                withTransform({
                    translate(offX, offY)
                    scale(fitScale, fitScale)
                }) {
                    if (liveStroke.points.size > 1) {
                        drawPath(liveStroke.path, previewColor, style = Stroke(width = liveStroke.widthPx))
                    } else {
                        drawCircle(
                            color = previewColor,
                            radius = liveStroke.widthPx / 2f,
                            center = liveStroke.points.first(),
                        )
                    }
                }
            }
            cropRect?.let { drawCropOverlay(it, fitScale, offX, offY) }
        }
    }
}

/** Minimum crop rectangle side in bitmap pixels - smaller than this is a slip, not a crop. */
private const val MIN_CROP_PX = 64f

private sealed interface CropDrag {
    data object Move : CropDrag
    /** Corner resize around the fixed opposite [anchor] (bitmap coordinates). */
    data class Corner(val anchor: Offset) : CropDrag
    /** Single-edge resize in free mode: 0 = left, 1 = top, 2 = right, 3 = bottom. */
    data class Edge(val edge: Int) : CropDrag
}

/** Decides what a crop-mode drag does from where the finger landed (display pixels). */
private fun classifyCropGrab(start: Offset, rectBmp: Rect, scale: Float, offX: Float, offY: Float, slop: Float, ratioLocked: Boolean): CropDrag? {
    val l = offX + rectBmp.left * scale
    val t = offY + rectBmp.top * scale
    val r = offX + rectBmp.right * scale
    val b = offY + rectBmp.bottom * scale
    val corners = listOf(Offset(l, t), Offset(r, t), Offset(l, b), Offset(r, b))
    val anchors = listOf(rectBmp.bottomRight, Offset(rectBmp.left, rectBmp.bottom), Offset(rectBmp.right, rectBmp.top), rectBmp.topLeft)

    fun nearestCorner(): Int = corners.indices.minBy { (corners[it] - start).getDistance() }

    if (corners.indexOfFirst { (it - start).getDistance() <= slop } != -1) {
        return CropDrag.Corner(anchors[corners.indexOfFirst { (it - start).getDistance() <= slop }])
    }
    val nearLeft = kotlin.math.abs(start.x - l) <= slop && start.y in t..b
    val nearRight = kotlin.math.abs(start.x - r) <= slop && start.y in t..b
    val nearTop = kotlin.math.abs(start.y - t) <= slop && start.x in l..r
    val nearBottom = kotlin.math.abs(start.y - b) <= slop && start.x in l..r
    if (nearLeft || nearRight || nearTop || nearBottom) {
        // A locked ratio can't hold on a single edge - treat it as the nearest
        // corner so the rectangle keeps its proportions while resizing.
        if (ratioLocked) return CropDrag.Corner(anchors[nearestCorner()])
        return CropDrag.Edge(when { nearLeft -> 0; nearTop -> 1; nearRight -> 2; else -> 3 })
    }
    if (start.x in l..r && start.y in t..b) return CropDrag.Move
    return null
}

/** Applies one drag step (bitmap pixels) to the crop rectangle. Pure geometry - no Compose. */
private fun applyCropDrag(rect: Rect, mode: CropDrag, delta: Offset, aspect: Float?, bmpW: Float, bmpH: Float): Rect {
    return when (mode) {
        CropDrag.Move -> {
            val dx = delta.x.coerceIn(-rect.left, bmpW - rect.right)
            val dy = delta.y.coerceIn(-rect.top, bmpH - rect.bottom)
            rect.translate(dx, dy)
        }
        is CropDrag.Edge -> {
            var (l, t, r, b) = listOf(rect.left, rect.top, rect.right, rect.bottom)
            when (mode.edge) {
                0 -> l = (l + delta.x).coerceIn(0f, r - MIN_CROP_PX)
                1 -> t = (t + delta.y).coerceIn(0f, b - MIN_CROP_PX)
                2 -> r = (r + delta.x).coerceIn(l + MIN_CROP_PX, bmpW)
                else -> b = (b + delta.y).coerceIn(t + MIN_CROP_PX, bmpH)
            }
            Rect(l, t, r, b)
        }
        is CropDrag.Corner -> {
            val anchor = mode.anchor
            val grabX = if (anchor.x <= rect.left + 0.5f) rect.right else rect.left
            val grabY = if (anchor.y <= rect.top + 0.5f) rect.bottom else rect.top
            var w = kotlin.math.abs(grabX + delta.x - anchor.x)
            var h = kotlin.math.abs(grabY + delta.y - anchor.y)
            val ratio = aspect ?: 0f
            if (ratio > 0f) {
                if (w / h.coerceAtLeast(1f) > ratio) w = h * ratio else h = w / ratio
            }
            w = w.coerceAtLeast(MIN_CROP_PX)
            h = h.coerceAtLeast(MIN_CROP_PX)
            val sx = if (grabX + delta.x >= anchor.x) 1f else -1f
            val sy = if (grabY + delta.y >= anchor.y) 1f else -1f
            var l = (if (sx > 0) anchor.x else anchor.x - w).coerceIn(0f, bmpW)
            var t = (if (sy > 0) anchor.y else anchor.y - h).coerceIn(0f, bmpH)
            var r = (if (sx > 0) anchor.x + w else anchor.x).coerceIn(0f, bmpW)
            var bb = (if (sy > 0) anchor.y + h else anchor.y).coerceIn(0f, bmpH)
            if (r - l < MIN_CROP_PX || bb - t < MIN_CROP_PX) return rect
            Rect(l, t, r, bb)
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawCropOverlay(rect: Rect, scale: Float, offX: Float, offY: Float) {
    val l = offX + rect.left * scale
    val t = offY + rect.top * scale
    val r = offX + rect.right * scale
    val b = offY + rect.bottom * scale
    val dim = HertzScrim.copy(alpha = 0.55f)
    drawRect(dim, topLeft = Offset(0f, 0f), size = androidx.compose.ui.geometry.Size(size.width, t))
    drawRect(dim, topLeft = Offset(0f, b), size = androidx.compose.ui.geometry.Size(size.width, size.height - b))
    drawRect(dim, topLeft = Offset(0f, t), size = androidx.compose.ui.geometry.Size(l, b - t))
    drawRect(dim, topLeft = Offset(r, t), size = androidx.compose.ui.geometry.Size(size.width - r, b - t))
    drawRect(HertzOnScrim, topLeft = Offset(l, t), size = androidx.compose.ui.geometry.Size(r - l, b - t), style = Stroke(width = HertzDimensions.StrokeWidthThin.toPx()))
    // Rule-of-thirds grid.
    val gridColor = HertzOnScrim.copy(alpha = 0.55f)
    val gridWidth = HertzDimensions.Grid.toPx()
    for (i in 1..2) {
        val gx = l + (r - l) * i / 3f
        drawLine(gridColor, Offset(gx, t), Offset(gx, b), strokeWidth = gridWidth)
        val gy = t + (b - t) * i / 3f
        drawLine(gridColor, Offset(l, gy), Offset(r, gy), strokeWidth = gridWidth)
    }
    // Corner handles: white dots with a dark outline, visible on any photo.
    val handleR = HertzDimensions.GridMedium.toPx()
    listOf(Offset(l, t), Offset(r, t), Offset(l, b), Offset(r, b)).forEach { center ->
        drawCircle(HertzScrim.copy(alpha = 0.45f), radius = handleR + HertzDimensions.Grid.toPx(), center = center)
        drawCircle(HertzOnScrim, radius = handleR, center = center)
    }
}
