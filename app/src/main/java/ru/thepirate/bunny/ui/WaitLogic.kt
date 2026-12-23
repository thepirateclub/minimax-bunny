package ru.thepirate.bunny.ui

import ru.thepirate.bunny.data.MessageOutcome

/** Среднее время показываем только после первого реально записанного ответа. */
fun waitAverageMs(raw: Long?): Long? = raw?.takeIf { it > 0L }

/** Одна короткая строка метрик: время ожидания и, если известно, среднее время. */
fun waitMetricsLine(elapsed: String, average: String?, separator: String): String {
    if (average.isNullOrBlank()) return elapsed
    return elapsed + separator + average
}

/** Идёт ли сейчас настоящее ожидание ответа Bunny. */
fun isWaitingAnswer(role: String, streaming: Boolean): Boolean = role == "assistant" && streaming

/** Спокойное дыхание морковки: только на реальном ожидании и при включённых анимациях. */
object CarrotBreath {
    const val MIN_SCALE = 0.95f
    const val MAX_SCALE = 1.05f

    fun isActive(waiting: Boolean, animationsEnabled: Boolean): Boolean =
        waiting && animationsEnabled

    fun scale(progress: Float, waiting: Boolean, animationsEnabled: Boolean): Float {
        if (!isActive(waiting, animationsEnabled)) return 1f
        val safe = progress.coerceIn(0f, 1f)
        return MIN_SCALE + (MAX_SCALE - MIN_SCALE) * safe
    }
}

/** Состояние мини-игры и подсветки прихода ответа в карточке ожидания. */
data class WaitGameState(
    val gameOpen: Boolean = false,
    val answerArrived: Boolean = false,
)

/** Пока идёт поток, открытая мини-игра остаётся на экране; после конца потока она закрывается. */
fun gameVisibleWhileWaiting(streaming: Boolean, gameOpen: Boolean): Boolean = streaming && gameOpen

/**
 * Поток закончился. Открытая игра закрывается сама; если ответ готов, показываем,
 * что он пришёл, чтобы человек не продолжал играть и не ждал дальше.
 */
fun finishWaitingGame(gameOpen: Boolean, outcome: MessageOutcome?): WaitGameState {
    if (!gameOpen) return WaitGameState(gameOpen = false, answerArrived = false)
    return WaitGameState(gameOpen = false, answerArrived = outcome == MessageOutcome.DONE)
}

/** Правила мини-игры «Поймай морковку» без случайности: удобно проверять тестами. */
data class CarrotRound(
    val score: Int = 0,
    val timeLeft: Int = CarrotRules.ROUND_SECONDS,
    val target: Int = CarrotRules.START_TARGET,
    val playing: Boolean = true,
    val best: Int = 0,
)

object CarrotRules {
    const val ROUND_SECONDS = 15
    const val START_TARGET = 4
    const val GRID_SIZE = 9
    const val MOVE_INTERVAL_MS = 850L

    fun start(best: Int): CarrotRound = CarrotRound(
        score = 0,
        timeLeft = ROUND_SECONDS,
        target = START_TARGET,
        playing = true,
        best = best.coerceAtLeast(0),
    )

    fun catch(round: CarrotRound, index: Int, nextTarget: Int): CarrotRound {
        if (!round.playing || index != round.target) return round
        if (index !in 0 until GRID_SIZE) return round
        return round.copy(
            score = round.score + 1,
            target = nextTarget.coerceIn(0, GRID_SIZE - 1),
        )
    }

    fun tick(round: CarrotRound): CarrotRound {
        if (!round.playing) return round
        val left = (round.timeLeft - 1).coerceAtLeast(0)
        if (left == 0) return finish(round.copy(timeLeft = 0))
        return round.copy(timeLeft = left)
    }

    /** Конец раунда или досрочное закрытие: рекорд сохраняет лучший из уже бывших и новых. */
    fun finish(round: CarrotRound): CarrotRound {
        if (!round.playing) return round
        return round.copy(playing = false, best = maxOf(round.best, round.score))
    }

    fun restart(round: CarrotRound): CarrotRound = CarrotRound(
        score = 0,
        timeLeft = ROUND_SECONDS,
        target = START_TARGET,
        playing = true,
        best = round.best,
    )

    /** Следующая клетка всегда отличается от текущей. */
    fun nextTarget(current: Int, offset: Int): Int {
        val step = ((offset % (GRID_SIZE - 1)) + (GRID_SIZE - 1)) % (GRID_SIZE - 1) + 1
        return ((current % GRID_SIZE) + step) % GRID_SIZE
    }
}

/** Через сколько секунд ожидания предложить мини-игру. */
const val WAIT_GAME_OFFER_SECONDS = 20

/** Через сколько секунд бездействия в переписке предложить мини-игру. */
const val IDLE_GAME_OFFER_SECONDS = 45

/** Повторное предложение после отказа или закрытия игры - не раньше чем через 10 минут. */
const val GAME_COOLDOWN_MS = 10 * 60 * 1000L

/** Прошло целых секунд с момента startMs к моменту nowMs. */
fun elapsedSecondsSince(nowMs: Long, startMs: Long): Int =
    ((nowMs - startMs).coerceAtLeast(0L) / 1000L).toInt()

/** Подсказка внутри карточки ожидания при долгом ожидании без текста ответа. */
fun waitGameOfferVisible(
    elapsedSeconds: Int,
    dismissed: Boolean,
    gameOpen: Boolean,
): Boolean = elapsedSeconds >= WAIT_GAME_OFFER_SECONDS && !dismissed && !gameOpen

/** Ожидание ответа идёт: запрос отправлен или помощник ещё стримит ответ. */
fun chatIsWaiting(sending: Boolean, hasStreamingAssistant: Boolean): Boolean =
    sending || hasStreamingAssistant

/**
 * Подсказка над полем ввода, когда ответ уже начал печататься и карточка ожидания
 * сменилась компактной строкой: долгое ожидание всё ещё идёт.
 */
fun hostWaitGameOfferVisible(
    enabled: Boolean,
    waiting: Boolean,
    streamingTextStarted: Boolean,
    elapsedSeconds: Int,
    dismissed: Boolean,
    gameOpen: Boolean,
): Boolean = enabled && waiting && streamingTextStarted &&
    elapsedSeconds >= WAIT_GAME_OFFER_SECONDS && !dismissed && !gameOpen

/** Подсказка над полем ввода при долгом бездействии в чате с перепиской. */
fun idleGameOfferVisible(
    enabled: Boolean,
    idleSeconds: Int,
    hasMessages: Boolean,
    waiting: Boolean,
    hasDraft: Boolean,
    suppressed: Boolean,
    gameOpen: Boolean,
): Boolean = enabled && hasMessages && !waiting && !hasDraft && !suppressed && !gameOpen &&
    idleSeconds >= IDLE_GAME_OFFER_SECONDS

/** Активна ли пауза после отказа от игры. */
fun cooldownActive(nowMs: Long, suppressedUntilMs: Long): Boolean = nowMs < suppressedUntilMs

/** До какого момента не предлагать игру после отказа или закрытия. */
fun suppressGameUntil(nowMs: Long): Long = nowMs + GAME_COOLDOWN_MS

/** Открытая во время ожидания игра закрывается сама, как только ожидание закончилось. */
fun waitGameAutoClose(gameOpen: Boolean, gameInWait: Boolean, waiting: Boolean): Boolean =
    gameOpen && gameInWait && !waiting
