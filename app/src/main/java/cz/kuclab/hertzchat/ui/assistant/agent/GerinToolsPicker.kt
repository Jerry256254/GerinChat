package cz.kuclab.hertzchat.ui.assistant.agent

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.network.agent.AgentTool
import cz.kuclab.hertzchat.network.agent.GerinAgentContract
import cz.kuclab.hertzchat.network.agent.features.AgentSpace
import cz.kuclab.hertzchat.network.agent.isValidOutgoingAgentTool
import cz.kuclab.hertzchat.ui.common.GlassMenuItem
import cz.kuclab.hertzchat.ui.common.GlassSurface
import cz.kuclab.hertzchat.ui.common.GlassTextButton
import cz.kuclab.hertzchat.ui.common.HertzGlass
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzIcons
import cz.kuclab.hertzchat.ui.theme.HertzShapes

/** Web-like attachment/tool menu pages. Photos and Files remain attachments. */
enum class GerinToolMenuPage { ROOT, SPACES, OFFICE }

/** Popup Back/outside dismissal returns from a subpage before closing ROOT. */
internal fun agentToolMenuShouldCloseOnDismiss(page: GerinToolMenuPage): Boolean =
    page == GerinToolMenuPage.ROOT

internal const val NEW_SPACE_TOOL_NAME = "New Space"

internal fun newSpaceAgentTool(): AgentTool = AgentTool(type = "space", name = NEW_SPACE_TOOL_NAME)
internal fun agentSpaceTool(space: AgentSpace): AgentTool =
    AgentTool(type = "space", name = space.name, id = space.id)

/** Menu rows never silently add duplicates, invalid payloads or a ninth tool. */
internal fun agentToolRowEnabled(selected: List<AgentTool>, candidate: AgentTool): Boolean =
    selected.size < GerinAgentContract.MAX_TOOLS &&
        !selected.contains(candidate) &&
        isValidOutgoingAgentTool(candidate)

