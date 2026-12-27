package cz.kuclab.hertzchat.ui.assistant.agent

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cz.kuclab.hertzchat.network.agent.features.AgentContentBlock
import cz.kuclab.hertzchat.network.agent.features.AgentSpaceAttachment
import cz.kuclab.hertzchat.network.agent.features.AgentStructuredContent
import cz.kuclab.hertzchat.network.agent.features.AgentWidget
import cz.kuclab.hertzchat.network.agent.features.gerinContentFromMarkdown
import cz.kuclab.hertzchat.network.agent.features.sanitizeGerinDisplayText
import cz.kuclab.hertzchat.ui.common.AppCard
import cz.kuclab.hertzchat.ui.common.GlassSurface
import cz.kuclab.hertzchat.ui.common.HertzGlass
import cz.kuclab.hertzchat.ui.common.MarkdownText
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzIcons
import cz.kuclab.hertzchat.ui.theme.HertzShapes

/**
 * User-visible labels of the structured content widgets. The parent screen
 * wires the shipped string resources; keeping them as parameters lets this
 * reusable component stay free of new resource keys.
 */
data class GerinWidgetLabels(
    val spaceSection: String,
    val spacePublic: String,
    val spacePrivate: String,
    val openSpace: String,
    val emptyCard: String,
    val emptyTasks: String,
    val emptyChart: String,
    val emptyProsCons: String,
    val pros: String,
    val cons: String,
)

/**
 * One structured Space attachment as a dark-glass card. The public flag is
 * honored: only [AgentSpaceAttachment.canOpen] spaces get the chevron and the
 * click action; private spaces render as a plain, non-interactive card.
 */
@Composable
fun GerinStructuredSpaceCard(
    space: AgentSpaceAttachment,
    labels: GerinWidgetLabels,
    onOpen: ((AgentSpaceAttachment) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val actionable = space.canOpen && onOpen != null
    AppCard(
        modifier = modifier,
        onClick = if (actionable) { { onOpen?.invoke(space) } } else null,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(HertzDimensions.CardPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(HertzDimensions.GridLarge),
        ) {
            Box(
                modifier = Modifier
                    .size(HertzDimensions.ControlVisualSize)
                    .clip(HertzShapes.Control)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f), HertzShapes.Control),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    HertzIcons.Spaces,
                    contentDescription = null,
                    tint = HertzGlass.accentText(),
                    modifier = Modifier.size(HertzDimensions.IconSize),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = labels.spaceSection,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = space.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = HertzDimensions.Grid),
                )
                Text(
                    text = if (space.isPublic) labels.spacePublic else labels.spacePrivate,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (space.isPublic) {
                        HertzGlass.accentText()
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier
                        .padding(top = HertzDimensions.GridMedium)
                        .clip(HertzShapes.Pill)
                        .background(
                            if (space.isPublic) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                            } else {
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                            },
                            HertzShapes.Pill,
                        )
                        .padding(
                            horizontal = HertzDimensions.GridMedium,
                            vertical = HertzDimensions.Grid,
                        ),
                )
            }
            if (actionable) {
                Icon(
                    HertzIcons.ChevronRight,
                    contentDescription = labels.openSpace,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(HertzDimensions.IconSize),
                )
            }
        }
    }
}

/**
 * Renders validated structured content blocks natively. Markdown blocks reuse
 * the shared [MarkdownText] renderer on their RAW markdown (remote images stay
 * alt-text-only there; no WebView, no unexpected fetches). The server's
 * sanitized HTML is deliberately not rendered: the native component set cannot
 * reproduce arbitrary sanitized HTML faithfully, so raw markdown is the
 * rendering source of truth.
 *
 * Fail-closed contract: when [content] is null (missing, wrong format or no
 * valid block survived validation) the raw message [rawText] is rendered
 * instead - structured payloads can never blank out a message.
 */
