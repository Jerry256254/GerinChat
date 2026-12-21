package cz.kuclab.hertzchat.ui.chat

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import java.io.ByteArrayInputStream
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.toArgb
import cz.kuclab.hertzchat.media.ImageEditor
import kotlin.math.max

/**
 * Bitmap work for the photo editor and the avatar cropper. Nothing in this file
 * may run on the main thread: decodes, rotates, crops, bakes and JPEG encodes are
 * called from Dispatchers.IO/Default by the composables that own the state.
 */

/** One finger stroke in *bitmap* pixels, so it stays glued to the photo whatever the preview size. */
internal data class EditorStroke(
    val points: List<Offset>,
    val color: Color,
    /** Brush diameter in bitmap pixels. */
    val widthPx: Float,
    val kind: StrokeKind,
)

internal enum class StrokeKind { DRAW, CENSOR }

internal fun Rect.toAndroidRect(): android.graphics.Rect =
    android.graphics.Rect(left.toInt(), top.toInt(), right.toInt(), bottom.toInt())

/** Maps a stroke from preview-bitmap pixels into another bitmap space (per-axis scale). */
internal fun EditorStroke.scaled(sx: Float, sy: Float): EditorStroke = copy(
    points = points.map { Offset(it.x * sx, it.y * sy) },
    widthPx = widthPx * (sx + sy) / 2f,
)

/** Maps a crop rectangle between bitmap coordinate spaces (per-axis scale). */
internal fun Rect.scaled(sx: Float, sy: Float): Rect = Rect(left * sx, top * sy, right * sx, bottom * sy)

/**
 * Always returns an active, valid crop rectangle. Null means the source aspect
 * (the full image), not "no crop"; non-positive values mean free form.
 */
internal fun defaultEditorCropRect(width: Int, height: Int, aspect: Float?): Rect {
    if (width <= 0 || height <= 0) return Rect.Zero
    val w = width.toFloat()
    val h = height.toFloat()
    if (aspect == null) return Rect(0f, 0f, w, h)
    if (aspect <= 0f) {
        val cropW = w * 0.9f
        val cropH = h * 0.9f
        return Rect((w - cropW) / 2f, (h - cropH) / 2f, (w + cropW) / 2f, (h + cropH) / 2f)
    }
    val current = w / h
    val (cropW, cropH) = if (current > aspect) {
        h * aspect to h
    } else {
        w to w / aspect
    }
    val left = (w - cropW) / 2f
    val top = (h - cropH) / 2f
    return Rect(left, top, left + cropW, top + cropH)
}

/**
 * Power-of-two [BitmapFactory.Options.inSampleSize] that lands the decoded longest
 * side in [maxSidePx, 2 * maxSidePx) for large photos (small ones decode
 * untouched): small enough to be cheap, large enough to stay sharp. Pure math -
 * extracted so the bound is unit-testable.
 */
internal fun computeSampleSize(outWidth: Int, outHeight: Int, maxSidePx: Int): Int {
    var sample = 1
    while (max(outWidth, outHeight) / (sample * 2) >= maxSidePx) sample *= 2
    return sample
}

/**
 * Bounded decode shared by the photo-editor preview and the avatar cropper: a
 * 48MP photo must never be decoded at full size just to be shown small. Returns
 * null when the source is unreadable. Runs on the caller's thread - call from
 * Dispatchers.IO, never from main.
 *
 * UriSource decodes in two phases straight from the content stream - a bounds
 * pass, then a reopened stream with the sampled options - so a large photo is
 * never read fully into a ByteArray. BytesSource decodes from the bytes that
 * are already in memory.
 */
fun decodeBoundedBitmap(context: Context, source: PhotoSource, maxSidePx: Int): Bitmap? {
    val decoded = when (source) {
        is PhotoSource.UriSource -> decodeBoundedUri(context, source.uri, maxSidePx)
        is PhotoSource.BytesSource -> decodeBoundedBytes(source.bytes, maxSidePx)
    } ?: return null
    val orientation = readExifOrientation(context, source)
    return applyExifOrientation(decoded, orientation)
}

private fun readExifOrientation(context: Context, source: PhotoSource): Int {
    val orientation = runCatching {
        when (source) {
            is PhotoSource.UriSource -> context.contentResolver.openInputStream(source.uri)?.use { input ->
                ExifInterface(input).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            }
            is PhotoSource.BytesSource -> ExifInterface(ByteArrayInputStream(source.bytes)).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        }
    }.getOrNull()
    return orientation ?: ExifInterface.ORIENTATION_NORMAL
}

