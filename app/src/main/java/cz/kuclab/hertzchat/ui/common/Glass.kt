package cz.kuclab.hertzchat.ui.common

import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.util.Log
import android.view.View
import android.view.Window
import android.view.WindowManager
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.window.DialogWindowProvider
import cz.kuclab.hertzchat.BuildConfig
import cz.kuclab.hertzchat.ui.theme.GerinPalette
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzMotion
import cz.kuclab.hertzchat.ui.theme.HertzOnScrim
import cz.kuclab.hertzchat.ui.theme.HertzScrim
import cz.kuclab.hertzchat.ui.theme.HertzShapes
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.hazeChild

/**
 * The app's glass language: every floating surface (bars, bubbles, rows,
 * input, menus, dialogs) is the same material - a translucent fill over
 * blurred content behind it, plus a hairline edge. No gradients, no light
 * streaks: the blur itself is the decoration.
 *
 * Two blur mechanisms, because Android gives no single one:
 * - in-layout chrome (the floating top bars over scrolling lists) blurs via
 *   Haze: the screen puts [dev.chrisbanes.haze.haze] on its scrolling content
 *   and passes the [HazeState] down to the bars, which register with
 *   [hazeChild]. Real blur on Android 12L+, a matching tint scrim below.
 * - popup menus, dialogs and bottom sheets live in their own windows, where
 *   Haze can't reach, so they blur with the platform blur-behind instead
 *   (see [WindowBlurBehind], Android 12+) over a translucent fill.
 */
object HertzGlass {
    /** Default translucent fill for bars, rows and bubbles-theirs. */
    @Composable
    fun fill(): Color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.55f)

    /** Elevated menus, sheets and highlighted cards: one step above the screen. */
    @Composable
    fun fillRaised(): Color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f)

    /** The composer and other controls pinned above conversation content. */
    @Composable
    fun fillPinned(): Color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.60f)

    /** Anchored menus stay readable with or without platform window blur. */
    @Composable
    fun menuFill(): Color {
        val blurred = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        return MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = if (blurred) 0.68f else 0.94f)
    }

    /** Modal dialogs and sheets use the same material with a heavier reading fill. */
    @Composable
    fun dialogFill(): Color {
        val blurred = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        return MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = if (blurred) 0.82f else 0.96f)
    }

    /** Hairline edge around every glass surface. */
    @Composable
    fun stroke(): Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.20f)

    /** The one frosted tint used by every in-layout Haze surface. */
    @Composable
    fun hazeTint(): Color = MaterialTheme.colorScheme.surface.copy(alpha = 0.42f)

    /** The one Haze style every blurred bar in the app shares. */
    @Composable
    fun hazeStyle(): HazeStyle = HazeStyle(tint = hazeTint(), blurRadius = HertzDimensions.BlurRadius, noiseFactor = 0f)

    /** Own-message bubbles use the brand action red as translucent glass. */
    @Composable
    fun bubbleMine(): Color = MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)

    /** Other people's bubbles use the same neutral glass as bars and cards. */
    @Composable
    fun bubbleTheirs(): Color = fill()

    /** Main text on glass. */
    @Composable
    fun contentOnGlass(): Color = MaterialTheme.colorScheme.onSurface

    /** Small accent text uses the lighter accessible red, not the action-fill red. */
    @Composable
    fun accentText(): Color = Color(GerinPalette.PrimaryText)
}

/**
 * The hairline edge around a glass surface. Drawn as a modifier so any
 * container (Box, Surface, button) becomes glass with the same line.
 */
fun Modifier.glassEdge(
    shape: Shape,
    interactionSource: MutableInteractionSource? = null,
): Modifier = composed {
    val focused = interactionSource?.collectIsFocusedAsState()?.value == true
    val base = border(width = HertzDimensions.Hairline, color = HertzGlass.stroke(), shape = shape)
    // Focus adds an instant ring; the base hairline never changes width, so
    // focusing a field cannot re-measure or shift its contents by one pixel.
    if (focused) {
        base.border(width = HertzDimensions.FocusRing, color = MaterialTheme.colorScheme.primary, shape = shape)
    } else {
        base
    }
}

