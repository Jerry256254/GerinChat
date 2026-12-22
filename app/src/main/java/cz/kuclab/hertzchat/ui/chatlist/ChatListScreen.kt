package cz.kuclab.hertzchat.ui.chatlist

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.data.repository.IncomingFriendRequest
import cz.kuclab.hertzchat.network.p2p.I2pState
import cz.kuclab.hertzchat.ui.common.GerinContactAvatar
import cz.kuclab.hertzchat.ui.common.GlassAmbientBackground
import cz.kuclab.hertzchat.ui.common.GlassAvatar
import cz.kuclab.hertzchat.ui.common.GlassBar
import cz.kuclab.hertzchat.ui.common.GlassCircleButton
import cz.kuclab.hertzchat.ui.common.GlassDivider
import cz.kuclab.hertzchat.ui.common.GlassMenu
import cz.kuclab.hertzchat.ui.common.GlassMenuHorizontal
import cz.kuclab.hertzchat.ui.common.GlassMenuItem
import cz.kuclab.hertzchat.ui.common.GlassMenuPlacement
import cz.kuclab.hertzchat.ui.common.GlassMenuVertical
import cz.kuclab.hertzchat.ui.common.GlassPillButton
import cz.kuclab.hertzchat.ui.common.GlassSurface
import cz.kuclab.hertzchat.ui.common.GlassSwitch
import cz.kuclab.hertzchat.ui.common.GlassTextButton
import cz.kuclab.hertzchat.ui.common.HertzGlass
import cz.kuclab.hertzchat.ui.common.HertzLinearProgressIndicator
import cz.kuclab.hertzchat.ui.common.AppCard
import cz.kuclab.hertzchat.ui.common.blockedHatch
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzIcons
import cz.kuclab.hertzchat.ui.theme.HertzMotion
import cz.kuclab.hertzchat.ui.theme.HertzShapes
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.haze

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatListScreen(
    onOpenChat: (String) -> Unit,
    onOpenGroup: (String) -> Unit,
    onOpenContacts: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAssistant: () -> Unit,
    viewModel: ChatListViewModel = hiltViewModel(),
) {
    val items by viewModel.items.collectAsState()
    val i2pState by viewModel.i2pState.collectAsState()
    val bootstrapPercent by viewModel.bootstrapPercent.collectAsState()
    val bootstrapLabel by viewModel.bootstrapLabel.collectAsState()
    val i2pError by viewModel.i2pError.collectAsState()
    val requests by viewModel.incomingRequests.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val myAvatarPath by viewModel.myAvatarPath.collectAsState()
    val hazeState = remember { HazeState() }
    val pinnedCount = remember(items) { items.count { it.pinned && !it.isBlocked } }
    val density = LocalDensity.current
    var connectionBannerHeightPx by remember { mutableIntStateOf(0) }
    var actionsHeightPx by remember { mutableIntStateOf(0) }
    val actionsSpace = if (actionsHeightPx == 0) {
        HertzDimensions.HomeListBottomSpace
    } else {
        with(density) { actionsHeightPx.toDp() } + HertzDimensions.SectionSpace
    }
    val connectionBannerVisible = i2pState != I2pState.CONNECTED
    val connectionBannerSpace = if (connectionBannerVisible) {
        with(density) { connectionBannerHeightPx.toDp() } + HertzDimensions.GridMedium
    } else {
        HertzDimensions.NoSpace
    }

    Scaffold(
        floatingActionButton = {
            // Gerin is the supplied mascot with his name underneath, not another
            // pill. The whole avatar/name area opens the same native chat; the
            // new-chat action keeps its bounded width and single-line label.
            Column(
                modifier = Modifier.width(IntrinsicSize.Max).onSizeChanged { actionsHeightPx = it.height },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(HertzDimensions.RowSpacing),
            ) {
                GlassSurface(
                    shape = HertzShapes.Control,
                    fill = Color.Transparent,
                    showEdge = false,
                    shadowElevation = HertzDimensions.NoElevation,
                    onClick = onOpenAssistant,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = HertzDimensions.Grid),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        GerinContactAvatar(
                            size = HertzDimensions.HomeGerinAvatarSize,
                            contentDescription = stringResource(R.string.settings_section_assistant),
                        )
                        Text(
                            stringResource(R.string.settings_section_assistant),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = HertzGlass.contentOnGlass(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = HertzDimensions.Grid),
                        )
                    }
                }
                GlassSurface(
                    shape = HertzShapes.Pill,
                    fill = MaterialTheme.colorScheme.primary,
                    onClick = onOpenContacts,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = HertzDimensions.TouchTarget)
                            .padding(horizontal = HertzDimensions.GridXLarge),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(HertzDimensions.ControlGap, Alignment.CenterHorizontally),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(HertzDimensions.IconSize))
                        Text(
                            stringResource(R.string.chat_list_new_chat),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                }
            }
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            // Flat backdrop plus the list; the floating bar above blurs this
            // content behind itself, so rows scroll underneath the frost.
            Box(modifier = Modifier.fillMaxSize().haze(hazeState, HertzGlass.hazeStyle())) {
            GlassAmbientBackground()
            // Only a truly empty flow replaces the list. When Gerin is the sole
            // row it stays visible and the empty guidance is composed below it.
            if (items.isEmpty() && i2pState == I2pState.CONNECTED) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = HertzDimensions.BarContentTop)
                        .padding(horizontal = HertzDimensions.ScreenPadding * 2),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                Box(
                    modifier = Modifier
                        .size(HertzDimensions.EmptyStateIconContainer)
                        .clip(HertzShapes.Pill)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.ChatBubbleOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(HertzDimensions.IconSizeLarge),
                    )
                }
                Text(
                    stringResource(R.string.chatlist_empty_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = HertzDimensions.GridXLarge),
                )
                Text(
                    stringResource(R.string.chatlist_empty_body),
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = HertzDimensions.GridMedium),
                )
            }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = HertzDimensions.ScreenPadding,
                        end = HertzDimensions.ScreenPadding,
                        top = HertzDimensions.BarContentTop + connectionBannerSpace,
                        bottom = actionsSpace,
                    ),
                    verticalArrangement = Arrangement.spacedBy(HertzDimensions.ItemSpacing),
                ) {
                items(items, key = { chatListRowKey(it) }) { item ->
                    ChatListRow(
                        item = item,
                        pinnedCount = pinnedCount,
                        onClick = {
                            when (item.kind) {
                                ChatListItemKind.CONTACT -> onOpenChat(item.contactId)
                                ChatListItemKind.GROUP -> onOpenGroup(item.contactId)
                                // The permanent Gerin row opens the native agent
                                // channel, just like the floating Gerin button.
                                ChatListItemKind.GERIN -> onOpenAssistant()
                            }
                        },
                        onTogglePin = { viewModel.togglePin(item) },
                        onMovePinned = { up -> viewModel.movePinned(item, up) },
                        onBlock = { viewModel.block(item.contactId) },
                        onUnblock = { viewModel.unblock(item.contactId) },
                    )
                }
                if (!hasRealChatThreads(items)) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    horizontal = HertzDimensions.ScreenPadding,
                                    vertical = HertzDimensions.GridXLarge,
                                ),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            if (i2pState == I2pState.CONNECTED) {
                                Text(
                                    stringResource(R.string.chatlist_empty_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.Center,
                                )
                                Text(
                                    stringResource(R.string.chatlist_empty_body),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(top = HertzDimensions.GridMedium),
                                )
                            } else {
                                Text(
                                    stringResource(R.string.chatlist_empty_offline_hint),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }
            }
            }
            }
            // Status chrome must be a sibling of the Haze source. Keeping it
            // inside the source makes Haze blur the banner's own text.
            AnimatedVisibility(
                visible = connectionBannerVisible,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = HertzDimensions.BarContentTop)
                    .padding(horizontal = HertzDimensions.ScreenPadding),
                enter = fadeIn(animationSpec = HertzMotion.overlayEnterSpec()),
                exit = fadeOut(animationSpec = HertzMotion.overlayExitSpec()),
            ) {
                Box(modifier = Modifier.onSizeChanged { connectionBannerHeightPx = it.height }) {
                    I2pConnectBanner(
                        state = i2pState,
                        percent = bootstrapPercent,
                        label = bootstrapLabel,
                        error = i2pError,
                        onRetry = viewModel::retryI2p,
                        hazeState = hazeState,
                    )
                }
            }
            FloatingHomeBar(
                myAvatarPath = myAvatarPath,
                requests = requests,
                discoverable = settings.discoverable,
                autoAcceptFriendRequests = settings.autoAcceptFriendRequests,
                friendRequestsEnabled = settings.friendRequestsEnabled,
                onDiscoverableChange = viewModel::setDiscoverable,
                onAutoAcceptFriendRequestsChange = viewModel::setAutoAcceptFriendRequests,
                onFriendRequestsEnabledChange = viewModel::setFriendRequestsEnabled,
                onRespondRequest = viewModel::respond,
                onOpenProfile = onOpenProfile,
                onOpenSettings = onOpenSettings,
                modifier = Modifier.align(Alignment.TopCenter),
                hazeState = hazeState,
            )
        }
    }
}

