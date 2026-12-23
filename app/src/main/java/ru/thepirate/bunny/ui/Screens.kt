package ru.thepirate.bunny.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.AuthUiState
import ru.thepirate.bunny.data.BunnyController

private data class SettingsItem(
    val titleRes: Int,
    val route: String,
    val value: String? = null,
    val showsModel: Boolean = false,
)

@Composable
fun EmptyScreen() {
    Surface(modifier = Modifier.fillMaxSize()) {}
}

@Composable
fun SettingsScreen(controller: BunnyController, onOpen: (String) -> Unit) {
    LaunchedEffect(Unit) {
        if (controller.authState is AuthUiState.LoggedIn) controller.models.ensureLoaded()
    }
    val models = controller.models.state
    val items = listOf(
        SettingsItem(R.string.settings_model_mode, Routes.MODEL_MODE),
        SettingsItem(
            titleRes = R.string.settings_bunny_assistant_model,
            route = Routes.BUNNY_ASSISTANT_MODEL,
            value = models.assistant?.displayName,
            showsModel = true,
        ),
        SettingsItem(
            titleRes = R.string.settings_task_model,
            route = Routes.TASK_MODEL,
            value = models.task?.displayName,
            showsModel = true,
        ),
        SettingsItem(R.string.settings_schedule_task, Routes.SCHEDULE_TASK),
        SettingsItem(R.string.settings_remote_control, Routes.REMOTE_CONTROL),
    )

    Column(modifier = Modifier.fillMaxSize()) {
        items.forEachIndexed { index, item ->
            ListItem(
                headlineContent = { Text(stringResource(item.titleRes)) },
                supportingContent = if (item.showsModel) {
                    {
                        Text(item.value ?: stringResource(R.string.chat_model_default))
                    }
                } else {
                    null
                },
                modifier = Modifier.clickable { onOpen(item.route) },
            )
            if (index < items.lastIndex) {
                HorizontalDivider()
            }
        }
    }
}
