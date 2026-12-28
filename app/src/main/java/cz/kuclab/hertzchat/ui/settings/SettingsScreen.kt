package cz.kuclab.hertzchat.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.hilt.navigation.compose.hiltViewModel
import cz.kuclab.hertzchat.BuildConfig
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.ui.common.AppCard
import cz.kuclab.hertzchat.ui.common.AppDropdownMenu
import cz.kuclab.hertzchat.ui.common.AtomSpinner
import cz.kuclab.hertzchat.ui.common.GlassAmbientBackground
import cz.kuclab.hertzchat.ui.common.GlassBar
import cz.kuclab.hertzchat.ui.common.GlassDivider
import cz.kuclab.hertzchat.ui.common.GlassMenuItem
import cz.kuclab.hertzchat.ui.common.GlassSwitch
import cz.kuclab.hertzchat.ui.common.GlassPillButton
import cz.kuclab.hertzchat.ui.common.GlassTextButton
import cz.kuclab.hertzchat.ui.common.HertzGlass
import cz.kuclab.hertzchat.ui.common.HertzAlertDialog
import cz.kuclab.hertzchat.ui.common.HertzLinearProgressIndicator
import cz.kuclab.hertzchat.ui.common.HertzListHost
import cz.kuclab.hertzchat.ui.common.HertzListRow
import cz.kuclab.hertzchat.ui.common.LanguagePickerRow
import cz.kuclab.hertzchat.ui.navigation.SpawnScreen
import cz.kuclab.hertzchat.ui.common.glassClickable
import cz.kuclab.hertzchat.ui.common.glassFocusRing
import cz.kuclab.hertzchat.ui.common.glassPressAlpha
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzIcons
import cz.kuclab.hertzchat.ui.theme.HertzMotion
import cz.kuclab.hertzchat.ui.theme.HertzShapes
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.haze

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenGerin: () -> Unit = {},
    onOpenContacts: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsState()
    val mediaBytes by viewModel.mediaBytes.collectAsState()
    val updateCheckState by viewModel.updateCheckState.collectAsState()
    val context = LocalContext.current
    var confirmClearMedia by remember { mutableStateOf(false) }

    val hazeState = remember { HazeState() }
    Scaffold { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
        Box(modifier = Modifier.fillMaxSize().haze(hazeState, HertzGlass.hazeStyle())) {
        GlassAmbientBackground()
        HertzListHost {
        LazyColumn(
            // Clip the list under the floating bar so scrolled settings text
            // cannot show through the gap beside the back button.
            modifier = Modifier
                .fillMaxSize()
                .padding(top = HertzDimensions.BarContentTop)
                .padding(horizontal = HertzDimensions.ScreenPadding),
            contentPadding = PaddingValues(
                bottom = HertzDimensions.SectionSpace,
            ),
        ) {
            item { HertzListRow { SectionTitle(Icons.Filled.Language, stringResource(R.string.settings_section_language), top = HertzDimensions.NoSpace) } }
            item {
                HertzListRow {
                SettingsCard {
                    LanguagePickerRow(
                        label = stringResource(R.string.settings_language_label),
                        currentCode = settings.languageCode,
                        onChange = viewModel::setLanguageCode,
                        showIcon = false,
                    )
                }
                }
            }

            item { HertzListRow { SectionTitle(Icons.Filled.Home, stringResource(R.string.settings_section_spawn)) } }
            item {
                HertzListRow {
                SettingsCard {
                    SpawnScreenRow(current = settings.spawnScreen, onChange = viewModel::setSpawnScreen)
                }
                }
            }

            item { HertzListRow { SectionTitle(Icons.Filled.Notifications, stringResource(R.string.settings_section_notifications)) } }
            item {
                HertzListRow {
                SettingsCard {
                    SettingsSwitchRow(
                        icon = null,
                        title = stringResource(R.string.settings_notifications_title),
                        subtitle = stringResource(R.string.settings_notifications_subtitle),
                        checked = settings.notificationsEnabled,
                        onCheckedChange = viewModel::setNotificationsEnabled,
                    )
                    GlassDivider()
                    SettingsSwitchRow(
                        icon = null,
                        title = stringResource(R.string.settings_push_title),
                        subtitle = stringResource(R.string.settings_push_subtitle),
                        checked = settings.pushWakeEnabled,
                        onCheckedChange = viewModel::setPushWakeEnabled,
                    )
                }
                }
            }

            item { HertzListRow { SectionTitle(Icons.Filled.Lock, stringResource(R.string.settings_section_privacy)) } }
            item {
                HertzListRow {
                SettingsCard {
                    SettingsTapRow(
                        icon = null,
                        title = stringResource(R.string.settings_section_blocked),
                        subtitle = null,
                        onClick = onOpenContacts,
                    )
                }
                }
            }

            item { HertzListRow { SectionTitle(Icons.Filled.SmartToy, stringResource(R.string.settings_section_assistant)) } }
            item {
                HertzListRow {
                SettingsCard {
                    SettingsTapRow(
                        icon = null,
                        title = stringResource(R.string.settings_assistant_open),
                        subtitle = stringResource(R.string.settings_assistant_about),
                        onClick = onOpenGerin,
                    )
                }
                }
            }

            item { HertzListRow { SectionTitle(Icons.Filled.Storage, stringResource(R.string.settings_section_media)) } }
            item {
                HertzListRow {
                SettingsCard {
                    MediaQualityRow(current = settings.mediaQuality, onChange = viewModel::setMediaQuality)
                    GlassDivider(modifier = Modifier.padding(vertical = HertzDimensions.GridMedium))
                    StorageRow(bytes = mediaBytes, onClear = { confirmClearMedia = true })
                }
                }
            }

            item { HertzListRow { SectionTitle(Icons.Filled.SystemUpdate, stringResource(R.string.settings_section_updates)) } }
            item {
                HertzListRow {
                SettingsCard {
                    UpdateCheckRow(
                        currentVersion = viewModel.currentVersion,
                        state = updateCheckState,
                        onCheck = viewModel::checkForUpdates,
                        onOpenRelease = { url ->
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        },
                        onDownload = viewModel::downloadAndInstall,
                        onOpenInstallSettings = viewModel::openInstallSettings,
                    )
                }
                }
            }

            item { HertzListRow { SectionTitle(Icons.Filled.Info, stringResource(R.string.settings_section_about)) } }
            item {
                HertzListRow {
                SettingsCard {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(HertzDimensions.GridMedium),
                    ) {
                        Text(
                            "Gerin Chat ${BuildConfig.VERSION_NAME}",
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            stringResource(R.string.settings_about_description),
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            "github.com/Jerry256254/GerinChat",
                            style = MaterialTheme.typography.labelSmall,
                            color = HertzGlass.accentText(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                }
            }
        }
        }
        }
        GlassBar(
            title = stringResource(R.string.settings_title),
            hazeState = hazeState,
            onBack = onBack,
            modifier = Modifier.align(Alignment.TopCenter),
        )
        }
    }
    if (confirmClearMedia) {
        HertzAlertDialog(
            onDismissRequest = { confirmClearMedia = false },
            title = { Text(stringResource(R.string.settings_media_clear)) },
            text = { Text(stringResource(R.string.settings_media_clear_confirm)) },
            dismissButton = {
                GlassTextButton(
                    text = stringResource(R.string.common_cancel),
                    onClick = { confirmClearMedia = false },
                )
            },
            confirmButton = {
                GlassPillButton(
                    text = stringResource(R.string.settings_media_clear),
                    onClick = {
                        confirmClearMedia = false
                        viewModel.clearMediaCache()
                    },
                    destructive = true,
                )
            },
        )
    }
}

@Composable
private fun SettingsTapRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector?,
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val press = glassPressAlpha(interactionSource)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(HertzShapes.Small)
            .glassClickable(interactionSource, onClick)
            .background(HertzGlass.contentOnGlass().copy(alpha = 0.08f * press), HertzShapes.Small)
            .glassFocusRing(HertzShapes.Small, interactionSource)
            .padding(vertical = HertzDimensions.GridLarge),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            icon?.let {
                Icon(it, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = HertzDimensions.GridLarge))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title)
                subtitle?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        Icon(
            HertzIcons.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SettingsCard(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .padding(horizontal = HertzDimensions.GridXLarge, vertical = HertzDimensions.GridLarge)
                .animateContentSize(HertzMotion.containerSpec()),
            content = content,
        )
    }
}

