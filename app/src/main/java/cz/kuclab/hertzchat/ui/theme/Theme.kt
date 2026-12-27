package cz.kuclab.hertzchat.ui.theme

import android.app.Activity
import android.database.ContentObserver
import android.graphics.drawable.ColorDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material.ripple.LocalRippleTheme
import androidx.compose.material.ripple.RippleAlpha
import androidx.compose.material.ripple.RippleTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/** External camera/media surfaces and the ink that remains readable over them. */
val HertzScrim = Color(GerinPalette.Scrim)
val HertzOnScrim = Color(GerinPalette.OnPrimary)
/** Functional photo-editor ink palette, declared here rather than inline in the dialog. */
val HertzDrawRed = Color(0xFFFF0000)
val HertzDrawAmber = Color(0xFFFFC107)
val HertzDrawGreen = Color(0xFF4CAF50)
val HertzDrawBlue = Color(0xFF2196F3)
val HertzDrawColors = listOf(HertzOnScrim, HertzScrim, HertzDrawRed, HertzDrawAmber, HertzDrawGreen, HertzDrawBlue)
val HertzBgDark = Color(GerinPalette.Background)

val LocalHertzReducedMotion = compositionLocalOf { false }

private val GerinDarkColors = darkColorScheme(
    primary = Color(GerinPalette.Primary),
    onPrimary = Color(GerinPalette.OnPrimary),
    primaryContainer = Color(GerinPalette.PrimaryContainer),
    onPrimaryContainer = Color(GerinPalette.OnPrimaryContainer),
    secondary = Color(GerinPalette.PrimaryText),
    onSecondary = Color(GerinPalette.Background),
    secondaryContainer = Color(GerinPalette.PrimaryContainer),
    onSecondaryContainer = Color(GerinPalette.OnPrimaryContainer),
    background = Color(GerinPalette.Background),
    onBackground = Color(GerinPalette.Text),
    surface = Color(GerinPalette.Background),
    onSurface = Color(GerinPalette.Text),
    surfaceVariant = Color(GerinPalette.SurfaceVariant),
    onSurfaceVariant = Color(GerinPalette.TextSecondary),
    surfaceTint = Color(GerinPalette.Primary),
    surfaceContainerLowest = Color(GerinPalette.SurfaceLowest),
    surfaceContainerLow = Color(GerinPalette.SurfaceLow),
    surfaceContainer = Color(GerinPalette.SurfaceContainer),
    surfaceContainerHigh = Color(GerinPalette.SurfaceHigh),
    surfaceContainerHighest = Color(GerinPalette.SurfaceHighest),
    outline = Color(GerinPalette.Outline),
    outlineVariant = Color(GerinPalette.SurfaceHigh),
    scrim = Color(GerinPalette.Scrim),
    error = Color(GerinPalette.Error),
    onError = Color(GerinPalette.OnError),
    errorContainer = Color(GerinPalette.ErrorContainer),
    onErrorContainer = Color(GerinPalette.OnErrorContainer),
    inverseSurface = Color(GerinPalette.Text),
    inverseOnSurface = Color(GerinPalette.Background),
    inversePrimary = Color(GerinPalette.Primary),
)

@Composable
fun rememberHertzReducedMotion(): Boolean {
    val context = LocalContext.current
    val scaleNames = remember {
        arrayOf(
            Settings.Global.ANIMATOR_DURATION_SCALE,
            Settings.Global.TRANSITION_ANIMATION_SCALE,
            Settings.Global.WINDOW_ANIMATION_SCALE,
        )
    }
    fun readReduced() = scaleNames.any { name ->
        Settings.Global.getFloat(context.contentResolver, name, 1f) == 0f
    }
    var reduced by remember { mutableStateOf(readReduced()) }
    DisposableEffect(context, scaleNames) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                reduced = readReduced()
            }
        }
        scaleNames.forEach { name ->
            runCatching {
                context.contentResolver.registerContentObserver(
                    Settings.Global.getUriFor(name),
                    false,
                    observer,
                )
            }
        }
        onDispose {
            runCatching { context.contentResolver.unregisterContentObserver(observer) }
        }
    }
    return reduced
}

/** Applies the single dark theme to the window, including before the first Compose frame. */
fun applyHertzWindowTheme(
    activity: Activity,
    background: Color = HertzBgDark,
) {
    val window = activity.window
    window.setBackgroundDrawable(ColorDrawable(background.toArgb()))
    WindowCompat.getInsetsController(window, window.decorView).apply {
        isAppearanceLightStatusBars = false
        isAppearanceLightNavigationBars = false
    }
}

@Composable
fun HertzChatTheme(
    reducedMotion: Boolean = rememberHertzReducedMotion(),
    content: @Composable () -> Unit,
) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context as? Activity ?: return@SideEffect
            applyHertzWindowTheme(activity, GerinDarkColors.background)
        }
    }

    CompositionLocalProvider(
        LocalRippleTheme provides HertzRippleTheme,
        LocalHertzReducedMotion provides reducedMotion,
    ) {
        MaterialTheme(
            colorScheme = GerinDarkColors,
            typography = HertzTypography,
            shapes = HertzThemeShapes,
        ) {
            // MaterialTheme installs primary selection handles. Override them so a
            // focused field does not pick up the accent as leftover focus chrome.
            CompositionLocalProvider(
                LocalTextSelectionColors provides TextSelectionColors(
                    handleColor = GerinDarkColors.onSurface,
                    backgroundColor = GerinDarkColors.onSurface.copy(alpha = 0.24f),
                ),
                content = content,
            )
        }
    }
}

/** Material controls keep subtle feedback; custom glass controls draw their own 120 ms tint. */
private object HertzRippleTheme : RippleTheme {
    @Composable
    override fun defaultColor() = MaterialTheme.colorScheme.primary

    @Composable
    override fun rippleAlpha() = RippleAlpha(
        draggedAlpha = 0.04f,
        focusedAlpha = 0.08f,
        hoveredAlpha = 0.04f,
        pressedAlpha = 0.08f,
    )
}
