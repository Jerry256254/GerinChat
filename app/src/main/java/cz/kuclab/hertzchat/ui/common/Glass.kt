package cz.kuclab.hertzchat.ui.common

import android.content.Context
import android.os.Build
import android.view.WindowManager
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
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
    fun fill(): Color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.72f)

    /** Elevated menus, sheets and highlighted cards: one step above the screen. */
    @Composable
    fun fillRaised(): Color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f)

    /** The composer and other controls pinned above conversation content. */
    @Composable
    fun fillPinned(): Color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)

    /** Anchored menus stay readable with or without platform window blur. */
    @Composable
    fun menuFill(): Color {
        val blurred = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        return MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = if (blurred) 0.72f else 0.97f)
    }

    /** Modal dialogs and sheets use the same material with a heavier reading fill. */
    @Composable
    fun dialogFill(): Color {
        val blurred = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        return MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = if (blurred) 0.88f else 1f)
    }

    /** Hairline edge around every glass surface. */
    @Composable
    fun stroke(): Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.20f)

    /** The one frosted tint used by every in-layout Haze surface. */
    @Composable
    fun hazeTint(): Color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)

    /** The one Haze style every blurred bar in the app shares. */
    @Composable
    fun hazeStyle(): HazeStyle = HazeStyle(tint = hazeTint(), blurRadius = 16.dp, noiseFactor = 0f)

    /** Own-message bubbles use the brand action red as translucent glass. */
    @Composable
    fun bubbleMine(): Color = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)

    /** Other people's bubbles use neutral red-tinted glass. */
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
    val base = border(width = 1.dp, color = HertzGlass.stroke(), shape = shape)
    // Focus adds an instant ring; the base hairline never changes width, so
    // focusing a field cannot re-measure or shift its contents by one pixel.
    if (focused) {
        base.border(width = 2.dp, color = MaterialTheme.colorScheme.primary, shape = shape)
    } else {
        base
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
 * worth blurring. Pass [shadowElevation] = 0.dp inside scrolling lists -
 * per-item shadows cost an offscreen pass each, the edge alone carries the
 * glass there.
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = HertzShapes.Card,
    fill: Color = HertzGlass.fill(),
    shadowElevation: Dp = 12.dp,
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
    val underlay = if (hazeState != null) fill.copy(alpha = fill.alpha * 0.45f) else fill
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
            .glassEdge(shape, source),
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
    shadowElevation: Dp = 0.dp,
    iconSize: Dp = 22.dp,
    enabled: Boolean = true,
) {
    val blurred = hazeState != null && !accent && !danger && !onScrim
    val fill = when {
        danger -> MaterialTheme.colorScheme.error
        accent -> MaterialTheme.colorScheme.primary
        onScrim -> HertzScrim.copy(alpha = 0.78f)
        else -> HertzGlass.fill()
    }
    val iconTint = when {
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
    val underlay = if (blurred) fill.copy(alpha = fill.alpha * 0.45f) else fill
    // Press feedback is a breath of brightness only - no ripple wash, and icons
    // and buttons are never scaled or otherwise deformed.
    val interactionSource = remember { MutableInteractionSource() }
    val press = if (enabled) glassPressAlpha(interactionSource) else 0f
    val scrim = MaterialTheme.colorScheme.scrim
    val pressColor = HertzGlass.contentOnGlass()
    val effectiveIconTint = if (enabled) iconTint else iconTint.copy(alpha = 0.38f)
    Box(
        modifier = modifier
            .size(size)
            .shadow(shadowElevation, HertzShapes.Pill, clip = false, ambientColor = scrim.copy(alpha = 0.30f), spotColor = scrim.copy(alpha = 0.40f))
            .clip(HertzShapes.Pill)
            .background(underlay)
            .then(hazeMod)
            .glassClickable(interactionSource, onClick, enabled = enabled)
            .glassEdge(HertzShapes.Pill, interactionSource),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = contentDescription, tint = effectiveIconTint, modifier = Modifier.size(iconSize))
        if (press > 0f) {
            Box(Modifier.matchParentSize().background(pressColor.copy(alpha = 0.10f * press), HertzShapes.Pill))
        }
    }
}

/**
 * The backdrop the glass floats over: the flat theme background. Deliberately
 * no gradients or color glows - the frosted blur of the floating chrome is
 * the only depth cue, and it needs a calm surface to read against. Always
 * fills its parent: a zero-size canvas would silently render nothing at all.
 */
@Composable
fun GlassAmbientBackground(modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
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
fun WindowBlurBehind(radius: Dp = 24.dp) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    val view = LocalView.current
    val density = LocalDensity.current
    SideEffect {
        runCatching {
            applyWindowBlurBehind(view, with(density) { radius.roundToPx() })
        }
    }
}

@RequiresApi(Build.VERSION_CODES.S)
private fun applyWindowBlurBehind(view: android.view.View, radiusPx: Int) {
    // The ComposeView inside a popup/dialog/sheet is nested a few Views deep;
    // the window's own view is the first ancestor whose layout params are
    // WindowManager params (PopupLayout for popups, DecorView for dialogs).
    var parent = view.parent
    while (parent != null) {
        val params = (parent as? android.view.View)?.layoutParams
        if (params is WindowManager.LayoutParams) {
            if (params.blurBehindRadius != radiusPx) {
                params.blurBehindRadius = radiusPx
                params.flags = params.flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
                (view.context.getSystemService(Context.WINDOW_SERVICE) as WindowManager)
                    .updateViewLayout(parent as android.view.View, params)
            }
            return
        }
        parent = parent.parent
    }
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