@Composable
private fun SectionTitle(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    top: Dp = HertzDimensions.SectionSpace,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(top = top, bottom = HertzDimensions.GridMedium),
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(HertzDimensions.IconSizeSmall))
        Text(
            text,
            style = MaterialTheme.typography.titleSmall,
            color = HertzGlass.accentText(),
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = HertzDimensions.GridMedium),
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector?,
    title: String,
    subtitle: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = HertzDimensions.GridLarge),
        horizontalArrangement = Arrangement.spacedBy(HertzDimensions.GridMedium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            icon?.let {
                Icon(it, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = HertzDimensions.GridLarge))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title)
                subtitle?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        GlassSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            contentDescription = title,
        )
    }
}

@Composable
private fun SpawnScreenRow(current: String, onChange: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val options = listOf(
        SpawnScreen.GERIN to stringResource(R.string.settings_spawn_gerin),
        SpawnScreen.CHAT_LIST to stringResource(R.string.settings_spawn_chat_list),
        SpawnScreen.CONTACTS to stringResource(R.string.settings_spawn_contacts),
        SpawnScreen.PROFILE to stringResource(R.string.settings_spawn_profile),
    )
    val currentLabel = options.firstOrNull { it.first == current }?.second
        ?: stringResource(R.string.settings_spawn_gerin)

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(HertzDimensions.GridLarge),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(stringResource(R.string.settings_spawn_label), style = MaterialTheme.typography.bodyMedium)
            Text(
                stringResource(R.string.settings_spawn_subtitle),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box(contentAlignment = Alignment.CenterEnd) {
            GlassTextButton(
                text = currentLabel,
                onClick = { expanded = true },
                modifier = Modifier.wrapContentWidth(),
            )
            AppDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { (value, label) ->
                    GlassMenuItem(text = label, onClick = { onChange(value); expanded = false })
                }
            }
        }
    }
}

