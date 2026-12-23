package cz.kuclab.hertzchat.ui.assistant.agent

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import cz.kuclab.hertzchat.data.agent.features.previewErrorCode
import cz.kuclab.hertzchat.network.agent.features.AgentFilePreviewMeta
import cz.kuclab.hertzchat.network.agent.features.GerinPreviewContract
import cz.kuclab.hertzchat.ui.common.AtomSpinner
import cz.kuclab.hertzchat.ui.common.AppCard
import cz.kuclab.hertzchat.ui.common.GlassCircleButton
import cz.kuclab.hertzchat.ui.common.GlassTextButton
import cz.kuclab.hertzchat.ui.common.HertzGlass
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzIcons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** User-visible labels of the preview viewer; the parent wires string resources. */
data class GerinPreviewLabels(
    val loading: String,
    val retry: String,
    val openOriginal: String,
    val previousPage: String,
    val nextPage: String,
    /** Maps a stable error code to a human-readable message. */
    val errorText: (String) -> String,
    /** Formats the "current / total" page indicator. */
    val pageIndicator: (Int, Int) -> String,
)

private sealed interface MetaState {
    data object Loading : MetaState
    data class Ready(val meta: AgentFilePreviewMeta) : MetaState
    data class Failed(val code: String) : MetaState
}

private sealed interface PageState {
    data object Loading : PageState
    data class Ready(val image: ImageBitmap) : PageState
    data class Failed(val code: String) : PageState
}

/**
 * Reusable native file-preview viewer: metadata load, a horizontal page pager
 * with per-page loading/error/retry, bounded PNG decode and an open-original
 * callback the parent wires to the existing Files download flow.
 *
 * The viewer never constructs URLs itself: [loadMeta]/[loadPage] are injected
 * suspend lambdas (production: [cz.kuclab.hertzchat.data.agent.features.GerinPreviewRepository]),
 * so no arbitrary download URL or redirect is ever followed with a Bearer
 * token. Decoding runs on [Dispatchers.IO] inside [produceState] and is
 * downsampled to at most [PREVIEW_BITMAP_MAX_PX] on the long side; the page
 * cache is bounded to [MAX_CACHED_PAGES] bitmaps.
 */
