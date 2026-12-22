package ru.thepirate.bunny.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.ChatUiController
import ru.thepirate.bunny.data.ConversationState
import ru.thepirate.bunny.data.ModelPicker
import ru.thepirate.bunny.data.ModelsUiState

/** Нижняя плашка ввода: поле, плюс, список чатов, выбор модели, отправка и подпись. */
@Composable
fun ChatInputBar(
    chat: ChatUiController,
    modelPicker: ModelPicker?,
    key: String,
    sessionId: String?,
    state: ConversationState,
    enabled: Boolean,
    onOpenChats: (() -> Unit)?,
    onNewChat: (() -> Unit)?,
) {
    val canSend = enabled && state.draft.isNotBlank() && !state.sending
    val send: () -> Unit = { if (canSend) chat.sendMessage(key, sessionId) }
    Column(modifier = Modifier.fillMaxWidth()) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(modifier = Modifier.padding(top = 6.dp, bottom = 6.dp)) {
                BasicTextField(
                    value = state.draft,
                    onValueChange = { chat.updateDraft(key, it) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    enabled = enabled && !state.sending,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    maxLines = 5,
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { send() }),
                    decorationBox = { inner ->
                        Box(contentAlignment = Alignment.TopStart) {
                            if (state.draft.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.chat_input_placeholder),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                            inner()
                        }
                    },
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (onNewChat != null) {
                        NewChatMenu(enabled = enabled && !state.sending, onNewChat = onNewChat)
                    }
                    if (onOpenChats != null) {
                        RoundIconButton(
                            icon = ChatIcons.Chats,
                            description = stringResource(R.string.chat_chats_button),
                            onClick = onOpenChats,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    if (modelPicker != null) {
                        ModelSelector(modelPicker, state.sending)
                    }
                    Spacer(Modifier.width(4.dp))
                    SendStopButton(
                        sending = state.sending,
                        canSend = canSend,
                        onSend = send,
                        onStop = { chat.stop(key) },
                    )
                }
            }
        }
        Text(
            text = stringResource(R.string.chat_ai_caption),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = 6.dp, bottom = 8.dp),
        )
    }
}

@Composable
private fun NewChatMenu(enabled: Boolean, onNewChat: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        RoundIconButton(
            icon = ChatIcons.Add,
            description = stringResource(R.string.chat_new_chat),
            onClick = { expanded = true },
            enabled = enabled,
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.chat_new_chat)) },
                onClick = {
                    expanded = false
                    onNewChat()
                },
            )
        }
    }
}

@Composable
private fun RoundIconButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            modifier = Modifier.size(20.dp),
            tint = if (enabled) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
            },
        )
    }
}

@Composable
private fun SendStopButton(
    sending: Boolean,
    canSend: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit,
) {
    val active = sending || canSend
    val background = if (active) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
    }
    val tint = if (active) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
    }
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(background)
            .clickable(enabled = active) { if (sending) onStop() else onSend() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (sending) ChatIcons.Stop else ChatIcons.ArrowUp,
            contentDescription = stringResource(if (sending) R.string.chat_stop else R.string.chat_send),
            modifier = Modifier.size(if (sending) 16.dp else 20.dp),
            tint = tint,
        )
    }
}

@Composable
private fun ModelSelector(picker: ModelPicker, sending: Boolean) {
    val state = picker.modelsState
    val selected = picker.selectedModel
    var expanded by remember { mutableStateOf(false) }
    LaunchedEffect(sending) {
        if (sending) expanded = false
    }
    val label = when {
        state is ModelsUiState.Loading -> stringResource(R.string.chat_model_loading)
        selected != null -> selected.displayName
        else -> stringResource(R.string.chat_model_default)
    }
    Box {
        TextButton(
            onClick = { expanded = true },
            enabled = state !is ModelsUiState.Loading && !sending,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
            modifier = Modifier.height(36.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 140.dp),
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            when (state) {
                ModelsUiState.Idle -> {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.chat_model_loading)) },
                        onClick = { picker.loadModels() },
                    )
                }

                ModelsUiState.Loading -> {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.chat_model_loading)) },
                        onClick = {},
                    )
                }

                is ModelsUiState.Failed -> {
                    DropdownMenuItem(
                        text = { Text(errorText(state.error)) },
                        onClick = { picker.loadModels() },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.chat_retry)) },
                        onClick = { picker.loadModels() },
                    )
                }

                is ModelsUiState.Ready -> {
                    if (state.models.isEmpty()) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.chat_model_default)) },
                            onClick = { expanded = false },
                        )
                    }
                    state.models.forEach { model ->
                        val isSelected = selected != null &&
                            selected.providerId == model.providerId &&
                            selected.modelId == model.modelId
                        DropdownMenuItem(
                            text = { Text(model.displayName) },
                            onClick = {
                                picker.selectModel(model)
                                expanded = false
                            },
                            enabled = !sending,
                            trailingIcon = if (isSelected) {
                                { Text(stringResource(R.string.chat_model_selected)) }
                            } else {
                                null
                            },
                        )
                    }
                }
            }
        }
    }
}
