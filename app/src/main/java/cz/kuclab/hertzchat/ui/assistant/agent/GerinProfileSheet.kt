package cz.kuclab.hertzchat.ui.assistant.agent

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.data.agent.GerinAgentState
import cz.kuclab.hertzchat.data.agent.GerinAgentStatus
import cz.kuclab.hertzchat.network.agent.account.AccountUsage
import cz.kuclab.hertzchat.ui.common.AppCard
import cz.kuclab.hertzchat.ui.common.GerinContactAvatar
import cz.kuclab.hertzchat.ui.common.GlassDivider
import cz.kuclab.hertzchat.ui.common.GerinMascotState
import cz.kuclab.hertzchat.ui.common.GlassPillButton
import cz.kuclab.hertzchat.ui.common.GlassSurface
import cz.kuclab.hertzchat.ui.common.HertzGlass
import cz.kuclab.hertzchat.ui.common.HertzLinearProgressIndicator
import cz.kuclab.hertzchat.ui.theme.GerinPalette
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzIcons
import cz.kuclab.hertzchat.ui.theme.HertzMotion
import cz.kuclab.hertzchat.ui.theme.HertzShapes
import java.text.NumberFormat
import java.util.Locale
import kotlinx.coroutines.delay

@Composable
internal fun GerinProfileContent(
    state: GerinAgentState,
    mascotState: GerinMascotState,
    viewModel: GerinFeaturesViewModel,
    onOpenFeature: (GerinFeature) -> Unit,
    onLogout: () -> Unit,
) {
    val usageState by viewModel.accountUsage.collectAsState()
    var expandedDrawer by remember { mutableStateOf<ProfileDrawer?>(null) }
    LaunchedEffect(state.hasLink, state.status) {
        if (state.hasLink && state.status == GerinAgentStatus.CONNECTED) {
            viewModel.ensureUsageLoaded()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = HertzDimensions.ScreenPadding)
            .padding(top = HertzDimensions.ScreenPadding)
            .padding(bottom = HertzDimensions.SectionSpaceLarge + HertzDimensions.ScreenPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        GerinContactAvatar(
            size = HertzDimensions.DetailsAvatarSize,
            contentDescription = null,
            state = mascotState,
        )
        Text(
            "Gerin",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = HertzDimensions.GridLarge),
        )
        if (!state.accountLabel.isNullOrBlank()) {
            Text(
                state.accountLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = HertzDimensions.Grid),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = HertzDimensions.GridXXLarge),
            horizontalArrangement = Arrangement.spacedBy(HertzDimensions.RowSpacing),
        ) {
            GerinProfileTile(
                modifier = Modifier.weight(1f),
                title = stringResource(R.string.gerin_agent_soul),
                icon = HertzIcons.Soul,
                startColor = GerinPalette.SoulTileStart,
                endColor = GerinPalette.SoulTileEnd,
                onClick = { onOpenFeature(GerinFeature.SOUL) },
            )
            GerinProfileTile(
                modifier = Modifier.weight(1f),
                title = stringResource(R.string.gerin_agent_memory),
                icon = HertzIcons.Memory,
                startColor = GerinPalette.MemoryTileStart,
                endColor = GerinPalette.MemoryTileEnd,
                onClick = { onOpenFeature(GerinFeature.MEMORY) },
            )
        }

        GerinUsageBar(
            usage = usageState.data,
            busy = usageState.busy,
            hasError = usageState.errorCode != null,
            onClick = { onOpenFeature(GerinFeature.USAGE) },
            modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridXLarge),
        )

        Row(
            modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridLarge),
            horizontalArrangement = Arrangement.spacedBy(HertzDimensions.GridLarge),
        ) {
            GlassPillButton(
                text = stringResource(R.string.gerin_profile_open_calendar),
                icon = HertzIcons.Calendar,
                onClick = { onOpenFeature(GerinFeature.AGENDA) },
                filled = false,
                modifier = Modifier.weight(1f),
            )
            GlassPillButton(
                text = stringResource(R.string.gerin_profile_open_todos),
                icon = HertzIcons.Checklist,
                onClick = { onOpenFeature(GerinFeature.TODOS) },
                filled = false,
                modifier = Modifier.weight(1f),
            )
        }

        ProfileDrawer(
            drawer = ProfileDrawer.AGENT,
            title = stringResource(R.string.gerin_profile_drawer_agent),
            icon = HertzIcons.Agent,
            entries = listOf(
                ProfileEntry(GerinFeature.BRAIN, R.string.gerin_account_brain_title),
                ProfileEntry(GerinFeature.SKILLS, R.string.gerin_account_skills_title),
                ProfileEntry(GerinFeature.DREAMS, R.string.gerin_account_dreams_title),
                ProfileEntry(GerinFeature.BEHAVIOR, R.string.gerin_account_agent_behavior_label),
            ),
            expanded = expandedDrawer == ProfileDrawer.AGENT,
            onToggle = {
                expandedDrawer = if (expandedDrawer == ProfileDrawer.AGENT) null else ProfileDrawer.AGENT
            },
            onOpenFeature = onOpenFeature,
        )
        ProfileDrawer(
            drawer = ProfileDrawer.WORKSPACE,
            title = stringResource(R.string.gerin_profile_drawer_workspace),
            icon = HertzIcons.Spaces,
            entries = listOf(
                ProfileEntry(GerinFeature.SPACES, R.string.gerin_agent_spaces),
                ProfileEntry(GerinFeature.FILES, R.string.gerin_files_title),
                ProfileEntry(GerinFeature.SCHEDULES, R.string.gerin_account_schedules_title),
            ),
            expanded = expandedDrawer == ProfileDrawer.WORKSPACE,
            onToggle = {
                expandedDrawer = if (expandedDrawer == ProfileDrawer.WORKSPACE) {
                    null
                } else {
                    ProfileDrawer.WORKSPACE
                }
            },
            onOpenFeature = onOpenFeature,
        )
        ProfileDrawer(
            drawer = ProfileDrawer.CONNECTORS,
            title = stringResource(R.string.gerin_profile_drawer_connectors),
            icon = HertzIcons.Connectors,
            entries = listOf(
                ProfileEntry(GerinFeature.CONNECTORS, R.string.gerin_profile_apps),
                ProfileEntry(GerinFeature.GMAIL, R.string.gerin_account_gmail_title),
                ProfileEntry(GerinFeature.CALENDAR, R.string.gerin_account_calendar_title),
                ProfileEntry(GerinFeature.VAULT, R.string.gerin_profile_vault),
            ),
            expanded = expandedDrawer == ProfileDrawer.CONNECTORS,
            onToggle = {
                expandedDrawer = if (expandedDrawer == ProfileDrawer.CONNECTORS) {
                    null
                } else {
                    ProfileDrawer.CONNECTORS
                }
            },
            onOpenFeature = onOpenFeature,
        )
        ProfileDrawer(
            drawer = ProfileDrawer.ACCOUNT,
            title = stringResource(R.string.gerin_profile_drawer_account),
            icon = HertzIcons.Account,
            entries = listOf(
                ProfileEntry(GerinFeature.USAGE, R.string.gerin_account_usage_title),
                ProfileEntry(GerinFeature.DEVICES, R.string.gerin_devices_title),
                ProfileEntry(GerinFeature.TIMEZONE, R.string.gerin_account_timezone_title),
            ),
            expanded = expandedDrawer == ProfileDrawer.ACCOUNT,
            onToggle = {
                expandedDrawer = if (expandedDrawer == ProfileDrawer.ACCOUNT) {
                    null
                } else {
                    ProfileDrawer.ACCOUNT
                }
            },
            onOpenFeature = onOpenFeature,
            modifier = Modifier.padding(bottom = HertzDimensions.GridMedium),
        )

        GlassPillButton(
            text = stringResource(R.string.gerin_agent_logout),
            onClick = onLogout,
            modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridXLarge),
            filled = false,
            destructive = true,
        )
    }
}

