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

/** Состояние мини-игры в карточке ожидания: открыта или закрыта. */
data class WaitGameState(
    val gameOpen: Boolean = false,
)

/** Пока идёт поток, открытая мини-игра остаётся на экране; после конца потока она закрывается. */
fun gameVisibleWhileWaiting(streaming: Boolean, gameOpen: Boolean): Boolean = streaming && gameOpen

/**
 * Единственное решение о показе уведомления «Ответ пришёл» для конкретного сообщения.
 * Уведомление видно только когда мини-игра была открыта во время ожидания и пришёл
 * настоящий успешный ответ с текстом. Обычный успешный ответ без игры, историческое
 * сообщение, пустой ответ, стриминг и состояние preparing уведомление не получают.
 */
fun arrivalNoticeVisible(
    gameOpen: Boolean,
    outcome: MessageOutcome?,
    hasText: Boolean,
    streaming: Boolean,
    isLatest: Boolean,
    preparing: Boolean,
): Boolean = gameOpen && isLatest && !streaming && !preparing &&
    outcome == MessageOutcome.DONE && hasText

/** После конца потока открытая мини-игра закрывается; плашку решает arrivalNoticeVisible по исходному флагу. */
fun finishWaitingGame(gameOpen: Boolean): WaitGameState = WaitGameState(gameOpen = false)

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
    noticeVisible: Boolean = false,
    recentlyFinished: Boolean = false,
): Boolean = enabled && waiting && streamingTextStarted &&
    elapsedSeconds >= WAIT_GAME_OFFER_SECONDS && !dismissed && !gameOpen &&
    !noticeVisible && !recentlyFinished

/** Подсказка над полем ввода при долгом бездействии в чате с перепиской. */
fun idleGameOfferVisible(
    enabled: Boolean,
    idleSeconds: Int,
    hasMessages: Boolean,
    waiting: Boolean,
    hasDraft: Boolean,
    suppressed: Boolean,
    gameOpen: Boolean,
    noticeVisible: Boolean = false,
    recentlyFinished: Boolean = false,
): Boolean = enabled && hasMessages && !waiting && !hasDraft && !suppressed && !gameOpen &&
    !noticeVisible && !recentlyFinished && idleSeconds >= IDLE_GAME_OFFER_SECONDS

/** Активна ли пауза после отказа от игры. */
fun cooldownActive(nowMs: Long, suppressedUntilMs: Long): Boolean = nowMs < suppressedUntilMs

/** До какого момента не предлагать игру после отказа или закрытия. */
fun suppressGameUntil(nowMs: Long): Long = nowMs + GAME_COOLDOWN_MS

/** Открытая во время ожидания игра закрывается сама, как только ожидание закончилось. */
fun waitGameAutoClose(gameOpen: Boolean, gameInWait: Boolean, waiting: Boolean): Boolean =
    gameOpen && gameInWait && !waiting

/** Сколько после завершения ответа не предлагать игру (мс). */
const val GAME_SUPPRESS_AFTER_FINISH_MS = 60_000L

/** Предложение игры подавлено: идёт уведомление, ответ только что завершён или иная пауза. */
fun gameOfferSuppressed(noticeVisible: Boolean, recentlyFinished: Boolean): Boolean =
    noticeVisible || recentlyFinished

/** До какого момента не показывать предложение игры после завершения ответа. */
fun suppressGameAfterFinishUntil(nowMs: Long): Long = nowMs + GAME_SUPPRESS_AFTER_FINISH_MS

/** Активна ли пауза после завершённого ответа. */
fun finishedSuppressionActive(nowMs: Long, untilMs: Long): Boolean = nowMs < untilMs


/** Шаг продолжает работу: он не завершён либо ещё в пути. */
fun stepIsLive(status: ActivityStatus): Boolean =
    status == ActivityStatus.PENDING || status == ActivityStatus.RUNNING