/** Focus-only ring for rows nested inside an already bordered glass container. */
fun Modifier.glassFocusRing(
    shape: Shape,
    interactionSource: MutableInteractionSource,
): Modifier = composed {
    val focused = interactionSource.collectIsFocusedAsState().value
    if (focused) {
        border(
            width = HertzDimensions.FocusRing,
            color = MaterialTheme.colorScheme.primary,
            shape = shape,
        )
    } else {
        Modifier
    }
}

/**
 * One glass panel: tinted shadow, translucent fill, hairline edge. Pass a
 * [hazeState] for chrome that floats over scrolling content (the top bars) -
 * Haze paints blurred content behind the panel and a translucent underlay
 * keeps the text readable when blur is unavailable; shadow, edge and content
 * stay untouched.
 * Everything that sits on the flat background (bubbles, rows, cards, the
 * input pill) keeps its plain translucent fill - there is nothing behind it
 * worth blurring. Pass [shadowElevation] = HertzDimensions.NoElevation inside scrolling lists -
 * per-item shadows cost an offscreen pass each, the edge alone carries the
 * glass there.
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = HertzShapes.Card,
    fill: Color = HertzGlass.fill(),
    showEdge: Boolean = true,
    shadowElevation: Dp = HertzDimensions.GlassElevation,
    onClick: (() -> Unit)? = null,
    hazeState: HazeState? = null,
    onLongClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val interactive = enabled && (onClick != null || onLongClick != null)
    val press = if (interactive) glassPressAlpha(source) else 0f
    val scrim = MaterialTheme.colorScheme.scrim
    val pressColor = HertzGlass.contentOnGlass()
    val clickableMod = if (onClick != null || onLongClick != null) {
        Modifier.clip(shape).glassClickable(
            interactionSource = source,
            onClick = onClick ?: {},
            onLongClick = onLongClick,
            enabled = enabled,
        )
    } else {
        Modifier
    }
    val hazeMod = if (hazeState != null) {
        Modifier.hazeChild(hazeState, shape, HertzGlass.hazeStyle())
    } else {
        Modifier
    }
    // Haze supplies the blur, never the only readable background. A translucent
    // underlay remains when blur is unsupported, disabled or still initializing.
    val underlay = if (hazeState != null) fill.copy(alpha = fill.alpha * 0.55f) else fill
    Box(
        modifier = modifier
            .shadow(shadowElevation, shape, clip = false, ambientColor = scrim.copy(alpha = 0.30f), spotColor = scrim.copy(alpha = 0.45f))
            .clip(shape)
            // Underlay is behind Haze, not painted over its blurred output.
            // If blur is unavailable, Haze's translucent tint still composites
            // over this readable fallback instead of leaving transparent chrome.
            .background(underlay)
            .then(hazeMod)
            .then(clickableMod)
            .then(
                if (showEdge) {
                    Modifier.glassEdge(shape, source)
                } else {
                    Modifier.glassFocusRing(shape, source)
                },
            ),
    ) {
        content()
        if (press > 0f) {
            Box(Modifier.matchParentSize().background(pressColor.copy(alpha = 0.08f * press), shape))
        }
    }
}

/**
 * Press feedback for glass: no ripple wash (gone app-wide, it read as a grey
 * shadow blooming over the frost). Instead the surface tints a breath brighter
 * while held. Returns the animated pressed-ness 0..1 for overlays.
 */
@Composable
fun glassPressAlpha(interactionSource: MutableInteractionSource): Float {
    val pressed by interactionSource.collectIsPressedAsState()
    return animateFloatAsState(if (pressed) 1f else 0f, HertzMotion.pressSpec(), label = "glassPress").value
}

/** Click handling with no ripple indication - the caller draws the press tint itself. */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.glassClickable(
    interactionSource: MutableInteractionSource,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    enabled: Boolean = true,
): Modifier = if (onLongClick != null) {
    combinedClickable(
        interactionSource = interactionSource,
        indication = null,
        enabled = enabled,
        onClick = onClick,
        onLongClick = onLongClick,
    )
} else {
    clickable(interactionSource = interactionSource, indication = null, enabled = enabled, onClick = onClick)
}

