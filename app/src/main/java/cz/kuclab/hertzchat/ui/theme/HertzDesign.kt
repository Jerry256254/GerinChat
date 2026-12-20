package cz.kuclab.hertzchat.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

/**
 * The single source of truth for shape in this app: everything is round, and every
 * surface of the same kind shares the exact same radius. Nothing square anywhere.
 */
object HertzShapes {
    /** Cards, list rows, banners, menu popups. */
    val Card = RoundedCornerShape(24.dp)

    /** Dialogs and bottom sheets. */
    val Dialog = RoundedCornerShape(28.dp)

    /** Anchored menus and the grown composer island. */
    val Menu = RoundedCornerShape(24.dp)
    val InputSheet = RoundedCornerShape(28.dp)

    /**
     * Message bubbles - a fixed 22dp radius, a touch crisper than the old pill. Deliberately
     * *not* percent-based: a 50% pill turns paragraph bubbles into round beans whose curve
     * eats into the text corners. Side is carried by alignment and tint, not shape.
     */
    val BubbleMine = RoundedCornerShape(22.dp)
    val BubbleTheirs = RoundedCornerShape(22.dp)

    /** Fully round: input pill, chips, FABs, icon buttons, avatars. */
    val Pill = RoundedCornerShape(percent = 50)

    /** Photo/video thumbnails and their fullscreen frames. */
    val Media = RoundedCornerShape(20.dp)

    /** Small inline elements (code blocks, progress bars, popup chips). */
    val Small = RoundedCornerShape(12.dp)
}

/** Shared dimensions: repeated values live here instead of drifting across screens. */
object HertzDimensions {
    val TouchTarget = 48.dp
    val MessageBubbleMinWidth = 48.dp
    val MessageBubbleMaxWidth = 320.dp
    val AttachmentBubbleMinWidth = 220.dp
    val MediaBubbleSize = 220.dp
}

/** Rounded defaults for every Material component that takes its shape from the theme (menus, dialogs, cards, sheets). */
val HertzThemeShapes = Shapes(
    extraSmall = HertzShapes.Menu,
    small = RoundedCornerShape(18.dp),
    medium = RoundedCornerShape(22.dp),
    large = HertzShapes.Card,
    extraLarge = HertzShapes.Dialog,
)

/** The only duration/easing source for UI motion. Reduced motion resolves every spec to an instant cut. */
object HertzMotion {
    const val PRESS_MS = 120
    const val MICRO_MS = 160
    const val CONTAINER_MS = 240
    const val SCREEN_ENTER_MS = 280
    const val SCREEN_EXIT_MS = 200
    const val OVERLAY_ENTER_MS = 220
    const val OVERLAY_EXIT_MS = 160

    val EnterEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val ExitEasing = CubicBezierEasing(0.4f, 0f, 1f, 1f)

    val reduced: Boolean
        @Composable get() = LocalHertzReducedMotion.current

    @Composable
    fun <T> spec(durationMs: Int, easing: Easing): TweenSpec<T> =
        if (reduced) tween<T>(durationMillis = 0) else tween<T>(durationMillis = durationMs, easing = easing)

    @Composable
    fun pressSpec(): TweenSpec<Float> = spec(PRESS_MS, FastOutSlowInEasing)

    @Composable
    fun <T> microSpec(): TweenSpec<T> = spec(MICRO_MS, FastOutSlowInEasing)

    @Composable
    fun <T> containerSpec(): TweenSpec<T> = spec(CONTAINER_MS, EnterEasing)

    @Composable
    fun <T> screenEnterSpec(): TweenSpec<T> = spec(SCREEN_ENTER_MS, EnterEasing)

    @Composable
    fun <T> screenExitSpec(): TweenSpec<T> = spec(SCREEN_EXIT_MS, ExitEasing)

    @Composable
    fun <T> overlayEnterSpec(): TweenSpec<T> = spec(OVERLAY_ENTER_MS, FastOutSlowInEasing)

    @Composable
    fun <T> overlayExitSpec(): TweenSpec<T> = spec(OVERLAY_EXIT_MS, FastOutSlowInEasing)
}
