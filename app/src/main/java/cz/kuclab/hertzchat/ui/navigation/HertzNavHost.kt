package cz.kuclab.hertzchat.ui.navigation

import android.net.Uri
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import cz.kuclab.hertzchat.ui.theme.HertzMotion
import androidx.navigation.NavController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.hilt.navigation.compose.hiltViewModel
import cz.kuclab.hertzchat.ui.chat.ChatScreen
import cz.kuclab.hertzchat.ui.chatlist.ChatListScreen
import cz.kuclab.hertzchat.ui.contacts.ContactsScreen
import cz.kuclab.hertzchat.ui.file.FileViewerScreen
import cz.kuclab.hertzchat.ui.groupchat.GroupChatScreen
import cz.kuclab.hertzchat.ui.assistant.agent.GerinAgentScreen
import cz.kuclab.hertzchat.ui.migration.QrExportScreen
import cz.kuclab.hertzchat.ui.migration.QrImportScreen
import cz.kuclab.hertzchat.ui.onboarding.OnboardingScreen
import cz.kuclab.hertzchat.ui.profile.ProfileScreen
import cz.kuclab.hertzchat.ui.settings.SettingsViewModel
import cz.kuclab.hertzchat.ui.update.UpdateAvailableDialog
import cz.kuclab.hertzchat.ui.settings.SettingsScreen

