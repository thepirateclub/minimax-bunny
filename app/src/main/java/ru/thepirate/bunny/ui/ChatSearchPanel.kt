package ru.thepirate.bunny.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.ChatFilterState

/** Поиск по названию и фильтры списка чатов ПК. */
@Composable
internal fun ChatSearchPanel(
    query: String,
    onQueryChange: (String) -> Unit,
    filters: ChatFilterState,
    onMainOnlyChange: (Boolean) -> Unit,
    onRunningOnlyChange: (Boolean) -> Unit,
    onHideServiceChange: (Boolean) -> Unit,
    serviceCount: Int,
    shownCount: Int,
    totalCount: Int,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(stringResource(R.string.chats_search_placeholder)) },
            leadingIcon = {
                BunnyIcon(
                    imageVector = ChatIcons.Search,
                    contentDescription = null,
                    modifier = Modifier.size(BunnyIconSize.Medium),
                )
            },
            trailingIcon = if (query.isNotEmpty()) {
                {
                    IconButton(onClick = { onQueryChange("") }) {
                        BunnyIcon(
                            imageVector = ChatIcons.Close,
                            contentDescription = stringResource(R.string.chats_search_clear),
                            modifier = Modifier.size(BunnyIconSize.Small),
                        )
                    }
                }
            } else {
                null
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        )
        Spacer(Modifier.height(10.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ChatFilterChip(
                label = stringResource(R.string.chats_filter_main),
                selected = filters.mainOnly,
                onClick = { onMainOnlyChange(!filters.mainOnly) },
            )
            ChatFilterChip(
                label = stringResource(R.string.chats_filter_running),
                selected = filters.runningOnly,
                onClick = { onRunningOnlyChange(!filters.runningOnly) },
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            ChatFilterChip(
                label = stringResource(
                    if (filters.hideService) {
                        R.string.chats_filter_show_service
                    } else {
                        R.string.chats_filter_hide_service
                    },
                ),
                selected = filters.hideService,
                onClick = { onHideServiceChange(!filters.hideService) },
            )
        }
        if (filters.isActive) {
            Spacer(Modifier.height(8.dp))
            if (filters.hideService && serviceCount > 0) {
                Text(
                    text = stringResource(R.string.chats_service_hidden_note, serviceCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(2.dp))
            }
            Text(
                text = stringResource(R.string.chats_filtered_count, shownCount, totalCount),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun ChatFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val background = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val foreground = if (selected) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        modifier = Modifier.bouncyClickable(onClick = onClick),
        shape = RoundedCornerShape(50),
        color = background,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selected) {
                Icon(
                    imageVector = ChatIcons.CheckMono,
                    contentDescription = null,
                    modifier = Modifier.size(BunnyIconSize.Small),
                    tint = foreground,
                )
                Spacer(Modifier.size(4.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                color = foreground,
            )
        }
    }
}
