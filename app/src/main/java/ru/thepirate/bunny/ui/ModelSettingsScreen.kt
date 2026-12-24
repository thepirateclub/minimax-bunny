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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import ru.thepirate.bunny.data.ModelOrigin
import ru.thepirate.bunny.data.ModelSettingsController
import ru.thepirate.bunny.data.ModelTarget

/** Ключ записи списка моделей: provider, model и variant различают записи. */
internal fun modelListKey(model: CloudModel): String =
    model.providerId + "/" + model.modelId + "/" + (model.variant ?: "")

/** Запись списка совпадает с выбранной моделью по provider, model и variant. */
internal fun isSelectedModel(selected: CloudModel?, model: CloudModel): Boolean =
    selected != null && modelListKey(selected) == modelListKey(model)

/** Выбор модели Bunny из config аккаунта и каталога ПК для assistant или задач. */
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
                onRefresh = { settings.load() },
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.models_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            val error = state.error
            if (error != null) {
                Spacer(Modifier.height(8.dp))
                InlineError(
                    message = errorText(error),
                    actionLabel = stringResource(R.string.chat_retry),
                    onAction = { settings.load() },
                )
            }
            val pcError = state.pcError
            if (pcError != null) {
                Spacer(Modifier.height(8.dp))
                InlineError(
                    message = errorText(pcError),
                    actionLabel = stringResource(R.string.chat_retry),
                    onAction = { settings.load() },
                )
            }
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

            state.models.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyState(
                        icon = ChatIcons.Inbox,
                        title = stringResource(R.string.models_empty),
                        message = stringResource(R.string.models_note),
                        actionLabel = stringResource(R.string.chat_retry),
                        actionIcon = ChatIcons.Refresh,
                        onAction = { settings.load() },
                    )
                }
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
    onRefresh: () -> Unit,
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
                    text = selected?.let { humanModelName(it) }
                        ?: stringResource(R.string.chat_model_default),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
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
    }
}

@Composable
private fun selectionDetails(model: CloudModel): String {
    val source = stringResource(sourceLabelRes(model.origin))
    return listOfNotNull(
        modelProviderLabel(model).takeIf { it.isNotEmpty() },
        source,
        humanModelVariant(model.variant),
    ).joinToString(" · ")
}

@Composable
private fun ModelGroupHeader(section: ModelGroupSection) {
    val title = if (section.ungrouped) stringResource(R.string.models_group_other) else section.title
    val source = section.origin?.let { stringResource(sourceLabelRes(it)) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (source != null) {
            Spacer(Modifier.width(8.dp))
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.secondaryContainer,
            ) {
                Text(
                    text = source,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                )
            }
        }
    }
}

private fun sourceLabelRes(origin: ModelOrigin): Int = when (origin) {
    ModelOrigin.ACCOUNT -> R.string.models_source_account
    ModelOrigin.PC -> R.string.models_source_pc
}

@Composable
private fun ModelListRow(
    model: CloudModel,
    selected: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val variant = humanModelVariant(model.variant)
    BunnyCard(
        modifier = modifier,
        onClick = onClick,
        padding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = humanModelName(model),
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