/** Round glass icon button for bars and menus (back, options, settings, mic). */
@Composable
fun GlassCircleButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    size: Dp = HertzDimensions.TouchTarget,
    /** Solid accent fill for the primary action; glass otherwise. */
    accent: Boolean = false,
    /** Solid red fill for destructive/recording states. */
    danger: Boolean = false,
    /** Blur behind this button - same deal as [GlassSurface]; ignored for solid accent/danger fills. */
    hazeState: HazeState? = null,
    /** Readable dark scrim for camera, WebView, player and editor surfaces where Haze must not run. */
    onScrim: Boolean = false,
    modifier: Modifier = Modifier,
    shadowElevation: Dp = HertzDimensions.NoElevation,
    iconSize: Dp = HertzDimensions.IconSize,
    contentColor: Color? = null,
    enabled: Boolean = true,
    /** Smaller visual disc inside the unchanged [size] touch target; null draws a full-size disc. */
    visualSize: Dp? = null,
    /** False keeps a static hairline for controls whose focus must not recolor the surface. */
    showFocusRing: Boolean = true,
) {
    val blurred = hazeState != null && !accent && !danger && !onScrim
    val fill = when {
        danger -> MaterialTheme.colorScheme.error
        accent -> MaterialTheme.colorScheme.primary
        onScrim -> HertzScrim.copy(alpha = 0.62f)
        else -> HertzGlass.fill()
    }
    val iconTint = contentColor ?: when {
        danger -> MaterialTheme.colorScheme.onError
        accent -> MaterialTheme.colorScheme.onPrimary
        onScrim -> HertzOnScrim
        else -> HertzGlass.contentOnGlass()
    }
    val hazeMod = if (blurred) {
        Modifier.hazeChild(hazeState!!, HertzShapes.Pill, HertzGlass.hazeStyle())
    } else {
        Modifier
    }
    val underlay = if (blurred) fill.copy(alpha = fill.alpha * 0.55f) else fill
    // Press feedback is a breath of brightness only - no ripple wash, and icons
    // and buttons are never scaled or otherwise deformed.
    val interactionSource = remember { MutableInteractionSource() }
    val press = if (enabled) glassPressAlpha(interactionSource) else 0f
    val scrim = MaterialTheme.colorScheme.scrim
    val pressColor = HertzGlass.contentOnGlass()
    val effectiveIconTint = if (enabled) iconTint else iconTint.copy(alpha = 0.38f)
    val discSize = visualSize ?: size
    val edge = if (showFocusRing) {
        Modifier.glassEdge(HertzShapes.Pill, interactionSource)
    } else {
        Modifier.border(HertzDimensions.Hairline, HertzGlass.stroke(), HertzShapes.Pill)
    }
    Box(
        modifier = modifier
            .size(size)
            .glassClickable(interactionSource, onClick, enabled = enabled),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(discSize)
                .shadow(shadowElevation, HertzShapes.Pill, clip = false, ambientColor = scrim.copy(alpha = 0.30f), spotColor = scrim.copy(alpha = 0.40f))
                .clip(HertzShapes.Pill)
                .background(underlay)
                .then(hazeMod)
                .then(edge),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = contentDescription, tint = effectiveIconTint, modifier = Modifier.size(iconSize))
            if (press > 0f) {
                Box(Modifier.matchParentSize().background(pressColor.copy(alpha = 0.10f * press), HertzShapes.Pill))
            }
        }
    }
}

/**
 * Static canonical black/red backdrop. The restrained red light fields give
 * the frosted chrome real pixels to refract even on an empty screen; they do
 * not animate and never sit above reading content. List rows scrolling under
 * a bar add further blur detail naturally.
 */