/** Все переданные шаги завершены (нет ни PENDING, ни RUNNING). Пустой список завершён вакуумно. */
fun stepsAllCompleted(statuses: List<ActivityStatus>): Boolean = statuses.all { !stepIsLive(it) }

/**
 * Свёрнуты ли завершённые шаги по умолчанию: да, когда задача завершена
 * (нет живых шагов). Во время работы (есть PENDING/RUNNING) блок развёрнут живо.
 */
fun stepsCollapsedByDefault(statuses: List<ActivityStatus>): Boolean = stepsAllCompleted(statuses)

/** Следующее состояние раскрытия завершённых шагов: повторное нажатие сворачивает. */
fun nextStepsExpanded(currentlyExpanded: Boolean): Boolean = !currentlyExpanded

/** Показывать ли блок шагов: только когда есть хотя бы один реальный шаг. */
fun stepsBlockVisible(stepCount: Int): Boolean = stepCount > 0

/** Завершён ли ответ: последнее сообщение помощника больше не стримится. */
fun answerFinished(
    messages: List<AnswerSnapshot>,
    sending: Boolean,
): Boolean {
    if (sending) return false
    val last = messages.lastOrNull { it.role == "assistant" } ?: return false
    return !last.streaming
}

/** Снимок сообщения для чистых правил завершения ответа. */
data class AnswerSnapshot(
    val id: String,
    val role: String,
    val streaming: Boolean,
    val outcome: MessageOutcome?,
    val hasText: Boolean,
)

/** Состояние отслеживания завершённых ответов владельцем экрана: какой ответ уже обработан и взят ли начальный снимок истории. */
data class FinishTracking(
    val handledKey: String = "",
    val seeded: Boolean = false,
)

/** Начальное состояние при открытии переписки: уже завершённый ответ из истории помечается обработанным и паузу не взводит. */
fun seedFinishTracking(
    messages: List<AnswerSnapshot>,
    sending: Boolean,
): FinishTracking {
    val key = if (answerFinished(messages, sending)) {
        messages.lastOrNull { it.role == "assistant" }?.id.orEmpty()
    } else {
        ""
    }
    return FinishTracking(handledKey = key, seeded = true)
}

/** Новый завершённый ответ ещё не обработан: история уже взята за основу, ответ завершён и его id раньше не обрабатывался. */
fun isNewFinish(
    tracking: FinishTracking,
    messages: List<AnswerSnapshot>,
    sending: Boolean,
): Boolean {
    if (!tracking.seeded) return false
    if (!answerFinished(messages, sending)) return false
    val key = messages.lastOrNull { it.role == "assistant" }?.id.orEmpty()
    return key.isNotEmpty() && key != tracking.handledKey
}

/** Отметить текущий завершённый ответ обработанным, чтобы пауза и уведомление поднялись ровно один раз. */
fun handledAfterFinish(
    tracking: FinishTracking,
    messages: List<AnswerSnapshot>,
    sending: Boolean,
): FinishTracking {
    val key = messages.lastOrNull { it.role == "assistant" }?.id.orEmpty()
    return tracking.copy(handledKey = key, seeded = true)
}

/** Начальное состояние блока шагов: завершённые шаги свёрнуты, живые развёрнуты. */
fun stepsBlockInitialExpanded(collapsedByDefault: Boolean): Boolean = !collapsedByDefault

/** Видимое состояние блока шагов после смены live или завершённости: во время работы развёрнут, после завершения свёрнут по умолчанию. */
fun stepsVisibleOnSync(
    live: Boolean,
    collapsedByDefault: Boolean,
): Boolean = if (live) true else !collapsedByDefault

/** Сигнатура шагов для сброса раскрытия блока: только завершённость набора, а не каждый новый шаг. */
fun stepsSyncKey(statuses: List<ActivityStatus>): Boolean = stepsCollapsedByDefault(statuses)

