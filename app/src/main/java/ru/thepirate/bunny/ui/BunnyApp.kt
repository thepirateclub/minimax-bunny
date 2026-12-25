package ru.thepirate.bunny.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import kotlinx.coroutines.launch
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.AuthUiState
import ru.thepirate.bunny.data.BunnyController
import ru.thepirate.bunny.data.FestiveSettingsController
import ru.thepirate.bunny.data.UiLanguage
import ru.thepirate.bunny.data.ChatController
import ru.thepirate.bunny.data.ChatLinkLookup
import ru.thepirate.bunny.data.ChatUiController
import ru.thepirate.bunny.data.ModelTarget
import ru.thepirate.bunny.data.RcSessionsUiState
import ru.thepirate.bunny.data.findSessionTitleInState

object Routes {
    const val CHAT = "chat"
    const val WORKBENCH = "workbench"
    const val TASKS = "tasks"
    const val SETTINGS = "settings"
    const val MODEL_MODE = "settings/model_mode"
    const val BUNNY_ASSISTANT_MODEL = "settings/bunny_assistant_model"
    const val TASK_MODEL = "settings/task_model"
    const val SCHEDULE_TASK = "settings/schedule_task"
    const val REMOTE_CONTROL = "settings/remote_control"
    const val RC_SESSION = "settings/remote_control/session/{sessionId}"
    const val PROJECTS = "projects"
    const val WORKBENCH_TASK = "workbench/task/{sessionId}"
    const val ARG_SESSION_ID = "sessionId"

    fun rcSession(sessionId: String): String = "settings/remote_control/session/${Uri.encode(sessionId)}"

    fun workbenchTask(sessionId: String): String = "workbench/task/${Uri.encode(sessionId)}"
}

private data class TopLevelItem(
    val route: String,
    @param:StringRes val titleRes: Int,
    val icon: UiIcon,
)

// Пункты шторки: только разделы с готовой функцией. Маршрут Tasks остаётся спящим.
private val topLevelItems = listOf(
    TopLevelItem(Routes.CHAT, R.string.nav_bunny, UiIcon.Picture(R.drawable.game_carrot)),
    TopLevelItem(Routes.PROJECTS, R.string.chats_title, UiIcon.Vector(ChatIcons.Projects)),
    TopLevelItem(Routes.WORKBENCH, R.string.nav_workbench, UiIcon.Vector(ChatIcons.History)),
    TopLevelItem(Routes.SETTINGS, R.string.nav_settings, UiIcon.Vector(ChatIcons.Settings)),
)