@Composable
fun GerinToolsPicker(
    page: GerinToolMenuPage,
    onPageChange: (GerinToolMenuPage) -> Unit,
    selected: List<AgentTool>,
    spaces: List<AgentSpace>,
    spacesBusy: Boolean,
    spacesError: String?,
    onToggle: (AgentTool) -> Unit,
    onPickPhotos: () -> Unit,
    onPickFiles: () -> Unit,
    onLoadSpaces: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        when (page) {
            GerinToolMenuPage.ROOT -> {
                if (selected.size >= GerinAgentContract.MAX_TOOLS) {
                    ToolStatusText(stringResource(R.string.gerin_tools_limit_reached))
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = HertzDimensions.GridMedium, vertical = HertzDimensions.Grid),
                    verticalArrangement = Arrangement.spacedBy(HertzDimensions.GridMedium),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(HertzDimensions.GridMedium),
                    ) {
                        ToolTile(
                            title = stringResource(R.string.gerin_tools_photos),
                            subtitle = stringResource(R.string.gerin_tools_photos_desc),
                            icon = HertzIcons.Photos,
                            modifier = Modifier.weight(1f),
                            onClick = { onPickPhotos(); onDismiss() },
                        )
                        ToolTile(
                            title = stringResource(R.string.gerin_tools_files),
                            subtitle = stringResource(R.string.gerin_tools_files_desc),
                            icon = HertzIcons.Files,
                            modifier = Modifier.weight(1f),
                            onClick = { onPickFiles(); onDismiss() },
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(HertzDimensions.GridMedium),
                    ) {
                        ToolTile(
                            title = stringResource(R.string.gerin_tools_spaces),
                            subtitle = stringResource(R.string.gerin_tools_spaces_desc),
                            icon = HertzIcons.Spaces,
                            modifier = Modifier.weight(1f),
                            onClick = { onPageChange(GerinToolMenuPage.SPACES); onLoadSpaces() },
                        )
                        ToolTile(
                            title = stringResource(R.string.gerin_tools_office),
                            subtitle = stringResource(R.string.gerin_tools_office_desc),
                            icon = HertzIcons.Office,
                            modifier = Modifier.weight(1f),
                            onClick = { onPageChange(GerinToolMenuPage.OFFICE) },
                        )
                    }
                    val videoTool = AgentTool(type = "video", name = GerinAgentContract.VIDEO_TOOL_NAME)
                    ToolTile(
                        title = stringResource(R.string.gerin_tools_video),
                        subtitle = when {
                            selected.contains(videoTool) -> stringResource(R.string.gerin_tools_added)
                            else -> stringResource(R.string.gerin_tools_video_desc)
                        },
                        icon = HertzIcons.Video,
                        enabled = agentToolRowEnabled(selected, videoTool),
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { onToggle(videoTool); onDismiss() },
                    )
                }
            }
            GerinToolMenuPage.SPACES -> {
                ToolMenuHeader(
                    title = stringResource(R.string.gerin_tools_choose_space),
                    onBack = { onPageChange(GerinToolMenuPage.ROOT) },
                )
                ToolRow(
                    tool = newSpaceAgentTool(),
                    title = stringResource(R.string.gerin_tools_create_space),
                    subtitle = stringResource(R.string.gerin_tools_create_space_desc),
                    icon = HertzIcons.Plus,
                    selected = selected,
                    onToggle = onToggle,
                    onDismiss = onDismiss,
                )
                if (spacesBusy) ToolStatusText(stringResource(R.string.gerin_tools_loading))
                if (spacesError != null) {
                    ToolStatusText(stringResource(R.string.gerin_tools_spaces_error))
                    GlassMenuItem(
                        text = stringResource(R.string.common_retry),
                        onClick = onLoadSpaces,
                    )
                }
                if (!spacesBusy && spacesError == null && spaces.isEmpty()) {
                    ToolStatusText(stringResource(R.string.gerin_tools_no_spaces))
                }
                spaces.forEach { space ->
                    ToolRow(
                        tool = agentSpaceTool(space),
                        title = space.name,
                        subtitle = stringResource(R.string.gerin_tools_space),
                        icon = HertzIcons.Spaces,
                        selected = selected,
                        onToggle = onToggle,
                        onDismiss = onDismiss,
                    )
                }
            }
            GerinToolMenuPage.OFFICE -> {
                ToolMenuHeader(
                    title = stringResource(R.string.gerin_tools_office),
                    onBack = { onPageChange(GerinToolMenuPage.ROOT) },
                )
                OfficeToolRow(
                    name = "Word",
                    subtitle = stringResource(R.string.gerin_tools_word_desc),
                    selected = selected,
                    onToggle = onToggle,
                    onDismiss = onDismiss,
                )
                OfficeToolRow(
                    name = "Excel",
                    subtitle = stringResource(R.string.gerin_tools_excel_desc),
                    selected = selected,
                    onToggle = onToggle,
                    onDismiss = onDismiss,
                )
                OfficeToolRow(
                    name = "PowerPoint",
                    subtitle = stringResource(R.string.gerin_tools_powerpoint_desc),
                    selected = selected,
                    onToggle = onToggle,
                    onDismiss = onDismiss,
                )
            }
        }
    }
}

@Composable
private fun ToolTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val content = HertzGlass.contentOnGlass()
    Column(
        modifier = modifier
            .heightIn(min = HertzDimensions.TouchTarget)
            .clip(HertzShapes.Control)
            .background(content.copy(alpha = if (enabled) 0.08f else 0.04f), HertzShapes.Control)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            )
            .padding(HertzDimensions.GridLarge),
        verticalArrangement = Arrangement.spacedBy(HertzDimensions.GridMedium),
    ) {
        Box(
            modifier = Modifier
                .size(HertzDimensions.ControlVisualSize)
                .clip(HertzShapes.Control)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f), HertzShapes.Control),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) HertzGlass.accentText() else content.copy(alpha = 0.38f),
                modifier = Modifier.size(HertzDimensions.IconSize),
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (enabled) content else content.copy(alpha = 0.38f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = content.copy(alpha = if (enabled) 0.68f else 0.38f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ToolMenuHeader(title: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = HertzGlass.contentOnGlass(),
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = HertzDimensions.MenuHorizontalPadding),
        )
        GlassTextButton(text = stringResource(R.string.common_back), onClick = onBack)
    }
}

