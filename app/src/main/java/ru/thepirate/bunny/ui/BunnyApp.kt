package ru.thepirate.bunny.ui

import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.BunnyController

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
    const val CHATS = "chat/list"
    const val CHAT_SESSION = "chat/session/{sessionId}"
    const val ARG_SESSION_ID = "sessionId"

    fun chatSession(sessionId: String): String = "chat/session/${Uri.encode(sessionId)}"
}

private data class TopLevelItem(val route: String, @param:StringRes val titleRes: Int)

private val topLevelItems = listOf(
    TopLevelItem(Routes.CHAT, R.string.nav_chat),
    TopLevelItem(Routes.WORKBENCH, R.string.nav_workbench),
    TopLevelItem(Routes.TASKS, R.string.nav_tasks),
    TopLevelItem(Routes.SETTINGS, R.string.nav_settings),
)

@StringRes
private fun titleFor(route: String): Int = when (route) {
    Routes.CHAT -> R.string.nav_chat
    Routes.CHATS -> R.string.chats_title
    Routes.WORKBENCH -> R.string.nav_workbench
    Routes.TASKS -> R.string.nav_tasks
    Routes.SETTINGS -> R.string.nav_settings
    Routes.MODEL_MODE -> R.string.settings_model_mode
    Routes.BUNNY_ASSISTANT_MODEL -> R.string.settings_bunny_assistant_model
    Routes.TASK_MODEL -> R.string.settings_task_model
    Routes.SCHEDULE_TASK -> R.string.settings_schedule_task
    Routes.REMOTE_CONTROL -> R.string.settings_remote_control
    else -> R.string.app_name
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BunnyApp() {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: Routes.CHAT
    val isTopLevel = topLevelItems.any { it.route == currentRoute }
    val context = LocalContext.current
    val controller = remember { BunnyController.get(context) }
    val sessionId = backStackEntry?.arguments?.getString(Routes.ARG_SESSION_ID)
    val screenTitle = if (currentRoute == Routes.CHAT_SESSION) {
        controller.sessionTitle(sessionId) ?: stringResource(R.string.nav_chat)
    } else {
        stringResource(titleFor(currentRoute))
    }
    val backToLogin: () -> Unit = {
        val popped = navController.popBackStack(Routes.CHAT, inclusive = false)
        if (!popped) {
            navController.navigate(Routes.CHAT) { launchSingleTop = true }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(screenTitle) },
                navigationIcon = {
                    if (!isTopLevel) {
                        IconButton(onClick = { navController.navigateUp() }) {
                            Text("\u2190", style = MaterialTheme.typography.titleLarge)
                        }
                    }
                },
            )
        },
        bottomBar = {
            if (isTopLevel) {
                NavigationBar {
                    topLevelItems.forEach { item ->
                        NavigationBarItem(
                            selected = currentRoute == item.route,
                            onClick = {
                                navController.navigate(item.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                Box(
                                    Modifier
                                        .size(8.dp)
                                        .background(LocalContentColor.current, CircleShape),
                                )
                            },
                            label = { Text(stringResource(item.titleRes)) },
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Routes.CHAT,
            modifier = Modifier.padding(innerPadding),
        ) {
            composable(Routes.CHAT) {
                ChatScreen(
                    controller = controller,
                    onOpenChats = { navController.navigate(Routes.CHATS) },
                )
            }
            composable(Routes.CHATS) {
                ChatsListScreen(
                    controller = controller,
                    onOpenSession = { session -> navController.navigate(Routes.chatSession(session.sessionId)) },
                    onSessionExpired = backToLogin,
                )
            }
            composable(Routes.WORKBENCH) { EmptyScreen() }
            composable(Routes.TASKS) { EmptyScreen() }
            composable(Routes.SETTINGS) {
                SettingsScreen(onOpen = { route -> navController.navigate(route) })
            }
            composable(Routes.MODEL_MODE) { EmptyScreen() }
            composable(Routes.BUNNY_ASSISTANT_MODEL) { EmptyScreen() }
            composable(Routes.TASK_MODEL) { EmptyScreen() }
            composable(Routes.SCHEDULE_TASK) { EmptyScreen() }
            composable(Routes.REMOTE_CONTROL) { RemoteControlScreen(controller) }
            composable(
                route = Routes.CHAT_SESSION,
                arguments = listOf(navArgument(Routes.ARG_SESSION_ID) { type = NavType.StringType }),
            ) { entry ->
                val sessionId = entry.arguments?.getString(Routes.ARG_SESSION_ID).orEmpty()
                ConversationScreen(
                    controller = controller,
                    chatKey = sessionId,
                    sessionId = sessionId,
                    onOpenChats = null,
                    onNewChat = {
                        val popped = navController.popBackStack(Routes.CHAT, inclusive = false)
                        if (!popped) {
                            navController.navigate(Routes.CHAT) { launchSingleTop = true }
                        }
                    },
                    onSessionExpired = backToLogin,
                )
            }
        }
    }
}
