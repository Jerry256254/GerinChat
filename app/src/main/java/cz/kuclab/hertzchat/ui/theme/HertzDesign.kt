package cz.kuclab.hertzchat.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpOffset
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

    /** Buttons, fields and other controls nested inside cards/dialogs. */
    val Control = RoundedCornerShape(16.dp)
    val InputSheet = Control

    /** Direct child of a 16 dp message bubble with an 8 dp inset: 16 - 8 = 8 dp. */
    val CardInner = RoundedCornerShape(8.dp)

    /**
     * Message bubbles use one fixed 16 dp radius at every text length. Short
     * messages therefore stay rounded rectangles instead of collapsing into pills.
     */
    val BubbleMine = RoundedCornerShape(16.dp)
    val BubbleTheirs = RoundedCornerShape(16.dp)

    /** Fully round: input pill, chips, FABs, icon buttons, avatars. */
    val Pill = RoundedCornerShape(percent = 50)

    /** Photo/video thumbnails and their fullscreen frames. */
    val Media = RoundedCornerShape(20.dp)

    /** Small inline elements (code blocks, progress bars, popup chips). */
    val Small = RoundedCornerShape(12.dp)
}

/**
 * Shared 4 dp grid and control geometry. Screens compose these values instead
 * of inventing adjacent paddings, heights and radii. Touch targets stay 48 dp
 * even when the visible glyph or visual disc is smaller.
 */
object HertzDimensions {
    val Grid = 4.dp
    val GridMedium = 8.dp
    val GridLarge = 12.dp
    val GridXLarge = 16.dp
    val GridXXLarge = 20.dp
    val NoSpace = 0.dp
    val SectionSpace = 24.dp
    val SectionSpaceLarge = 32.dp

    val ScreenPadding = 16.dp
    val CardPadding = 16.dp
    val DialogPadding = 24.dp
    val DialogMaxWidth = 420.dp
    val DialogContentMaxHeight = 360.dp
    /** Floating month window: bounded content, fixed six-week grid and small markers. */
    val CalendarDialogContentMaxHeight = 520.dp
    const val CalendarDialogMaxScreenFraction = 0.56f
    val CalendarEditorMaxHeight = CalendarDialogContentMaxHeight
    val CalendarWeekdayMinHeight = 32.dp
    val CalendarEventDotSize = 6.dp
    val CalendarEventDotGap = 3.dp
    val CalendarEventDotAreaHeight = 8.dp
    const val CalendarMaxEventDots = 3
    val CrashReportMaxHeight = 420.dp
    val SheetHandleWidth = 40.dp
    val SheetHandleHeight = 4.dp
    val ProgressHeight = 6.dp
    val ItemSpacing = 8.dp
    val RowSpacing = 12.dp

    val TouchTarget = 48.dp
    val CalendarDayCellMinHeight = TouchTarget
    val ControlHeight = 48.dp
    val ControlVisualSize = 40.dp
    val ControlIconSize = 20.dp
    val ToolButtonHeight = 56.dp
    val ControlGap = 8.dp
    val IconSize = 22.dp
    val IconSizeSmall = 18.dp
    val IconSizeMedium = 28.dp
    val IconSizeLarge = 40.dp
    val IconSizeXLarge = 64.dp
    val SpinnerSizeMedium = 28.dp
    val SpinnerSizeLarge = 32.dp
    val ColorSwatchSize = 32.dp
    val SwitchWidth = 52.dp
    val SwitchHeight = 32.dp
    val SwitchThumbSize = 24.dp
    /** 52 - 4 start - 24 thumb - 4 end = 20 dp; both thumb positions stay inset. */
    val SwitchTravel = 20.dp
    val CheckboxVisualSize = 26.dp
    val SliderThumbRadius = 10.dp
    val SliderTrackHeight = 4.dp
    val SliderThumbCoreRadius = 4.dp
    val Hairline = 1.dp
    val FocusRing = 2.dp
    val NoElevation = 0.dp
    val FloatingElevation = 8.dp
    val GlassElevation = 12.dp
    val AvatarSize = 48.dp
    val AvatarSizeTiny = 20.dp
    val AvatarSizeSmall = 36.dp
    /** (BarHeight 48 - AvatarSizeSmall 36) / 2: avatar inset matches the pill's top and sides. */
    val BarAvatarInset = 6.dp
    val AvatarSizeLarge = 56.dp
    val ProfileAvatarSize = 112.dp
    val DetailsAvatarSize = 80.dp
    val EmptyStateIconContainer = 88.dp
    val AvatarTextLargeThreshold = 40.dp

