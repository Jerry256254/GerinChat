package cz.kuclab.hertzchat.ui.assistant.agent

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import cz.kuclab.hertzchat.network.agent.isValidOutgoingAgentTool
import cz.kuclab.hertzchat.ui.common.ActionTile
import cz.kuclab.hertzchat.ui.common.ActionTileGrid
import cz.kuclab.hertzchat.ui.common.GlassMenuItem
import cz.kuclab.hertzchat.ui.common.GlassTextButton
import cz.kuclab.hertzchat.ui.common.HertzCompactPill
import cz.kuclab.hertzchat.ui.common.HertzGlass
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzIcons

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

internal fun toolTileSubtitle(
    selected: List<AgentTool>,
    tool: AgentTool,
    fallback: String,
    addedLabel: String,
    unavailableLabel: String,
): String = when {
    selected.contains(tool) -> addedLabel
    !isValidOutgoingAgentTool(tool) -> unavailableLabel
    else -> fallback
}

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
                val videoTool = AgentTool(type = "video", name = GerinAgentContract.VIDEO_TOOL_NAME)
                ActionTileGrid(
                    modifier = Modifier.padding(vertical = HertzDimensions.Grid),
                    tiles = listOf(
                        ActionTile(
                            title = stringResource(R.string.gerin_tools_photos),
                            subtitle = stringResource(R.string.gerin_tools_photos_desc),
                            icon = HertzIcons.Photos,
                            onClick = { onPickPhotos(); onDismiss() },
                        ),
                        ActionTile(
                            title = stringResource(R.string.gerin_tools_files),
                            subtitle = stringResource(R.string.gerin_tools_files_desc),
                            icon = HertzIcons.Files,
                            onClick = { onPickFiles(); onDismiss() },
                        ),
                        ActionTile(
                            title = stringResource(R.string.gerin_tools_spaces),
                            subtitle = stringResource(R.string.gerin_tools_spaces_desc),
                            icon = HertzIcons.Spaces,
                            onClick = { onPageChange(GerinToolMenuPage.SPACES); onLoadSpaces() },
                        ),
                        ActionTile(
                            title = stringResource(R.string.gerin_tools_office),
                            subtitle = stringResource(R.string.gerin_tools_office_desc),
                            icon = HertzIcons.Office,
                            onClick = { onPageChange(GerinToolMenuPage.OFFICE) },
                        ),
                        ActionTile(
                            title = stringResource(R.string.gerin_tools_video),
                            subtitle = when {
                                selected.contains(videoTool) -> stringResource(R.string.gerin_tools_added)
                                else -> stringResource(R.string.gerin_tools_video_desc)
                            },
                            icon = HertzIcons.Video,
                            enabled = agentToolRowEnabled(selected, videoTool),
                            onClick = { onToggle(videoTool); onDismiss() },
                        ),
                    ),
                )
            }
            GerinToolMenuPage.SPACES -> {
                ToolMenuHeader(
                    title = stringResource(R.string.gerin_tools_choose_space),
                    onBack = { onPageChange(GerinToolMenuPage.ROOT) },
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
                val createTool = newSpaceAgentTool()
                val addedLabel = stringResource(R.string.gerin_tools_added)
                val unavailableLabel = stringResource(R.string.gerin_tools_unavailable)
                val spaceSubtitle = stringResource(R.string.gerin_tools_space)
                ActionTileGrid(
                    modifier = Modifier.padding(vertical = HertzDimensions.Grid),
                    tiles = buildList {
                        add(
                            ActionTile(
                                title = stringResource(R.string.gerin_tools_create_space),
                                subtitle = toolTileSubtitle(
                                    selected = selected,
                                    tool = createTool,
                                    fallback = stringResource(R.string.gerin_tools_create_space_desc),
                                    addedLabel = addedLabel,
                                    unavailableLabel = unavailableLabel,
                                ),
                                icon = HertzIcons.Plus,
                                enabled = agentToolRowEnabled(selected, createTool),
                                onClick = { onToggle(createTool); onDismiss() },
                            ),
                        )
                        spaces.forEach { space ->
                            val tool = agentSpaceTool(space)
                            add(
                                ActionTile(
                                    title = space.name,
                                    subtitle = toolTileSubtitle(
                                        selected = selected,
                                        tool = tool,
                                        fallback = spaceSubtitle,
                                        addedLabel = addedLabel,
                                        unavailableLabel = unavailableLabel,
                                    ),
                                    icon = HertzIcons.Spaces,
                                    enabled = agentToolRowEnabled(selected, tool),
                                    onClick = { onToggle(tool); onDismiss() },
                                ),
                            )
                        }
                    },
                )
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
    GlassMenuItem(
        text = title,
        secondaryText = toolTileSubtitle(
            selected = selected,
            tool = tool,
            fallback = subtitle,
            addedLabel = stringResource(R.string.gerin_tools_added),
            unavailableLabel = stringResource(R.string.gerin_tools_unavailable),
        ),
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
    HertzCompactPill(
        text = tool.name,
        leadingIcon = toolIcon(tool),
        trailingIcon = HertzIcons.Close,
        trailingDescription = stringResource(R.string.gerin_tools_remove),
        onTrailingClick = { onRemove(tool) },
        onClick = { onRemove(tool) },
        fill = HertzGlass.fillPinned(),
    )
}

private fun toolIcon(tool: AgentTool): ImageVector = when (tool.type) {
    "space" -> HertzIcons.Spaces
    "office" -> HertzIcons.Office
    "video" -> HertzIcons.Video
    else -> HertzIcons.MiniApps
}