@Composable
private fun MediaQualityRow(current: String, onChange: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val options = listOf(
        "ORIGINAL" to stringResource(R.string.settings_media_quality_original),
        "HIGH" to stringResource(R.string.settings_media_quality_high),
        "BALANCED" to stringResource(R.string.settings_media_quality_balanced),
    )
    val currentLabel = options.firstOrNull { it.first == current }?.second ?: current

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(HertzDimensions.GridLarge),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.settings_media_quality_label),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        Box(contentAlignment = Alignment.CenterEnd) {
            GlassTextButton(
                text = currentLabel,
                onClick = { expanded = true },
                modifier = Modifier.wrapContentWidth(),
            )
            AppDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { (value, label) ->
                    GlassMenuItem(text = label, onClick = { onChange(value); expanded = false })
                }
            }
        }
    }
}

@Composable
private fun UpdateCheckRow(
    currentVersion: String,
    state: UpdateCheckState,
    onCheck: () -> Unit,
    onOpenRelease: (String) -> Unit,
    onDownload: (apkUrl: String, version: String) -> Unit,
    onOpenInstallSettings: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(HertzDimensions.GridLarge),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(stringResource(R.string.settings_installed_version))
            Text(
                currentVersion,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (state is UpdateCheckState.Checking) {
            AtomSpinner(color = MaterialTheme.colorScheme.primary, size = HertzDimensions.IconSize)
        } else {
            GlassPillButton(
                text = stringResource(R.string.settings_check_update),
                onClick = onCheck,
                filled = false,
            )
        }
    }
    when (state) {
        is UpdateCheckState.UpToDate -> Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = HertzDimensions.GridMedium),
            horizontalArrangement = Arrangement.spacedBy(HertzDimensions.GridLarge),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                HertzIcons.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(HertzDimensions.IconSize),
            )
            Text(
                stringResource(R.string.settings_up_to_date),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.weight(1f),
            )
        }
        is UpdateCheckState.Available -> Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = HertzDimensions.GridMedium),
                horizontalArrangement = Arrangement.spacedBy(HertzDimensions.GridLarge),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Filled.NewReleases,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(HertzDimensions.IconSize),
                )
                Text(
                    stringResource(R.string.settings_update_available, state.version),
                    style = MaterialTheme.typography.bodyMedium,
                    color = HertzGlass.accentText(),
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = HertzDimensions.GridMedium),
                horizontalArrangement = Arrangement.spacedBy(HertzDimensions.ControlGap),
            ) {
                val apkUrl = state.apkUrl
                if (apkUrl != null) {
                    GlassTextButton(
                        text = stringResource(R.string.settings_open_release),
                        onClick = { onOpenRelease(state.url) },
                        modifier = Modifier.weight(1f),
                    )
                    GlassPillButton(
                        text = stringResource(R.string.settings_download_install),
                        onClick = { onDownload(apkUrl, state.version) },
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    GlassPillButton(
                        text = stringResource(R.string.settings_open_release),
                        onClick = { onOpenRelease(state.url) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        is UpdateCheckState.Downloading -> Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = HertzDimensions.GridMedium),
        ) {
            if (state.progress < 0f) {
                // Size unknown yet - an indeterminate mark, not a bar stuck at 0 %.
                AtomSpinner(color = MaterialTheme.colorScheme.primary, size = HertzDimensions.IconSize)
            } else {
                HertzLinearProgressIndicator(progress = state.progress, modifier = Modifier.fillMaxWidth())
            }
            Text(
                stringResource(R.string.settings_downloading, (state.progress.coerceAtLeast(0f) * 100).toInt()),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = HertzDimensions.Grid),
            )
        }
        is UpdateCheckState.InstallBlocked -> Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = HertzDimensions.GridMedium),
        ) {
            Text(
                stringResource(R.string.settings_install_blocked),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = HertzDimensions.GridMedium),
                horizontalArrangement = Arrangement.spacedBy(HertzDimensions.ControlGap),
            ) {
                GlassPillButton(
                    text = stringResource(R.string.settings_download_install),
                    onClick = { onDownload(state.apkUrl, state.version) },
                    filled = false,
                    modifier = Modifier.weight(1f),
                )
                GlassPillButton(
                    text = stringResource(R.string.settings_open_install_settings),
                    onClick = onOpenInstallSettings,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        is UpdateCheckState.Error -> Text(
            state.message,
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = HertzDimensions.GridMedium),
        )
        UpdateCheckState.Idle, UpdateCheckState.Checking -> Unit
    }
}

@Composable
private fun StorageRow(bytes: Long, onClear: () -> Unit) {
    val mb = bytes / (1024.0 * 1024.0)
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.settings_media_storage_label, mb),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        GlassPillButton(
            text = stringResource(R.string.settings_media_clear),
            onClick = onClear,
            enabled = bytes > 0L,
            filled = false,
            icon = HertzIcons.Delete,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = HertzDimensions.GridMedium),
        )
    }
}
