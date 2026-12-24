package ru.thepirate.bunny.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.ChatMessage
import ru.thepirate.bunny.data.ConversationState
import ru.thepirate.bunny.ui.theme.BunnyTheme

/**
 * Короткий экран 360x640 dp через настоящую композицию чата: игра открыта в пасхалке над полем ввода.
 * Окно приложения на таком экране - 360x548 dp (системные панели 92 dp, снято дампом эмулятора), поэтому карточка
 * игры ограничена высотой окна (308 dp) и прокручивается. После прокрутки карточки до низа видны всё поле и все четыре
 * кнопки стрелок, а свайп по полю двигает героя и карточку не прокручивает.
 * Тест идёт по публичной игре, видимым строкам и геометрии узлов, поэтому переименование композаблов
 * и вынос констант набор не роняют, а крестообразный блок стрелок на коротком экране роняет.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h548dp-xhdpi")
class GameShortScreenTest {
    @get:Rule
    val host = composeHostRule()

    /** Открывает игру кнопкой предложения, как в чате: хост пасхалки, карточка игры, поле и стрелки. */
    private fun startChatWithGame() {
        resetReplyStats()
        val now = System.currentTimeMillis()
        val state = ConversationState(
            messages = listOf(
                ChatMessage(id = "u1", role = "user", content = "Plan a trip", timestampMs = now - 22_000),
                ChatMessage(
                    id = "a1",
                    role = "assistant",
                    content = "Looking at the map",
                    timestampMs = now - 21_000,
                    streaming = true,
                ),
            ),
            historyLoaded = true,
        )
        // Часы автоматические: анимация появления карточки и прокрутка идут по кадрам виртуального времени.
        host.compose.mainClock.autoAdvance = true
        host.compose.setContent {
            BunnyTheme {
                ChatGameEasterEgg(chatKey = "short", state = state, enabled = true)
            }
        }
        host.compose.waitForIdle()
        host.compose.onNodeWithText(host.text(R.string.chat_game_play)).performClick()
        host.compose.waitForIdle()
    }

    /** Прокручиваемая карточка игры: единственный прокручиваемый узел, внутри которого лежит поле. */
    private fun card() = host.compose.onNode(hasScrollAction() and hasAnyDescendant(hasTestTag(GAME_BOARD_TAG)))

    private fun board(): SemanticsNode = host.compose.onNodeWithTag(GAME_BOARD_TAG).fetchSemanticsNode()

    /** Кнопка стрелки: узел с подписью стрелки обязан быть нажимаемой кнопкой, а не голым значком. */
    private fun padButton(dir: GameDir): SemanticsNode {
        val node = host.compose.onNodeWithContentDescription(host.padLabel(dir)).fetchSemanticsNode()
        assertTrue("стрелка $dir должна быть кнопкой", node.config.contains(SemanticsActions.OnClick))
        return node
    }

    private fun scrollCardToBottom() {
        card().performSemanticsAction(SemanticsActions.ScrollBy) { scroll ->
            assertTrue("карточка приняла прокрутку", scroll(0f, SCROLL_TO_BOTTOM_PX))
        }
        host.compose.waitForIdle()
    }

    /**
     * Полные границы узла в координатах корня. Узел, обрезанный прокручиваемой карточкой, отдаёт в boundsInRoot
     * уже обрезанные границы, по которым нельзя узнать, виден ли он целиком.
     */
    private fun SemanticsNode.fullBounds(): Rect =
        Rect(positionInRoot, Size(size.width.toFloat(), size.height.toFloat()))

    private fun inside(outer: Rect, inner: Rect): Boolean = inner.top >= outer.top && inner.bottom <= outer.bottom

    /** Положение героя относительно поля: не зависит от прокрутки карточки. */
    private fun heroOffset(): Offset {
        val hero = host.compose
            .onNodeWithContentDescription(host.text(R.string.chat_game_place_hero), useUnmergedTree = true)
            .fetchSemanticsNode()
            .fullBounds()
        val field = board().fullBounds()
        return Offset(hero.left - field.left, hero.top - field.top)
    }

    private fun swipeBoard(dir: GameDir) {
        val field = board().fullBounds()
        val center = Offset(field.width / 2f, field.height / 2f)
        val shift = when (dir) {
            GameDir.LEFT -> Offset(-SWIPE_PX, 0f)
            GameDir.RIGHT -> Offset(SWIPE_PX, 0f)
            GameDir.UP -> Offset(0f, -SWIPE_PX)
            GameDir.DOWN -> Offset(0f, SWIPE_PX)
        }
        host.compose.onNodeWithTag(GAME_BOARD_TAG).performTouchInput {
            swipe(center, center + shift, durationMillis = SWIPE_MS)
        }
        host.compose.waitForIdle()
    }

    @Test
    fun wholeBoardAndAllFourArrowsFitAfterScrollingCardToBottom() {
        startChatWithGame()

        val cardBefore = card().fetchSemanticsNode().fullBounds()
        val goal = host.compose.onNodeWithText(host.text(R.string.chat_game_goal_step_carrots))
            .fetchSemanticsNode().fullBounds()
        assertTrue("подпись цели видна до прокрутки: карточка $cardBefore, подпись $goal", inside(cardBefore, goal))
        GameDir.entries.forEach { dir ->
            val button = padButton(dir).fullBounds()
            assertTrue("до прокрутки стрелка $dir ниже карточки: карточка $cardBefore, кнопка $button", button.bottom > cardBefore.bottom)
        }

        scrollCardToBottom()

        val card = card().fetchSemanticsNode().fullBounds()
        val field = board().fullBounds()
        assertTrue("поле целиком в видимой части карточки: карточка $card, поле $field", inside(card, field))
        GameDir.entries.forEach { dir ->
            val button = padButton(dir).fullBounds()
            assertTrue("стрелка $dir целиком в видимой части карточки: карточка $card, кнопка $button", inside(card, button))
        }
    }

    @Test
    fun swipeOnBoardMovesHeroAndDoesNotScrollCard() {
        startChatWithGame()
        scrollCardToBottom()

        val field = board().fullBounds()
        val heroBefore = heroOffset()
        var moved = false
        // Свайп вниз первым: карточка стоит на дне, и именно свайп вниз прокрутил бы её, если бы жест поля не поглощал касания.
        for (dir in listOf(GameDir.DOWN, GameDir.UP, GameDir.LEFT, GameDir.RIGHT)) {
            swipeBoard(dir)
            assertEquals("свайп $dir не прокручивает карточку", field, board().fullBounds())
            if (heroOffset() != heroBefore) {
                moved = true
                break
            }
        }
        assertTrue("свайп по полю двигает героя", moved)
    }

    private companion object {
        /** Сдвиг с запасом больше любой прокрутки: карточка встаёт в крайнее нижнее положение. */
        const val SCROLL_TO_BOTTOM_PX = 100_000f
        const val SWIPE_PX = 200f
        const val SWIPE_MS = 200L
    }
}