package ru.thepirate.bunny.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.CloudModel
import ru.thepirate.bunny.data.NONE_THINKING_VARIANT
import ru.thepirate.bunny.data.THINKING_VARIANT
import ru.thepirate.bunny.data.currentEffort
import ru.thepirate.bunny.data.currentThinkingOn
import ru.thepirate.bunny.data.modelHasEffortChoice
import ru.thepirate.bunny.data.modelHasThinkingToggle
import ru.thepirate.bunny.data.withEffort
import ru.thepirate.bunny.data.withThinking

/** Подпись уровня усилий: известные уровни локализованы, незнакомые показываются как пришли. */
@Composable
private fun effortLabel(effort: String): String = when (effort.trim().lowercase()) {
    "default" -> stringResource(R.string.models_effort_default)
    "minimal" -> stringResource(R.string.models_effort_minimal)
    "low" -> stringResource(R.string.models_effort_low)
    "medium" -> stringResource(R.string.models_effort_medium)
    "high" -> stringResource(R.string.models_effort_high)
    else -> effort
}

/** Подпись варианта из ответа ПК: thinking/none-thinking локализованы, остальное как пришло. */
@Composable
fun variantLabel(variant: String?): String? {
    val raw = variant?.trim().orEmpty()
    return when {
        raw.isEmpty() -> null
        raw == THINKING_VARIANT -> stringResource(R.string.models_reasoning_on)
        raw == NONE_THINKING_VARIANT -> stringResource(R.string.models_reasoning_off)
        else -> raw
    }
}

/** Текущее состояние рассуждений выбранной модели для подписи под именем. */
@Composable
fun modelReasoningLabel(model: CloudModel): String? {
    return when {
        modelHasEffortChoice(model) -> currentEffort(model)?.let { effortLabel(it) }
        modelHasThinkingToggle(model) -> when (currentThinkingOn(model)) {
            true -> stringResource(R.string.models_reasoning_on)
            false -> stringResource(R.string.models_reasoning_off)
            null -> null
        }
        else -> variantLabel(model.variant)
    }
}

/** Выбор рассуждений у выбранной модели: усилия, переключатель или ничего. */
@Composable
fun ReasoningSelector(
    model: CloudModel,
    enabled: Boolean,
    onSelect: (CloudModel) -> Unit,
    modifier: Modifier = Modifier,
) {
    val effortChoice = modelHasEffortChoice(model)
    val toggle = !effortChoice && modelHasThinkingToggle(model)
    if (!effortChoice && !toggle) return
    Column(modifier = modifier.fillMaxWidth()) {
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.models_reasoning_title),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (effortChoice) {
                val current = currentEffort(model)
                model.effortOptions.forEach { effort ->
                    val selected = effort == current
                    ReasoningChip(
                        text = effortLabel(effort),
                        selected = selected,
                        enabled = enabled && !selected,
                        onClick = { onSelect(withEffort(model, effort)) },
                    )
                }
            } else {
                val on = currentThinkingOn(model)
                ReasoningChip(
                    text = stringResource(R.string.models_reasoning_off),
                    selected = on == false,
                    enabled = enabled && on != false,
                    onClick = { onSelect(withThinking(model, on = false)) },
                )
                ReasoningChip(
                    text = stringResource(R.string.models_reasoning_on),
                    selected = on == true,
                    enabled = enabled && on != true,
                    onClick = { onSelect(withThinking(model, on = true)) },
                )
            }
        }
    }
}

@Composable
private fun ReasoningChip(
    text: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val container = if (selected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val content = if (selected) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    Row(
        modifier = Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(container)
            .bouncyClickable(enabled = enabled, scaleDown = 0.96f, onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selected) {
            Icon(
                imageVector = ChatIcons.Check,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = content,
            )
            Spacer(Modifier.width(5.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = content,
            maxLines = 1,
        )
    }
}
