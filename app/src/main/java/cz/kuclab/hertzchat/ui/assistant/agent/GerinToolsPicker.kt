package cz.kuclab.hertzchat.ui.assistant.agent

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.network.agent.AgentTool
import cz.kuclab.hertzchat.network.agent.GerinAgentContract
import cz.kuclab.hertzchat.network.agent.features.AgentSpace
import cz.kuclab.hertzchat.network.agent.isValidAgentTool
import cz.kuclab.hertzchat.ui.common.GlassMenuItem
import cz.kuclab.hertzchat.ui.common.GlassSurface
import cz.kuclab.hertzchat.ui.common.GlassTextButton
import cz.kuclab.hertzchat.ui.common.HertzGlass
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzIcons
import cz.kuclab.hertzchat.ui.theme.HertzShapes

/** Web-like attachment/tool menu pages. Photos and Files remain attachments. */
enum class GerinToolMenuPage { ROOT, SPACES, MINIAPPS, OFFICE }

/** Popup Back/outside dismissal returns from a subpage before closing ROOT. */
internal fun agentToolMenuShouldCloseOnDismiss(page: GerinToolMenuPage): Boolean =
    page == GerinToolMenuPage.ROOT

internal const val NEW_SPACE_TOOL_NAME = "New Space"
internal const val NEW_MINIAPP_TOOL_NAME = "New mini-app"

internal fun newSpaceAgentTool(): AgentTool = AgentTool(type = "space", name = NEW_SPACE_TOOL_NAME)
internal fun newMiniAppAgentTool(): AgentTool = AgentTool(type = "miniapp", name = NEW_MINIAPP_TOOL_NAME)
internal fun agentSpaceTool(space: AgentSpace): AgentTool =
    AgentTool(type = "space", name = space.name, id = space.id)

/** Menu rows never silently add duplicates, invalid payloads or a ninth tool. */
internal fun agentToolRowEnabled(selected: List<AgentTool>, candidate: AgentTool): Boolean =
    selected.size < GerinAgentContract.MAX_TOOLS &&
        !selected.contains(candidate) &&
        isValidAgentTool(candidate)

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
                GlassMenuItem(
                    text = stringResource(R.string.gerin_tools_photos),
                    secondaryText = stringResource(R.string.gerin_tools_photos_desc),
                    icon = HertzIcons.Photos,
                    onClick = { onPickPhotos(); onDismiss() },
                )
                GlassMenuItem(
                    text = stringResource(R.string.gerin_tools_files),
                    secondaryText = stringResource(R.string.gerin_tools_files_desc),
                    icon = HertzIcons.Files,
                    onClick = { onPickFiles(); onDismiss() },
                )
                GlassMenuItem(
                    text = stringResource(R.string.gerin_tools_spaces),
                    secondaryText = stringResource(R.string.gerin_tools_spaces_desc),
                    icon = HertzIcons.Spaces,
                    onClick = { onPageChange(GerinToolMenuPage.SPACES); onLoadSpaces() },
                )
                GlassMenuItem(
                    text = stringResource(R.string.gerin_tools_miniapps),
                    secondaryText = stringResource(R.string.gerin_tools_miniapps_desc),
                    icon = HertzIcons.MiniApps,
                    onClick = { onPageChange(GerinToolMenuPage.MINIAPPS) },
                )
                GlassMenuItem(
                    text = stringResource(R.string.gerin_tools_office),
                    secondaryText = stringResource(R.string.gerin_tools_office_desc),
                    icon = HertzIcons.Office,
                    onClick = { onPageChange(GerinToolMenuPage.OFFICE) },
                )
                ToolRow(
                    tool = AgentTool(type = "video", name = GerinAgentContract.VIDEO_TOOL_NAME),
                    title = stringResource(R.string.gerin_tools_video),
                    subtitle = stringResource(R.string.gerin_tools_video_desc),
                    icon = HertzIcons.Video,
                    selected = selected,
                    onToggle = onToggle,
                    onDismiss = onDismiss,
                )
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
            GerinToolMenuPage.MINIAPPS -> {
                ToolMenuHeader(
                    title = stringResource(R.string.gerin_tools_choose_miniapp),
                    onBack = { onPageChange(GerinToolMenuPage.ROOT) },
                )
                ToolRow(
                    tool = newMiniAppAgentTool(),
                    title = stringResource(R.string.gerin_tools_create_miniapp),
                    subtitle = stringResource(R.string.gerin_tools_create_space_desc),
                    icon = HertzIcons.Plus,
                    selected = selected,
                    onToggle = onToggle,
                    onDismiss = onDismiss,
                )
                ToolStatusText(stringResource(R.string.gerin_tools_miniapps_unavailable))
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
    val valid = isValidAgentTool(tool)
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
                start = HertzDimensions.GridLarge,
                end = HertzDimensions.GridMedium,
                top = HertzDimensions.Grid,
                bottom = HertzDimensions.Grid,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(HertzDimensions.Grid),
        ) {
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
