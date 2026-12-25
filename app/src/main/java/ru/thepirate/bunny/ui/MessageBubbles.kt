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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.ChatMessage
import ru.thepirate.bunny.data.ChatUiController
import ru.thepirate.bunny.data.ConversationState
import ru.thepirate.bunny.data.MessageOutcome
import ru.thepirate.bunny.data.ReplyStats
import ru.thepirate.bunny.data.needsAnswerRefresh
import ru.thepirate.bunny.data.UiError

@Composable
internal fun UserBubble(
    message: ChatMessage,
    modifier: Modifier = Modifier,
    onChatLinkClick: (String) -> Unit = {},
) {
    val segments = remember(message.content) { messageSegments(message.content) }
    if (segments.isEmpty() && message.attachments.isEmpty()) return
    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        Surface(
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            shape = RoundedCornerShape(
                topStart = 20.dp,
                topEnd = 20.dp,
                bottomStart = 20.dp,
                bottomEnd = 6.dp,
            ),
            modifier = Modifier.widthIn(max = 320.dp),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (message.attachments.isNotEmpty()) {
                    MessageAttachments(attachments = message.attachments)
                }
                if (segments.isNotEmpty()) {
                    MessageSegmentsView(
                        segments = segments,
                        textColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        onChatLinkClick = onChatLinkClick,
                    )
                }
            }
        }
    }
}

@Composable
internal fun AssistantMessage(
    message: ChatMessage,
    showOutcome: Boolean,
    displayOutcome: MessageOutcome?,
    failureText: String?,
    actions: AnswerActions,
    presentation: AnswerPresentation,
    turnUi: TurnUi,
    onChatLinkClick: (String) -> Unit,
    onGameOpenChange: (Boolean) -> Unit,
    chatAnswers: Map<String, String>,
    localAnswers: MutableMap<String, String>,
    onSendQuestionAnswer: (String) -> Boolean,
    answersEnabled: Boolean,
    isLatest: Boolean,
    preparing: Boolean,
    uploadingAttachments: Boolean = false,
    onRepeat: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val segments = remember(message.content) { messageSegments(message.content) }
    val text = remember(message.content) { displayMessageText(message.content) }
    val questions = remember(message.toolCalls) {
        message.toolCalls.mapNotNull { call -> parseAskUserPrompt(call)?.let { call to it } }
    }
    val steps = if (message.streaming && message.content.isBlank()) {
        emptyList()
    } else {
        activitySteps(message)
    }
    // Игру закрывает только владелец экрана; дочерний эффект игру не трогает.
    Column(modifier = modifier.fillMaxWidth()) {
        if (steps.isNotEmpty()) {
            StepsBlock(steps = steps, live = message.streaming, modifier = Modifier.padding(bottom = 4.dp))
        }
        if (segments.isNotEmpty()) {
            MessageSegmentsView(
                segments = segments,
                textColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth(),
                onChatLinkClick = onChatLinkClick,
            )
        }
        if (message.attachments.isNotEmpty()) {
            MessageAttachments(
                attachments = message.attachments,
                modifier = Modifier.padding(top = if (segments.isNotEmpty()) 8.dp else 0.dp),
            )
        }
        questions.forEach { (call, prompt) ->
            val preAnswers = remember(call.result) {
                answersFromToolResult(call)?.map { if (it.skipped) null else it.answer }.orEmpty()
            }
            QuestionCard(
                prompt = prompt,
                messageId = message.id,
                toolCallId = call.id,
                preAnswers = preAnswers,
                chatAnswers = chatAnswers,
                localAnswers = localAnswers,
                enabled = answersEnabled,
                onAnswer = onSendQuestionAnswer,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        if (message.streaming && uploadingAttachments) {
            AttachmentUploadingRow(modifier = Modifier.padding(top = 4.dp))
        }
        if (message.streaming) {
            if (message.content.isBlank() || gameVisibleWhileWaiting(message.streaming, turnUi.gameOpen)) {
                BunnyWaitCard(
                    message = message,
                    modifier = Modifier.padding(top = 4.dp),
                    turnUi = turnUi,
                    onGameOpenChange = onGameOpenChange,
                )
            } else {
                BunnyTypingRow(message = message)
            }
        } else if (preparing) {
            AnswerPreparingRow(modifier = Modifier.padding(top = 8.dp))
        } else if (showOutcome && displayOutcome != null) {
            val detail = failureText ?: if (displayOutcome == MessageOutcome.NO_ANSWER) {
                stringResource(R.string.result_no_answer_detail)
            } else {
                null
            }
            OutcomeCard(
                outcome = displayOutcome,
                modifier = Modifier.padding(top = 8.dp),
                timeText = presentation.cardTimeMs?.let { formatAnswerTime(it) },
                detail = detail,
                onCopy = if (actions.canCopy && text.isNotBlank()) {
                    { copyAnswer(context, text) }
                } else {
                    null
                },
                onRepeat = if (actions.canRetry) onRepeat else null,
            )
        } else if (segments.isNotEmpty() || steps.isNotEmpty() || message.attachments.isNotEmpty()) {
            AssistantActions(
                content = text,
                canCopy = actions.canCopy && text.isNotBlank(),
                durationMs = message.durationMs,
            )
        }
    }
}