@Composable
fun HertzNavHost(
    viewModel: RootViewModel = hiltViewModel(),
    notificationTarget: NotificationTarget? = null,
    onNotificationTargetHandled: () -> Unit = {},
    gerinOAuthCallback: Uri? = null,
    onGerinOAuthCallbackHandled: () -> Unit = {},
    openGerinAgent: Boolean = false,
    onOpenGerinAgentHandled: () -> Unit = {},
) {
    val startDestination by viewModel.startDestination.collectAsState()
    val destination = startDestination ?: return
    val homeDestination by viewModel.homeDestination.collectAsState()

    val navController = rememberNavController()
    // One shared screen motion: the new surface glides in over the old one,
    // back pops the reverse faster. Reduced motion resolves every spec to zero.
    val enterOffsetSpec = HertzMotion.screenEnterSpec<IntOffset>()
    val enterFadeSpec = HertzMotion.screenEnterSpec<Float>()
    val exitOffsetSpec = HertzMotion.screenExitSpec<IntOffset>()
    val exitFadeSpec = HertzMotion.screenExitSpec<Float>()
    NavHost(
        navController = navController,
        startDestination = destination,
        enterTransition = {
            slideInHorizontally(animationSpec = enterOffsetSpec) { it / 4 } +
                fadeIn(animationSpec = enterFadeSpec)
        },
        exitTransition = {
            slideOutHorizontally(animationSpec = exitOffsetSpec) { -it / 4 } +
                fadeOut(animationSpec = exitFadeSpec)
        },
        popEnterTransition = {
            slideInHorizontally(animationSpec = exitOffsetSpec) { -it / 4 } +
                fadeIn(animationSpec = exitFadeSpec)
        },
        popExitTransition = {
            slideOutHorizontally(animationSpec = exitOffsetSpec) { it / 4 } +
                fadeOut(animationSpec = exitFadeSpec)
        },
    ) {
        composable(Routes.ONBOARDING) {
            OnboardingScreen(
                onFinished = {
                    navController.navigate(homeDestination) {
                        popUpTo(Routes.ONBOARDING) { inclusive = true }
                    }
                },
                onRestoreFromQr = { navController.navigate(Routes.QR_IMPORT) },
            )
        }
        composable(Routes.CHAT_LIST) {
            ChatListScreen(
                onOpenChat = { contactId -> navController.navigate(Routes.chat(contactId)) },
                onOpenGroup = { groupId -> navController.navigate(Routes.groupChat(groupId)) },
                onOpenContacts = { navController.navigate(Routes.CONTACTS) },
                onOpenProfile = { navController.navigate(Routes.PROFILE) },
                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                onOpenAssistant = { navController.navigate(Routes.GERIN_AGENT) },
            )
        }
        composable(
            route = Routes.CHAT,
            arguments = listOf(
                navArgument("contactId") { type = NavType.StringType },
                navArgument("messageId") { type = NavType.StringType; nullable = true; defaultValue = null },
            ),
        ) { backStackEntry ->
            val contactId = backStackEntry.arguments?.getString("contactId").orEmpty()
            val targetMessageId = backStackEntry.arguments?.getString("messageId")
            ChatScreen(
                contactId = contactId,
                targetMessageId = targetMessageId,
                onBack = { navController.popBackStack() },
                onOpenFile = { messageId -> navController.navigate(Routes.fileViewer(messageId)) },
            )
        }
        composable(
            route = Routes.GROUP_CHAT,
            arguments = listOf(
                navArgument("groupId") { type = NavType.StringType },
                navArgument("messageId") { type = NavType.StringType; nullable = true; defaultValue = null },
            ),
        ) { backStackEntry ->
            val groupId = backStackEntry.arguments?.getString("groupId").orEmpty()
            val targetMessageId = backStackEntry.arguments?.getString("messageId")
            GroupChatScreen(
                groupId = groupId,
                targetMessageId = targetMessageId,
                onBack = { navController.popBackStack() },
                onLeft = { navController.popBackStack() },
                onOpenFile = { messageId -> navController.navigate(Routes.fileViewer(messageId)) },
            )
        }
        composable(Routes.CONTACTS) {
            ContactsScreen(
                onBack = { navController.popOrHome(destination) },
                onOpenChat = { contactId -> navController.navigate(Routes.chat(contactId)) },
                onOpenGerin = { navController.navigate(Routes.GERIN_AGENT) },
            )
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                onBack = { navController.popOrHome(destination) },
                onOpenGerin = { navController.navigate(Routes.GERIN_AGENT) },
                onOpenContacts = { navController.navigate(Routes.CONTACTS) },
            )
        }
        composable(Routes.GERIN_AGENT) {
            GerinAgentScreen(
                onBack = { navController.popOrHome(destination) },
                oauthCallback = gerinOAuthCallback,
                onOAuthCallbackHandled = onGerinOAuthCallbackHandled,
            )
        }
        composable(
            route = Routes.FILE_VIEWER,
            arguments = listOf(navArgument("messageId") { type = NavType.StringType }),
        ) {
            FileViewerScreen(onBack = { navController.popBackStack() })
        }
        composable(Routes.PROFILE) {
            ProfileScreen(onBack = { navController.popOrHome(destination) }, onOpenQrExport = { navController.navigate(Routes.QR_EXPORT) })
        }
        composable(Routes.QR_EXPORT) {
            QrExportScreen(onDone = { navController.popBackStack() })
        }
        composable(Routes.QR_IMPORT) {
            QrImportScreen(onDone = { navController.popBackStack() })
        }
    }

    // Cold-start update nudge, once per launch, on Gerin chat or the chat list.
    // A restored conversation keeps its own screen and is not covered.
    val startupUpdate by viewModel.startupUpdate.collectAsState()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    // OAuth codes never become navigation arguments. The native screen consumes
    // the activity handoff and clears it after parsing/exchange.
    LaunchedEffect(currentRoute, gerinOAuthCallback) {
        val callback = gerinOAuthCallback ?: return@LaunchedEffect
        if (currentRoute == null || currentRoute == Routes.ONBOARDING || currentRoute == Routes.QR_IMPORT) {
            return@LaunchedEffect
        }
        if (currentRoute != Routes.GERIN_AGENT) {
            navController.navigate(Routes.GERIN_AGENT) { launchSingleTop = true }
        }
    }

    LaunchedEffect(currentRoute, openGerinAgent) {
        if (!openGerinAgent || currentRoute == null || currentRoute == Routes.ONBOARDING || currentRoute == Routes.QR_IMPORT) {
            return@LaunchedEffect
        }
        if (currentRoute != Routes.GERIN_AGENT) {
            navController.navigate(Routes.GERIN_AGENT) { launchSingleTop = true }
        }
        onOpenGerinAgentHandled()
    }

    // Notification intents are handled only after NavHost has installed its graph.
    // Clearing intermediate screens makes Back return to the chat list, not to an
    // unrelated conversation that happened to be open when the notification arrived.
    LaunchedEffect(currentRoute, notificationTarget) {
        val target = notificationTarget ?: return@LaunchedEffect
        if (currentRoute == null || currentRoute == Routes.ONBOARDING || currentRoute == Routes.QR_IMPORT) {
            return@LaunchedEffect
        }
        val route = if (target.isGroup) {
            Routes.groupChat(target.threadId, target.messageId)
        } else {
            Routes.chat(target.threadId, target.messageId)
        }
        navController.navigate(Routes.CHAT_LIST) {
            popUpTo(destination) { inclusive = destination != Routes.CHAT_LIST }
            launchSingleTop = true
        }
        navController.navigate(route) {
            launchSingleTop = true
        }
        onNotificationTargetHandled()
    }

    var updateDismissed by remember { mutableStateOf(false) }
    if (startupUpdate != null && !updateDismissed &&
        currentRoute in SpawnScreen.options
    ) {
        val settingsVm: SettingsViewModel = hiltViewModel()
        val updateState by settingsVm.updateCheckState.collectAsState()
        val ctx = LocalContext.current
        UpdateAvailableDialog(
            info = startupUpdate!!,
            updateState = updateState,
            onUpdate = {
                startupUpdate?.let { info ->
                    info.apkUrl?.let { settingsVm.downloadAndInstall(it, info.latestVersion) }
                }
            },
            onOpenReleasePage = {
                startupUpdate?.let { info ->
                    ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(info.releaseUrl)))
                }
            },
            onOpenInstallSettings = settingsVm::openInstallSettings,
            onDismiss = { updateDismissed = true },
        )
    }
}

/** Back from a spawn screen with an empty stack opens the chat list instead of leaving the app. */
private fun NavController.popOrHome(startDestination: String) {
    if (popBackStack()) return
    if (currentDestination?.route == Routes.CHAT_LIST) return
    navigate(Routes.CHAT_LIST) {
        popUpTo(startDestination) { inclusive = true }
        launchSingleTop = true
    }
}