@Composable
private fun FloatingHomeBar(
    myAvatarPath: String?,
    requests: List<IncomingFriendRequest>,
    discoverable: Boolean,
    autoAcceptFriendRequests: Boolean,
    friendRequestsEnabled: Boolean,
    onDiscoverableChange: (Boolean) -> Unit,
    onAutoAcceptFriendRequestsChange: (Boolean) -> Unit,
    onFriendRequestsEnabledChange: (Boolean) -> Unit,
    onRespondRequest: (IncomingFriendRequest, Boolean) -> Unit,
    onOpenProfile: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState,
) {
    var requestsMenuOpen by remember { mutableStateOf(false) }
    val configuration = LocalConfiguration.current
    val menuWidth = minOf(
        HertzDimensions.MenuMaxWidth.value,
        configuration.screenWidthDp - 2 * HertzDimensions.ScreenPadding.value,
    ).dp
    GlassBar(
        title = stringResource(R.string.app_name),
        hazeState = hazeState,
        modifier = modifier,
        onTitleClick = { requestsMenuOpen = !requestsMenuOpen },
        titleMenu = {
            GlassMenu(
                expanded = requestsMenuOpen,
                onDismissRequest = { requestsMenuOpen = false },
                modifier = Modifier.width(menuWidth),
                placement = GlassMenuPlacement(
                    horizontal = GlassMenuHorizontal.Center,
                    vertical = GlassMenuVertical.Below,
                ),
            ) {
                FriendRequestsMenuContent(
                    requests = requests,
                    discoverable = discoverable,
                    autoAcceptFriendRequests = autoAcceptFriendRequests,
                    friendRequestsEnabled = friendRequestsEnabled,
                    onDiscoverableChange = onDiscoverableChange,
                    onAutoAcceptFriendRequestsChange = onAutoAcceptFriendRequestsChange,
                    onFriendRequestsEnabledChange = onFriendRequestsEnabledChange,
                    onRespondRequest = onRespondRequest,
                )
            }
        },
        titleBadge = {
            if (requests.isNotEmpty()) {
                val pendingDescription = stringResource(R.string.friend_requests_title)
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = HertzDimensions.GridMedium, end = HertzDimensions.GridMedium)
                        .size(HertzDimensions.GridLarge)
                        .clip(HertzShapes.Pill)
                        .background(MaterialTheme.colorScheme.primary)
                        .semantics { contentDescription = pendingDescription },
                )
            }
        },
        leading = {
            GlassAvatar(
                nickname = "?",
                avatarPath = myAvatarPath,
                size = HertzDimensions.TouchTarget,
                onClick = onOpenProfile,
                contentDescription = stringResource(R.string.profile_title),
            )
        },
        actions = {
            GlassCircleButton(
                icon = HertzIcons.Settings,
                contentDescription = stringResource(R.string.settings_title),
                onClick = onOpenSettings,
                hazeState = hazeState,
            )
        },
    )
}

