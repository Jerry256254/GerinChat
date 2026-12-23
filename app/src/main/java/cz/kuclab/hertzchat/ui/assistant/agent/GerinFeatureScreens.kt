package cz.kuclab.hertzchat.ui.assistant.agent

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.network.agent.features.AgentDeviceLink
import cz.kuclab.hertzchat.network.agent.features.AgentFileMeta
import cz.kuclab.hertzchat.network.agent.features.AgentGallerySpace
import cz.kuclab.hertzchat.network.agent.features.AgentSpace
import cz.kuclab.hertzchat.network.agent.features.GerinMemorySoulContract
import cz.kuclab.hertzchat.network.agent.features.GerinSpacesGalleryContract
import cz.kuclab.hertzchat.network.agent.features.VaultCredentialMetadata
import cz.kuclab.hertzchat.network.agent.features.heygerinSpaceActionUrlOrNull
import cz.kuclab.hertzchat.network.agent.features.isValidVaultOrigin
import cz.kuclab.hertzchat.ui.common.AppCard
import cz.kuclab.hertzchat.ui.common.GlassDivider
import cz.kuclab.hertzchat.ui.common.GlassPillButton
import cz.kuclab.hertzchat.ui.common.GlassSurface
import cz.kuclab.hertzchat.ui.common.GlassTextButton
import cz.kuclab.hertzchat.ui.common.HertzAlertDialog
import cz.kuclab.hertzchat.ui.common.HertzGlass
import cz.kuclab.hertzchat.ui.common.HertzLinearProgressIndicator
import cz.kuclab.hertzchat.ui.common.HertzTextField
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzIcons
import cz.kuclab.hertzchat.ui.theme.HertzShapes
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date
import java.util.Locale

@Composable
fun GerinFeatureContent(
    feature: GerinFeature,
    viewModel: GerinFeaturesViewModel,
    onBack: () -> Unit,
) {
    val noticeCode by viewModel.noticeCode.collectAsState()
    when (feature) {
        GerinFeature.MEMORY -> MemoryFeature(viewModel, noticeCode, onBack)
        GerinFeature.SOUL -> SoulFeature(viewModel, noticeCode, onBack)
        GerinFeature.SPACES -> SpacesFeature(viewModel, noticeCode, onBack)
        GerinFeature.FILES -> FilesFeature(viewModel, noticeCode, onBack)
        GerinFeature.GALLERY -> GalleryFeature(viewModel, noticeCode, onBack)
        GerinFeature.DEVICES -> DevicesFeature(viewModel, noticeCode, onBack)
        GerinFeature.VAULT -> VaultFeature(viewModel, noticeCode, onBack)
        GerinFeature.USAGE -> AccountUsageFeature(viewModel, noticeCode, onBack)
        GerinFeature.CONNECTORS -> AccountConnectorsFeature(viewModel, noticeCode, onBack)
        GerinFeature.CALENDAR -> AccountCalendarFeature(viewModel, noticeCode, onBack)
        GerinFeature.GMAIL -> AccountGmailFeature(viewModel, noticeCode, onBack)
        GerinFeature.SCHEDULES -> AccountSchedulesFeature(viewModel, noticeCode, onBack)
        GerinFeature.BRAIN -> AccountBrainFeature(viewModel, noticeCode, onBack)
        GerinFeature.SKILLS -> AccountSkillsFeature(viewModel, noticeCode, onBack)
        GerinFeature.BEHAVIOR -> AccountBehaviorFeature(viewModel, noticeCode, onBack)
        GerinFeature.DREAMS -> AccountDreamsFeature(viewModel, noticeCode, onBack)
        GerinFeature.TIMEZONE -> AccountTimeZoneFeature(viewModel, noticeCode, onBack)
    }
}

@Composable
internal fun FeaturePage(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    busy: Boolean,
    errorCode: String?,
    noticeCode: String?,
    compact: Boolean = false,
    content: LazyListScope.() -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().then(
            if (compact) Modifier else Modifier.fillMaxHeight(0.86f),
        ),
    ) {
        GlassPillButton(
            text = stringResource(R.string.gerin_feature_back_to_profile),
            onClick = onBack,
            filled = false,
            icon = HertzIcons.Back,
            modifier = Modifier.fillMaxWidth().padding(
                horizontal = HertzDimensions.GridXXLarge,
                vertical = HertzDimensions.GridLarge,
            ),
        )
        LazyColumn(
            modifier = Modifier.fillMaxWidth().then(
                if (compact) {
                    Modifier.heightIn(max = HertzDimensions.FeatureCompactMaxHeight)
                } else {
                    Modifier.weight(1f)
                },
            ),
            contentPadding = PaddingValues(
                horizontal = HertzDimensions.GridXXLarge,
                vertical = HertzDimensions.GridLarge,
            ),
            verticalArrangement = Arrangement.spacedBy(HertzDimensions.GridLarge),
        ) {
            item(key = "header") {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.padding(top = HertzDimensions.Grid),
                    )
                }
            }
            if (busy) {
                item(key = "busy") {
                    Text(
                        text = stringResource(R.string.gerin_feature_loading),
                        style = MaterialTheme.typography.bodySmall,
                        color = HertzGlass.accentText(),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            if (noticeCode != null) {
                item(key = "notice") {
                    FeatureMessage(text = featureNoticeText(noticeCode), error = false)
                }
            }
            if (errorCode != null) {
                item(key = "error") {
                    FeatureMessage(text = featureErrorText(errorCode), error = true)
                }
            }
            content()
        }
    }
}

@Composable
internal fun FeatureMessage(text: String, error: Boolean, modifier: Modifier = Modifier) {
    AppCard(modifier = modifier.fillMaxWidth()) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = if (error) MaterialTheme.colorScheme.error else HertzGlass.contentOnGlass(),
            modifier = Modifier.padding(HertzDimensions.CardPadding),
        )
    }
}

