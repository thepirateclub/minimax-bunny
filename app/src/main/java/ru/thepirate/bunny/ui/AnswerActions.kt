package ru.thepirate.bunny.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.MessageOutcome

/** Какие действия под ответом реально доступны в текущем состоянии переписки. */
data class AnswerActions(
    val canCopy: Boolean,
    val canAgain: Boolean,
    val canRetry: Boolean,
    val canWriteMore: Boolean,
    val canOpenResult: Boolean,
)

/**
 * Правила доступности действий под сообщением:
 * копирование - только у готового текста ответа;
 * «Ещё раз» - только у последнего ответа, когда перезапрос поддерживается и не дублирует
 * «Повторить» после ошибки или остановки;
 * «Повторить», «Написать ещё» и «Открыть результат» - только у последнего ответа, пока идёт ответ.
 */
fun answerActions(
    role: String,
    hasText: Boolean,
    streaming: Boolean,
    outcome: MessageOutcome?,
    isLatest: Boolean,
    sending: Boolean,
    hasPrecedingUser: Boolean,
    supportsRegenerate: Boolean,
    hasLink: Boolean,
    preparing: Boolean = false,
): AnswerActions {
    val settled = role == "assistant" && !streaming && !preparing
    val canAct = isLatest && !sending
    val outcomeFailed = outcome == MessageOutcome.FAILED || outcome == MessageOutcome.STOPPED
    val outcomeEmpty = outcome == MessageOutcome.NO_ANSWER
    val blocksActions = outcomeFailed || outcomeEmpty
    return AnswerActions(
        canCopy = settled && hasText,
        canAgain = settled && !blocksActions && supportsRegenerate &&
            canAct && hasPrecedingUser,
        canRetry = settled && outcomeFailed && canAct,
        canWriteMore = settled && outcome != null && !outcomeEmpty && hasText && canAct,
        canOpenResult = settled && outcome != null && !outcomeEmpty && canAct && hasLink,
    )
}

/**
 * Итог, который реально показывается под сообщением: «Готово» невозможно без видимого текста,
 * а пустой последний ответ честно показывается как «Ответа нет».
 */
fun shownOutcome(
    role: String,
    streaming: Boolean,
    outcome: MessageOutcome?,
    hasText: Boolean,
    isLatest: Boolean,
    preparing: Boolean = false,
): MessageOutcome? {
    if (role != "assistant" || streaming || preparing) return null
    val normalized = when {
        outcome == MessageOutcome.DONE && !hasText -> if (isLatest) MessageOutcome.NO_ANSWER else null
        outcome == null && isLatest && !hasText -> MessageOutcome.NO_ANSWER
        else -> outcome
    }
    return when {
        normalized == null -> null
        isLatest -> normalized
        normalized == MessageOutcome.DONE || normalized == MessageOutcome.NO_ANSWER -> null
        else -> normalized
    }
}

/** Состояние поля ввода: что можно нажать прямо сейчас. */
data class ChatInputState(
    val canSend: Boolean,
    val canStop: Boolean,
    val canNewChat: Boolean,
)

/** Доступность отправки, остановки и нового чата без догадок по иконкам. */
fun chatInputState(enabled: Boolean, draft: String, sending: Boolean): ChatInputState =
    ChatInputState(
        canSend = enabled && draft.isNotBlank() && !sending,
        canStop = sending,
        canNewChat = enabled && !sending,
    )

/** Строка ожидания ответа при открытии истории: карточка «Ответа нет» ещё не показывается. */
@Composable
internal fun AnswerPreparingRow(modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        TypingDots(dotSize = 5.dp)
        Spacer(Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.chat_wait_answering),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Действия под обычным ответом без карточки итога: подписи вместо иконок-загадок. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AssistantActions(
    content: String,
    canCopy: Boolean,
    canAgain: Boolean,
    durationMs: Long?,
    onRegenerate: () -> Unit,
) {
    val context = LocalContext.current
    val duration = durationMs?.takeIf { it >= 0 }
    if (!canCopy && !canAgain && duration == null) return
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (canCopy) {
            ActionChip(
                text = stringResource(R.string.chat_action_copy),
                icon = ChatIcons.Copy,
                container = MaterialTheme.colorScheme.surfaceVariant,
                content = MaterialTheme.colorScheme.onSurfaceVariant,
                onClick = { copyAnswer(context, content) },
            )
        }
        if (canAgain) {
            ActionChip(
                text = stringResource(R.string.chat_action_regenerate),
                icon = ChatIcons.Refresh,
                container = MaterialTheme.colorScheme.surfaceVariant,
                content = MaterialTheme.colorScheme.onSurfaceVariant,
                onClick = onRegenerate,
            )
        }
        if (duration != null) {
            Box(
                modifier = Modifier.height(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = formatAnswerTime(duration),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