/** Видимое состояние после синхронизации по сигнатуре: во время работы всегда развёрнуто, после завершения - ручное. */
fun stepsVisibleOnStepsSync(live: Boolean, collapsedByDefault: Boolean): Boolean =
    if (live) true else !collapsedByDefault

/** Сколько висит временное уведомление «Ответ пришёл» (мс). */
const val ARRIVED_NOTICE_MS = 5000L

/** Снимок входа для владельца хода: то, на что реагирует единственный экранный владелец. */
data class TurnInput(
    val snapshots: List<AnswerSnapshot>,
    val sending: Boolean,
    val historySeedReady: Boolean,
    val latestId: String,
    val preparing: Boolean,
    val nowMs: Long,
)

/**
 * Презентация хода для интерфейса: только дедлайны и флаги владельца.
 * Видимость уведомления, паузы и панелей вычисляют сами компоненты по своему
 * тикающему времени через чистые правила ниже; замороженный Boolean сюда не ходит.
 */
data class TurnUi(
    val gameOpen: Boolean = false,
    val gameInWait: Boolean = false,
    val noticeUntilMs: Long = 0L,
    val pauseUntilMs: Long = 0L,
    val finishedKey: String = "",
)

/** Уведомление о приходе ответа видно на тикающем времени, пока не наступил дедлайн. */
fun noticeVisibleAt(nowMs: Long, noticeUntilMs: Long): Boolean = nowMs < noticeUntilMs

/** Пауза после завершения ответа активна на тикающем времени, пока не наступил дедлайн. */
fun finishPauseActiveAt(nowMs: Long, pauseUntilMs: Long): Boolean =
    finishedSuppressionActive(nowMs, pauseUntilMs)

/** Панель игры в хосте: владелец открыл игру, завершение её закрыло. */
fun hostGamePanelVisible(gameOpen: Boolean): Boolean = gameOpen

/** Панель игры в карточке ожидания видна только когда хост её не дублирует. */
fun waitCardGamePanelVisible(gameOpen: Boolean, hostShowsGame: Boolean): Boolean =
    gameOpen && !hostShowsGame

/** Предложение игры подавлено уведомлением или паузой по тикающему времени. */
fun offerSuppressedAt(nowMs: Long, noticeUntilMs: Long, pauseUntilMs: Long): Boolean =
    noticeVisibleAt(nowMs, noticeUntilMs) || finishPauseActiveAt(nowMs, pauseUntilMs)

/** Презентация карточки ожидания: решения по собственному тикающему времени. */
data class WaitCardUi(
    val offerSuppressed: Boolean,
    val gamePanelVisible: Boolean,
    val gameOpen: Boolean,
    val gameInWait: Boolean,
)

/**
 * Презентация карточки ожидания из единого TurnUi и тикающего времени.
 * В живом чате панель показывает только хост; standalone-режим нужен превью иконок,
 * где хоста нет.
 */
fun waitCardUi(turn: TurnUi, nowMs: Long, standaloneGamePanel: Boolean = false): WaitCardUi {
    val hostShowsGame = !standaloneGamePanel && hostGamePanelVisible(turn.gameOpen)
    return WaitCardUi(
        offerSuppressed = offerSuppressedAt(nowMs, turn.noticeUntilMs, turn.pauseUntilMs),
        gamePanelVisible = waitCardGamePanelVisible(turn.gameOpen, hostShowsGame),
        gameOpen = turn.gameOpen,
        gameInWait = turn.gameInWait,
    )
}

/** Что рендерит хост сейчас: в один момент времени только одна ветка. */
enum class HostRenderMode { GAME, NOTICE, WAIT_OFFER, IDLE_OFFER, NONE }

/** Выбор ветки рендера хоста по его презентации и предложениям: игра важнее плашки, плашка важнее предложений. */
fun hostRenderMode(host: HostUi, waitOffer: Boolean, idleOffer: Boolean): HostRenderMode = when {
    host.gamePanelVisible -> HostRenderMode.GAME
    host.noticeVisible -> HostRenderMode.NOTICE
    waitOffer -> HostRenderMode.WAIT_OFFER
    idleOffer -> HostRenderMode.IDLE_OFFER
    else -> HostRenderMode.NONE
}

