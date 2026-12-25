package ru.thepirate.bunny.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ru.thepirate.bunny.R

/** Геометрия дерева шагов: ствол, отступ уровня, длина ветки и зазор до текста. */
internal val StepTreeRailStart: Dp = 8.dp
internal val StepTreeIndent: Dp = 20.dp
internal val StepTreeBranch: Dp = 12.dp
internal val StepTreeGap: Dp = 6.dp
internal val StepTreeIconColumn: Dp = 22.dp
internal val StepTreeLineWidth: Dp = 1.5.dp

private fun stepContentStart(depth: Int): Dp =
    StepTreeRailStart + StepTreeIndent * depth + StepTreeBranch + StepTreeGap

/** Колонка текста шага и строки содержания: после иконки и зазора до подписи. */
private fun stepLabelStart(depth: Int): Dp = stepContentStart(depth) + StepTreeIconColumn

private fun railOffset(depth: Int): Dp = StepTreeRailStart + StepTreeIndent * depth

/** Ствол от строки-корня «Show/Hide completed steps» вниз к первому шагу. */
@Composable
internal fun StepTreeRootStem(modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.outline
    val stroke = with(LocalDensity.current) { StepTreeLineWidth.toPx() }
    val x = with(LocalDensity.current) { StepTreeRailStart.toPx() }
    Canvas(modifier = modifier) {
        drawLine(
            color = color,
            start = Offset(x, size.height / 2f),
            end = Offset(x, size.height),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}

/** Дерево шагов: каждый шаг на своей ветке от общего ствола, раскрытое содержание и подшаги глубже. */
@Composable
fun StepTree(
    nodes: List<StepNode>,
    expandedKeys: Set<String>,
    onToggle: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val rows = remember(nodes) { flattenStepTree(nodes) }
    Column(modifier = modifier.fillMaxWidth()) {
        rows.forEach { row ->
            key(row.key) {
                when (val node = row.node) {
                    is StepNode.Step -> StepTreeStepRow(
                        row = row,
                        node = node,
                        expanded = node.key in expandedKeys,
                        onToggle = { onToggle(node.key) },
                    )
                    is StepNode.Detail -> StepTreeDetailRow(row = row, node = node)
                }
            }
        }
    }
}

@Composable
private fun StepTreeStepRow(
    row: StepTreeRow,
    node: StepNode.Step,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val step = node.step
    val failed = step.status == ActivityStatus.FAILED
    val tint = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    val label = stepLabel(step)
    val actionText = stringResource(if (expanded) R.string.step_detail_collapse else R.string.step_detail_expand)
    val stateText = stringResource(if (expanded) R.string.step_detail_expanded else R.string.step_detail_collapsed)
    val spoken = label + ". " + stateText + ". " + actionText
    val start = stepContentStart(row.depth)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onToggle)
            .semantics {
                contentDescription = spoken
                stateDescription = stateText
            },
    ) {
        StepTreeGutter(row = row, modifier = Modifier.matchParentSize())
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = start, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (failed) ChatIcons.Alert else step.kind.icon,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = tint,
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = tint,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(4.dp))
            Icon(
                imageVector = if (expanded) ChatIcons.ChevronDown else ChatIcons.ChevronRight,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = tint,
            )
        }
    }
}

@Composable
private fun StepTreeDetailRow(row: StepTreeRow, node: StepNode.Detail) {
    val start = stepLabelStart(row.depth)
    Box(modifier = Modifier.fillMaxWidth()) {
        StepTreeGutter(row = row, modifier = Modifier.matchParentSize())
        Text(
            text = node.text ?: stringResource(R.string.step_detail_none),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = start, top = 3.dp, bottom = 3.dp),
        )
    }
}

/** Ветки строки: направляющие стволы предков, свой уголок или тройник и ветка к тексту. */
@Composable
private fun StepTreeGutter(row: StepTreeRow, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.outline
    val density = LocalDensity.current
    val stroke = with(density) { StepTreeLineWidth.toPx() }
    val startPx = with(density) { StepTreeRailStart.toPx() }
    val indentPx = with(density) { StepTreeIndent.toPx() }
    val branchPx = with(density) { StepTreeBranch.toPx() }
    val detailReach = with(density) { (StepTreeBranch + StepTreeIconColumn).toPx() }
    val rowRail = with(density) { railOffset(row.depth).toPx() }
    Canvas(modifier = modifier) {
        val centerY = size.height / 2f
        row.guides.forEach { depth ->
            val x = startPx + indentPx * depth
            drawLine(
                color = color,
                start = Offset(x, 0f),
                end = Offset(x, size.height),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
        }
        val verticalEnd = if (row.isLast) centerY else size.height
        drawLine(
            color = color,
            start = Offset(rowRail, 0f),
            end = Offset(rowRail, verticalEnd),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        val reach = if (row.node is StepNode.Detail) detailReach else branchPx
        drawLine(
            color = color,
            start = Offset(rowRail, centerY),
            end = Offset(rowRail + reach, centerY),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}