@Composable
fun GlassAmbientBackground(modifier: Modifier = Modifier) {
    val background = MaterialTheme.colorScheme.background
    val primary = MaterialTheme.colorScheme.primary
    val light = MaterialTheme.colorScheme.onSurface
    Canvas(modifier = modifier.fillMaxSize().background(background)) {
        val radius = size.maxDimension * 0.72f
        val redCenter = Offset(size.width * 0.92f, size.height * 0.08f)
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0f to primary.copy(alpha = 0.20f),
                    0.55f to primary.copy(alpha = 0.07f),
                    1f to Color.Transparent,
                ),
                center = redCenter,
                radius = radius,
            ),
            radius = radius,
            center = redCenter,
        )
        val softCenter = Offset(size.width * 0.04f, size.height * 0.88f)
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0f to light.copy(alpha = 0.055f),
                    1f to Color.Transparent,
                ),
                center = softCenter,
                radius = radius,
            ),
            radius = radius,
            center = softCenter,
        )
    }
}

/**
 * Blurs whatever sits behind this window - the frosted backdrop for popup
 * menus, dialogs and bottom sheets, which live in their own windows where
 * Haze can't reach. Must be called from *inside* the popup/dialog/sheet
 * content (so [LocalView] belongs to that window); anywhere else it would
 * find the activity window instead. Android 12+ only - below that it renders
 * nothing and the translucent fills carry the look on their own.
 */
@Composable
fun WindowBlurBehind(radius: Dp = HertzDimensions.WindowBlurRadius) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    val view = LocalView.current
    val density = LocalDensity.current
    SideEffect {
        runCatching {
            val radiusPx = with(density) { radius.roundToPx() }
            val dialogWindow = findDialogWindow(view)
            if (dialogWindow != null) {
                applyWindowBlur(dialogWindow, radiusPx)
            } else {
                check(applyPopupWindowBlur(view, radiusPx)) { "Popup window not found" }
            }
        }.onFailure { error ->
            if (BuildConfig.DEBUG) Log.w("HertzGlass", "Window blur unavailable", error)
        }
    }
}

private fun findDialogWindow(view: View): Window? {
    var parent = view.parent
    while (parent != null) {
        if (parent is DialogWindowProvider) return parent.window
        parent = parent.parent
    }
    return null
}

@RequiresApi(Build.VERSION_CODES.S)
private fun applyWindowBlur(window: Window, radiusPx: Int) {
    val params = window.attributes
    params.blurBehindRadius = radiusPx
    // Real frost without darkening the content behind the popup/dialog.
    params.flags = (params.flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND) and
        WindowManager.LayoutParams.FLAG_DIM_BEHIND.inv()
    params.dimAmount = 0f
    window.attributes = params
    // A fully opaque window background would hide the platform blur completely.
    window.setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
}

@RequiresApi(Build.VERSION_CODES.S)
private fun applyPopupWindowBlur(view: View, radiusPx: Int): Boolean {
    // PopupLayout does not expose Compose's DialogWindowProvider. Its root is
    // the ancestor carrying WindowManager.LayoutParams.
    var parent = view.parent
    while (parent != null) {
        val root = parent as? View
        val params = root?.layoutParams
        if (root != null && params is WindowManager.LayoutParams) {
            params.blurBehindRadius = radiusPx
            params.flags = (params.flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND) and
                WindowManager.LayoutParams.FLAG_DIM_BEHIND.inv()
            params.dimAmount = 0f
            root.background = ColorDrawable(android.graphics.Color.TRANSPARENT)
            (view.context.getSystemService(Context.WINDOW_SERVICE) as WindowManager)
                .updateViewLayout(root, params)
            return true
        }
        parent = parent.parent
    }
    return false
}

/** Glass-tinted container for the modal confirmation dialogs, so they sit in the same material family as the menus: sheer over the platform blur (callers add [WindowBlurBehind]), solid below Android 12. */
@Composable
fun GlassDialogTheme(content: @Composable () -> Unit) {
    val container = HertzGlass.dialogFill()
    MaterialTheme(
        colorScheme = MaterialTheme.colorScheme.copy(surfaceContainerHigh = container),
        shapes = MaterialTheme.shapes,
        typography = MaterialTheme.typography,
        content = content,
    )
}
