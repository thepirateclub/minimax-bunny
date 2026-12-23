package ru.thepirate.bunny.ui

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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
    val name: String,
    val icon: ImageVector,
    val colorIcon: Boolean = false,
)

private val menuIcons = listOf(
    IconEntry("Carrot", ChatIcons.Carrot, colorIcon = true),
    IconEntry("Chats", ChatIcons.Chats),
    IconEntry("Workbench", ChatIcons.Workbench),
    IconEntry("Tasks", ChatIcons.Tasks),
    IconEntry("Settings", ChatIcons.Settings),
    IconEntry("Grid", ChatIcons.Grid),
    IconEntry("Menu", ChatIcons.Menu),
    IconEntry("Back", ChatIcons.Back),
    IconEntry("Chevron", ChatIcons.ChevronRight),
    IconEntry("Tune", ChatIcons.Tune),
    IconEntry("Calendar", ChatIcons.Calendar),
    IconEntry("Link", ChatIcons.Link),
)

private val actionIcons = listOf(
    IconEntry("Add", ChatIcons.Add),
    IconEntry("Send", ChatIcons.ArrowUp),
    IconEntry("Stop", ChatIcons.Stop),
    IconEntry("Close", ChatIcons.Close),
    IconEntry("Copy", ChatIcons.Copy),
    IconEntry("Refresh", ChatIcons.Refresh),
    IconEntry("Check", ChatIcons.Check),
    IconEntry("Play", ChatIcons.Play),
    IconEntry("Alert", ChatIcons.Alert),
    IconEntry("Inbox", ChatIcons.Inbox),
    IconEntry("Monitor", ChatIcons.Monitor),
    IconEntry("OpenLink", ChatIcons.OpenLink),
)

private val activityIcons = listOf(
    IconEntry("Tool", ChatIcons.Tool),
    IconEntry("Edit", ChatIcons.Edit),
    IconEntry("Agent", ChatIcons.Agent),
    IconEntry("Skill", ChatIcons.Skill),
    IconEntry("Globe", ChatIcons.Globe),
    IconEntry("Sparkle", ChatIcons.Sparkle),
    IconEntry("View", ChatIcons.View),
    IconEntry("Terminal", ChatIcons.Terminal),
)

private val sampleSizes = listOf(16, 20, 24, 32, 48)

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
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CarrotSample("24 dp", size = 24.dp, background = MaterialTheme.colorScheme.surface, border = true)
        CarrotSample("32 dp", size = 32.dp, background = MaterialTheme.colorScheme.primaryContainer, border = false)
        CarrotSample("48 dp", size = 48.dp, background = MaterialTheme.colorScheme.tertiaryContainer, border = false)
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
                modifier = Modifier.size(size),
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
                        text = entry.name,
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
        SizeRow("Carrot", ChatIcons.Carrot, colorIcon = true)
        SizeRow("Back", ChatIcons.Back)
        SizeRow("Menu", ChatIcons.Menu)
        SizeRow("Send", ChatIcons.ArrowUp)
        SizeRow("Stop", ChatIcons.Stop)
        SizeRow("Alert", ChatIcons.Alert)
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
        )
        Text(
            text = stringResource(R.string.icon_check_demo_results),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        OutcomeCard(
            outcome = MessageOutcome.DONE,
            timeText = stringResource(R.string.chat_answer_time_seconds, 8),
            onCopy = {},
            onWriteMore = {},
            onOpenResult = {},
        )
        OutcomeCard(
            outcome = MessageOutcome.FAILED,
            detail = stringResource(R.string.icon_check_error_text),
            onRepeat = {},
            onWriteMore = {},
        )
        OutcomeCard(
            outcome = MessageOutcome.STOPPED,
            timeText = stringResource(R.string.chat_answer_time_seconds, 5),
            onRepeat = {},
            onWriteMore = {},
        )
    }
}