/** Презентация хоста над полем ввода: решения по его собственному тикающему времени. */
data class HostUi(
    val noticeVisible: Boolean,
    val offerSuppressed: Boolean,
    val gamePanelVisible: Boolean,
    val gameOpen: Boolean,
    val gameInWait: Boolean,
)

/** Презентация хоста из единого TurnUi и тикающего времени. */
fun hostUi(turn: TurnUi, nowMs: Long): HostUi = HostUi(
    noticeVisible = noticeVisibleAt(nowMs, turn.noticeUntilMs),
    offerSuppressed = offerSuppressedAt(nowMs, turn.noticeUntilMs, turn.pauseUntilMs),
    gamePanelVisible = hostGamePanelVisible(turn.gameOpen),
    gameOpen = turn.gameOpen,
    gameInWait = turn.gameInWait,
)

/** Состояние владельца хода между эффектами одного экрана. */
data class TurnState(
    val gameOpen: Boolean = false,
    val gameInWait: Boolean = false,
    val finishedKey: String = "",
    val seeded: Boolean = false,
    val pauseUntilMs: Long = 0L,
    val noticeUntilMs: Long = 0L,
)

/** Единственный владелец хода чата. Отвечает за закрытие игры, уведомление, паузу и панели игры. */
object TurnOwner {
    fun initial(tracking: FinishTracking): TurnState =
        TurnState(
            finishedKey = tracking.handledKey,
            seeded = tracking.seeded,
        )

    fun effectKey(input: TurnInput): Pair<List<AnswerSnapshot>, Pair<Boolean, Boolean>> =
        input.snapshots to (input.sending to input.historySeedReady)

    private fun seed(state: TurnState, input: TurnInput): TurnState {
        if (state.seeded || !input.historySeedReady) return state
        val tracking = seedFinishTracking(input.snapshots, input.sending)
        val hadUnfinishedWork = input.sending || input.snapshots.any { it.role == "assistant" && it.streaming }
        val handledKey = if (hadUnfinishedWork) "" else tracking.handledKey
        return state.copy(finishedKey = handledKey, seeded = true)
    }

    private fun finishStep(state: TurnState, input: TurnInput): TurnState {
        val tracking = FinishTracking(handledKey = state.finishedKey, seeded = state.seeded)
        if (!isNewFinish(tracking, input.snapshots, input.sending)) return state
        val candidate = input.snapshots.lastOrNull { it.role == "assistant" }
        val showNotice = arrivalNoticeVisible(
            state.gameOpen && state.gameInWait,
            candidate?.outcome,
            candidate?.hasText ?: false,
            candidate?.streaming ?: true,
            candidate != null && candidate.id == input.latestId,
            input.preparing,
        )
        return state.copy(
            gameOpen = false,
            gameInWait = false,
            finishedKey = candidate?.id.orEmpty(),
            pauseUntilMs = suppressGameAfterFinishUntil(input.nowMs),
            noticeUntilMs = if (showNotice) input.nowMs + ARRIVED_NOTICE_MS else 0L,
        )
    }

    fun reduce(state: TurnState, input: TurnInput): TurnState {
        val seeded = seed(state, input)
        return finishStep(seeded, input)
    }

    fun openGame(state: TurnState, inWait: Boolean): TurnState =
        state.copy(gameOpen = true, gameInWait = inWait)

    fun closeGame(state: TurnState): TurnState =
        state.copy(gameOpen = false, gameInWait = false)

    fun ui(state: TurnState, input: TurnInput): TurnUi = TurnUi(
        gameOpen = state.gameOpen,
        gameInWait = state.gameInWait,
        noticeUntilMs = state.noticeUntilMs,
        pauseUntilMs = state.pauseUntilMs,
        finishedKey = state.finishedKey,
    )
}