    val BarHeight = 48.dp
    val BarHorizontalPadding = 16.dp
    val BarVerticalPadding = 8.dp
    val BarContentTop = 76.dp
    val HomeListBottomSpace = 190.dp
    val BlurRadius = 16.dp
    val OverlayBlurRadius = 16.dp

    val MenuMinWidth = 208.dp
    val MenuMaxWidth = 320.dp
    /** Two-column attachment tiles share this height so a leftover tile stays the same size. */
    val ActionTileHeight = 128.dp
    const val ActionTileColumns = 2
    val MenuMaxHeight = 360.dp
    const val MenuMaxScreenFraction = 0.6f
    val MenuItemMinHeight = 48.dp
    val MenuHorizontalPadding = 16.dp

    val MessageBubbleMinWidth = 48.dp
    val MessageBubbleMaxWidth = 320.dp
    val AttachmentBubbleMinWidth = 220.dp
    val MediaBubbleSize = 220.dp
    val MediaActionIconSize = 36.dp
    val MediaActionContainerSize = 64.dp
    val AttachmentThumbnailSize = 72.dp
    /** Compact attachment, tool and Space pills: short enough to sit side by side. */
    val CompactPillHeight = 32.dp
    val CompactPillIcon = 16.dp
    val CompactPillThumb = 20.dp
    val CompactPillMaxWidth = 168.dp
    val ViewfinderStrokeWidth = 5.dp
    val StrokeWidthThin = 2.dp
    val QrCodeSizeSmall = 180.dp
    val QrCodeSizeCompact = 144.dp
    val QrCodeSize = 220.dp
    val QrCodeSizeLarge = 240.dp
    val ComposerFallbackHeight = 72.dp
    val ComposerAttachmentsFallback = 40.dp
    val ComposerFallbackMaxHeight = 120.dp
    val ComposerBarHeight = 56.dp
    val ComposerControlVisualSize = ControlVisualSize
    val ComposerIconSize = ControlIconSize
    val ComposerRowHorizontalPadding = Grid
    /** Alpha-centroid corrections measured from the supplied SVG artwork at 20 dp. */
    val ComposerSendIconOffset = DpOffset((-1.25).dp, 1.5.dp)
    val ComposerAttachIconOffset = DpOffset(0.dp, (-0.25).dp)
    val VoiceCompactHeight = 32.dp
    val VoiceWaveHeight = 24.dp
    val VoiceBarWidth = 3.dp
    val VoiceBarGap = 3.dp
    val VoiceBarMinHeight = 4.dp
    val HomeGerinAvatarSize = 56.dp
    val ProfileTileMinHeight = 88.dp
    val ProfileTileIconSize = 20.dp
    val FeatureCompactMaxHeight = 420.dp
    val TypingBubbleMinWidth = 64.dp
    val TypingDotSize = 6.dp
    val TypingDotGap = 6.dp
}

/** Rounded defaults for any remaining Material container; custom controls use HertzShapes directly. */
val HertzThemeShapes = Shapes(
    extraSmall = HertzShapes.Small,
    small = HertzShapes.Media,
    medium = HertzShapes.Card,
    large = HertzShapes.Dialog,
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
    const val TYPING_MS = 900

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
