package ru.thepirate.bunny.ui

import androidx.annotation.StringRes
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.AuthUiState
import ru.thepirate.bunny.data.BunnyController
import ru.thepirate.bunny.data.FestiveSettingsController
import ru.thepirate.bunny.data.LanguageSettingsController
import ru.thepirate.bunny.data.UiLanguage
import ru.thepirate.bunny.data.PcStatus

internal data class SettingsItem(
    val titleRes: Int,
    val icon: UiIcon,
    val route: String,
    val subtitle: String? = null,
    val subtitleRes: Int? = null,
    val status: PcStatus? = null,
)

internal data class SettingsSection(val titleRes: Int, val items: List<SettingsItem>)

@Composable
fun EmptyScreen(icon: ImageVector, titleRes: Int, messageRes: Int) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        EmptyState(
            icon = icon,
            title = stringResource(titleRes),
            message = stringResource(messageRes),
        )
    }
}

@Composable
fun SettingsScreen(
    controller: BunnyController,
    onOpen: (String) -> Unit,
    onLanguageSelected: (UiLanguage) -> Unit = {},
) {
    LaunchedEffect(Unit) {
        if (controller.authState is AuthUiState.LoggedIn) {
            controller.models.ensureLoaded()
            controller.rc.ensureBindingsLoaded()
        }
    }
    val models = controller.models.state
    // В списке только настройки с готовой функцией. Model mode и Schedule task
    // остаются спящими маршрутами в NavHost до реализации.
    val sections = buildList {
        add(
            SettingsSection(
                R.string.settings_section_models,
                listOf(
                    SettingsItem(
                        titleRes = R.string.settings_bunny_assistant_model,
                        icon = UiIcon.Picture(R.drawable.game_carrot),
                        route = Routes.BUNNY_ASSISTANT_MODEL,
                        subtitle = models.assistant?.let { modelDisplayName(it) },
                        subtitleRes = R.string.chat_model_default,
                    ),
                    SettingsItem(
                        titleRes = R.string.settings_task_model,
                        icon = UiIcon.Vector(ChatIcons.Sparkle),
                        route = Routes.TASK_MODEL,
                        subtitle = models.task?.let { modelDisplayName(it) },
                        subtitleRes = R.string.chat_model_default,
                    ),
                ),
            ),
        )
        add(
            SettingsSection(
                R.string.settings_section_connection,
                listOf(
                    SettingsItem(
                        titleRes = R.string.settings_remote_control,
                        icon = UiIcon.Vector(ChatIcons.Link),
                        route = Routes.REMOTE_CONTROL,
                        status = controller.pcStatus,
                    ),
                ),
            ),
        )
        // Diagnostics (Icon check) is part of debug builds only.
        diagnosticsSection()?.let { add(it) }
    }

    val languageController = LanguageSettingsController.get(LocalContext.current)
    val currentLanguage = languageController.language
    val festiveController = FestiveSettingsController.get(LocalContext.current)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        sections.forEach { section ->
            SectionTitle(stringResource(section.titleRes))
            BunnyCard(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(vertical = 4.dp)) {
                section.items.forEachIndexed { index, item ->
                    SettingsRow(item = item, onClick = { onOpen(item.route) })
                    if (index < section.items.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 66.dp),
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        SectionTitle(stringResource(R.string.settings_section_interface))
        BunnyCard(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(vertical = 4.dp)) {
            FestiveRow(
                checked = festiveController.enabled,
                onCheckedChange = { festiveController.select(it) },
            )
            HorizontalDivider(
                modifier = Modifier.padding(start = 66.dp),
                color = MaterialTheme.colorScheme.outlineVariant,
            )
            LanguageRow(
                titleRes = R.string.settings_language,
                current = currentLanguage,
                onSelect = onLanguageSelected,
            )
        }
        Spacer(Modifier.height(8.dp))
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun SettingsRow(item: SettingsItem, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .bouncyClickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(
            icon = item.icon,
            size = 40.dp,
            iconSize = 20.dp,
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(item.titleRes),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
            )
            val status = item.status
            if (status != null) {
                Spacer(Modifier.height(2.dp))
                PcStatusInline(status = status)
            } else {
                val subtitle = item.subtitle ?: item.subtitleRes?.let { stringResource(it) }
                if (subtitle != null) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Icon(
            imageVector = ChatIcons.ChevronRightMono,
            contentDescription = null,
            modifier = Modifier.size(BunnyIconSize.Small),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}


@Composable
private fun FestiveRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .bouncyClickable(onClick = { onCheckedChange(!checked) })
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(
            icon = ChatIcons.Sparkle,
            size = 40.dp,
            iconSize = 20.dp,
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.settings_festive_title),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.settings_festive_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}

@Composable
private fun LanguageRow(
    titleRes: Int,
    current: UiLanguage,
    onSelect: (UiLanguage) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(
                icon = ChatIcons.Globe,
                size = 40.dp,
                iconSize = 20.dp,
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = stringResource(titleRes),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
            )
        }
        Spacer(Modifier.height(8.dp))
        languageOptions(current).forEach { option ->
            LanguageOption(
                labelRes = option.labelRes,
                descRes = option.descRes,
                selected = option.selected,
                onClick = { onSelect(option.language) },
            )
        }
    }
}

/** Чистое состояние переключателя языка: метки, описания и выбранность для обеих локалей. */
internal data class LanguageOptionState(
    @param:StringRes val labelRes: Int,
    @param:StringRes val descRes: Int,
    val language: UiLanguage,
    val selected: Boolean,
)

/** Опции переключателя языка в порядке English, русский; выбрана ровно одна. */
internal fun languageOptions(current: UiLanguage): List<LanguageOptionState> = listOf(
    LanguageOptionState(
        labelRes = R.string.settings_language_english,
        descRes = R.string.settings_language_english_desc,
        language = UiLanguage.ENGLISH,
        selected = current == UiLanguage.ENGLISH,
    ),
    LanguageOptionState(
        labelRes = R.string.settings_language_russian,
        descRes = R.string.settings_language_russian_desc,
        language = UiLanguage.RUSSIAN,
        selected = current == UiLanguage.RUSSIAN,
    ),
)

@Composable
private fun LanguageOption(
    labelRes: Int,
    descRes: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .bouncyClickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(labelRes),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            )
            Text(
                text = stringResource(descRes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (selected) {
            BunnyIcon(
                imageVector = ChatIcons.Check,
                contentDescription = null,
                modifier = Modifier.size(BunnyIconSize.Medium),
            )
        }
    }
}