@Composable
fun GerinStructuredContentView(
    content: AgentStructuredContent?,
    rawText: String,
    labels: GerinWidgetLabels,
    modifier: Modifier = Modifier,
    textColor: Color = HertzGlass.contentOnGlass(),
) {
    // Structured parsing belongs to the mapper, off the composition thread.
    // A null content payload falls through to MarkdownText for the visible row.
    val resolved = content
    val displayText = remember(rawText) { sanitizeGerinDisplayText(rawText) }
    if (resolved == null) {
        if (displayText.isNotEmpty()) {
            MarkdownText(text = displayText, color = textColor, modifier = modifier)
        }
        return
    }
    Column(modifier = modifier) {
        resolved.blocks.forEach { block ->
            when (block) {
                is AgentContentBlock.Markdown -> {
                    val nested = remember(block.text) { gerinContentFromMarkdown(block.text) }
                    if (nested != null) {
                        GerinStructuredContentView(
                            content = nested,
                            rawText = block.text,
                            labels = labels,
                            textColor = textColor,
                            modifier = Modifier.padding(bottom = HertzDimensions.GridMedium),
                        )
                    } else {
                        MarkdownText(
                            text = sanitizeGerinDisplayText(block.text),
                            color = textColor,
                            modifier = Modifier.padding(bottom = HertzDimensions.GridMedium),
                        )
                    }
                }
                is AgentContentBlock.Widget -> GerinWidgetBlock(
                    widget = block.widget,
                    labels = labels,
                    modifier = Modifier.padding(bottom = HertzDimensions.GridMedium),
                )
            }
        }
    }
}

/** One validated widget block in the shared dark-glass material. */
@Composable
fun GerinWidgetBlock(
    widget: AgentWidget,
    labels: GerinWidgetLabels,
    modifier: Modifier = Modifier,
) {
    when (widget) {
        is AgentWidget.Card -> GerinCardWidget(widget, labels, modifier)
        is AgentWidget.Tasks -> GerinTasksWidget(widget, labels, modifier)
        is AgentWidget.BarChart -> GerinBarChartWidget(widget, labels, modifier)
        is AgentWidget.ProsCons -> GerinProsConsWidget(widget, labels, modifier)
    }
}

@Composable
private fun WidgetShell(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Column(modifier = modifier.fillMaxWidth().padding(vertical = HertzDimensions.GridMedium)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = HertzGlass.contentOnGlass(),
            modifier = Modifier.padding(bottom = HertzDimensions.GridMedium),
        )
        content()
    }
}

@Composable
private fun WidgetEmpty(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun GerinCardWidget(
    widget: AgentWidget.Card,
    labels: GerinWidgetLabels,
    modifier: Modifier = Modifier,
) {
    WidgetShell(widget.title, modifier) {
        if (widget.description != null) {
            Text(
                text = widget.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = HertzDimensions.GridMedium),
            )
        }
        if (widget.facts.isEmpty()) {
            WidgetEmpty(labels.emptyCard)
            return@WidgetShell
        }
        widget.facts.forEachIndexed { index, fact ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = HertzDimensions.Grid),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = fact.label,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = fact.value,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = HertzGlass.contentOnGlass(),
                    modifier = Modifier.padding(start = HertzDimensions.GridMedium),
                )
            }
            if (index < widget.facts.lastIndex) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(HertzDimensions.Hairline)
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
                )
            }
        }
    }
}

