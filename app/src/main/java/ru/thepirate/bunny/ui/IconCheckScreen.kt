package ru.thepirate.bunny.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.ChatMessage
import ru.thepirate.bunny.data.ChatToolCall
import ru.thepirate.bunny.data.MessageOutcome

private val sampleSizes = listOf(16, 20, 24, 32, 48)

/** Метка образцов морковки на витрине: их шесть размеров, включая крупный и тёмный фон. */
internal const val CARROT_SAMPLE_TAG = "carrot-sample"

/** Экран проверки всех иконок и состояний в реальных размерах на реальном фоне. */
@Composable
fun IconCheckScreen() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Text(
            text = stringResource(R.string.icon_check_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
        )
        SectionTitle(stringResource(R.string.icon_check_section_carrot))
        CarrotShowcase()
        IconAtlasSection()
        SectionTitle(stringResource(R.string.icon_check_section_sizes))
        SizeShowcase()
        SectionTitle(stringResource(R.string.icon_check_section_game))
        GameAtlasShowcase()
        SectionTitle(stringResource(R.string.icon_check_section_states))
        StateShowcase()
        Spacer(Modifier.height(24.dp))
    }
}


@Composable
private fun CarrotShowcase() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CarrotSample("16 dp", size = 16.dp, background = MaterialTheme.colorScheme.surface, border = true)
        CarrotSample("24 dp", size = 24.dp, background = MaterialTheme.colorScheme.primaryContainer, border = false)
        CarrotSample("32 dp", size = 32.dp, background = MaterialTheme.colorScheme.tertiaryContainer, border = false)
        CarrotSample("48 dp", size = 48.dp, background = MaterialTheme.colorScheme.surfaceVariant, border = false)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CarrotSample("64 dp", size = 64.dp, background = MaterialTheme.colorScheme.surface, border = true)
        CarrotSample("96 dp", size = 96.dp, background = Color(0xFF1B1B1F), border = false)
    }
}

@Composable
private fun RowScope.CarrotSample(label: String, size: Dp, background: Color, border: Boolean) {
    Surface(
        modifier = Modifier.weight(1f),
        shape = RoundedCornerShape(16.dp),
        color = background,
        border = if (border) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            UiIconImage(
                icon = UiIcon.Picture(R.drawable.game_carrot),
                modifier = Modifier.size(size).testTag(CARROT_SAMPLE_TAG),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SizeShowcase() {
    BunnyCard(
        modifier = Modifier.fillMaxWidth(),
        padding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
    ) {
        SizeRow(stringResource(R.string.icon_name_carrot), UiIcon.Picture(R.drawable.game_carrot))
        SizeRow(stringResource(R.string.icon_name_back), UiIcon.Vector(ChatIcons.Back))
        SizeRow(stringResource(R.string.icon_name_menu), UiIcon.Vector(ChatIcons.Menu))
        SizeRow(stringResource(R.string.icon_name_send), UiIcon.Vector(ChatIcons.ArrowUp))
        SizeRow(stringResource(R.string.icon_name_stop), UiIcon.Vector(ChatIcons.Stop))
        SizeRow(stringResource(R.string.icon_name_alert), UiIcon.Vector(ChatIcons.Alert))
        SizeRow(stringResource(R.string.icon_name_search), UiIcon.Vector(ChatIcons.Search))
        SizeRow(stringResource(R.string.icon_name_file), UiIcon.Vector(ChatIcons.File))
        SizeRow(stringResource(R.string.icon_name_image), UiIcon.Vector(ChatIcons.Image))
        SizeRow(stringResource(R.string.icon_name_check), UiIcon.Vector(ChatIcons.Check))
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BackgroundSample(stringResource(R.string.icon_check_bg_surface), MaterialTheme.colorScheme.surface, MaterialTheme.colorScheme.onSurface, mono = false)
            BackgroundSample(stringResource(R.string.icon_check_bg_variant), MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurface, mono = false)
            BackgroundSample(stringResource(R.string.icon_check_bg_primary), MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary, mono = true)
        }
    }
}

@Composable
private fun SizeRow(name: String, icon: UiIcon) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(116.dp),
        )
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            sampleSizes.forEach { s ->
                UiIconImage(
                    icon = icon,
                    modifier = Modifier.size(s.dp),
                )
            }
        }
    }
}

