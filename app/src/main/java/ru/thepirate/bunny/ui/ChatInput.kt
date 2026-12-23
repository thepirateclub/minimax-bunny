package ru.thepirate.bunny.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.ChatUiController
import ru.thepirate.bunny.data.ConversationState

/** Нижняя плашка ввода: поле, плюс (если есть новый чат), круглая кнопка отправки и подпись. */
@Composable
fun ChatInputBar(
    chat: ChatUiController,
    key: String,
    sessionId: String?,
    state: ConversationState,
    enabled: Boolean,
    onNewChat: (() -> Unit)?,
    focusRequest: Int = 0,
) {
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(focusRequest) {
        if (focusRequest > 0 && enabled && !state.sending) {
            focusRequester.requestFocus()
            keyboard?.show()
        }
    }
    val canSend = enabled && state.draft.isNotBlank() && !state.sending
    val send: () -> Unit = { if (canSend) chat.sendMessage(key, sessionId) }
    val borderColor by animateColorAsState(
        targetValue = if (state.draft.isNotBlank()) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.outlineVariant
        },
        animationSpec = tween(200),
        label = "inputBorder",
    )
    Column(modifier = Modifier.fillMaxWidth()) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, borderColor),
            shadowElevation = 1.dp,
        ) {
            Column(modifier = Modifier.padding(top = 6.dp, bottom = 6.dp)) {
                BasicTextField(
                    value = state.draft,
                    onValueChange = { chat.updateDraft(key, it) },
                    modifier = Modifier
                        .focusRequester(focusRequester)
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
                    Spacer(Modifier.weight(1f))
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
                leadingIcon = {
                    Icon(ChatIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                },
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
            .bouncyClickable(enabled = enabled, scaleDown = 0.88f, onClick = onClick),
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
    val background by animateColorAsState(
        targetValue = if (active) {
            if (sending) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
        },
        animationSpec = tween(220),
        label = "sendBackground",
    )
    val tint by animateColorAsState(
        targetValue = if (active) {
            if (sending) MaterialTheme.colorScheme.onTertiary else MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
        },
        animationSpec = tween(220),
        label = "sendTint",
    )
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(background)
            .bouncyClickable(enabled = active, scaleDown = 0.88f) { if (sending) onStop() else onSend() },
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = sending,
            transitionSpec = {
                (fadeIn(tween(140)) + scaleIn(initialScale = 0.7f)) togetherWith
                    (fadeOut(tween(100)) + scaleOut(targetScale = 0.7f))
            },
            label = "sendStopIcon",
        ) { isSending ->
            Icon(
                imageVector = if (isSending) ChatIcons.Stop else ChatIcons.ArrowUp,
                contentDescription = stringResource(if (isSending) R.string.chat_stop else R.string.chat_send),
                modifier = Modifier.size(if (isSending) 16.dp else 20.dp),
                tint = tint,
            )
        }
    }
}
