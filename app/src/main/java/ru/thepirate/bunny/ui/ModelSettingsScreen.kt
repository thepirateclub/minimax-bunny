package ru.thepirate.bunny.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.AuthUiState
import ru.thepirate.bunny.data.BunnyController
import ru.thepirate.bunny.data.ModelTarget

/** Выбор модели Bunny из облачного config для assistant или задач. */
@Composable
fun ModelSettingsScreen(controller: BunnyController, target: ModelTarget) {
    val loggedIn = controller.authState is AuthUiState.LoggedIn
    LaunchedEffect(loggedIn) {
        if (loggedIn) controller.models.ensureLoaded()
    }
    if (!loggedIn) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.models_sign_in_required),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(24.dp),
            )
        }
        return
    }
    val settings = controller.models
    val state = settings.state
    val selected = settings.selected(target)
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.models_current, selected?.displayName ?: stringResource(R.string.chat_model_default)),
                    style = MaterialTheme.typography.titleSmall,
                )
            }
            TextButton(onClick = { settings.load() }, enabled = !state.loading) {
                if (state.loading) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.chat_model_loading))
                    }
                } else {
                    Text(stringResource(R.string.chat_refresh))
                }
            }
        }
        Text(
            text = stringResource(R.string.models_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        val error = state.error
        if (error != null) {
            Text(
                text = errorText(error),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        when {
            state.loading && state.models.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }

            state.models.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = stringResource(R.string.models_empty),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(onClick = { settings.load() }, enabled = !state.loading) {
                            Text(stringResource(R.string.chat_retry))
                        }
                    }
                }
            }

            else -> {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(
                        items = state.models,
                        key = { model ->
                            model.providerId + "/" + model.modelId + "/" + (model.variant ?: "")
                        },
                    ) { model ->
                        val isSelected = selected != null &&
                            selected.providerId == model.providerId &&
                            selected.modelId == model.modelId
                        ListItem(
                            headlineContent = { Text(model.displayName) },
                            supportingContent = if (model.modelId != model.displayName) {
                                { Text(model.providerId + "/" + model.modelId) }
                            } else {
                                null
                            },
                            trailingContent = if (isSelected) {
                                { Text(stringResource(R.string.chat_model_selected)) }
                            } else {
                                null
                            },
                            modifier = Modifier.clickable { settings.select(target, model) },
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}