@Composable
fun GerinFilePreviewPager(
    fileId: String,
    loadMeta: suspend (String) -> AgentFilePreviewMeta,
    loadPage: suspend (String, Int) -> ByteArray,
    onOpenOriginal: () -> Unit,
    labels: GerinPreviewLabels,
    modifier: Modifier = Modifier,
) {
    var metaReloadToken by remember(fileId) { mutableIntStateOf(0) }
    val metaState = produceState<MetaState>(MetaState.Loading, fileId, metaReloadToken) {
        value = MetaState.Loading
        value = try {
            MetaState.Ready(loadMeta(fileId))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            MetaState.Failed(previewErrorCode(error))
        }
    }.value

    AppCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(HertzDimensions.CardPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            when (val state = metaState) {
                is MetaState.Loading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .size(PreviewBoxHeight),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            AtomSpinner(color = HertzGlass.accentText())
                            Text(
                                text = labels.loading,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = HertzDimensions.GridMedium),
                            )
                        }
                    }
                }
                is MetaState.Failed -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .size(PreviewBoxHeight),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = labels.errorText(state.code),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                            )
                            GlassTextButton(
                                text = labels.retry,
                                onClick = { metaReloadToken += 1 },
                                modifier = Modifier.padding(top = HertzDimensions.GridMedium),
                            )
                        }
                    }
                }
                is MetaState.Ready -> {
                    PreviewPagerContent(
                        fileId = fileId,
                        meta = state.meta,
                        loadPage = loadPage,
                        onOpenOriginal = onOpenOriginal,
                        labels = labels,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PreviewPagerContent(
    fileId: String,
    meta: AgentFilePreviewMeta,
    loadPage: suspend (String, Int) -> ByteArray,
    onOpenOriginal: () -> Unit,
    labels: GerinPreviewLabels,
) {
    val pagerState = rememberPagerState(pageCount = { meta.pageCount })
    // Bounded bitmap cache: re-swiping never refetches, but memory stays capped.
    val pageCache = remember(fileId) { mutableStateMapOf<Int, ImageBitmap>() }
    val pageErrors = remember(fileId) { mutableStateMapOf<Int, String>() }
    val retryTokens = remember(fileId) { mutableStateMapOf<Int, Int>() }
    var targetPage by remember(fileId) { mutableStateOf<Int?>(null) }

    // Chevron clicks only set a target; the animated scroll runs here so the
    // shared container motion spec applies and rapid taps cannot queue up.
    LaunchedEffect(targetPage) {
        val target = targetPage ?: return@LaunchedEffect
        targetPage = null
        if (target in 0 until meta.pageCount && target != pagerState.currentPage) {
            pagerState.animateScrollToPage(target)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .size(PreviewBoxHeight),
        contentAlignment = Alignment.Center,
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
        ) { pageIndex ->
            val page = pageIndex + 1
            PreviewPage(
                fileId = fileId,
                page = page,
                pageCount = meta.pageCount,
                loadPage = loadPage,
                cache = pageCache,
                errors = pageErrors,
                retryToken = retryTokens[page] ?: 0,
                onRetry = {
                    pageErrors.remove(page)
                    retryTokens[page] = (retryTokens[page] ?: 0) + 1
                },
                labels = labels,
            )
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = HertzDimensions.GridMedium),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        GlassCircleButton(
            icon = HertzIcons.ChevronLeft,
            contentDescription = labels.previousPage,
            onClick = { targetPage = pagerState.currentPage - 1 },
            enabled = pagerState.currentPage > 0,
            size = HertzDimensions.TouchTarget,
            visualSize = HertzDimensions.ControlVisualSize,
        )
        Text(
            text = labels.pageIndicator(pagerState.currentPage + 1, meta.pageCount),
            style = MaterialTheme.typography.labelLarge,
            color = HertzGlass.contentOnGlass(),
            modifier = Modifier.padding(horizontal = HertzDimensions.GridLarge),
        )
        GlassCircleButton(
            icon = HertzIcons.ChevronRight,
            contentDescription = labels.nextPage,
            onClick = { targetPage = pagerState.currentPage + 1 },
            enabled = pagerState.currentPage < meta.pageCount - 1,
            size = HertzDimensions.TouchTarget,
            visualSize = HertzDimensions.ControlVisualSize,
        )
    }

    GlassTextButton(
        text = labels.openOriginal,
        onClick = onOpenOriginal,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = HertzDimensions.GridMedium),
    )
}

@Composable
private fun PreviewPage(
    fileId: String,
    page: Int,
    pageCount: Int,
    loadPage: suspend (String, Int) -> ByteArray,
    cache: MutableMap<Int, ImageBitmap>,
    errors: MutableMap<Int, String>,
    retryToken: Int,
    onRetry: () -> Unit,
    labels: GerinPreviewLabels,
) {
    val state = produceState<PageState>(
        initialValue = cache[page]?.let { PageState.Ready(it) }
            ?: errors[page]?.let { PageState.Failed(it) }
            ?: PageState.Loading,
        key1 = fileId,
        key2 = page,
        key3 = retryToken,
    ) {
        val cached = cache[page]
        if (cached != null && retryToken == 0) {
            value = PageState.Ready(cached)
            return@produceState
        }
        value = PageState.Loading
        errors.remove(page)
        val result = try {
            withContext(Dispatchers.IO) {
                val bytes = loadPage(fileId, page)
                val bitmap = decodeBoundedPng(bytes)
                if (bitmap == null) {
                    PageState.Failed(GerinPreviewContract.ERROR_DECODE)
                } else {
                    PageState.Ready(bitmap.asImageBitmap())
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            PageState.Failed(previewErrorCode(error))
        }
        value = result
        when (result) {
            is PageState.Ready -> {
                evictBeyondCacheBound(cache, keep = page)
                cache[page] = result.image
            }
            is PageState.Failed -> errors[page] = result.code
            else -> Unit
        }
    }.value

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        when (val current = state) {
            is PageState.Loading -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    AtomSpinner(color = HertzGlass.accentText())
                    Text(
                        text = labels.pageIndicator(page, pageCount),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = HertzDimensions.GridMedium),
                    )
                }
            }
            is PageState.Failed -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = labels.errorText(current.code),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                    GlassTextButton(
                        text = labels.retry,
                        onClick = onRetry,
                        modifier = Modifier.padding(top = HertzDimensions.GridMedium),
                    )
                }
            }
            is PageState.Ready -> {
                Image(
                    bitmap = current.image,
                    contentDescription = labels.pageIndicator(page, pageCount),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

/** Keeps at most [MAX_CACHED_PAGES] decoded pages; the visible page always stays. */
private fun evictBeyondCacheBound(cache: MutableMap<Int, ImageBitmap>, keep: Int) {
    if (cache.size < MAX_CACHED_PAGES) return
    val victim = cache.keys.firstOrNull { it != keep } ?: return
    cache.remove(victim)
}

/**
 * Decodes PNG bytes on the calling (IO) thread, downsampled so the long side
 * stays <= [PREVIEW_BITMAP_MAX_PX]. Returns null when the bytes cannot be
 * decoded; the PNG magic was already verified by the API layer.
 */
private fun decodeBoundedPng(bytes: ByteArray): Bitmap? {
    if (bytes.isEmpty()) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val width = bounds.outWidth
    val height = bounds.outHeight
    if (width <= 0 || height <= 0) return null
    val longSide = maxOf(width, height)
    var sampleSize = 1
    while (longSide / (sampleSize * 2) >= PREVIEW_BITMAP_MAX_PX) {
        sampleSize *= 2
    }
    val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
    return runCatching {
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }.getOrNull()
}

private const val PREVIEW_BITMAP_MAX_PX = 2048
private const val MAX_CACHED_PAGES = 5
private val PreviewBoxHeight = 320.dp
