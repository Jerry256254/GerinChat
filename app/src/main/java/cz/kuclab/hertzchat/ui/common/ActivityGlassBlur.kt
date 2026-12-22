package cz.kuclab.hertzchat.ui.common

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import cz.kuclab.hertzchat.ui.theme.GerinPalette
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import kotlin.math.roundToInt

private const val ACTIVITY_SNAPSHOT_SCALE = 0.5f

private data class ActivitySnapshot(
    val bitmap: Bitmap,
    val image: ImageBitmap,
    val locationOnScreen: IntOffset,
    val contentSize: IntSize,
)

private fun Context.findActivityWindow(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivityWindow()
    else -> null
}

/**
 * Captures real window pixels at half size. Unlike decorView.draw(software
 * Canvas), PixelCopy includes hardware-rendered Compose content. The destination
 * bitmap scales the source, keeping allocation and subsequent blur cost bounded.
 */
private fun captureActivity(
    activity: Activity,
    handler: Handler,
    onCaptured: (ActivitySnapshot?) -> Unit,
) {
    val decor = activity.window.decorView
    val width = decor.width
    val height = decor.height
    if (width <= 0 || height <= 0) {
        onCaptured(null)
        return
    }
    val bitmap = Bitmap.createBitmap(
        (width * ACTIVITY_SNAPSHOT_SCALE).toInt().coerceAtLeast(1),
        (height * ACTIVITY_SNAPSHOT_SCALE).toInt().coerceAtLeast(1),
        Bitmap.Config.ARGB_8888,
    )
    val location = IntArray(2)
    decor.getLocationOnScreen(location)
    val snapshot = ActivitySnapshot(
        bitmap = bitmap,
        image = bitmap.asImageBitmap(),
        locationOnScreen = IntOffset(location[0], location[1]),
        contentSize = IntSize(width, height),
    )
    val requested = runCatching {
        PixelCopy.request(activity.window, bitmap, { result ->
            if (result == PixelCopy.SUCCESS) {
                onCaptured(snapshot)
            } else {
                bitmap.recycle()
                onCaptured(null)
            }
        }, handler)
    }.isSuccess
    if (!requested) {
        bitmap.recycle()
        onCaptured(null)
    }
}

/**
 * Draws a neutral, blurred activity snapshot behind a dedicated empty layout
 * node. [GlassSurface] applies this only to its background child, never to the
 * node containing text or controls, so a render effect cannot blur content.
 * The caller clips the node to the glass shape. No window flag is changed and
 * nothing is drawn outside that node; the surrounding activity stays sharp.
 */
fun Modifier.activityGlassBlur(
    radius: Dp = HertzDimensions.OverlayBlurRadius,
): Modifier = composed {
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    val activity = remember(context) { context.findActivityWindow() }
    val rootView = view.rootView
    val snapshotState = remember(activity, rootView) { mutableStateOf<ActivitySnapshot?>(null) }
    val captureActive = remember(activity, rootView) { mutableStateOf(true) }
    var composableLocation by remember(activity, rootView) { mutableStateOf(IntOffset.Zero) }
    val radiusPx = with(density) { radius.toPx() }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    LaunchedEffect(activity, rootView) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && activity != null && rootView !== activity.window.decorView) {
            captureActivity(activity, mainHandler) { captured ->
                if (captureActive.value) {
                    snapshotState.value = captured
                } else {
                    captured?.bitmap?.recycle()
                }
            }
        }
    }
    DisposableEffect(activity, rootView, snapshotState) {
        onDispose {
            captureActive.value = false
            runCatching { snapshotState.value?.bitmap?.recycle() }
            snapshotState.value = null
        }
    }

    val neutralFilter = remember {
        ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
    }
    val platformBlur = remember(radiusPx) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            BlurEffect(radiusPx, radiusPx)
        } else {
            null
        }
    }

    this
        .onGloballyPositioned { coordinates ->
            val viewLocation = IntArray(2)
            view.getLocationOnScreen(viewLocation)
            val position = coordinates.positionInRoot()
            val newLocation = IntOffset(
                viewLocation[0] + position.x.roundToInt(),
                viewLocation[1] + position.y.roundToInt(),
            )
            composableLocation = newLocation
        }
        .graphicsLayer {
            clip = true
            renderEffect = platformBlur
        }
        .drawBehind {
            val current = snapshotState.value
            if (platformBlur == null || current == null) {
                // API 26-30 and the first frame get a readable translucent
                // fallback, never a sharp frozen screenshot presented as blur.
                drawRect(color = Color(GerinPalette.Background).copy(alpha = 0.35f))
            } else {
                val offset = IntOffset(
                    current.locationOnScreen.x - composableLocation.x,
                    current.locationOnScreen.y - composableLocation.y,
                )
                drawImage(
                    image = current.image,
                    dstOffset = offset,
                    dstSize = current.contentSize,
                    colorFilter = neutralFilter,
                )
            }
        }
}