@Composable
private fun ToolStatusText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = HertzGlass.contentOnGlass().copy(alpha = 0.68f),
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                horizontal = HertzDimensions.MenuHorizontalPadding,
                vertical = HertzDimensions.GridMedium,
            ),
    )
}

@Composable
private fun OfficeToolRow(
    name: String,
    subtitle: String,
    selected: List<AgentTool>,
    onToggle: (AgentTool) -> Unit,
    onDismiss: () -> Unit,
) {
    ToolRow(
        tool = AgentTool(type = "office", name = name),
        title = name,
        subtitle = subtitle,
        icon = HertzIcons.Office,
        selected = selected,
        onToggle = onToggle,
        onDismiss = onDismiss,
    )
}

@Composable
private fun ToolRow(
    tool: AgentTool,
    title: String,
    subtitle: String,
    icon: ImageVector,
    selected: List<AgentTool>,
    onToggle: (AgentTool) -> Unit,
    onDismiss: () -> Unit,
) {
    val alreadySelected = selected.contains(tool)
    val valid = isValidOutgoingAgentTool(tool)
    GlassMenuItem(
        text = title,
        secondaryText = when {
            alreadySelected -> stringResource(R.string.gerin_tools_added)
            !valid -> stringResource(R.string.gerin_tools_unavailable)
            else -> subtitle
        },
        icon = icon,
        enabled = agentToolRowEnabled(selected, tool),
        onClick = { onToggle(tool); onDismiss() },
    )
}

/** Selected-tool chips rendered above the composer; tapping a chip removes it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GerinSelectedToolChips(
    tools: List<AgentTool>,
    onRemove: (AgentTool) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (tools.isEmpty()) return
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(HertzDimensions.Grid),
    ) {
        Text(
            text = stringResource(R.string.gerin_tools_selected),
            style = MaterialTheme.typography.labelMedium,
            color = HertzGlass.contentOnGlass().copy(alpha = 0.7f),
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(HertzDimensions.GridMedium),
            verticalArrangement = Arrangement.spacedBy(HertzDimensions.GridMedium),
        ) {
            tools.forEach { tool -> SelectedToolChip(tool = tool, onRemove = onRemove) }
        }
    }
}

@Composable
private fun SelectedToolChip(tool: AgentTool, onRemove: (AgentTool) -> Unit) {
    GlassSurface(
        onClick = { onRemove(tool) },
        shape = HertzShapes.Pill,
        fill = MaterialTheme.colorScheme.primary.copy(alpha = 0.42f),
        shadowElevation = HertzDimensions.NoElevation,
    ) {
        Row(
            modifier = Modifier.padding(
                start = HertzDimensions.GridMedium,
                end = HertzDimensions.GridMedium,
                top = HertzDimensions.GridMedium,
                bottom = HertzDimensions.GridMedium,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(HertzDimensions.GridMedium),
        ) {
            Icon(
                imageVector = toolIcon(tool),
                contentDescription = null,
                tint = HertzGlass.contentOnGlass(),
                modifier = Modifier.size(HertzDimensions.ControlIconSize),
            )
            Text(
                text = tool.name,
                style = MaterialTheme.typography.labelLarge,
                color = HertzGlass.contentOnGlass(),
            )
            Icon(
                imageVector = HertzIcons.Close,
                contentDescription = stringResource(R.string.gerin_tools_remove),
                tint = HertzGlass.contentOnGlass(),
                modifier = Modifier.size(HertzDimensions.IconSizeSmall),
            )
        }
    }
}

private fun toolIcon(tool: AgentTool): ImageVector = when (tool.type) {
    "space" -> HertzIcons.Spaces
    "office" -> HertzIcons.Office
    "video" -> HertzIcons.Video
    else -> HertzIcons.MiniApps
}