@Composable
private fun FriendRequestsMenuContent(
    requests: List<IncomingFriendRequest>,
    discoverable: Boolean,
    autoAcceptFriendRequests: Boolean,
    friendRequestsEnabled: Boolean,
    onDiscoverableChange: (Boolean) -> Unit,
    onAutoAcceptFriendRequestsChange: (Boolean) -> Unit,
    onFriendRequestsEnabledChange: (Boolean) -> Unit,
    onRespondRequest: (IncomingFriendRequest, Boolean) -> Unit,
) {
    Text(
        stringResource(R.string.friend_requests_title),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = HertzGlass.accentText(),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = HertzDimensions.MenuHorizontalPadding, vertical = HertzDimensions.GridLarge),
    )
    FriendRequestSwitchRow(
        title = stringResource(R.string.settings_discoverable_title),
        subtitle = stringResource(R.string.home_menu_discoverable_subtitle),
        checked = discoverable,
        onCheckedChange = onDiscoverableChange,
    )
    FriendRequestSwitchRow(
        title = stringResource(R.string.friend_requests_allow_title),
        subtitle = stringResource(R.string.friend_requests_allow_subtitle),
        checked = friendRequestsEnabled,
        onCheckedChange = onFriendRequestsEnabledChange,
    )
    FriendRequestSwitchRow(
        title = stringResource(R.string.settings_auto_accept_title),
        subtitle = stringResource(R.string.settings_auto_accept_subtitle),
        checked = autoAcceptFriendRequests,
        onCheckedChange = onAutoAcceptFriendRequestsChange,
        enabled = friendRequestsEnabled,
    )
    GlassDivider()
    if (requests.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = HertzDimensions.TouchTarget)
                .padding(horizontal = HertzDimensions.MenuHorizontalPadding),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                stringResource(R.string.friend_requests_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = HertzGlass.contentOnGlass().copy(alpha = 0.68f),
                textAlign = TextAlign.Center,
            )
        }
    } else {
        requests.forEachIndexed { index, request ->
            FriendRequestMenuRow(
                request = request,
                onRespond = onRespondRequest,
            )
            if (index != requests.lastIndex) {
                GlassDivider(modifier = Modifier.padding(vertical = HertzDimensions.Grid))
            }
        }
    }
}

