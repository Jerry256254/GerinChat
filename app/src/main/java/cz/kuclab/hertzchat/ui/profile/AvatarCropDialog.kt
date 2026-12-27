package cz.kuclab.hertzchat.ui.profile

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.media.ImageEditor
import cz.kuclab.hertzchat.ui.chat.PhotoSource
import cz.kuclab.hertzchat.ui.chat.decodeBoundedBitmap
import cz.kuclab.hertzchat.ui.common.ExternalChromeBar
import cz.kuclab.hertzchat.ui.common.GlassCircleButton
import cz.kuclab.hertzchat.ui.common.HertzScreenAppear
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzIcons
import cz.kuclab.hertzchat.ui.theme.HertzOnScrim
import cz.kuclab.hertzchat.ui.theme.HertzScrim
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max

/**
 * The avatar picker: choose a photo, then frame it in the one fixed round crop -
 * pinch to zoom, drag to pan, nothing else. The confirmed square JPEG is what the
 * circle avatars clip everywhere, so the round overlay here is exactly the result.
 */
@Composable
fun AvatarCropDialog(source: PhotoSource, onCancel: () -> Unit, onConfirm: (ByteArray) -> Unit) {
    val context = LocalContext.current
    var bitmap by remember(source) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(source) {
        bitmap = withContext(Dispatchers.IO) { decodeAvatarBitmap(context, source) }
    }

    Dialog(onDismissRequest = onCancel, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        HertzScreenAppear(Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize().background(HertzScrim)) {
            val bmp = bitmap
            if (bmp == null) {
                Text(
                    stringResource(R.string.avatar_loading),
                    color = HertzOnScrim,
                    modifier = Modifier.align(Alignment.Center),
                )
            } else {
                AvatarCropArea(bitmap = bmp, onConfirm = onConfirm)
            }
            // Glass controls over the black surface - the app's chrome, not the
            // editor's plain icon row.
            ExternalChromeBar(
                title = stringResource(R.string.avatar_profile_photo),
                onBack = onCancel,
                backContentDescription = stringResource(R.string.avatar_crop_cancel),
                modifier = Modifier.align(Alignment.TopCenter),
            )
        }
        }
    }
}

@Composable
private fun AvatarCropArea(bitmap: Bitmap, onConfirm: (ByteArray) -> Unit) {
    var zoom by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    // Mirrored from the crop area's own constraints below; the confirm button reads
    // it to map the visible square back into bitmap pixels.
    var cropPx by remember { mutableFloatStateOf(1f) }
    val density = LocalDensity.current

    // The crop area takes whatever space the hint and the confirm button leave, so
    // nothing is clipped at large font scales or on short screens; the crop math
    // still runs in the same square pixels as before.
    Column(
        modifier = Modifier.fillMaxSize().padding(top = HertzDimensions.BarContentTop),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentAlignment = Alignment.Center,
        ) {
            val sizedCropPx = with(density) { (minOf(maxWidth, maxHeight) - HertzDimensions.SectionSpaceLarge).toPx() }.coerceAtLeast(1f)
            SideEffect { cropPx = sizedCropPx }

            fun clampOffsets() {
                // The photo may never uncover the crop square: panning stops where
                // its edge would cross the square's edge.
                val limit = sizedCropPx * (zoom - 1f) / 2f
                offsetX = offsetX.coerceIn(-limit, limit)
                offsetY = offsetY.coerceIn(-limit, limit)
            }

            // Re-clamp when the square changes size so a stale pan cannot uncover it.
            LaunchedEffect(sizedCropPx) { clampOffsets() }

            Box(
                modifier = Modifier
                    .size(with(density) { sizedCropPx.toDp() })
                    .pointerInput(sizedCropPx) {
                        detectTransformGestures { _, pan, gestureZoom, _ ->
                            zoom = (zoom * gestureZoom).coerceIn(1f, 5f)
                            offsetX += pan.x
                            offsetY += pan.y
                            clampOffsets()
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                // Laid out at exactly the crop size with Crop, so gesture zoom 1
                // is the full photo and every zoom level stays a centred cover.
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer(
                            scaleX = zoom,
                            scaleY = zoom,
                            translationX = offsetX,
                            translationY = offsetY,
                        ),
                )
                // Dim everything outside the round crop - the hole is the photo.
                // Offscreen: without it the Clear circle would punch through the
                // photo down to the app behind the dialog instead of just the dim.
                Canvas(
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
                    },
                ) {
                    drawRect(HertzScrim.copy(alpha = 0.55f))
                    drawCircle(
                        color = Color.Transparent,
                        radius = sizedCropPx / 2f,
                        blendMode = androidx.compose.ui.graphics.BlendMode.Clear,
                    )
                    drawCircle(
                        color = HertzOnScrim.copy(alpha = 0.8f),
                        radius = sizedCropPx / 2f,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f * density.density),
                    )
                }
            }
        }
        Text(
            stringResource(R.string.avatar_crop_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = HertzOnScrim.copy(alpha = 0.7f),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(start = HertzDimensions.SectionSpace, end = HertzDimensions.SectionSpace, top = HertzDimensions.GridXXLarge),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(HertzDimensions.GridLarge),
            modifier = Modifier.padding(top = HertzDimensions.GridXLarge, bottom = HertzDimensions.SectionSpace),
        ) {
            GlassCircleButton(
                icon = HertzIcons.Check,
                contentDescription = stringResource(R.string.avatar_crop_confirm),
                onClick = {
                    val rect = cropRect(bitmap, cropPx, zoom, offsetX, offsetY)
                    onConfirm(ImageEditor.toJpegBytes(ImageEditor.cropToRect(bitmap, rect)))
                },
                size = HertzDimensions.ToolButtonHeight,
                accent = true,
            )
        }
    }
}

/**
 * Maps the visible crop square back into bitmap pixels: the photo is drawn
 * covering the square then zoomed by [zoom] around its centre and shifted by
 * ([offsetX], [offsetY]), so the square's corners invert through that transform.
 */
private fun cropRect(bitmap: Bitmap, cropPx: Float, zoom: Float, offsetX: Float, offsetY: Float): android.graphics.Rect {
    val drawn = max(cropPx / bitmap.width, cropPx / bitmap.height)
    val scale = drawn * zoom
    // The drawn bitmap is centred in the square before the gesture shift.
    val left = (cropPx - bitmap.width * drawn) / 2f
    val top = (cropPx - bitmap.height * drawn) / 2f
    val invLeft = (0f - left - offsetX) / scale
    val invTop = (0f - top - offsetY) / scale
    val side = cropPx / scale
    return android.graphics.Rect(
        invLeft.toInt().coerceIn(0, bitmap.width - 1),
        invTop.toInt().coerceIn(0, bitmap.height - 1),
        (invLeft + side).toInt().coerceIn(1, bitmap.width),
        (invTop + side).toInt().coerceIn(1, bitmap.height),
    )
}

/**
 * The crop math runs on this decode - cap it so a 48MP photo doesn't eat RAM.
 * Shared with the photo editor; runs on the caller's thread (Dispatchers.IO here).
 */
private fun decodeAvatarBitmap(context: android.content.Context, source: PhotoSource): Bitmap? =
    decodeBoundedBitmap(context, source, maxSidePx = 1024)
