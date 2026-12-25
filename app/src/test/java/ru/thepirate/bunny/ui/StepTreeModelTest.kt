package ru.thepirate.bunny.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Построение дерева шагов: плоский список, вложенность, свёрнутые и раскрытые узлы. */
class StepTreeModelTest {
    private fun step(
        id: String,
        kind: StepKind = StepKind.READ,
        detail: String? = "notes.txt",
        detailText: String? = null,
        children: List<ActivityStep> = emptyList(),
    ) = ActivityStep(
        kind = kind,
        detail = detail,
        status = ActivityStatus.DONE,
        id = id,
        detailText = detailText,
        children = children,
    )

    @Test
    fun flatListGivesOneBranchPerStepFromCommonTrunk() {
        val steps = listOf(step("s1"), step("s2"), step("s3"))
        val tree = buildStepsTree(steps)
        assertEquals(3, tree.size)
        assertTrue(tree.all { it is StepNode.Step })
        assertEquals(listOf("s1", "s2", "s3"), tree.map { it.key })
        assertTrue("свёрнутые шаги без потомков", tree.all { it.children.isEmpty() })
        val rows = flattenStepTree(tree)
        assertEquals(listOf(0, 0, 0), rows.map { it.depth })
        assertEquals("уголок только у последнего шага", listOf(false, false, true), rows.map { it.isLast })
        assertTrue(rows.all { it.guides.isEmpty() })
    }

    @Test
    fun expandedStepMakesDetailLinesItsChildren() {
        val steps = listOf(step("s1", detailText = "First line\nSecond line"), step("s2"))
        val closed = buildStepsTree(steps)
        assertFalse((closed[0] as StepNode.Step).expanded)
        assertTrue(closed[0].children.isEmpty())
        val open = buildStepsTree(steps, setOf("s1"))
        val first = open[0] as StepNode.Step
        assertTrue(first.expanded)
        assertEquals(2, first.children.size)
        assertEquals(
            listOf("First line", "Second line"),
            first.children.map { (it as StepNode.Detail).text },
        )
        val rows = flattenStepTree(open)
        assertEquals(listOf(0, 1, 1, 0), rows.map { it.depth })
        assertEquals(listOf("s1", "s1/detail-0", "s1/detail-1", "s2"), rows.map { it.key })
        assertEquals(listOf(false, false, true, true), rows.map { it.isLast })
        assertEquals(
            "ствол непоследнего шага идёт через его раскрытое содержание",
            listOf(emptyList(), listOf(0), listOf(0), emptyList()),
            rows.map { it.guides },
        )
    }

    @Test
    fun expandedStepWithoutRealDetailShowsHonestEmptyChild() {
        val steps = listOf(step("s1", detailText = null))
        val tree = buildStepsTree(steps, setOf("s1"))
        val children = tree.single().children
        assertEquals(1, children.size)
        val detail = children.single() as StepNode.Detail
        assertNull("содержание не выдумывается", detail.text)
        assertEquals(1, flattenStepTree(tree).last().depth)
    }

    @Test
    fun nestedStepsGoDeeperAndCarryGuides() {
        val child = step("c1", detailText = "Child detail")
        val steps = listOf(step("s1", children = listOf(child)), step("s2"))
        val tree = buildStepsTree(steps, setOf("s1/c1"))
        val first = tree[0]
        assertEquals("s1/c1", first.children.first().key)
        val rows = flattenStepTree(tree)
        assertEquals(listOf(0, 1, 2, 0), rows.map { it.depth })
        assertEquals(listOf("s1", "s1/c1", "s1/c1/detail-0", "s2"), rows.map { it.key })
        assertEquals(
            "у s1 идёт ствол 0, у c1 нет своего ствола: он последний потомок",
            listOf(emptyList(), listOf(0), listOf(0), emptyList()),
            rows.map { it.guides },
        )
    }

    @Test
    fun blankIdsFallBackToKindIndexAndParentPrefix() {
        val steps = listOf(
            step("", children = listOf(step(""))),
            step(""),
        )
        val tree = buildStepsTree(steps)
        assertEquals(listOf("READ-0", "READ-1"), tree.map { it.key })
        assertEquals("READ-0/READ-0", tree[0].children.single().key)
    }
}