@Composable
private fun FriendRequestSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = HertzDimensions.TouchTarget)
            .padding(
                horizontal = HertzDimensions.MenuHorizontalPadding,
                vertical = HertzDimensions.GridMedium,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = HertzDimensions.GridMedium)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = HertzGlass.contentOnGlass().copy(alpha = if (enabled) 1f else 0.48f),
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = HertzGlass.contentOnGlass().copy(alpha = if (enabled) 0.68f else 0.38f),
                modifier = Modifier.padding(top = HertzDimensions.Grid),
            )
        }
        GlassSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            contentDescription = title,
            enabled = enabled,
        )
    }
}

@Composable
private fun FriendRequestMenuRow(
    request: IncomingFriendRequest,
    onRespond: (IncomingFriendRequest, Boolean) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = HertzDimensions.GridLarge, vertical = HertzDimensions.GridMedium),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GlassAvatar(
                nickname = request.nickname,
                avatarPath = null,
                size = HertzDimensions.AvatarSizeSmall,
            )
            Column(modifier = Modifier.weight(1f).padding(start = HertzDimensions.GridMedium)) {
                Text(
                    request.nickname,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = HertzGlass.contentOnGlass(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    stringResource(R.string.friend_request_subtitle),
                    style = MaterialTheme.typography.labelSmall,
                    color = HertzGlass.contentOnGlass().copy(alpha = 0.68f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(
            modifier = Modifier.padding(top = HertzDimensions.GridMedium),
            horizontalArrangement = Arrangement.spacedBy(HertzDimensions.ControlGap),
        ) {
            GlassTextButton(
                text = stringResource(R.string.friend_decline),
                onClick = { onRespond(request, false) },
                modifier = Modifier.weight(1f),
            )
            GlassPillButton(
                text = stringResource(R.string.friend_accept),
                onClick = { onRespond(request, true) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/**
 * The connection status lives on the main screen now, not buried in Contacts:
 * while I2P is still bootstrapping this banner shows the live progress, and the
 * moment the router connects it fades away on its own.
 */
@Composable
private fun I2pConnectBanner(
    state: I2pState?,
    percent: Int,
    label: String?,
    error: String?,
    onRetry: () -> Unit,
    hazeState: HazeState,
) {
    GlassSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = HertzShapes.Card,
        fill = HertzGlass.fillRaised(),
        hazeState = hazeState,
        shadowElevation = HertzDimensions.NoElevation,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(HertzDimensions.GridLarge),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (error != null) {
                Icon(
                    Icons.Filled.Wifi,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(HertzDimensions.IconSizeMedium),
                )
            }
            Column(modifier = Modifier.weight(1f).padding(start = if (error != null) HertzDimensions.GridLarge else HertzDimensions.NoSpace)) {
                Text(
                    when {
                        error != null -> stringResource(R.string.i2p_error_title)
                        state == I2pState.STOPPED -> stringResource(R.string.i2p_stopped_title)
                        else -> stringResource(R.string.i2p_connecting_title, percent)
                    },
                    fontWeight = FontWeight.SemiBold,
                    color = HertzGlass.contentOnGlass(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    error ?: label ?: stringResource(R.string.i2p_connecting_subtitle),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (error != null) MaterialTheme.colorScheme.error else HertzGlass.contentOnGlass().copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (error != null) {
                GlassTextButton(text = stringResource(R.string.common_retry), onClick = onRetry)
            }
        }
        if (error == null) {
            HertzLinearProgressIndicator(
                progress = (percent.coerceIn(0, 100)) / 100f,
                modifier = Modifier
                    .padding(horizontal = HertzDimensions.GridLarge)
                    .padding(bottom = HertzDimensions.GridMedium),
            )
        }
    }
}

@Composable
private fun ChatListRow(
    item: ChatListItem,
    pinnedCount: Int,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
    onMovePinned: (up: Boolean) -> Unit,
    onBlock: () -> Unit,
    onUnblock: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val isGroup = item.kind == ChatListItemKind.GROUP
    val isGerin = item.kind == ChatListItemKind.GERIN

    AppCard(
        modifier = Modifier
            .fillMaxWidth()
            .blockedHatch(HertzShapes.Card, item.isBlocked),
        containerColor = if (item.pinned) HertzGlass.fillPinned() else HertzGlass.fill(),
        onClick = if (item.isBlocked) null else onClick,
        onLongClick = { menuOpen = true },
    ) {
        // Anchor to the visible card, not the padded Row inside it. Popup's
        // parent bounds otherwise lose CardPadding on every horizontal edge.
        GlassMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            if (item.isBlocked) {
                GlassMenuItem(
                    text = stringResource(R.string.common_unblock),
                    onClick = { menuOpen = false; onUnblock() },
                )
            } else {
                GlassMenuItem(
                    text = stringResource(if (item.pinned) R.string.chatlist_unpin else R.string.chatlist_pin),
                    onClick = { menuOpen = false; onTogglePin() },
                )
                if (item.pinned && pinnedCount > 1) {
                    GlassMenuItem(
                        text = stringResource(R.string.chatlist_move_up),
                        onClick = { menuOpen = false; onMovePinned(true) },
                    )
                    GlassMenuItem(
                        text = stringResource(R.string.chatlist_move_down),
                        onClick = { menuOpen = false; onMovePinned(false) },
                    )
                }
                // The permanent Gerin contact can never be blocked - the ViewModel
                // guards block() against its id as well, this only hides the action.
                if (!item.isSelf && !isGerin) {
                    GlassMenuItem(
                        text = stringResource(R.string.common_block),
                        destructive = true,
                        onClick = { menuOpen = false; onBlock() },
                    )
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = HertzDimensions.CardPadding, vertical = HertzDimensions.GridLarge),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isGroup) {
                // Groups keep their icon placeholder - GlassAvatar only knows
                // initials and photos, and the icon is part of the row's content.
                // A plain tinted disc, not a GlassSurface: the row card already
                // draws the glass edge, so no second persistent border nests
                // inside the card.
                Box(
                    modifier = Modifier
                        .size(HertzDimensions.AvatarSizeLarge)
                        .clip(HertzShapes.Pill)
                        .background(HertzGlass.fillRaised()),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.Groups,
                        contentDescription = null,
                        tint = HertzGlass.contentOnGlass(),
                    )
                }
            } else if (isGerin) {
                // The permanent assistant contact wears the mascot drawable
                // instead of initials - it has no photo to transfer.
                GerinContactAvatar(
                    size = HertzDimensions.AvatarSizeLarge,
                    contentDescription = item.nickname,
                )
            } else {
                GlassAvatar(
                    nickname = item.nickname,
                    avatarPath = item.avatarPath,
                    size = HertzDimensions.AvatarSizeLarge,
                    modifier = Modifier.alpha(if (item.isBlocked) 0.45f else 1f),
                )
            }
            Spacer(modifier = Modifier.width(HertzDimensions.GridLarge))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        item.nickname,
                        fontWeight = if (item.isBlocked) FontWeight.Normal else FontWeight.Bold,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (item.isBlocked) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface,
                        textDecoration = if (item.isBlocked) TextDecoration.LineThrough else TextDecoration.None,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (item.isSelf) {
                        Text(
                            stringResource(R.string.chatlist_self_suffix),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            modifier = Modifier.padding(start = HertzDimensions.GridMedium),
                        )
                    }
                }
                Text(
                    text = if (item.isBlocked) {
                        stringResource(R.string.chatlist_blocked)
                    } else {
                        item.lastMessagePreview ?: stringResource(R.string.chatlist_no_messages)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (item.isBlocked) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = HertzDimensions.Grid),
                )
            }
            if (item.isBlocked) {
                GlassTextButton(
                    text = stringResource(R.string.common_unblock),
                    onClick = onUnblock,
                    modifier = Modifier.padding(start = HertzDimensions.GridMedium),
                )
            } else {
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(HertzDimensions.GridMedium),
                ) {
                    if (item.pinned) {
                        Icon(
                            Icons.Filled.PushPin,
                            contentDescription = stringResource(R.string.chatlist_pinned_desc),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(HertzDimensions.GridXLarge),
                        )
                    }
                    if (item.unreadCount > 0) {
                        Box(
                            modifier = Modifier
                                .size(HertzDimensions.SectionSpace)
                                .clip(HertzShapes.Pill)
                                .background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                if (item.unreadCount > 99) "99+" else item.unreadCount.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        }
                    }
                }
            }
        }
    }
}