private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
    if (orientation == ExifInterface.ORIENTATION_NORMAL || orientation == ExifInterface.ORIENTATION_UNDEFINED) {
        return bitmap
    }
    val matrix = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> {
            matrix.setRotate(180f)
            matrix.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_TRANSPOSE -> {
            matrix.setRotate(90f)
            matrix.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
        ExifInterface.ORIENTATION_TRANSVERSE -> {
            matrix.setRotate(-90f)
            matrix.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
        else -> return bitmap
    }
    val oriented = runCatching {
        Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }.getOrNull() ?: return bitmap
    if (oriented !== bitmap) bitmap.recycle()
    return oriented
}

/**
 * Two-phase stream decode for content Uris. Phase 1 reads only the bounds via
 * [BitmapFactory.Options.inJustDecodeBounds]; phase 2 reopens the stream (the
 * bounds pass consumed it) and decodes with the computed sample size.
 * Fail-closed: an unopenable stream, a failed pass or invalid bounds return null.
 */
private fun decodeBoundedUri(context: Context, uri: android.net.Uri, maxSidePx: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    // decodeStream returns null by design in the bounds pass; only the options
    // carry the result.
    val boundsPass = runCatching {
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    }
    if (boundsPass.isFailure || bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val opts = BitmapFactory.Options().apply {
        inSampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, maxSidePx)
    }
    return runCatching {
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    }.getOrNull()
}

/** Same bounded decode for sources whose bytes are already in memory. */
private fun decodeBoundedBytes(bytes: ByteArray, maxSidePx: Int): Bitmap? {
    if (bytes.isEmpty()) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val opts = BitmapFactory.Options().apply {
        inSampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, maxSidePx)
    }
    return runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) }.getOrNull()
}

/** Export decode window: the sampled longest side stays below 4096 px. */
private const val EXPORT_DECODE_WINDOW_PX = 2048

/**
 * Bounded export decode; even a 48 MP camera source cannot allocate a full-size
 * bitmap merely because the user confirmed an edit. Runs on the caller's thread -
 * call from Dispatchers.IO/Default, never from main.
 */
internal fun decodeExportBitmap(context: Context, source: PhotoSource): Bitmap? =
    decodeBoundedBitmap(context, source, EXPORT_DECODE_WINDOW_PX)

/**
 * The bounded export: decode, rotate, crop and bake below 4096 px on the long
 * side, then JPEG-encode. [cropRect] and [strokes] arrive in *preview* bitmap
 * pixels (the space [rotatedPreview] lives in) and are scaled into export pixels
 * here, so the exported image matches what the preview showed. Throws when the
 * source cannot be decoded - callers surface that as an export error. Runs on
 * the caller's thread - call from Dispatchers.Default, never from main.
 */
internal fun exportEditedJpeg(
    context: Context,
    source: PhotoSource,
    rotationDegrees: Float,
    cropRect: Rect?,
    rotatedPreview: Bitmap,
    strokes: List<EditorStroke>,
    jpegQuality: Int,
): ByteArray {
    val full = decodeExportBitmap(context, source) ?: error("decode failed")
    val rotated = ImageEditor.rotate(full, rotationDegrees)
    val rx = rotated.width.toFloat() / rotatedPreview.width.toFloat()
    val ry = rotated.height.toFloat() / rotatedPreview.height.toFloat()
    val cropped = if (cropRect == null) rotated else ImageEditor.cropToRect(rotated, cropRect.scaled(rx, ry).toAndroidRect())
    // Strokes were recorded against the cropped preview; scale them into the
    // cropped full-res space (both crops frame the same photo region).
    val previewCropped = if (cropRect == null) rotatedPreview else ImageEditor.cropToRect(rotatedPreview, cropRect.toAndroidRect())
    val sx = cropped.width.toFloat() / previewCropped.width.toFloat()
    val sy = cropped.height.toFloat() / previewCropped.height.toFloat()
    val baked = bakeStrokes(cropped, strokes.map { it.scaled(sx, sy) })
    return ImageEditor.toJpegBytes(baked, jpegQuality)
}

/**
 * Bakes every stroke into a fresh copy of [base]: draw strokes first, censor
 * strokes on top - the z-order exported images have always had. Used for the
 * full-res export and for undo rebakes; the incremental preview path
 * ([bakeStroke]) preserves the same order. Runs on the caller's thread.
 */
internal fun bakeStrokes(base: Bitmap, strokes: List<EditorStroke>): Bitmap {
    if (strokes.isEmpty()) return base
    val out = base.copy(Bitmap.Config.ARGB_8888, true)
    val canvas = Canvas(out)
    strokes.filter { it.kind == StrokeKind.DRAW }.forEach { bakeStroke(canvas, base, it) }
    strokes.filter { it.kind == StrokeKind.CENSOR }.forEach { bakeStroke(canvas, base, it) }
    return out
}

