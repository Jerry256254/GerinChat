package cz.kuclab.hertzchat.ui.assistant.agent

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.network.agent.account.AccountBrowserTab
import cz.kuclab.hertzchat.ui.common.AppCard
import cz.kuclab.hertzchat.ui.common.GlassPillButton
import cz.kuclab.hertzchat.ui.common.GlassSurface
import cz.kuclab.hertzchat.ui.common.GlassTextButton
import cz.kuclab.hertzchat.ui.common.HertzGlass
import cz.kuclab.hertzchat.ui.common.HertzScreenAppear
import cz.kuclab.hertzchat.ui.common.HertzTextField
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzIcons
import cz.kuclab.hertzchat.ui.theme.HertzMotion
import cz.kuclab.hertzchat.ui.theme.HertzShapes
import java.net.URI
import kotlin.math.min

@Composable
fun GerinBrowserTakeoverScreen(
    viewModel: GerinBrowserViewModel,
    onClosed: () -> Unit,
) {
    val state by viewModel.takeover.collectAsState()
    BackHandler(enabled = !state.finishing) { viewModel.finish("cancel", onClosed) }
    var typed by remember { mutableStateOf("") }
    var previewSize by remember { mutableStateOf(IntSize.Zero) }
    HertzScreenAppear(Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(HertzDimensions.ScreenPadding),
        verticalArrangement = Arrangement.spacedBy(HertzDimensions.GridLarge),
    ) {
        Text(
            text = stringResource(R.string.gerin_handover_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
        )
        state.handover?.reason?.takeIf { it.isNotBlank() }?.let { reason ->
            Text(text = reason, style = MaterialTheme.typography.bodyMedium)
        }
        val url = state.status?.url ?: state.handover?.url
        if (!url.isNullOrBlank()) {
            Text(
                text = url,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (state.busy && state.preview == null) {
            Text(
                text = stringResource(R.string.gerin_handover_loading),
                style = MaterialTheme.typography.bodySmall,
                color = HertzGlass.accentText(),
            )
        }
        if (state.errorCode != null) {
            FeatureMessage(text = featureErrorText(state.errorCode!!), error = true)
        }
        val tabs = state.tabs?.tabs.orEmpty()
        AnimatedVisibility(
            visible = tabs.isNotEmpty(),
            enter = fadeIn(HertzMotion.overlayEnterSpec()) +
                expandVertically(HertzMotion.overlayEnterSpec()),
            exit = fadeOut(HertzMotion.overlayExitSpec()) +
                shrinkVertically(HertzMotion.overlayExitSpec()),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(HertzDimensions.GridMedium),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabs.forEach { tab ->
                    BrowserTabChip(
                        tab = tab,
                        selected = tab.index == (state.tabs?.activeIndex ?: 0),
                        enabled = !state.finishing,
                        onSelect = { viewModel.selectTab(tab.index) },
                        onClose = { viewModel.closeTab(tab.index) },
                    )
                }
            }
        }
        val preview = state.preview
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .heightIn(min = 220.dp)
                .clip(HertzShapes.Card)
                .background(HertzGlass.fill())
                .onSizeChanged { previewSize = it }
                .pointerInput(previewSize, preview, state.finishing) {
                    detectTapGestures { offset ->
                        if (state.finishing || preview == null) return@detectTapGestures
                        val point = previewTap(
                            offsetX = offset.x,
                            offsetY = offset.y,
                            box = previewSize,
                            imageWidth = preview.width,
                            imageHeight = preview.height,
                        ) ?: return@detectTapGestures
                        viewModel.click(point.first, point.second)
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            // Fade only the first appearance. Later 500 ms frames replace the
            // bitmap in place so the preview does not flash on every refresh.
            TakeoverPreview(preview = preview)
            if (preview == null) {
                Text(
                    text = stringResource(R.string.gerin_handover_no_preview),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(HertzDimensions.CardPadding),
                )
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(HertzDimensions.GridLarge),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(HertzDimensions.ControlGap),
            ) {
                GlassTextButton(
                    stringResource(R.string.gerin_handover_scroll_up),
                    onClick = { viewModel.scroll(-240) },
                    enabled = !state.finishing,
                    modifier = Modifier.weight(1f),
                )
                GlassTextButton(
                    stringResource(R.string.gerin_handover_scroll_down),
                    onClick = { viewModel.scroll(240) },
                    enabled = !state.finishing,
                    modifier = Modifier.weight(1f),
                )
            }
            HertzTextField(
                value = typed,
                onValueChange = { typed = it.take(2_000) },
                modifier = Modifier.fillMaxWidth(),
                enabled = !state.finishing,
                label = { Text(stringResource(R.string.gerin_handover_type_label)) },
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(HertzDimensions.ControlGap),
            ) {
                GlassPillButton(
                    text = stringResource(R.string.gerin_handover_send_text),
                    onClick = {
                        viewModel.type(typed)
                        typed = ""
                    },
                    filled = false,
                    enabled = !state.finishing,
                    modifier = Modifier.weight(1f),
                )
                GlassPillButton(
                    text = stringResource(R.string.gerin_handover_enter),
                    onClick = viewModel::pressEnter,
                    filled = false,
                    enabled = !state.finishing,
                    modifier = Modifier.weight(1f),
                )
            }
            GlassPillButton(
                text = stringResource(R.string.gerin_handover_done),
                onClick = { viewModel.finish("done", onClosed) },
                enabled = !state.finishing,
                modifier = Modifier.fillMaxWidth(),
            )
            GlassPillButton(
                text = stringResource(R.string.gerin_handover_cancel),
                onClick = { viewModel.finish("cancel", onClosed) },
                filled = false,
                enabled = !state.finishing,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
    }
}

@Composable
private fun TakeoverPreview(preview: android.graphics.Bitmap?) {
    AnimatedVisibility(
        visible = preview != null,
        enter = fadeIn(HertzMotion.overlayEnterSpec()),
        exit = fadeOut(HertzMotion.overlayExitSpec()),
    ) {
        if (preview != null) {
            Image(
                bitmap = preview.asImageBitmap(),
                contentDescription = stringResource(R.string.gerin_handover_preview),
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
            )
        }
    }
}

@Composable
private fun BrowserTabChip(
    tab: AccountBrowserTab,
    selected: Boolean,
    enabled: Boolean,
    onSelect: () -> Unit,
    onClose: () -> Unit,
) {
    val label = tab.title?.takeIf { it.isNotBlank() }
        ?: tab.url?.let(::tabLabel)
        ?: stringResource(R.string.gerin_handover_tab, tab.index + 1)
    GlassSurface(
        shape = HertzShapes.Control,
        fill = if (selected) HertzGlass.fillRaised() else HertzGlass.fill(),
        shadowElevation = HertzDimensions.NoElevation,
    ) {
        Row(
            modifier = Modifier.padding(
                start = HertzDimensions.CardPadding,
                end = HertzDimensions.GridMedium,
                top = HertzDimensions.GridMedium,
                bottom = HertzDimensions.GridMedium,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(HertzDimensions.GridMedium),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) HertzGlass.accentText() else HertzGlass.contentOnGlass(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .widthIn(max = 160.dp)
                    .clickable(enabled = enabled, role = Role.Tab, onClick = onSelect)
                    .padding(vertical = HertzDimensions.GridMedium),
            )
            Box(
                modifier = Modifier
                    .size(HertzDimensions.TouchTarget)
                    .clickable(
                        enabled = enabled,
                        role = Role.Button,
                        onClick = onClose,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = HertzIcons.Close,
                    contentDescription = stringResource(R.string.gerin_handover_close_tab),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(HertzDimensions.IconSize),
                )
            }
        }
    }
}

@Composable
fun GerinHandoverCard(
    reason: String?,
    url: String?,
    onTakeOver: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AppCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(HertzDimensions.CardPadding),
            verticalArrangement = Arrangement.spacedBy(HertzDimensions.GridMedium),
        ) {
            Text(
                text = stringResource(R.string.gerin_handover_card_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            if (!reason.isNullOrBlank()) {
                Text(
                    text = reason,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (!url.isNullOrBlank()) {
                Text(
                    text = url,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            GlassPillButton(
                text = stringResource(R.string.gerin_handover_take_over),
                onClick = onTakeOver,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = HertzDimensions.GridMedium),
            )
        }
    }
}

internal fun tabLabel(url: String): String {
    val host = runCatching { URI(url).host }.getOrNull()?.removePrefix("www.")
    return host?.takeIf { it.isNotBlank() } ?: url.take(24)
}

internal fun previewTap(
    offsetX: Float,
    offsetY: Float,
    box: IntSize,
    imageWidth: Int,
    imageHeight: Int,
): Pair<Float, Float>? {
    if (box.width <= 0 || box.height <= 0 || imageWidth <= 0 || imageHeight <= 0) return null
    val scale = min(box.width / imageWidth.toFloat(), box.height / imageHeight.toFloat())
    val drawnWidth = imageWidth * scale
    val drawnHeight = imageHeight * scale
    val left = (box.width - drawnWidth) / 2f
    val top = (box.height - drawnHeight) / 2f
    val x = offsetX - left
    val y = offsetY - top
    if (x < 0f || y < 0f || x > drawnWidth || y > drawnHeight) return null
    return (x / drawnWidth).coerceIn(0f, 1f) to (y / drawnHeight).coerceIn(0f, 1f)
}
