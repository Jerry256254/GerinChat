package cz.kuclab.hertzchat.ui.common

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import cz.kuclab.hertzchat.ui.theme.HertzMotion

/**
 * False while a list is laying out its first frame, then true. New rows that
 * arrive after that fade in; the opening paint of the list stays still.
 */
val LocalHertzListSettled = compositionLocalOf { false }

@Composable
fun HertzListHost(content: @Composable () -> Unit) {
    var settled by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        settled = true
    }
    CompositionLocalProvider(LocalHertzListSettled provides settled, content = content)
}

/** Shared overlay motion: a short fade with a whisper of scale, matching snackbars. */
@Composable
fun HertzOverlayAppear(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    if (HertzMotion.reduced) {
        Box(modifier) { content() }
        return
    }
    val visible = remember { MutableTransitionState(false).apply { targetState = true } }
    AnimatedVisibility(
        visibleState = visible,
        modifier = modifier,
        enter = fadeIn(animationSpec = HertzMotion.overlayEnterSpec()) +
            scaleIn(animationSpec = HertzMotion.overlayEnterSpec(), initialScale = 0.98f),
        exit = fadeOut(animationSpec = HertzMotion.overlayExitSpec()) +
            scaleOut(animationSpec = HertzMotion.overlayExitSpec(), targetScale = 0.98f),
    ) {
        content()
    }
}

/** Fade used by full-screen overlays, where a scale would move the whole window. */
@Composable
fun HertzScreenAppear(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    if (HertzMotion.reduced) {
        Box(modifier) { content() }
        return
    }
    val visible = remember { MutableTransitionState(false).apply { targetState = true } }
    AnimatedVisibility(
        visibleState = visible,
        modifier = modifier,
        enter = fadeIn(animationSpec = HertzMotion.overlayEnterSpec()),
        exit = fadeOut(animationSpec = HertzMotion.overlayExitSpec()),
    ) {
        content()
    }
}

/** Cross-fade between two surfaces of the same slot, such as a title bar and search. */
@Composable
fun <T> HertzCrossfade(
    target: T,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit,
) {
    if (HertzMotion.reduced) {
        Box(modifier) { content(target) }
        return
    }
    val enter = HertzMotion.overlayEnterSpec<Float>()
    val exit = HertzMotion.overlayExitSpec<Float>()
    AnimatedContent(
        targetState = target,
        modifier = modifier,
        transitionSpec = {
            (fadeIn(enter) togetherWith fadeOut(exit))
                .using(SizeTransform(clip = false) { _, _ -> snap() })
        },
        label = "hertzCrossfade",
        content = { content(it) },
    )
}

/** Fade for a row that appears after its list has already opened. */
@Composable
fun HertzListAppear(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val settled = LocalHertzListSettled.current
    if (HertzMotion.reduced) {
        Box(modifier) { content() }
        return
    }
    val visible = remember {
        MutableTransitionState(!settled).apply { targetState = true }
    }
    AnimatedVisibility(
        visibleState = visible,
        modifier = modifier,
        enter = fadeIn(animationSpec = HertzMotion.microSpec()),
        exit = fadeOut(animationSpec = HertzMotion.overlayExitSpec()),
    ) {
        content()
    }
}

/** Placement for list rows that move after the list is already open. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LazyItemScope.hertzAnimateItem(): Modifier =
    Modifier.animateItemPlacement(animationSpec = HertzMotion.containerSpec())

/** Shared list-row motion: placement when neighbors move, fade when a later row arrives. */
@Composable
fun LazyItemScope.HertzListRow(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(modifier = modifier.fillMaxWidth().then(hertzAnimateItem())) {
        HertzListAppear { content() }
    }
}
