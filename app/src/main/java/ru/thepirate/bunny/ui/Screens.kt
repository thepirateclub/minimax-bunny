package ru.thepirate.bunny.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import ru.thepirate.bunny.R

private data class SettingsItem(val titleRes: Int, val route: String)

@Composable
fun EmptyScreen() {
    Surface(modifier = Modifier.fillMaxSize()) {}
}

@Composable
fun SettingsScreen(onOpen: (String) -> Unit) {
    val items = listOf(
        SettingsItem(R.string.settings_model_mode, Routes.MODEL_MODE),
        SettingsItem(R.string.settings_bunny_assistant_model, Routes.BUNNY_ASSISTANT_MODEL),
        SettingsItem(R.string.settings_task_model, Routes.TASK_MODEL),
        SettingsItem(R.string.settings_schedule_task, Routes.SCHEDULE_TASK),
        SettingsItem(R.string.settings_remote_control, Routes.REMOTE_CONTROL),
    )

    Column(modifier = Modifier.fillMaxSize()) {
        items.forEachIndexed { index, item ->
            ListItem(
                headlineContent = { Text(stringResource(item.titleRes)) },
                modifier = Modifier.clickable { onOpen(item.route) },
            )
            if (index < items.lastIndex) {
                HorizontalDivider()
            }
        }
    }
}
