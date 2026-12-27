package cz.kuclab.hertzchat.ui.assistant.agent

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.activity.compose.BackHandler
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.ui.common.AppCard
import cz.kuclab.hertzchat.ui.common.GlassPillButton
import cz.kuclab.hertzchat.ui.common.GlassTextButton
import cz.kuclab.hertzchat.ui.common.HertzGlass
import cz.kuclab.hertzchat.ui.common.HertzTextField
import cz.kuclab.hertzchat.ui.theme.HertzDimensions

@Composable
fun GerinBrowserTakeoverScreen(
    viewModel: GerinBrowserViewModel,
    onClosed: () -> Unit,
) {
    val state by viewModel.takeover.collectAsState()
    BackHandler { viewModel.finish("cancel", onClosed) }
    var typed by remember { mutableStateOf("") }
    var previewSize by remember { mutableStateOf(IntSize.Zero) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(HertzDimensions.ScreenPadding)
            .verticalScroll(rememberScrollState()),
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
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 240.dp)
                .background(HertzGlass.fill())
                .onSizeChanged { previewSize = it }
                .pointerInput(previewSize) {
                    detectTapGestures { offset ->
                        if (previewSize.width > 0 && previewSize.height > 0) {
                            viewModel.click(
                                offset.x / previewSize.width.toFloat(),
                                offset.y / previewSize.height.toFloat(),
                            )
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            val preview = state.preview
            if (preview != null) {
                Image(
                    bitmap = preview.asImageBitmap(),
                    contentDescription = stringResource(R.string.gerin_handover_preview),
                    modifier = Modifier.fillMaxWidth(),
                    contentScale = ContentScale.FillWidth,
                )
            } else {
                Text(
                    text = stringResource(R.string.gerin_handover_no_preview),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        val tabs = state.tabs?.tabs.orEmpty()
        if (tabs.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(HertzDimensions.Grid),
            ) {
                tabs.forEach { tab ->
                    GlassTextButton(
                        text = tab.title ?: tab.url ?: stringResource(R.string.gerin_handover_tab, tab.index + 1),
                        onClick = { viewModel.selectTab(tab.index) },
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(HertzDimensions.Grid),
        ) {
            GlassTextButton(stringResource(R.string.gerin_handover_scroll_up), onClick = { viewModel.scroll(-240) })
            GlassTextButton(stringResource(R.string.gerin_handover_scroll_down), onClick = { viewModel.scroll(240) })
        }
        HertzTextField(
            value = typed,
            onValueChange = { typed = it.take(2_000) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.gerin_handover_type_label)) },
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(HertzDimensions.Grid),
        ) {
            GlassPillButton(
                text = stringResource(R.string.gerin_handover_send_text),
                onClick = {
                    viewModel.type(typed)
                    typed = ""
                },
                filled = false,
                modifier = Modifier.weight(1f),
            )
            GlassPillButton(
                text = stringResource(R.string.gerin_handover_enter),
                onClick = viewModel::pressEnter,
                filled = false,
                modifier = Modifier.weight(1f),
            )
        }
        GlassPillButton(
            text = stringResource(R.string.gerin_handover_done),
            onClick = { viewModel.finish("done", onClosed) },
            modifier = Modifier.fillMaxWidth(),
        )
        GlassPillButton(
            text = stringResource(R.string.gerin_handover_cancel),
            onClick = { viewModel.finish("cancel", onClosed) },
            filled = false,
            modifier = Modifier.fillMaxWidth(),
        )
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
        Text(
            text = stringResource(R.string.gerin_handover_card_title),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        if (!reason.isNullOrBlank()) {
            Text(
                text = reason,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = HertzDimensions.Grid),
            )
        }
        if (!url.isNullOrBlank()) {
            Text(
                text = url,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = HertzDimensions.Grid),
            )
        }
        GlassPillButton(
            text = stringResource(R.string.gerin_handover_take_over),
            onClick = onTakeOver,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = HertzDimensions.GridLarge),
        )
    }
}
