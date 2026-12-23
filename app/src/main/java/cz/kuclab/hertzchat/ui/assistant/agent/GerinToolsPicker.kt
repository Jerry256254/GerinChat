package cz.kuclab.hertzchat.ui.assistant.agent

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.network.agent.AgentTool
import cz.kuclab.hertzchat.network.agent.GerinAgentContract
import cz.kuclab.hertzchat.network.agent.isValidAgentTool
import cz.kuclab.hertzchat.ui.common.GlassSurface
import cz.kuclab.hertzchat.ui.common.HertzGlass
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzIcons

/**
 * Reusable dark-glass picker for structured composer tools (space, office,
 * video, miniapp). Pure UI: selection state lives in the ViewModel and every
 * candidate is validated by [isValidAgentTool] with the 8-tool cap, so the
 * picker can never build a payload the channel would reject. office/video
 * tools never carry an id; space/miniapp take an optional id.
 */
@Composable
fun GerinToolsPicker(
    selected: List<AgentTool>,
    onToggle: (AgentTool) -> Unit,
    modifier: Modifier = Modifier,
) {
    val limitReached = selected.size >= GerinAgentContract.MAX_TOOLS
    GlassSurface(
        modifier = modifier.fillMaxWidth(),
        fill = HertzGlass.fillRaised(),
    ) {
        Column(
            modifier = Modifier.padding(HertzDimensions.GridLarge),
            verticalArrangement = Arrangement.spacedBy(HertzDimensions.GridLarge),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.gerin_tools_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = HertzGlass.contentOnGlass(),
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = stringResource(
                        R.string.gerin_tools_count,
                        selected.size,
                        GerinAgentContract.MAX_TOOLS,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = HertzGlass.contentOnGlass().copy(alpha = 0.7f),
                )
            }
            if (limitReached) {
                Text(
                    text = stringResource(R.string.gerin_tools_limit_reached),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            NamedToolRow(
                type = "space",
                label = stringResource(R.string.gerin_tools_space),
                selected = selected,
                onToggle = onToggle,
                enabled = !limitReached,
            )
            NamedToolRow(
                type = "miniapp",
                label = stringResource(R.string.gerin_tools_miniapp),
                selected = selected,
                onToggle = onToggle,
                enabled = !limitReached,
            )
            OfficeToolRow(selected = selected, onToggle = onToggle, enabled = !limitReached)
            FixedToolRow(
                tool = AgentTool(type = "video", name = GerinAgentContract.VIDEO_TOOL_NAME),
                label = stringResource(R.string.gerin_tools_video),
                selected = selected,
                onToggle = onToggle,
                enabled = !limitReached,
            )
        }
    }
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
private fun NamedToolRow(
    type: String,
    label: String,
    selected: List<AgentTool>,
    onToggle: (AgentTool) -> Unit,
    enabled: Boolean,
) {
    var name by rememberSaveable(type) { mutableStateOf("") }
    var id by rememberSaveable(type + "Id") { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(HertzDimensions.Grid)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = HertzGlass.contentOnGlass(),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(HertzDimensions.GridMedium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ToolTextField(
                value = name,
                onValueChange = { if (it.length <= GerinAgentContract.MAX_TOOL_NAME_CHARS) name = it },
                hint = stringResource(R.string.gerin_tools_name_hint),
                modifier = Modifier.weight(1f),
            )
            ToolTextField(
                value = id,
                onValueChange = { if (it.length <= GerinAgentContract.MAX_TOOL_ID_CHARS) id = it },
                hint = stringResource(R.string.gerin_tools_id_hint),
                modifier = Modifier.weight(1f),
            )
        }
        val candidate = AgentTool(
            type = type,
            name = name.trim(),
            id = id.trim().ifEmpty { null },
        )
        val alreadySelected = selected.contains(candidate)
        TextButton(
            onClick = {
                onToggle(candidate)
                name = ""
                id = ""
            },
            enabled = enabled && !alreadySelected && isValidAgentTool(candidate),
        ) {
            Text(
                text = stringResource(
                    if (alreadySelected) R.string.gerin_tools_added else R.string.gerin_tools_add,
                ),
            )
        }
    }
}

@Composable
private fun OfficeToolRow(
    selected: List<AgentTool>,
    onToggle: (AgentTool) -> Unit,
    enabled: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(HertzDimensions.Grid)) {
        Text(
            text = stringResource(R.string.gerin_tools_office),
            style = MaterialTheme.typography.labelLarge,
            color = HertzGlass.contentOnGlass(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(HertzDimensions.GridMedium)) {
            GerinAgentContract.OFFICE_TOOL_NAMES.forEach { name ->
                val tool = AgentTool(type = "office", name = name)
                ToolChip(
                    tool = tool,
                    selected = selected.contains(tool),
                    onToggle = onToggle,
                    enabled = enabled,
                )
            }
        }
    }
}

@Composable
private fun FixedToolRow(
    tool: AgentTool,
    label: String,
    selected: List<AgentTool>,
    onToggle: (AgentTool) -> Unit,
    enabled: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(HertzDimensions.Grid)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = HertzGlass.contentOnGlass(),
        )
        ToolChip(
            tool = tool,
            selected = selected.contains(tool),
            onToggle = onToggle,
            enabled = enabled,
        )
    }
}

@Composable
private fun ToolChip(
    tool: AgentTool,
    selected: Boolean,
    onToggle: (AgentTool) -> Unit,
    enabled: Boolean,
) {
    Surface(
        onClick = { onToggle(tool) },
        enabled = enabled,
        shape = RoundedCornerShape(50),
        color = if (selected) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)
        } else {
            HertzGlass.fill()
        },
        border = BorderStroke(
            HertzDimensions.Hairline,
            if (selected) HertzGlass.accentText() else HertzGlass.stroke(),
        ),
    ) {
        Text(
            text = tool.name,
            modifier = Modifier.padding(
                horizontal = HertzDimensions.GridLarge,
                vertical = HertzDimensions.GridMedium,
            ),
            style = MaterialTheme.typography.labelLarge,
            color = HertzGlass.contentOnGlass(),
        )
    }
}

@Composable
private fun SelectedToolChip(tool: AgentTool, onRemove: (AgentTool) -> Unit) {
    Surface(
        onClick = { onRemove(tool) },
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.42f),
        border = BorderStroke(HertzDimensions.Hairline, HertzGlass.accentText()),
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
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun ToolTextField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        singleLine = true,
        placeholder = {
            Text(text = hint, style = MaterialTheme.typography.bodySmall)
        },
        textStyle = MaterialTheme.typography.bodyMedium,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = HertzGlass.contentOnGlass(),
            unfocusedTextColor = HertzGlass.contentOnGlass(),
            focusedBorderColor = HertzGlass.accentText(),
            unfocusedBorderColor = HertzGlass.stroke(),
            focusedContainerColor = HertzGlass.fill(),
            unfocusedContainerColor = HertzGlass.fill(),
        ),
    )
}
