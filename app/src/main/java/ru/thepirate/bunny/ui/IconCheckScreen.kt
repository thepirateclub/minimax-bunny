package ru.thepirate.bunny.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.ChatMessage
import ru.thepirate.bunny.data.ChatToolCall
import ru.thepirate.bunny.data.MessageOutcome

private data class IconEntry(
    @param:StringRes val nameRes: Int,
    val icon: ImageVector,
    val colorIcon: Boolean = false,
)

private val menuIcons = listOf(
    IconEntry(R.string.icon_name_carrot, ChatIcons.Carrot, colorIcon = true),
    IconEntry(R.string.icon_name_chats, ChatIcons.Chats),
    IconEntry(R.string.icon_name_projects, ChatIcons.Projects),
    IconEntry(R.string.icon_name_history, ChatIcons.History),
    IconEntry(R.string.icon_name_tasks, ChatIcons.Tasks),
    IconEntry(R.string.icon_name_settings, ChatIcons.Settings),
    IconEntry(R.string.icon_name_grid, ChatIcons.Grid),
    IconEntry(R.string.icon_name_menu, ChatIcons.Menu),
    IconEntry(R.string.icon_name_back, ChatIcons.Back),
    IconEntry(R.string.icon_name_chevron, ChatIcons.ChevronRight),
    IconEntry(R.string.icon_name_chevron_down, ChatIcons.ChevronDown),
    IconEntry(R.string.icon_name_tune, ChatIcons.Tune),
    IconEntry(R.string.icon_name_calendar, ChatIcons.Calendar),
    IconEntry(R.string.icon_name_link, ChatIcons.Link),
)

private val actionIcons = listOf(
    IconEntry(R.string.icon_name_add, ChatIcons.Add),
    IconEntry(R.string.icon_name_send, ChatIcons.ArrowUp),
    IconEntry(R.string.icon_name_stop, ChatIcons.Stop),
    IconEntry(R.string.icon_name_close, ChatIcons.Close),
    IconEntry(R.string.icon_name_search, ChatIcons.Search),
    IconEntry(R.string.icon_name_copy, ChatIcons.Copy),
    IconEntry(R.string.icon_name_refresh, ChatIcons.Refresh),
    IconEntry(R.string.icon_name_check, ChatIcons.Check),
    IconEntry(R.string.icon_name_play, ChatIcons.Play),
    IconEntry(R.string.icon_name_alert, ChatIcons.Alert),
    IconEntry(R.string.icon_name_inbox, ChatIcons.Inbox),
    IconEntry(R.string.icon_name_monitor, ChatIcons.Monitor),
    IconEntry(R.string.icon_name_open_link, ChatIcons.OpenLink),
    IconEntry(R.string.icon_name_lock, ChatIcons.Lock),
    IconEntry(R.string.icon_name_help, ChatIcons.Help),
)

private val activityIcons = listOf(
    IconEntry(R.string.icon_name_tool, ChatIcons.Tool),
    IconEntry(R.string.icon_name_edit, ChatIcons.Edit),
    IconEntry(R.string.icon_name_agent, ChatIcons.Agent),
    IconEntry(R.string.icon_name_skill, ChatIcons.Skill),
    IconEntry(R.string.icon_name_globe, ChatIcons.Globe),
    IconEntry(R.string.icon_name_sparkle, ChatIcons.Sparkle),
    IconEntry(R.string.icon_name_view, ChatIcons.View),
    IconEntry(R.string.icon_name_terminal, ChatIcons.Terminal),
)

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
        SectionTitle(stringResource(R.string.icon_check_section_menu))
        IconGrid(menuIcons, 24.dp)
        SectionTitle(stringResource(R.string.icon_check_section_actions))
        IconGrid(actionIcons, 20.dp)
        SectionTitle(stringResource(R.string.icon_check_section_activity))
        IconGrid(activityIcons, 16.dp)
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
            Icon(
                imageVector = ChatIcons.Carrot,
                contentDescription = null,
                modifier = Modifier.size(size).testTag(CARROT_SAMPLE_TAG),
                tint = Color.Unspecified,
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
private fun IconGrid(items: List<IconEntry>, iconSize: Dp) {
    items.chunked(4).forEach { rowItems ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            rowItems.forEach { entry ->
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(58.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(
                                imageVector = entry.icon,
                                contentDescription = null,
                                modifier = Modifier.size(iconSize),
                                tint = if (entry.colorIcon) Color.Unspecified else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = stringResource(entry.nameRes),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
            repeat(4 - rowItems.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun SizeShowcase() {
    BunnyCard(
        modifier = Modifier.fillMaxWidth(),
        padding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
    ) {
        SizeRow(stringResource(R.string.icon_name_carrot), ChatIcons.Carrot, colorIcon = true)
        SizeRow(stringResource(R.string.icon_name_back), ChatIcons.Back)
        SizeRow(stringResource(R.string.icon_name_menu), ChatIcons.Menu)
        SizeRow(stringResource(R.string.icon_name_send), ChatIcons.ArrowUp)
        SizeRow(stringResource(R.string.icon_name_stop), ChatIcons.Stop)
        SizeRow(stringResource(R.string.icon_name_alert), ChatIcons.Alert)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BackgroundSample(stringResource(R.string.icon_check_bg_surface), MaterialTheme.colorScheme.surface, MaterialTheme.colorScheme.onSurface)
            BackgroundSample(stringResource(R.string.icon_check_bg_variant), MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurface)
            BackgroundSample(stringResource(R.string.icon_check_bg_primary), MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary)
        }
    }
}

@Composable
private fun SizeRow(name: String, icon: ImageVector, colorIcon: Boolean = false) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(56.dp),
        )
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            sampleSizes.forEach { s ->
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(s.dp),
                    tint = if (colorIcon) Color.Unspecified else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
private fun RowScope.BackgroundSample(label: String, background: Color, contentColor: Color) {
    Column(
        modifier = Modifier.weight(1f),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp),
            shape = RoundedCornerShape(12.dp),
            color = background,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(ChatIcons.Menu, null, Modifier.size(18.dp), tint = contentColor)
                Spacer(Modifier.width(8.dp))
                Icon(ChatIcons.Back, null, Modifier.size(18.dp), tint = contentColor)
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