@Composable
private fun GerinTasksWidget(
    widget: AgentWidget.Tasks,
    labels: GerinWidgetLabels,
    modifier: Modifier = Modifier,
) {
    WidgetShell(widget.title, modifier) {
        if (widget.items.isEmpty()) {
            WidgetEmpty(labels.emptyTasks)
            return@WidgetShell
        }
        widget.items.forEach { item ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = HertzDimensions.Grid),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassSurface(
                    shape = HertzShapes.Small,
                    fill = if (item.done) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)
                    } else {
                        HertzGlass.fill()
                    },
                    shadowElevation = HertzDimensions.NoElevation,
                    modifier = Modifier.size(TaskBoxSize),
                ) {
                    if (item.done) {
                        Icon(
                            HertzIcons.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(HertzDimensions.IconSizeSmall),
                        )
                    }
                }
                Column(modifier = Modifier.padding(start = HertzDimensions.GridMedium)) {
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (item.done) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            HertzGlass.contentOnGlass()
                        },
                    )
                    if (item.note != null) {
                        Text(
                            text = item.note,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GerinBarChartWidget(
    widget: AgentWidget.BarChart,
    labels: GerinWidgetLabels,
    modifier: Modifier = Modifier,
) {
    WidgetShell(widget.title, modifier) {
        if (widget.points.isEmpty()) {
            WidgetEmpty(labels.emptyChart)
            return@WidgetShell
        }
        val maxValue = widget.points.maxOf { it.value }.coerceAtLeast(MinorBarValue)
        val lineColor = MaterialTheme.colorScheme.primary
        if (widget.unit != null) {
            Text(
                text = widget.unit,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = HertzDimensions.Grid),
            )
        }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(ChartHeight)
                .padding(vertical = HertzDimensions.GridMedium),
        ) {
            val count = widget.points.size
            val stepX = if (count == 1) 0f else size.width / (count - 1)
            val path = Path()
            widget.points.forEachIndexed { index, point ->
                val x = if (count == 1) size.width / 2f else stepX * index
                val y = size.height - ((point.value / maxValue).toFloat() * size.height)
                if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
                drawCircle(color = lineColor, radius = 6f, center = Offset(x, y))
            }
            drawPath(
                path = path,
                color = lineColor,
                style = Stroke(width = 4f, cap = StrokeCap.Round),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            widget.points.forEachIndexed { index, point ->
                Text(
                    text = point.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = when (index) {
                        0 -> TextAlign.Start
                        widget.points.lastIndex -> TextAlign.End
                        else -> TextAlign.Center
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun GerinProsConsWidget(
    widget: AgentWidget.ProsCons,
    labels: GerinWidgetLabels,
    modifier: Modifier = Modifier,
) {
    WidgetShell(widget.title, modifier) {
        if (widget.description != null) {
            Text(
                text = widget.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = HertzDimensions.GridMedium),
            )
        }
        if (widget.pros.isEmpty() && widget.cons.isEmpty()) {
            WidgetEmpty(labels.emptyProsCons)
            return@WidgetShell
        }
        ProsConsSection(
            header = labels.pros,
            items = widget.pros,
            marker = "+",
            markerColor = HertzGlass.accentText(),
        )
        if (widget.pros.isNotEmpty() && widget.cons.isNotEmpty()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = HertzDimensions.GridMedium)
                    .height(HertzDimensions.Hairline)
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
            )
        }
        ProsConsSection(
            header = labels.cons,
            items = widget.cons,
            marker = "–",
            markerColor = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (widget.verdict != null) {
            Text(
                text = widget.verdict,
                style = MaterialTheme.typography.bodyMedium,
                color = HertzGlass.contentOnGlass(),
                modifier = Modifier.padding(top = HertzDimensions.GridMedium),
            )
        }
    }
}

@Composable
private fun ProsConsSection(
    header: String,
    items: List<String>,
    marker: String,
    markerColor: Color,
) {
    if (items.isEmpty()) return
    Text(
        text = header,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = HertzGlass.contentOnGlass(),
        modifier = Modifier.padding(bottom = HertzDimensions.Grid),
    )
    items.forEach { item ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = HertzDimensions.Grid),
            verticalAlignment = Alignment.Top,
        ) {
            Text(
                text = marker,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = markerColor,
                modifier = Modifier.padding(end = HertzDimensions.GridMedium),
            )
            Text(
                text = item,
                style = MaterialTheme.typography.bodyMedium,
                color = HertzGlass.contentOnGlass(),
            )
        }
    }
}

private fun formatChartValue(value: Double): String =
    if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()

// Component-local geometry, used only inside this file.
private val TaskBoxSize: Dp = 24.dp
private val ChartHeight: Dp = 160.dp
private val ChartBarMaxHeight: Dp = 96.dp
private val MinorBarHeight: Dp = 4.dp
private const val MinorBarValue = 0.000001