@Composable
internal fun FeatureEmpty(text: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = HertzDimensions.SectionSpace),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            HertzIcons.MiniApps,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
            modifier = Modifier.size(32.dp),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.padding(top = HertzDimensions.GridLarge),
        )
    }
}

@Composable
private fun MemoryFeature(
    viewModel: GerinFeaturesViewModel,
    noticeCode: String?,
    onBack: () -> Unit,
) {
    val state by viewModel.memoryState.collectAsState()
    var editor by remember { mutableStateOf<MemoryEditor?>(null) }
    var deleteIndex by remember { mutableStateOf<Int?>(null) }
    FeaturePage(
        title = stringResource(R.string.gerin_agent_memory),
        subtitle = stringResource(R.string.gerin_memory_subtitle),
        onBack = onBack,
        busy = state.busy,
        errorCode = state.errorCode,
        noticeCode = noticeCode,
        compact = true,
    ) {
        if (!state.ready && !state.busy) {
            item(key = "not-ready") { FeatureEmpty(stringResource(R.string.gerin_memory_not_ready)) }
        }
        if (state.ready && state.entries.isEmpty()) {
            item(key = "empty") { FeatureEmpty(stringResource(R.string.gerin_memory_empty)) }
        }
        itemsIndexed(state.entries, key = { index, entry -> "$index:${entry.hashCode()}" }) { index, entry ->
            AppCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(HertzDimensions.CardPadding)) {
                    Text(text = entry, style = MaterialTheme.typography.bodyMedium)
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridMedium),
                        horizontalArrangement = Arrangement.spacedBy(HertzDimensions.GridMedium),
                    ) {
                        GlassTextButton(
                            text = stringResource(R.string.gerin_feature_edit),
                            onClick = { editor = MemoryEditor(index, entry) },
                            enabled = state.ready && !state.busy,
                            modifier = Modifier.weight(1f),
                        )
                        GlassTextButton(
                            text = stringResource(R.string.common_delete),
                            onClick = { deleteIndex = index },
                            enabled = state.ready && !state.busy,
                            destructive = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        item(key = "add") {
            GlassPillButton(
                text = stringResource(R.string.common_add),
                onClick = { editor = MemoryEditor(null, "") },
                enabled = state.ready && !state.busy,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item(key = "limits") {
            Text(
                text = stringResource(R.string.gerin_memory_limits),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    val currentEditor = editor
    if (currentEditor != null) {
        var text by remember(currentEditor) { mutableStateOf(currentEditor.initial) }
        HertzAlertDialog(
            onDismissRequest = { editor = null },
            title = {
                Text(
                    stringResource(
                        if (currentEditor.index == null) R.string.gerin_memory_add_title
                        else R.string.gerin_memory_edit_title,
                    ),
                )
            },
            text = {
                HertzTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(stringResource(R.string.gerin_memory_entry_label)) },
                    placeholder = { Text(stringResource(R.string.gerin_memory_entry_placeholder)) },
                    singleLine = false,
                    minLines = 3,
                    maxLines = 5,
                    enabled = !state.busy,
                    isError = text.trim().length > GerinMemorySoulContract.MAX_ENTRY_CHARS,
                )
            },
            dismissButton = {
                GlassTextButton(stringResource(R.string.common_cancel), onClick = { editor = null })
            },
            confirmButton = {
                GlassPillButton(
                    text = stringResource(R.string.common_save),
                    onClick = {
                        val updated = state.entries.toMutableList()
                        val index = currentEditor.index
                        if (index == null) updated.add(text.trim()) else updated[index] = text.trim()
                        viewModel.saveMemory(updated, "SAVED") { editor = null }
                    },
                    enabled = !state.busy && text.isNotBlank() &&
                        text.trim().length <= GerinMemorySoulContract.MAX_ENTRY_CHARS,
                )
            },
        )
    }
    val pendingDelete = deleteIndex
    if (pendingDelete != null) {
        HertzAlertDialog(
            onDismissRequest = { deleteIndex = null },
            title = { Text(stringResource(R.string.gerin_memory_delete_title)) },
            text = { Text(stringResource(R.string.gerin_memory_delete_body)) },
            dismissButton = {
                GlassTextButton(stringResource(R.string.common_cancel), onClick = { deleteIndex = null })
            },
            confirmButton = {
                GlassPillButton(
                    text = stringResource(R.string.common_delete),
                    onClick = {
                        val updated = state.entries.filterIndexed { index, _ -> index != pendingDelete }
                        viewModel.saveMemory(updated, "DELETED") { deleteIndex = null }
                    },
                    enabled = !state.busy,
                    destructive = true,
                )
            },
        )
    }
}

private data class MemoryEditor(val index: Int?, val initial: String)

@Composable
private fun SoulFeature(
    viewModel: GerinFeaturesViewModel,
    noticeCode: String?,
    onBack: () -> Unit,
) {
    val state by viewModel.soulState.collectAsState()
    FeaturePage(
        title = stringResource(R.string.gerin_agent_soul),
        subtitle = stringResource(R.string.gerin_soul_subtitle),
        onBack = onBack,
        busy = state.busy,
        errorCode = state.errorCode,
        noticeCode = noticeCode,
        compact = true,
    ) {
        if (!state.ready && !state.busy) {
            item(key = "not-ready") { FeatureEmpty(stringResource(R.string.gerin_soul_not_ready)) }
        }
        if (state.ready && state.text.isBlank()) {
            item(key = "empty") { FeatureEmpty(stringResource(R.string.gerin_soul_empty)) }
        }
        if (state.text.isNotBlank()) {
            item(key = "soul-text") {
                AppCard(modifier = Modifier.fillMaxWidth()) {
                    SelectionContainer {
                        Text(
                            text = state.text,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(HertzDimensions.CardPadding),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SpacesFeature(
    viewModel: GerinFeaturesViewModel,
    noticeCode: String?,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val spaces by viewModel.spaces.collectAsState()
    val busy by viewModel.spacesBusy.collectAsState()
    val errorCode by viewModel.spacesError.collectAsState()
    val pagination by viewModel.spacesPagination.collectAsState()
    var editor by remember { mutableStateOf<SpaceEditor?>(null) }
    var deleteId by remember { mutableStateOf<String?>(null) }
    var detailSpace by remember { mutableStateOf<AgentSpace?>(null) }
    FeaturePage(
        title = stringResource(R.string.gerin_agent_spaces),
        subtitle = stringResource(R.string.gerin_spaces_subtitle),
        onBack = onBack,
        busy = busy,
        errorCode = errorCode,
        noticeCode = noticeCode,
    ) {
        item(key = "create") {
            GlassPillButton(
                text = stringResource(R.string.gerin_spaces_create_title),
                onClick = { editor = SpaceEditor(null, "") },
                enabled = !busy && pagination.total < GerinSpacesGalleryContract.MAX_SPACES_PER_ACCOUNT,
                icon = Icons.Filled.Add,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (spaces.isEmpty() && !busy) item(key = "empty") {
            FeatureEmpty(stringResource(R.string.gerin_spaces_empty))
        }
        items(spaces, key = { it.id }) { space ->
            SpaceCard(
                space = space,
                busy = busy,
                onOpen = { detailSpace = space },
                onOpenExternal = {
                    if (!openPublicSpaceLink(context, space.url)) viewModel.showNotice("OPEN_FAILED")
                },
                onCopy = {
                    val copied = copyPublicSpaceLink(clipboard, space.url)
                    viewModel.showNotice(if (copied) "LINK_COPIED" else "COPY_FAILED")
                },
                onRename = { editor = SpaceEditor(space.id, space.name) },
                onDelete = { deleteId = space.id },
            )
        }
        if (pagination.hasMore) {
            item(key = "more") {
                GlassTextButton(
                    text = stringResource(R.string.gerin_feature_load_more),
                    onClick = viewModel::loadMoreSpaces,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        item(key = "gallery-subsection") {
            AppCard(
                modifier = Modifier.fillMaxWidth(),
                onClick = { viewModel.open(GerinFeature.GALLERY) },
            ) {
                Column(modifier = Modifier.padding(HertzDimensions.CardPadding)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.gerin_gallery_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            HertzIcons.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = stringResource(R.string.gerin_gallery_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = HertzDimensions.Grid),
                    )
                }
            }
        }
        item(key = "notes") {
            Column {
                Text(
                    text = stringResource(R.string.gerin_spaces_content_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.gerin_spaces_limit),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = HertzDimensions.Grid),
                )
                Text(
                    text = stringResource(R.string.gerin_spaces_moderation),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = HertzDimensions.Grid),
                )
            }
        }
    }
    val currentEditor = editor
    if (currentEditor != null) {
        var name by remember(currentEditor) { mutableStateOf(currentEditor.initial) }
        HertzAlertDialog(
            onDismissRequest = { editor = null },
            title = {
                Text(
                    stringResource(
                        if (currentEditor.id == null) R.string.gerin_spaces_create_title
                        else R.string.gerin_spaces_rename_title,
                    ),
                )
            },
            text = {
                HertzTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.gerin_feature_name_label)) },
                    singleLine = true,
                    enabled = !busy,
                )
            },
            dismissButton = {
                GlassTextButton(stringResource(R.string.common_cancel), onClick = { editor = null })
            },
            confirmButton = {
                GlassPillButton(
                    text = stringResource(R.string.common_save),
                    onClick = {
                        val id = currentEditor.id
                        if (id == null) {
                            viewModel.createSpace(name) { editor = null }
                        } else {
                            viewModel.renameSpace(id, name) { editor = null }
                        }
                    },
                    enabled = !busy && (currentEditor.id == null || name.isNotBlank()),
                )
            },
        )
    }
    val pendingDelete = deleteId
    if (pendingDelete != null) {
        HertzAlertDialog(
            onDismissRequest = { deleteId = null },
            title = { Text(stringResource(R.string.gerin_spaces_delete_title)) },
            text = { Text(stringResource(R.string.gerin_spaces_delete_body)) },
            dismissButton = {
                GlassTextButton(stringResource(R.string.common_cancel), onClick = { deleteId = null })
            },
            confirmButton = {
                GlassPillButton(
                    text = stringResource(R.string.common_delete),
                    onClick = { viewModel.deleteSpace(pendingDelete) { deleteId = null } },
                    enabled = !busy,
                    destructive = true,
                )
            },
        )
    }
    val currentDetail = detailSpace
    if (currentDetail != null) {
        SpaceDetailDialog(
            name = currentDetail.name,
            title = currentDetail.title,
            description = currentDetail.description,
            url = currentDetail.url,
            createdAtEpochMs = currentDetail.createdAtEpochMs,
            updatedAtEpochMs = currentDetail.updatedAtEpochMs,
            onDismiss = { detailSpace = null },
            onOpen = {
                if (!openPublicSpaceLink(context, currentDetail.url)) viewModel.showNotice("OPEN_FAILED")
            },
        )
    }
}

private data class SpaceEditor(val id: String?, val initial: String)

@Composable
private fun SpaceCard(
    space: AgentSpace,
    busy: Boolean,
    onOpen: () -> Unit,
    onOpenExternal: () -> Unit,
    onCopy: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val actionUrl = heygerinSpaceActionUrlOrNull(space.url)
    AppCard(modifier = Modifier.fillMaxWidth(), onClick = onOpen) {
        Column(modifier = Modifier.padding(HertzDimensions.CardPadding)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(HertzDimensions.GridMedium),
            ) {
                Text(
                    text = space.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (space.isPublic) PublicBadge()
            }
            if (!space.title.isNullOrBlank() && space.title != space.name) {
                Text(
                    text = space.title,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = HertzDimensions.Grid),
                )
            }
            if (!space.description.isNullOrBlank()) {
                Text(
                    text = space.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = HertzDimensions.Grid),
                )
            }
            OpenCopyActions(onOpen = onOpenExternal, onCopy = onCopy)
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridMedium),
                horizontalArrangement = Arrangement.spacedBy(HertzDimensions.GridMedium),
            ) {
                GlassPillButton(
                    text = stringResource(R.string.gerin_feature_edit),
                    onClick = onRename,
                    enabled = !busy,
                    filled = false,
                    modifier = Modifier.weight(1f),
                )
                GlassPillButton(
                    text = stringResource(R.string.common_delete),
                    onClick = onDelete,
                    enabled = !busy,
                    filled = false,
                    destructive = true,
                    modifier = Modifier.weight(1f),
                )
            }
            if (actionUrl != null) {
                GlassDivider(
                    modifier = Modifier.padding(
                        top = HertzDimensions.GridMedium,
                        bottom = HertzDimensions.GridMedium,
                    ),
                )
                Text(
                    text = actionUrl,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun PublicBadge() {
    GlassSurface(
        shape = HertzShapes.Pill,
        fill = MaterialTheme.colorScheme.primaryContainer,
        showEdge = false,
        shadowElevation = HertzDimensions.NoElevation,
    ) {
        Text(
            text = stringResource(R.string.gerin_feature_public),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.padding(
                horizontal = HertzDimensions.GridMedium,
                vertical = HertzDimensions.Grid,
            ),
        )
    }
}

@Composable
private fun OpenCopyActions(onOpen: () -> Unit, onCopy: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridMedium),
        horizontalArrangement = Arrangement.spacedBy(HertzDimensions.GridMedium),
    ) {
        GlassPillButton(
            text = stringResource(R.string.gerin_feature_open),
            onClick = onOpen,
            filled = false,
            modifier = Modifier.weight(1f),
        )
        GlassPillButton(
            text = stringResource(R.string.gerin_feature_copy_link),
            onClick = onCopy,
            filled = false,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun SpaceDetailDialog(
    name: String,
    title: String?,
    description: String?,
    url: String?,
    createdAtEpochMs: Long,
    updatedAtEpochMs: Long,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
) {
    val actionUrl = heygerinSpaceActionUrlOrNull(url)
    HertzAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title?.takeIf { it.isNotBlank() } ?: name) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = HertzDimensions.DialogContentMaxHeight)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(HertzDimensions.GridMedium),
            ) {
                if (!title.isNullOrBlank() && title != name) {
                    Text(text = name, style = MaterialTheme.typography.labelSmall, color = HertzGlass.accentText())
                }
                if (!description.isNullOrBlank()) {
                    Text(text = description, style = MaterialTheme.typography.bodyMedium)
                }
                Text(
                    text = stringResource(R.string.gerin_feature_public),
                    style = MaterialTheme.typography.labelSmall,
                    color = HertzGlass.accentText(),
                )
                if (actionUrl != null) {
                    SelectionContainer {
                        Text(text = actionUrl, style = MaterialTheme.typography.bodySmall)
                    }
                }
                Text(
                    text = stringResource(
                        R.string.gerin_feature_created_at,
                        formatTimestamp(createdAtEpochMs),
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(
                        R.string.gerin_feature_updated_at,
                        formatTimestamp(updatedAtEpochMs),
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        dismissButton = {
            GlassTextButton(stringResource(R.string.common_close), onClick = onDismiss)
        },
        confirmButton = {
            GlassPillButton(
                text = stringResource(R.string.gerin_feature_open),
                onClick = {
                    onOpen()
                    onDismiss()
                },
            )
        },
    )
}

private fun copyPublicSpaceLink(clipboard: ClipboardManager, url: String?): Boolean {
    val actionUrl = heygerinSpaceActionUrlOrNull(url) ?: return false
    clipboard.setText(AnnotatedString(actionUrl))
    return true
}

internal fun openPublicSpaceLink(context: Context, url: String?): Boolean {
    val actionUrl = heygerinSpaceActionUrlOrNull(url) ?: return false
    return runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(actionUrl)))
    }.isSuccess
}

@Composable
private fun GalleryFeature(
    viewModel: GerinFeaturesViewModel,
    noticeCode: String?,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val spaces by viewModel.gallery.collectAsState()
    val busy by viewModel.galleryBusy.collectAsState()
    val errorCode by viewModel.galleryError.collectAsState()
    val pagination by viewModel.galleryPagination.collectAsState()
    var query by remember { mutableStateOf("") }
    var detailSpace by remember { mutableStateOf<AgentGallerySpace?>(null) }
    FeaturePage(
        title = stringResource(R.string.gerin_gallery_title),
        subtitle = stringResource(R.string.gerin_gallery_subtitle),
        onBack = onBack,
        busy = busy,
        errorCode = errorCode,
        noticeCode = noticeCode,
    ) {
        item(key = "search") {
            Column {
                HertzTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(stringResource(R.string.gerin_gallery_search_label)) },
                    placeholder = { Text(stringResource(R.string.gerin_gallery_search_placeholder)) },
                    singleLine = true,
                    enabled = !busy,
                )
                GlassPillButton(
                    text = stringResource(R.string.gerin_gallery_search_label),
                    onClick = { viewModel.searchGallery(query) },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridMedium),
                )
            }
        }
        if (spaces.isEmpty() && !busy) item(key = "empty") {
            FeatureEmpty(stringResource(R.string.gerin_gallery_empty))
        }
        items(spaces, key = { it.id }) { space ->
            GalleryCard(
                space = space,
                onOpen = { detailSpace = space },
                onOpenExternal = {
                    if (!openPublicSpaceLink(context, space.url)) viewModel.showNotice("OPEN_FAILED")
                },
                onCopy = {
                    val copied = copyPublicSpaceLink(clipboard, space.url)
                    viewModel.showNotice(if (copied) "LINK_COPIED" else "COPY_FAILED")
                },
            )
        }
        if (pagination.hasMore) {
            item(key = "more") {
                GlassTextButton(
                    text = stringResource(R.string.gerin_feature_load_more),
                    onClick = viewModel::loadMoreGallery,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        item(key = "public-note") {
            Text(
                text = stringResource(R.string.gerin_gallery_public_note),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    val currentDetail = detailSpace
    if (currentDetail != null) {
        SpaceDetailDialog(
            name = currentDetail.name,
            title = currentDetail.title,
            description = currentDetail.description,
            url = currentDetail.url,
            createdAtEpochMs = currentDetail.createdAtEpochMs,
            updatedAtEpochMs = currentDetail.updatedAtEpochMs,
            onDismiss = { detailSpace = null },
            onOpen = {
                if (!openPublicSpaceLink(context, currentDetail.url)) viewModel.showNotice("OPEN_FAILED")
            },
        )
    }
}

@Composable
private fun GalleryCard(
    space: AgentGallerySpace,
    onOpen: () -> Unit,
    onOpenExternal: () -> Unit,
    onCopy: () -> Unit,
) {
    val actionUrl = heygerinSpaceActionUrlOrNull(space.url)
    val displayTitle = space.title?.takeIf { it.isNotBlank() } ?: space.name
    AppCard(modifier = Modifier.fillMaxWidth(), onClick = onOpen) {
        Column(modifier = Modifier.padding(HertzDimensions.CardPadding)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(HertzDimensions.GridMedium),
            ) {
                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                PublicBadge()
            }
            if (displayTitle != space.name) {
                Text(
                    text = space.name,
                    style = MaterialTheme.typography.labelSmall,
                    color = HertzGlass.accentText(),
                    modifier = Modifier.padding(top = HertzDimensions.Grid),
                )
            }
            if (!space.description.isNullOrBlank()) {
                Text(
                    text = space.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = HertzDimensions.Grid),
                )
            }
            OpenCopyActions(onOpen = onOpenExternal, onCopy = onCopy)
            if (actionUrl != null) {
                GlassDivider(
                    modifier = Modifier.padding(
                        top = HertzDimensions.GridMedium,
                        bottom = HertzDimensions.GridMedium,
                    ),
                )
                Text(
                    text = actionUrl,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun FilesFeature(
    viewModel: GerinFeaturesViewModel,
    noticeCode: String?,
    onBack: () -> Unit,
) {
    val files by viewModel.files.collectAsState()
    val busy by viewModel.filesBusy.collectAsState()
    val errorCode by viewModel.filesError.collectAsState()
    val hasMore by viewModel.filesHasMore.collectAsState()
    val usedBytes by viewModel.filesUsedBytes.collectAsState()
    val quotaBytes by viewModel.filesQuotaBytes.collectAsState()
    var deleteId by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.uploadFile(uri)
    }
    FeaturePage(
        title = stringResource(R.string.gerin_files_title),
        subtitle = stringResource(R.string.gerin_files_subtitle),
        onBack = onBack,
        busy = busy,
        errorCode = errorCode,
        noticeCode = noticeCode,
    ) {
        item(key = "disclosure") {
            FeatureMessage(text = stringResource(R.string.gerin_files_web_disclosure), error = false)
        }
        item(key = "upload") {
            GlassPillButton(
                text = stringResource(R.string.gerin_files_upload),
                onClick = { picker.launch(arrayOf("*/*")) },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item(key = "quota") {
            val fraction = storageQuotaFraction(usedBytes, quotaBytes)
            val percent = NumberFormat.getPercentInstance().format(fraction)
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "${stringResource(R.string.gerin_files_quota_label)}: " +
                        "${formatBytes(usedBytes)} / ${formatBytes(quotaBytes)} " +
                        "($percent)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HertzLinearProgressIndicator(
                    progress = fraction,
                    trackColor = HertzGlass.stroke(),
                    modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridMedium),
                )
            }
        }
        if (files.isEmpty() && !busy) item(key = "empty") {
            FeatureEmpty(stringResource(R.string.gerin_files_empty))
        }
        items(files, key = { it.id }) { file ->
            FileCard(
                file = file,
                busy = busy,
                onDownload = { viewModel.downloadFile(file) },
                onDelete = { deleteId = file.id },
            )
        }
        if (hasMore) {
            item(key = "more") {
                GlassTextButton(
                    text = stringResource(R.string.gerin_feature_load_more),
                    onClick = viewModel::loadMoreFiles,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
    val pendingDelete = deleteId
    if (pendingDelete != null) {
        HertzAlertDialog(
            onDismissRequest = { deleteId = null },
            title = { Text(stringResource(R.string.gerin_files_delete_title)) },
            text = { Text(stringResource(R.string.gerin_files_delete_body)) },
            dismissButton = {
                GlassTextButton(stringResource(R.string.common_cancel), onClick = { deleteId = null })
            },
            confirmButton = {
                GlassPillButton(
                    text = stringResource(R.string.common_delete),
                    onClick = { viewModel.deleteFile(pendingDelete) { deleteId = null } },
                    enabled = !busy,
                    destructive = true,
                )
            },
        )
    }
}

@Composable
private fun FileCard(
    file: AgentFileMeta,
    busy: Boolean,
    onDownload: () -> Unit,
    onDelete: () -> Unit,
) {
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(HertzDimensions.CardPadding)) {
            Text(
                text = file.filename,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${file.mime} · ${formatBytes(file.sizeBytes)} · ${formatTimestamp(file.createdAtEpochMs)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = HertzDimensions.Grid),
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridMedium),
                horizontalArrangement = Arrangement.spacedBy(HertzDimensions.GridMedium),
            ) {
                GlassTextButton(
                    text = stringResource(R.string.gerin_files_download),
                    onClick = onDownload,
                    enabled = !busy,
                    modifier = Modifier.weight(1f),
                )
                GlassTextButton(
                    text = stringResource(R.string.common_delete),
                    onClick = onDelete,
                    enabled = !busy,
                    destructive = true,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun DevicesFeature(
    viewModel: GerinFeaturesViewModel,
    noticeCode: String?,
    onBack: () -> Unit,
) {
    val state by viewModel.devicesState.collectAsState()
    var pendingRevoke by remember { mutableStateOf<AgentDeviceLink?>(null) }
    FeaturePage(
        title = stringResource(R.string.gerin_devices_title),
        subtitle = stringResource(R.string.gerin_devices_subtitle),
        onBack = onBack,
        busy = state.busy,
        errorCode = state.errorCode,
        noticeCode = noticeCode,
    ) {
        if (!state.busy && state.links.isEmpty() && state.errorCode == null) {
            item(key = "empty") { FeatureEmpty(stringResource(R.string.gerin_devices_empty)) }
        }
        items(state.links, key = { it.linkId }) { link ->
            AppCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(HertzDimensions.CardPadding)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(HertzDimensions.GridMedium),
                    ) {
                        Text(
                            text = link.deviceName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (link.current) {
                            Text(
                                text = stringResource(R.string.gerin_devices_current),
                                style = MaterialTheme.typography.labelSmall,
                                color = HertzGlass.accentText(),
                            )
                        }
                    }
                    Text(
                        text = link.appVersion,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = HertzDimensions.Grid),
                    )
                    Text(
                        text = stringResource(
                            R.string.gerin_devices_last_seen,
                            formatTimestamp(link.lastSeenAtEpochMs),
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = HertzDimensions.Grid),
                    )
                    Text(
                        text = link.scopes.joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = HertzDimensions.Grid),
                    )
                    GlassTextButton(
                        text = stringResource(R.string.gerin_devices_revoke),
                        onClick = { pendingRevoke = link },
                        enabled = !state.busy,
                        destructive = true,
                        modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridMedium),
                    )
                }
            }
        }
    }
    val pending = pendingRevoke
    if (pending != null) {
        HertzAlertDialog(
            onDismissRequest = { pendingRevoke = null },
            title = { Text(stringResource(R.string.gerin_devices_revoke_title)) },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = HertzDimensions.DialogContentMaxHeight)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Text(stringResource(R.string.gerin_devices_revoke_body))
                }
            },
            dismissButton = {
                GlassTextButton(stringResource(R.string.common_cancel), onClick = { pendingRevoke = null })
            },
            confirmButton = {
                GlassPillButton(
                    text = stringResource(R.string.gerin_devices_revoke),
                    onClick = {
                        viewModel.revokeDevice(pending.linkId) { pendingRevoke = null }
                    },
                    enabled = !state.busy,
                    destructive = true,
                )
            },
        )
    }
}

@Composable
private fun VaultFeature(
    viewModel: GerinFeaturesViewModel,
    noticeCode: String?,
    onBack: () -> Unit,
) {
    val credentials by viewModel.vaultCredentials.collectAsState()
    val locked by viewModel.vaultLocked.collectAsState()
    val scopeRequired by viewModel.vaultScopeRequired.collectAsState()
    val busy by viewModel.vaultBusy.collectAsState()
    val errorCode by viewModel.vaultError.collectAsState()
    var consentOpen by remember { mutableStateOf(false) }
    var addOpen by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var totp by remember { mutableStateOf("") }
    var credentialAction by remember { mutableStateOf<CredentialAction?>(null) }
    DisposableEffect(viewModel) {
        onDispose { viewModel.lockVault() }
    }
    FeaturePage(
        title = stringResource(R.string.gerin_agent_password_manager),
        subtitle = stringResource(R.string.gerin_vault_subtitle),
        onBack = onBack,
        busy = busy,
        errorCode = errorCode,
        noticeCode = noticeCode,
    ) {
        item(key = "security-note") {
            Column {
                Text(
                    text = stringResource(R.string.gerin_vault_password_never_returned),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.gerin_vault_token_expiry),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = HertzDimensions.Grid),
                )
            }
        }
        if (scopeRequired) {
            item(key = "pairing-required") {
                Column {
                    FeatureMessage(text = stringResource(R.string.gerin_vault_pairing_required), error = false)
                    Text(
                        text = stringResource(R.string.gerin_vault_scope_missing_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = HertzDimensions.GridMedium),
                    )
                    GlassPillButton(
                        text = stringResource(R.string.gerin_vault_consent_title),
                        onClick = { consentOpen = true },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridLarge),
                    )
                }
            }
        } else if (errorCode == "VAULT_NOT_PAIRED") {
            item(key = "not-paired") { FeatureEmpty(stringResource(R.string.gerin_feature_not_paired)) }
        } else if (locked) {
            item(key = "unlock") {
                AppCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(HertzDimensions.CardPadding)) {
                        Text(
                            text = stringResource(R.string.gerin_vault_unlock_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = stringResource(R.string.gerin_vault_unlock_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = HertzDimensions.Grid, bottom = HertzDimensions.GridLarge),
                        )
                        HertzTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text(stringResource(R.string.gerin_vault_password_label)) },
                            singleLine = true,
                            enabled = !busy,
                            visualTransformation = PasswordVisualTransformation(),
                        )
                        HertzTextField(
                            value = totp,
                            onValueChange = { totp = it },
                            label = { Text(stringResource(R.string.gerin_vault_totp_label)) },
                            singleLine = true,
                            enabled = !busy,
                            modifier = Modifier.padding(top = HertzDimensions.GridMedium),
                        )
                        GlassPillButton(
                            text = stringResource(R.string.gerin_vault_unlock),
                            onClick = {
                                viewModel.unlockVault(password, totp) {
                                    password = ""
                                    totp = ""
                                }
                            },
                            enabled = !busy && password.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridLarge),
                        )
                    }
                }
            }
        } else {
            item(key = "lock") {
                GlassTextButton(
                    text = stringResource(R.string.gerin_vault_lock),
                    onClick = viewModel::lockVault,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item(key = "add") {
                GlassPillButton(
                    text = stringResource(R.string.gerin_vault_add_title),
                    onClick = { addOpen = true },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (credentials.isEmpty() && !busy) item(key = "empty") {
                FeatureEmpty(stringResource(R.string.gerin_vault_empty))
            }
            items(credentials, key = { it.id }) { credential ->
                VaultCredentialCard(
                    credential = credential,
                    busy = busy,
                    onDelete = { credentialAction = CredentialAction(credential.id, false) },
                    onRevoke = { credentialAction = CredentialAction(credential.id, true) },
                )
            }
        }
    }
    if (consentOpen) {
        HertzAlertDialog(
            onDismissRequest = { consentOpen = false },
            title = { Text(stringResource(R.string.gerin_vault_consent_title)) },
            text = { Text(stringResource(R.string.gerin_vault_consent_body)) },
            dismissButton = {
                GlassTextButton(stringResource(R.string.common_cancel), onClick = { consentOpen = false })
            },
            confirmButton = {
                GlassPillButton(
                    text = stringResource(R.string.gerin_vault_consent_confirm),
                    onClick = {
                        consentOpen = false
                        viewModel.pairVault()
                    },
                )
            },
        )
    }
    if (addOpen) {
        var origin by remember(addOpen) { mutableStateOf("") }
        var label by remember(addOpen) { mutableStateOf("") }
        var username by remember(addOpen) { mutableStateOf("") }
        var newPassword by remember(addOpen) { mutableStateOf("") }
        val originValid = isValidVaultOrigin(origin)
        HertzAlertDialog(
            onDismissRequest = { addOpen = false },
            title = { Text(stringResource(R.string.gerin_vault_add_title)) },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    HertzTextField(
                        value = origin,
                        onValueChange = { origin = it },
                        label = { Text(stringResource(R.string.gerin_vault_origin_label)) },
                        placeholder = { Text(stringResource(R.string.gerin_vault_origin_placeholder)) },
                        singleLine = true,
                        enabled = !busy,
                        isError = origin.isNotBlank() && !originValid,
                        supportingText = if (origin.isNotBlank() && !originValid) {
                            { Text(stringResource(R.string.gerin_vault_origin_invalid)) }
                        } else {
                            null
                        },
                    )
                    HertzTextField(
                        value = label,
                        onValueChange = { label = it },
                        label = { Text(stringResource(R.string.gerin_vault_label_label)) },
                        singleLine = true,
                        enabled = !busy,
                        modifier = Modifier.padding(top = HertzDimensions.GridMedium),
                    )
                    HertzTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text(stringResource(R.string.gerin_vault_username_label)) },
                        singleLine = true,
                        enabled = !busy,
                        modifier = Modifier.padding(top = HertzDimensions.GridMedium),
                    )
                    HertzTextField(
                        value = newPassword,
                        onValueChange = { newPassword = it },
                        label = { Text(stringResource(R.string.gerin_vault_new_password_label)) },
                        singleLine = true,
                        enabled = !busy,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.padding(top = HertzDimensions.GridMedium),
                    )
                }
            },
            dismissButton = {
                GlassTextButton(stringResource(R.string.common_cancel), onClick = { addOpen = false })
            },
            confirmButton = {
                GlassPillButton(
                    text = stringResource(R.string.common_save),
                    onClick = {
                        viewModel.saveVaultCredential(origin, label, username, newPassword) { success ->
                            newPassword = ""
                            if (success) addOpen = false
                        }
                    },
                    enabled = !busy && originValid && label.isNotBlank() &&
                        username.isNotBlank() && newPassword.isNotEmpty(),
                )
            },
        )
    }
    val pendingAction = credentialAction
    if (pendingAction != null) {
        HertzAlertDialog(
            onDismissRequest = { credentialAction = null },
            title = {
                Text(
                    stringResource(
                        if (pendingAction.revoke) R.string.gerin_vault_revoke_title
                        else R.string.gerin_vault_delete_title,
                    ),
                )
            },
            text = {
                Text(
                    stringResource(
                        if (pendingAction.revoke) R.string.gerin_vault_revoke_body
                        else R.string.gerin_vault_delete_body,
                    ),
                )
            },
            dismissButton = {
                GlassTextButton(stringResource(R.string.common_cancel), onClick = { credentialAction = null })
            },
            confirmButton = {
                GlassPillButton(
                    text = stringResource(
                        if (pendingAction.revoke) R.string.gerin_vault_revoke else R.string.common_delete,
                    ),
                    onClick = {
                        if (pendingAction.revoke) {
                            viewModel.revokeVaultCredential(pendingAction.id) { credentialAction = null }
                        } else {
                            viewModel.deleteVaultCredential(pendingAction.id) { credentialAction = null }
                        }
                    },
                    enabled = !busy,
                    destructive = !pendingAction.revoke,
                )
            },
        )
    }
}

private data class CredentialAction(val id: String, val revoke: Boolean)

@Composable
private fun VaultCredentialCard(
    credential: VaultCredentialMetadata,
    busy: Boolean,
    onDelete: () -> Unit,
    onRevoke: () -> Unit,
) {
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(HertzDimensions.CardPadding)) {
            Text(
                text = credential.label?.takeIf { it.isNotBlank() } ?: credential.origin,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = credential.origin,
                style = MaterialTheme.typography.bodySmall,
                color = HertzGlass.accentText(),
                modifier = Modifier.padding(top = HertzDimensions.Grid),
            )
            if (!credential.username.isNullOrBlank()) {
                Text(
                    text = credential.username,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = HertzDimensions.Grid),
                )
            }
            if (credential.always) {
                Text(
                    text = stringResource(R.string.gerin_vault_always),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(top = HertzDimensions.Grid),
                )
            }
            if (credential.automaticPaused) {
                Text(
                    text = stringResource(R.string.gerin_vault_automatic_paused),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = HertzDimensions.Grid),
                )
            }
            GlassTextButton(
                text = stringResource(R.string.gerin_vault_revoke),
                onClick = onRevoke,
                enabled = !busy && credential.always,
                modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridMedium),
            )
            GlassTextButton(
                text = stringResource(R.string.common_delete),
                onClick = onDelete,
                enabled = !busy,
                destructive = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
internal fun featureErrorText(code: String): String = stringResource(
    when (code) {
        "NOT_PAIRED", "VAULT_NOT_PAIRED" -> R.string.gerin_feature_not_paired
        "E_SCOPE_MISSING", "E_SCOPE_DENIED", "E_FORBIDDEN_SCOPE", "VAULT_REPAIR_REQUIRED" ->
            R.string.gerin_feature_scope_missing
        "E_VERSION_CONFLICT" -> R.string.gerin_memory_version_conflict
        "E_MEMORY_FULL" -> R.string.gerin_memory_limits
        "E_AGENT_PREPARING" -> R.string.gerin_memory_not_ready
        "E_TOTP_REQUIRED" -> R.string.gerin_vault_totp_required
        "E_TOTP_INVALID", "E_REAUTH_FAILED" -> R.string.gerin_vault_unlock_failed
        "E_VAULT_LOCKED" -> R.string.gerin_vault_locked
        "VAULT_INVALID_ORIGIN" -> R.string.gerin_vault_origin_invalid
        "E_FILE_TOO_LARGE" -> R.string.gerin_files_too_large
        "E_INVALID_FILE" -> R.string.gerin_files_pick_failed
        "E_UNAUTHENTICATED", "E_TOKEN_EXPIRED", "E_LINK_REVOKED" ->
            R.string.gerin_account_error_session
        "E_INVALID_REQUEST" -> R.string.gerin_account_error_invalid_request
        "E_NOT_FOUND" -> R.string.gerin_account_error_not_found
        "E_NOT_CONNECTED" -> R.string.gerin_account_error_not_connected
        "E_SUBSCRIPTION" -> R.string.gerin_account_error_subscription
        "E_GMAIL_REJECTED" -> R.string.gerin_account_error_gmail_rejected
        "E_CALENDAR_SYNC_FAILED" -> R.string.gerin_account_error_calendar_sync
        "E_PAST_ONCE" -> R.string.gerin_account_error_past_once
        "E_UNAVAILABLE" -> R.string.gerin_account_error_unavailable
        "CONTRACT_OR_NETWORK_ERROR", "VAULT_NETWORK_ERROR", "VAULT_CONTRACT_ERROR",
        "VAULT_SESSION_ERROR", "VAULT_REQUEST_FAILED" -> R.string.gerin_feature_error
        else -> R.string.gerin_feature_error
    },
)

@Composable
internal fun featureNoticeText(code: String): String = stringResource(
    when (code) {
        "SAVED" -> R.string.gerin_feature_saved
        "DELETED" -> R.string.gerin_feature_deleted
        "SPACE_CREATED" -> R.string.gerin_spaces_created
        "FILE_UPLOADED" -> R.string.gerin_files_uploaded
        "FILE_DOWNLOADED" -> R.string.gerin_files_downloaded
        "VAULT_SAVED" -> R.string.gerin_vault_saved
        "VAULT_REVOKED" -> R.string.gerin_vault_revoked
        "DEVICE_REVOKED" -> R.string.gerin_devices_revoked
        "MEMORY_CONFLICT" -> R.string.gerin_memory_version_conflict
        "ACCOUNT_CONNECTED" -> R.string.gerin_account_connected
        "ACCOUNT_DISCONNECTED" -> R.string.gerin_account_disconnected
        "ACCOUNT_SYNC_STARTED" -> R.string.gerin_account_sync_started
        "ACCOUNT_SCHEDULE_UPDATED" -> R.string.gerin_account_schedule_updated
        "BEHAVIOR_PROFILE_INCOMPLETE" -> R.string.gerin_account_behavior_incomplete
        "LINK_COPIED" -> R.string.gerin_feature_link_copied
        "COPY_FAILED" -> R.string.gerin_feature_copy_failed
        "OPEN_FAILED" -> R.string.gerin_feature_open_failed
        else -> R.string.gerin_feature_action_failed
    },
)

internal fun formatTimestamp(epochMs: Long): String {
    if (epochMs <= 0L) return "—"
    return DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale.getDefault())
        .format(Date(epochMs))
}

internal fun formatBytes(value: Long): String {
    if (value <= 0L) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    var amount = value.toDouble()
    var unit = 0
    while (amount >= 1024.0 && unit < units.lastIndex) {
        amount /= 1024.0
        unit += 1
    }
    return if (unit == 0) {
        "$value ${units[unit]}"
    } else {
        String.format(Locale.getDefault(), "%.1f %s", amount, units[unit])
    }
}