private enum class ProfileDrawer { AGENT, WORKSPACE, CONNECTORS, ACCOUNT }

private data class ProfileEntry(val feature: GerinFeature, val titleResource: Int)

@Composable
private fun ProfileDrawer(
    drawer: ProfileDrawer,
    title: String,
    icon: ImageVector,
    entries: List<ProfileEntry>,
    expanded: Boolean,
    onToggle: () -> Unit,
    onOpenFeature: (GerinFeature) -> Unit,
    modifier: Modifier = Modifier,
) {
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = HertzMotion.containerSpec(),
        label = "gerinProfileDrawer-${drawer.name}",
    )
    AppCard(modifier = modifier.fillMaxWidth().padding(top = HertzDimensions.GridMedium)) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = HertzDimensions.TouchTarget)
                    .clickable(onClick = onToggle)
                    .padding(horizontal = HertzDimensions.CardPadding),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(HertzDimensions.GridMedium),
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = HertzGlass.accentText(),
                    modifier = Modifier.size(HertzDimensions.IconSize),
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    HertzIcons.ScrollDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(HertzDimensions.IconSize).rotate(rotation),
                )
            }
            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn(HertzMotion.containerSpec()) +
                    expandVertically(HertzMotion.containerSpec()),
                exit = fadeOut(HertzMotion.overlayExitSpec()) +
                    shrinkVertically(HertzMotion.overlayExitSpec()),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    entries.forEach { entry ->
                        GlassDivider(modifier = Modifier.padding(horizontal = HertzDimensions.CardPadding))
                        GerinProfileActionRow(
                            title = stringResource(entry.titleResource),
                            onClick = { onOpenFeature(entry.feature) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GerinUsageBar(
    usage: AccountUsage?,
    busy: Boolean,
    hasError: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val resetAt = usage?.allowance?.resetAtEpochMs
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(resetAt) {
        if (resetAt == null) return@LaunchedEffect
        now = System.currentTimeMillis()
        while (now < resetAt) {
            delay(minOf(30_000L, resetAt - now))
            now = System.currentTimeMillis()
        }
    }
    val remaining = usage?.allowance?.remainingPercent
    val fraction = ((remaining ?: 0.0) / 100.0).toFloat().coerceIn(0f, 1f)
    val countdown = usageResetCountdown(resetAt, now)
    val countdownText = when {
        resetAt == null && busy -> stringResource(R.string.gerin_feature_loading)
        resetAt == null && hasError -> stringResource(R.string.gerin_feature_error)
        resetAt == null -> stringResource(R.string.gerin_profile_usage_no_reset)
        countdown == null -> stringResource(R.string.gerin_profile_usage_reset_due)
        countdown.days > 0L -> stringResource(
            R.string.gerin_profile_usage_countdown_days,
            countdown.days,
            countdown.hours,
            countdown.minutes,
        )
        countdown.hours > 0L -> stringResource(
            R.string.gerin_profile_usage_countdown_hours,
            countdown.hours,
            countdown.minutes,
        )
        else -> stringResource(R.string.gerin_profile_usage_countdown_minutes, countdown.minutes)
    }

    AppCard(modifier = modifier, onClick = onClick) {
        Column(modifier = Modifier.padding(HertzDimensions.CardPadding)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.gerin_account_usage_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = remaining?.let {
                        val formatted = NumberFormat.getPercentInstance(Locale.getDefault()).format(it / 100.0)
                        stringResource(R.string.gerin_profile_usage_remaining, formatted)
                    } ?: "—",
                    style = MaterialTheme.typography.bodyMedium,
                    color = HertzGlass.accentText(),
                )
            }
            HertzLinearProgressIndicator(
                progress = fraction,
                trackColor = HertzGlass.stroke(),
                modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridMedium),
            )
            Text(
                text = if (resetAt == null || countdown == null) countdownText else {
                    stringResource(R.string.gerin_profile_usage_reset, countdownText)
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridMedium),
            )
        }
    }
}

