package ru.thepirate.bunny.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.ChatUiController
import ru.thepirate.bunny.data.ConversationState

/** Нижняя плашка ввода: поле, прямой «Новый чат», отправка или остановка и подпись. */
@Composable
fun ChatInputBar(
    chat: ChatUiController,
    key: String,
    sessionId: String?,
    state: ConversationState,
    enabled: Boolean,
    onNewChat: (() -> Unit)?,
    turnUi: TurnUi = TurnUi(),
    onGameOpenChange: (Boolean, Boolean) -> Unit = { _, _ -> },
    festive: Boolean = true,
) {
    val controls = chatInputState(
        enabled = enabled,
        draft = state.draft,
        sending = state.sending,
        hasAttachments = state.pendingAttachments.isNotEmpty(),
    )
    val send: () -> Unit = { if (controls.canSend) chat.sendMessage(key, sessionId) }
    val borderColor by animateColorAsState(
        targetValue = if (state.draft.isNotBlank() || state.pendingAttachments.isNotEmpty()) {
            bunnyActiveOutlineColor()
        } else {
            bunnyOutlineColor()
        },
        animationSpec = tween(200),
        label = "inputBorder",
    )
    Column(modifier = Modifier.fillMaxWidth()) {
        ChatGameEasterEgg(
            chatKey = key,
            state = state,
            enabled = enabled,
            turnUi = turnUi,
            onGameOpenChange = onGameOpenChange,
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = bunnyHairlineBorder(borderColor),
            ) {
                Column(modifier = Modifier.padding(top = 8.dp, bottom = 8.dp)) {
                    PendingAttachmentChips(
                        attachments = state.pendingAttachments,
                        enabled = enabled && !state.sending,
                        onRemove = { id -> chat.removeAttachment(key, id) },
                    )
                    val attachmentError = state.attachmentError
                    if (attachmentError != null) {
                        Text(
                            text = errorText(attachmentError),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 4.dp),
                        )
                    }
                    BasicTextField(
                        value = state.draft,
                        onValueChange = { chat.updateDraft(key, it) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 8.dp),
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
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (chat.supportsAttachments) {
                            AttachButton(
                                enabled = enabled && !state.sending,
                                onAttachment = { attachment -> chat.addAttachment(key, attachment) },
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        if (onNewChat != null) {
                            NewChatButton(enabled = controls.canNewChat, onNewChat = onNewChat)
                        }
                        Spacer(Modifier.weight(1f))
                        SendStopButton(
                            canSend = controls.canSend,
                            canStop = controls.canStop,
                            onSend = send,
                            onStop = { if (controls.canStop) chat.stop(key) },
                        )
                    }
                }
            }
            if (festive) {
                ChatContourGarland(
                    modifier = Modifier.matchParentSize(),
                    cornerRadius = 26.dp,
                )
                ChatSnowCap(
                    sending = state.sending,
                    modifier = Modifier.matchParentSize(),
                    cornerRadius = 26.dp,
                    chatKey = key,
                )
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
                .padding(top = 8.dp, bottom = 10.dp),
        )
    }
}

/** Прямая кнопка нового чата с подписью: не выглядит как прикрепление файла. */
@Composable
private fun NewChatButton(enabled: Boolean, onNewChat: () -> Unit) {
    val content = if (enabled) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.45f)
    }
    Row(
        modifier = Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = if (enabled) 0.8f else 0.4f))
            .bouncyClickable(enabled = enabled, scaleDown = 0.94f, onClick = onNewChat)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = ChatIcons.EditMono,
            contentDescription = null,
            modifier = Modifier.size(BunnyIconSize.Small),
            tint = content,
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = stringResource(R.string.chat_new_chat),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = content,
            maxLines = 1,
        )
    }
}

@Composable
private fun SendStopButton(
    canSend: Boolean,
    canStop: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit,
) {
    AnimatedContent(
        targetState = canStop,
        transitionSpec = {
            (fadeIn(tween(140)) + scaleIn(initialScale = 0.85f)) togetherWith
                (fadeOut(tween(100)) + scaleOut(targetScale = 0.85f))
        },
        label = "sendStopButton",
    ) { stopping ->
        if (stopping) {
            StopButton(onStop = onStop)
        } else {
            SendButton(canSend = canSend, onSend = onSend)
        }
    }
}

@Composable
private fun StopButton(onStop: () -> Unit) {
    Row(
        modifier = Modifier
            .height(38.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.tertiary)
            .bouncyClickable(scaleDown = 0.94f, onClick = onStop)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = ChatIcons.StopMono,
            contentDescription = null,
            modifier = Modifier.size(BunnyIconSize.Small),
            tint = MaterialTheme.colorScheme.onTertiary,
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = stringResource(R.string.chat_stop),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onTertiary,
            maxLines = 1,
        )
    }
}

@Composable
private fun SendButton(canSend: Boolean, onSend: () -> Unit) {
    val background by animateColorAsState(
        targetValue = if (canSend) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
        },
        animationSpec = tween(220),
        label = "sendBackground",
    )
    val tint by animateColorAsState(
        targetValue = if (canSend) {
            MaterialTheme.colorScheme.onPrimary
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
            .bouncyClickable(enabled = canSend, scaleDown = 0.88f, onClick = onSend),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = ChatIcons.ArrowUpMono,
            contentDescription = stringResource(R.string.chat_send),
            modifier = Modifier.size(BunnyIconSize.Medium),
            tint = tint,
        )
    }
}