/**
 * A fresh MUTABLE working copy of [base] with [strokes] baked in - what undo and
 * draw-after-censor rebakes swap into the preview. Unlike [bakeStrokes] it never
 * returns [base] itself, because the working bitmap must stay mutable for the
 * next incremental [bakeStroke]. Runs on the caller's thread.
 */
internal fun rebakeWorking(base: Bitmap, strokes: List<EditorStroke>): Bitmap {
    val rebaked = bakeStrokes(base, strokes)
    return if (rebaked === base) base.copy(Bitmap.Config.ARGB_8888, true) ?: base else rebaked
}

/**
 * Draws ONE stroke onto an existing mutable canvas - the incremental path that
 * keeps editing cheap: no full-bitmap re-copy and no re-baking of older strokes
 * after every commit. Mosaic tiles sample the clean [cleanBase] (never the
 * already-censored working bitmap), so the result matches a full rebake.
 * A draw stroke committed while censor strokes exist must NOT use this path -
 * censors always bake on top, so that case rebakes via [bakeStrokes] instead.
 * Runs on the caller's thread.
 */
internal fun bakeStroke(canvas: Canvas, cleanBase: Bitmap, stroke: EditorStroke) {
    when (stroke.kind) {
        StrokeKind.DRAW -> {
            val paint = Paint().apply {
                color = stroke.color.toArgb()
                style = Paint.Style.STROKE
                strokeWidth = stroke.widthPx
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                isAntiAlias = true
            }
            canvas.drawPath(stroke.toAndroidPath(), paint)
        }
        StrokeKind.CENSOR -> stampMosaic(cleanBase, canvas, stroke)
    }
}

internal fun EditorStroke.toAndroidPath(): android.graphics.Path {
    val path = Path().apply {
        if (points.isNotEmpty()) {
            moveTo(points.first().x, points.first().y)
            points.drop(1).forEach { lineTo(it.x, it.y) }
        }
    }
    return path.asAndroidPath()
}

/**
 * Stamps mosaic tiles along the stroke: each tile is filled with the average color of
 * the *original* photo underneath, so the censored area reads as pixelated photo
 * rather than a flat bar - while staying genuinely unreadable.
 */
private fun stampMosaic(base: Bitmap, canvas: Canvas, stroke: EditorStroke) {
    val tile = (minOf(base.width, base.height) / 36).coerceAtLeast(8)
    val radius = (stroke.widthPx / 2f).coerceAtLeast(tile.toFloat())
    val paint = Paint().apply { style = Paint.Style.FILL }
    val stamped = mutableSetOf<Pair<Int, Int>>()

    fun stampAt(cx: Float, cy: Float) {
        val left = (cx - radius).toInt().coerceAtLeast(0)
        val top = (cy - radius).toInt().coerceAtLeast(0)
        val right = (cx + radius).toInt().coerceAtMost(base.width - 1)
        val bottom = (cy + radius).toInt().coerceAtMost(base.height - 1)
        var tx = (left / tile) * tile
        while (tx < right) {
            var ty = (top / tile) * tile
            while (ty < bottom) {
                if (stamped.add(tx to ty)) {
                    paint.color = averageTileColor(base, tx, ty, tile)
                    canvas.drawRect(tx.toFloat(), ty.toFloat(), (tx + tile).toFloat(), (ty + tile).toFloat(), paint)
                }
                ty += tile
            }
            tx += tile
        }
    }

    if (stroke.points.size == 1) {
        stampAt(stroke.points.first().x, stroke.points.first().y)
        return
    }
    // Walk segments densely so fast swipes don't leave gaps between stamps.
    stroke.points.zipWithNext().forEach { (a, b) ->
        val dist = kotlin.math.hypot(b.x - a.x, b.y - a.y)
        val steps = (dist / (tile / 2f)).toInt().coerceAtLeast(1)
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            stampAt(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
        }
    }
}

private fun averageTileColor(base: Bitmap, tx: Int, ty: Int, tile: Int): Int {
    val right = (tx + tile).coerceAtMost(base.width)
    val bottom = (ty + tile).coerceAtMost(base.height)
    var r = 0L
    var g = 0L
    var b = 0L
    var n = 0L
    // Sample every 3rd pixel - plenty for an average, much cheaper than every pixel.
    var y = ty
    while (y < bottom) {
        var x = tx
        while (x < right) {
            val pixel = base.getPixel(x, y)
            r += android.graphics.Color.red(pixel)
            g += android.graphics.Color.green(pixel)
            b += android.graphics.Color.blue(pixel)
            n++
            x += 3
        }
        y += 3
    }
    if (n == 0L) n = 1
    return android.graphics.Color.rgb((r / n).toInt(), (g / n).toInt(), (b / n).toInt())
}