@Composable
private fun GerinProfileTile(
    modifier: Modifier = Modifier,
    title: String,
    icon: ImageVector,
    startColor: Long,
    endColor: Long,
    onClick: () -> Unit,
) {
    val tileColor = Color(GerinPalette.OnProfileTile)
    GlassSurface(
        modifier = modifier.heightIn(min = HertzDimensions.ProfileTileMinHeight),
        shape = HertzShapes.Card,
        fill = Color.Transparent,
        shadowElevation = HertzDimensions.NoElevation,
        onClick = onClick,
    ) {
        Box(
            Modifier.matchParentSize().background(
                Brush.linearGradient(listOf(Color(startColor), Color(endColor))),
                HertzShapes.Card,
            ),
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(HertzDimensions.CardPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = tileColor,
                modifier = Modifier
                    .padding(end = HertzDimensions.GridMedium)
                    .size(HertzDimensions.IconSize),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = tileColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    stringResource(R.string.gerin_agent_handle_with_care),
                    style = MaterialTheme.typography.labelSmall,
                    color = tileColor.copy(alpha = 0.88f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = HertzDimensions.Grid),
                )
            }
            Icon(
                HertzIcons.ChevronRight,
                contentDescription = null,
                tint = tileColor,
                modifier = Modifier
                    .padding(start = HertzDimensions.GridMedium)
                    .size(HertzDimensions.ProfileTileIconSize),
            )
        }
    }
}

@Composable
private fun GerinProfileActionRow(
    title: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = HertzDimensions.TouchTarget)
            .clickable(onClick = onClick)
            .padding(horizontal = HertzDimensions.CardPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
            Text(
                title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                HertzIcons.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(start = HertzDimensions.GridMedium)
                    .size(HertzDimensions.IconSize),
            )
    }
}