@Composable
private fun RowScope.BackgroundSample(label: String, background: Color, contentColor: Color, mono: Boolean) {
    Column(
        modifier = Modifier.weight(1f),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp),
            shape = RoundedCornerShape(BunnyRadius.Chip),
            color = background,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (mono) {
                    Icon(ChatIcons.MenuMono, null, Modifier.size(BunnyIconSize.Medium), tint = contentColor)
                    Spacer(Modifier.width(8.dp))
                    Icon(ChatIcons.BackMono, null, Modifier.size(BunnyIconSize.Medium), tint = contentColor)
                } else {
                    BunnyIcon(imageVector = ChatIcons.Menu, modifier = Modifier.size(BunnyIconSize.Medium))
                    Spacer(Modifier.width(8.dp))
                    BunnyIcon(imageVector = ChatIcons.Back, modifier = Modifier.size(BunnyIconSize.Medium))
                }
            }
        }
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun StateShowcase() {
    var demoGameOpen by rememberSaveable { mutableStateOf(false) }
    val demoWait = remember {
        ChatMessage(
            id = "wait-demo",
            role = "assistant",
            content = "",
            thinkingCount = 1,
            toolCalls = listOf(
                ChatToolCall("demo-1", "read_file", "done", "{\"file_path\":\"AGENTS.md\"}"),
                ChatToolCall("demo-2", "edit_file", "done", "{\"file_path\":\"WaitCard.kt\"}"),
                ChatToolCall("demo-3", "bash", "running", "{}"),
            ),
            streaming = true,
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        BunnyCard(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(0.dp)) {
            EmptyState(
                icon = ChatIcons.Inbox,
                title = stringResource(R.string.icon_check_empty_title),
                message = stringResource(R.string.icon_check_empty_text),
            )
        }
        BunnyCard(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(0.dp)) {
            ErrorState(
                message = stringResource(R.string.icon_check_error_text),
                retryLabel = stringResource(R.string.icon_check_retry),
                onRetry = {},
            )
        }
        InlineError(
            message = stringResource(R.string.icon_check_inline_error),
            actionLabel = stringResource(R.string.chat_retry),
            onAction = {},
        )
        Text(
            text = stringResource(R.string.icon_check_demo_wait),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        BunnyWaitCard(
            message = demoWait,
            elapsedOverride = 24,
            averageOverride = 38_000L,
            nowOverrideMs = 0L,
            turnUi = TurnUi(gameOpen = demoGameOpen, gameInWait = true),
            standaloneGamePanel = true,
            onGameOpenChange = { demoGameOpen = it },
        )
        BunnyWaitCard(
            message = demoWait,
            elapsedOverride = 12,
            averageOverride = 0L,
            nowOverrideMs = 0L,
        )
        Text(
            text = stringResource(R.string.icon_check_demo_results),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        OutcomeCard(
            outcome = MessageOutcome.FAILED,
            detail = stringResource(R.string.icon_check_error_text),
            onRepeat = {},
        )
        OutcomeCard(
            outcome = MessageOutcome.STOPPED,
            timeText = stringResource(R.string.chat_answer_time_seconds, 5),
            onRepeat = {},
        )
        OutcomeCard(
            outcome = MessageOutcome.NO_ANSWER,
            detail = stringResource(R.string.result_no_answer_detail),
        )
        Text(
            text = stringResource(R.string.icon_check_demo_steps),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        ActivityLines(
            steps = activitySteps(
                ChatMessage(
                    id = "demo-steps",
                    role = "assistant",
                    content = stringResource(R.string.icon_check_demo_step_answer),
                    toolCalls = listOf(
                        ChatToolCall(
                            "demo-read",
                            "read_file",
                            "done",
                            "{\"file_path\":\"AGENTS.md\"}",
                            stringResource(R.string.icon_check_demo_step_read),
                        ),
                        ChatToolCall(
                            "demo-agent",
                            "task",
                            "done",
                            "{}",
                            stringResource(R.string.icon_check_demo_step_agent),
                        ),
                        ChatToolCall(
                            "demo-other",
                            "custom_step",
                            "done",
                            "{}",
                            null,
                        ),
                    ),
                    outcome = MessageOutcome.DONE,
                ),
            ) + listOf(
                ActivityStep(StepKind.THOUGHT, status = ActivityStatus.DONE, id = "demo-thought", detailText = stringResource(R.string.icon_check_demo_step_thought)),
                ActivityStep(StepKind.OTHER, status = ActivityStatus.DONE, id = "demo-other-step", detailText = null),
            ),
        )
    }
}
