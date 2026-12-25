package ru.thepirate.bunny.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.AuthUiState
import ru.thepirate.bunny.data.BunnyController
import ru.thepirate.bunny.data.CloudModel
import ru.thepirate.bunny.data.ModelSettingsController
import ru.thepirate.bunny.data.ModelTarget
import ru.thepirate.bunny.data.UiError

/** Ключ записи списка моделей: provider, model и variant различают записи. */
internal fun modelListKey(model: CloudModel): String =
    model.providerId + "/" + model.modelId + "/" + (model.variant ?: "")

/** Запись списка совпадает с выбранной моделью по provider, model и variant. */
internal fun isSelectedModel(selected: CloudModel?, model: CloudModel): Boolean =
    selected != null && modelListKey(selected) == modelListKey(model)

/** Выбор модели Bunny из каталога моделей привязанного ПК для assistant или задач. */
@Composable
fun ModelSettingsScreen(controller: BunnyController, target: ModelTarget) {
    ModelSettingsContent(
        settings = controller.models,
        loggedIn = controller.authState is AuthUiState.LoggedIn,
        pcMainId = controller.pairedPcMainDialogId,
        target = target,
    )
}

@Composable
internal fun ModelSettingsContent(
    settings: ModelSettingsController,
    loggedIn: Boolean,
    pcMainId: String?,
    target: ModelTarget,
) {
    LaunchedEffect(loggedIn, pcMainId) {
        if (loggedIn && !settings.state.loading) settings.load()
    }
    if (!loggedIn) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            EmptyState(
                icon = ChatIcons.Tune,
                title = stringResource(R.string.models_locked_title),
                message = stringResource(R.string.models_sign_in_required),
            )
        }
        return
    }
    val state = settings.state
    val selected = settings.selected(target)
    Column(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            SelectedModelBlock(
                selected = selected,
                loading = state.loading,
                selecting = state.selecting,
                onRefresh = { settings.load() },
                onSelectReasoning = { model -> settings.select(target, model) },
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.models_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            val selectError = state.selectError
            if (selectError != null) {
                Spacer(Modifier.height(8.dp))
                InlineError(message = errorText(selectError))
            }
            if (state.selecting) {
                Spacer(Modifier.height(8.dp))
                TypingDots(dotSize = 6.dp)
            }
        }
        when {
            state.loading && state.models.isEmpty() -> {
                LoadingState(
                    text = stringResource(R.string.chat_model_loading),
                    modifier = Modifier.padding(top = 24.dp),
                )
            }

            state.error != null -> {
                ModelLoadErrorPanel(
                    error = state.error,
                    onRetry = { settings.load() },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }

            state.models.isEmpty() -> {
                ModelEmptyPanel(
                    onRetry = { settings.load() },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }

            else -> {
                val sections = groupModelsForDisplay(state.models)
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    sections.forEach { section ->
                        item(key = "group:" + section.key) {
                            ModelGroupHeader(section)
                        }
                        items(
                            items = section.models,
                            key = { model -> section.key + ":" + modelListKey(model) },
                        ) { model ->
                            ModelListRow(
                                model = model,
                                selected = isSelectedModel(selected, model),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .animateItem(),
                                onClick = { if (!state.selecting) settings.select(target, model) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectedModelBlock(
    selected: CloudModel?,
    loading: Boolean,
    selecting: Boolean,
    onRefresh: () -> Unit,
    onSelectReasoning: (CloudModel) -> Unit,
) {
    val details = selected?.let { selectionDetails(it) }
    BunnyCard(
        modifier = Modifier.fillMaxWidth(),
        highlighted = true,
        padding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.models_selected_title),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
            )
            BunnyButton(
                text = stringResource(R.string.chat_refresh),
                onClick = onRefresh,
                enabled = !loading,
                loading = loading,
                icon = ChatIcons.Refresh,
                primary = false,
                compact = true,
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon = ChatIcons.Sparkle, size = 40.dp, iconSize = 20.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = selected?.let { modelDisplayName(it) }
                        ?: stringResource(R.string.chat_model_default),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (details != null) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = details,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (selected != null) {
            ReasoningSelector(
                model = selected,
                enabled = !selecting,
                onSelect = onSelectReasoning,
            )
        }
    }
}

@Composable
private fun selectionDetails(model: CloudModel): String {
    val reasoning = modelReasoningLabel(model)
    return listOfNotNull(
        modelProviderLabel(model).takeIf { it.isNotEmpty() },
        reasoning,
    ).joinToString(" · ")
}

@Composable
private fun ModelGroupHeader(section: ModelGroupSection) {
    val title = if (section.ungrouped) stringResource(R.string.models_group_other) else section.title
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 6.dp),
    )
}

@Composable
private fun ModelLoadErrorPanel(
    error: UiError,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BunnyCard(modifier = modifier.fillMaxWidth(), padding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(
                icon = ChatIcons.Alert,
                size = 40.dp,
                iconSize = 20.dp,
                background = MaterialTheme.colorScheme.errorContainer,
                tint = MaterialTheme.colorScheme.error,
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = stringResource(R.string.models_load_failed_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.models_load_failed_text, errorText(error)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(14.dp))
        BunnyButton(
            text = stringResource(R.string.chat_retry),
            onClick = onRetry,
            icon = ChatIcons.Refresh,
            compact = true,
        )
    }
}

@Composable
private fun ModelEmptyPanel(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BunnyCard(modifier = modifier.fillMaxWidth(), padding = PaddingValues(16.dp)) {
        Text(
            text = stringResource(R.string.models_empty),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.models_empty_message),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(14.dp))
        BunnyButton(
            text = stringResource(R.string.chat_retry),
            onClick = onRetry,
            icon = ChatIcons.Refresh,
            compact = true,
        )
    }
}

@Composable
private fun ModelListRow(
    model: CloudModel,
    selected: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val variant = variantLabel(model.variant)
    BunnyCard(
        modifier = modifier,
        onClick = onClick,
        padding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = modelDisplayName(model),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (variant != null) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = variant,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (selected) {
                Spacer(Modifier.width(8.dp))
                Icon(
                    imageVector = ChatIcons.Check,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
