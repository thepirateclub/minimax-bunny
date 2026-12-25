package ru.thepirate.bunny.ui

/** Узел дерева шагов: сам шаг или строка его раскрытого содержания. */
sealed interface StepNode {
    val key: String
    val children: List<StepNode>

    data class Step(
        override val key: String,
        val step: ActivityStep,
        val expanded: Boolean,
        override val children: List<StepNode> = emptyList(),
    ) : StepNode

    data class Detail(
        override val key: String,
        val text: String?,
    ) : StepNode {
        override val children: List<StepNode> get() = emptyList()
    }
}

/** Ключ шага в дереве: id, а при пустом id вид и номер в списке. */
internal fun stepTreeKey(step: ActivityStep, index: Int, prefix: String = ""): String =
    prefix + step.id.ifBlank { step.kind.name + "-" + index }

/**
 * Дерево из списка шагов. Данные шагов плоские: родителя с сервера у шага нет,
 * поэтому ствол один, а потомками шага становятся раскрытые строки его
 * содержания и вложенные шаги из [ActivityStep.children], если они есть.
 * Свёрнутый шаг потомков содержания не получает; раскрытый шаг без реального
 * содержания получает честный потомок с text = null: текст подставит интерфейс.
 */
fun buildStepsTree(
    steps: List<ActivityStep>,
    expandedKeys: Set<String> = emptySet(),
): List<StepNode> = buildStepLevel(steps, expandedKeys, prefix = "")

private fun buildStepLevel(
    steps: List<ActivityStep>,
    expandedKeys: Set<String>,
    prefix: String,
): List<StepNode> = steps.mapIndexed { index, step ->
    val key = stepTreeKey(step, index, prefix)
    val expanded = key in expandedKeys
    val children = ArrayList<StepNode>()
    if (expanded) {
        val lines = stepDetailLines(step)
        if (lines.isEmpty()) {
            children += StepNode.Detail(key + "/detail-none", null)
        } else {
            lines.forEachIndexed { lineIndex, line ->
                children += StepNode.Detail(key + "/detail-" + lineIndex, line)
            }
        }
    }
    if (step.children.isNotEmpty()) {
        children += buildStepLevel(step.children, expandedKeys, key + "/")
    }
    StepNode.Step(key = key, step = step, expanded = expanded, children = children)
}

/**
 * Строка дерева для отрисовки: глубина, последний ли он у родителя и какие
 * стволы предков продолжаются через эту строку к следующим веткам.
 */
data class StepTreeRow(
    val key: String,
    val node: StepNode,
    val depth: Int,
    val isLast: Boolean,
    val guides: List<Int>,
)

/** Разворачивает дерево в строки сверху вниз, сохраняя глубину и направляющие стволы. */
fun flattenStepTree(nodes: List<StepNode>): List<StepTreeRow> {
    val rows = ArrayList<StepTreeRow>()
    fun walk(level: List<StepNode>, depth: Int, guides: List<Int>) {
        level.forEachIndexed { index, node ->
            val isLast = index == level.lastIndex
            rows += StepTreeRow(
                key = node.key,
                node = node,
                depth = depth,
                isLast = isLast,
                guides = guides,
            )
            if (node.children.isNotEmpty()) {
                val childGuides = if (isLast) guides else guides + depth
                walk(node.children, depth + 1, childGuides)
            }
        }
    }
    walk(nodes, 0, emptyList())
    return rows
}