@StringRes
private fun titleFor(route: String): Int = when (route) {
    Routes.CHAT -> R.string.title_bunny
    Routes.PROJECTS -> R.string.chats_title
    Routes.WORKBENCH -> R.string.nav_workbench
    Routes.WORKBENCH_TASK -> R.string.workbench_task_title
    Routes.TASKS -> R.string.nav_tasks
    Routes.SETTINGS -> R.string.nav_settings
    Routes.MODEL_MODE -> R.string.settings_model_mode
    Routes.BUNNY_ASSISTANT_MODEL -> R.string.settings_bunny_assistant_model
    Routes.TASK_MODEL -> R.string.settings_task_model
    Routes.SCHEDULE_TASK -> R.string.settings_schedule_task
    Routes.REMOTE_CONTROL -> R.string.settings_remote_control
    else -> diagnosticsTitleFor(route) ?: R.string.app_name
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BunnyApp(onLanguageSelected: (UiLanguage) -> Unit = {}) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: Routes.CHAT
    val isTopLevel = topLevelItems.any { it.route == currentRoute }
    val context = LocalContext.current
    val controller = remember { BunnyController.get(context) }
    if (!controller.onboarding.finished) {
        OnboardingScreen(
            onSkip = { controller.onboarding.skip() },
            onStartWithExample = { controller.onboarding.completeWithExample() },
        )
        return
    }
    val sessionId = backStackEntry?.arguments?.getString(Routes.ARG_SESSION_ID)
    val activeChat: ChatUiController? = when (currentRoute) {
        Routes.CHAT -> if (controller.pairedPcMainDialogId != null) controller.rcChat else controller.chat
        Routes.RC_SESSION, Routes.WORKBENCH_TASK -> controller.rcChat
        else -> null
    }
    val activeKey: String? = when (currentRoute) {
        Routes.CHAT -> controller.pairedPcMainDialogId ?: ChatController.NEW_CHAT_KEY
        Routes.RC_SESSION, Routes.WORKBENCH_TASK -> sessionId
        else -> null
    }
    val sendingActive = activeKey != null && activeChat?.conversations?.get(activeKey)?.sending == true
    val screenTitle = when (currentRoute) {
        Routes.CHAT -> stringResource(
            if (controller.pairedPcMainDialogId != null) R.string.chat_main_title else R.string.title_bunny,
        )
        Routes.RC_SESSION -> if (controller.isMainDialogSession(sessionId)) {
            stringResource(R.string.chat_main_title)
        } else {
            controller.rcChat.sessionTitle(sessionId) ?: stringResource(R.string.chat_untitled)
        }
        Routes.WORKBENCH_TASK -> findSessionTitleInState(controller.rcChat.sessionsState, sessionId)
            ?: stringResource(R.string.workbench_task_title)
        else -> stringResource(titleFor(currentRoute))
    }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var projectsSearchOpen by rememberSaveable { mutableStateOf(false) }
    var projectsAddVisible by rememberSaveable { mutableStateOf(false) }
    var chatLinkNotice by remember { mutableStateOf<ChatLinkNotice?>(null) }
    val openChatLink: (String) -> Unit = { sessionId ->
        when (val lookup = controller.rcChat.findChatLink(sessionId)) {
            is ChatLinkLookup.Found -> {
                if (activeKey != sessionId) {
                    navController.navigate(Routes.workbenchTask(sessionId)) { launchSingleTop = true }
                }
            }
            is ChatLinkLookup.Missing -> chatLinkNotice = ChatLinkNotice.Missing
            is ChatLinkLookup.Unavailable -> {
                val catalog = controller.rcChat.sessionsState
                if (catalog is RcSessionsUiState.Idle || catalog is RcSessionsUiState.Failed) {
                    controller.rcChat.loadSessions()
                }
                chatLinkNotice = ChatLinkNotice.Unavailable(lookup.error)
            }
        }
    }
    LaunchedEffect(currentRoute) {
        if (currentRoute != Routes.PROJECTS) projectsSearchOpen = false
    }
    val backToLogin: () -> Unit = {
        val popped = navController.popBackStack(Routes.CHAT, inclusive = false)
        if (!popped) {
            navController.navigate(Routes.CHAT) { launchSingleTop = true }
        }
    }
    BackHandler(enabled = drawerState.isOpen) {
        scope.launch { drawerState.close() }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = isTopLevel,
        drawerContent = {
            ModalDrawerSheet {
                Row(
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    UiIconImage(
                        icon = UiIcon.Picture(R.drawable.game_carrot),
                        modifier = Modifier.size(34.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            text = stringResource(R.string.drawer_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(Modifier.height(8.dp))
                topLevelItems.forEach { item ->
                    NavigationDrawerItem(
                        label = {
                            Text(
                                text = stringResource(item.titleRes),
                                fontWeight = if (currentRoute == item.route) {
                                    androidx.compose.ui.text.font.FontWeight.SemiBold
                                } else {
                                    androidx.compose.ui.text.font.FontWeight.Normal
                                },
                            )
                        },
                        selected = currentRoute == item.route,
                        onClick = {
                            scope.launch { drawerState.close() }
                            navController.navigate(item.route) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = {
                            UiIconImage(
                                icon = item.icon,
                                modifier = Modifier.size(24.dp),
                            )
                        },
                        colors = NavigationDrawerItemDefaults.colors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedTextColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                }
            }
        },
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                Column {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background,
                            scrolledContainerColor = MaterialTheme.colorScheme.background,
                        ),
                        title = {
                            AnimatedContent(
                                targetState = screenTitle,
                                transitionSpec = {
                                    fadeIn(tween(180)) togetherWith fadeOut(tween(120))
                                },
                                label = "screenTitle",
                            ) { title ->
                                Column {
                                    Text(
                                        text = title,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (currentRoute == Routes.CHAT &&
                                        controller.authState is AuthUiState.LoggedIn
                                    ) {
                                        PcStatusInline(status = controller.pcStatus)
                                    }
                                }
                            }
                        },
                        navigationIcon = {
                            if (isTopLevel) {
                                IconButton(onClick = { scope.launch { drawerState.open() } }) {
                                    BunnyIcon(
                                        imageVector = ChatIcons.Menu,
                                        contentDescription = stringResource(R.string.nav_menu_open),
                                    )
                                }
                            } else {
                                IconButton(onClick = { navController.navigateUp() }) {
                                    BunnyIcon(
                                        imageVector = ChatIcons.Back,
                                        contentDescription = stringResource(R.string.nav_back),
                                    )
                                }
                            }
                        },
                        actions = {
                            if (currentRoute == Routes.PROJECTS) {
                                IconButton(onClick = { projectsSearchOpen = !projectsSearchOpen }) {
                                    BunnyIcon(
                                        imageVector = ChatIcons.Search,
                                        contentDescription = stringResource(R.string.projects_search_title),
                                    )
                                }
                                IconButton(onClick = { projectsAddVisible = true }) {
                                    BunnyIcon(
                                        imageVector = ChatIcons.Add,
                                        contentDescription = stringResource(R.string.projects_add_title),
                                    )
                                }
                            }
                        },
                    )
                    if (sendingActive) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        )
                    }
                }
            },
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = Routes.CHAT,
                modifier = Modifier.padding(innerPadding),
                enterTransition = {
                    fadeIn(tween(220)) + slideInHorizontally(tween(260)) { it / 16 }
                },
                exitTransition = { fadeOut(tween(160)) },
                popEnterTransition = {
                    fadeIn(tween(220)) + slideInHorizontally(tween(260)) { -it / 16 }
                },
                popExitTransition = {
                    fadeOut(tween(160)) + slideOutHorizontally(tween(220)) { it / 16 }
                },
            ) {
                composable(Routes.CHAT) {
                    ChatScreen(
                        controller = controller,
                        onOpenRemoteControl = { navController.navigate(Routes.REMOTE_CONTROL) },
                        onOpenModels = { navController.navigate(Routes.BUNNY_ASSISTANT_MODEL) },
                        onOpenChatLink = openChatLink,
                    )
                }
                composable(Routes.PROJECTS) {
                    ProjectsScreen(
                        controller = controller,
                        onOpenSession = { id -> navController.navigate(Routes.rcSession(id)) },
                        onOpenRemoteControl = { navController.navigate(Routes.REMOTE_CONTROL) },
                        onSessionExpired = backToLogin,
                        searchOpen = projectsSearchOpen,
                    )
                }
                composable(Routes.WORKBENCH) {
                    WorkbenchScreen(
                        controller = controller,
                        onOpenTask = { id -> navController.navigate(Routes.workbenchTask(id)) },
                        onOpenRemoteControl = { navController.navigate(Routes.REMOTE_CONTROL) },
                        onSessionExpired = backToLogin,
                    )
                }
                composable(
                    route = Routes.WORKBENCH_TASK,
                    arguments = listOf(navArgument(Routes.ARG_SESSION_ID) { type = NavType.StringType }),
                ) { entry ->
                    val taskSessionId = entry.arguments?.getString(Routes.ARG_SESSION_ID).orEmpty()
                    WorkbenchTaskScreen(
                        controller = controller,
                        sessionId = taskSessionId,
                        onOpenTask = { id ->
                            navController.navigate(Routes.workbenchTask(id)) { launchSingleTop = true }
                        },
                        onSessionExpired = backToLogin,
                        onOpenChatLink = openChatLink,
                    )
                }
                composable(Routes.TASKS) {
                    EmptyScreen(ChatIcons.Tasks, R.string.tasks_empty_title, R.string.tasks_empty_message)
                }
                composable(Routes.SETTINGS) {
                    SettingsScreen(
                        controller = controller,
                        onOpen = { route -> navController.navigate(route) },
                        onLanguageSelected = onLanguageSelected,
                    )
                }
                composable(Routes.MODEL_MODE) {
                    EmptyScreen(ChatIcons.Tune, R.string.model_mode_empty_title, R.string.model_mode_empty_message)
                }
                composable(Routes.BUNNY_ASSISTANT_MODEL) {
                    ModelSettingsScreen(controller, ModelTarget.ASSISTANT)
                }
                composable(Routes.TASK_MODEL) {
                    ModelSettingsScreen(controller, ModelTarget.TASK)
                }
                composable(Routes.SCHEDULE_TASK) {
                    EmptyScreen(ChatIcons.Calendar, R.string.schedule_empty_title, R.string.schedule_empty_message)
                }
                composable(Routes.REMOTE_CONTROL) {
                    RemoteControlScreen(
                        controller = controller,
                        onOpenMainDialog = {
                            navController.navigate(RcSuccessDestination.MAIN_DIALOG) {
                                popUpTo(Routes.CHAT) { inclusive = true }
                                launchSingleTop = true
                            }
                        },
                    )
                }
                diagnosticsRoute()
                composable(
                    route = Routes.RC_SESSION,
                    arguments = listOf(navArgument(Routes.ARG_SESSION_ID) { type = NavType.StringType }),
                ) { entry ->
                    val rcSessionId = entry.arguments?.getString(Routes.ARG_SESSION_ID).orEmpty()
                    ConversationScreen(
                        chat = controller.rcChat,
                        loggedIn = controller.authState is AuthUiState.LoggedIn,
                        chatKey = rcSessionId,
                        sessionId = rcSessionId,
                        onNewChat = null,
                        onSessionExpired = backToLogin,
                        onChatLinkClick = openChatLink,
                        festive = FestiveSettingsController.get(context).enabled,
                    )
                }
            }
        }
    }
    if (projectsAddVisible) {
        AlertDialog(
            onDismissRequest = { projectsAddVisible = false },
            title = { Text(stringResource(R.string.projects_add_dialog_title)) },
            text = { Text(stringResource(R.string.projects_add_dialog_text)) },
            confirmButton = {
                TextButton(onClick = { projectsAddVisible = false }) {
                    Text(stringResource(R.string.projects_add_dialog_close))
                }
            },
        )
    }
    chatLinkNotice?.let { notice ->
        ChatLinkNoticeDialog(notice = notice, onDismiss = { chatLinkNotice = null })
    }
}
