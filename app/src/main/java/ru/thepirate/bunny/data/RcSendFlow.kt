package ru.thepirate.bunny.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

private const val RESUME_ATTEMPTS = 60
private const val RESUME_RETRY_DELAY_MS = 2_000L
private const val STREAM_TIMEOUT_MS = 300_000L
private const val FOLLOW_ATTEMPTS = 60
private const val FOLLOW_DELAY_MS = 2_000L
private const val BUSY_CODE = "local_session_busy"

/** Какие диалоги сейчас видимы на экране: скрытые не опрашиваются в фоне. */
internal class VisibilityGate {
    var current: String? = null
        private set

    fun enter(key: String) {
        current = key
    }

    fun leave(key: String) {
        if (current == key) current = null
    }

    fun reset() {
        current = null
    }

    fun isVisible(key: String): Boolean = current == key
}

/** Сетевые действия отправки и ожидания в диалоге ПК; подменяются в тестах. */
internal interface RcSendGateway {
    suspend fun sendStream(
        key: String,
        text: String,
        attachments: List<LocalAttachment>,
        onEvent: (StreamEvent) -> Unit,
    )

    suspend fun deliverRemote(key: String, text: String)

    suspend fun resumeStream(key: String, onEvent: (StreamEvent) -> Unit)

    suspend fun fetchHistory(key: String): List<CloudMessage>

    fun mapError(e: Exception): UiError
}

/**
 * Отправка в диалог ПК и ожидание ответа без привязки к Android: поток занятого диалога,
 * пауза при уходе с экрана и возобновление ожидания при возврате.
 */
internal class RcSendFlow(
    private val scope: CoroutineScope,
    private val gateway: RcSendGateway,
    private val stateOf: (String) -> ConversationState?,
    private val update: (String, (ConversationState) -> ConversationState) -> Unit,
    private val visibility: VisibilityGate,
    private val attempts: Int = RESUME_ATTEMPTS,
    private val retryDelayMs: Long = RESUME_RETRY_DELAY_MS,
    private val waitTimeoutMs: Long = STREAM_TIMEOUT_MS,
    private val followAttempts: Int = FOLLOW_ATTEMPTS,
    private val followDelayMs: Long = FOLLOW_DELAY_MS,
) {
    private val jobs = mutableMapOf<String, Job>()

    fun reset() {
        jobs.values.forEach { it.cancel() }
        jobs.clear()
    }

    fun startSend(
        key: String,
        assistantId: String,
        text: String,
        attachments: List<LocalAttachment>,
        baseMessages: List<ChatMessage>,
        baseline: SendBaseline,
    ) {
        launch(key) { runSend(key, assistantId, text, attachments, baseMessages, baseline) }
    }

    /** Возврат на экран: приостановленное ожидание занятого ПК сразу продолжается. */
    fun resumeOnVisible(key: String) {
        val state = stateOf(key) ?: return
        val pending = state.pendingBusy ?: return
        if (!state.hasPausedBusyWait() || !visibility.isVisible(key)) return
        if (jobs[key]?.isActive == true) return
        update(key) { it.beginBusyResume() }
        launch(key) { runResumedBusy(key, pending) }
    }

    /** Уход с экрана: активный поток resume занятого диалога отменяется, состояние становится паузой. */
    fun onHidden(key: String) {
        val state = stateOf(key) ?: return
        if (state.sending && state.pendingBusy?.delivered == true) {
            jobs[key]?.cancel()
        }
    }

    fun cancel(key: String) {
        jobs.remove(key)?.cancel()
    }

    private fun launch(key: String, block: suspend () -> Unit) {
        jobs.remove(key)?.cancel()
        val job = scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                pauseIfHidden(key)
                throw e
            } finally {
                if (jobs[key] === coroutineContext[Job]) jobs.remove(key)
            }
        }
        jobs[key] = job
    }

    private fun pauseIfHidden(key: String) {
        if (visibility.isVisible(key)) return
        update(key) { state ->
            val pending = state.pendingBusy
            if (pending == null) state else pauseBusySendState(state, pending)
        }
    }

    private fun pauseBusySend(key: String, applier: RcStreamApplier? = null) {
        update(key) { state ->
            val pending = state.pendingBusy
            if (pending == null) {
                state
            } else {
                val seen = pending.sawOurUser || applier?.sawOurUser == true
                pauseBusySendState(state, pending.copy(sawOurUser = seen))
            }
        }
    }

    private fun applyResume(key: String, applier: RcStreamApplier, event: StreamEvent) {
        update(key) { state ->
            val next = applier.applyResume(state, event)
            val pending = next.pendingBusy
            if (pending != null && pending.sawOurUser != applier.sawOurUser) {
                next.copy(pendingBusy = pending.copy(sawOurUser = applier.sawOurUser))
            } else {
                next
            }
        }
    }

    private fun finishSend(key: String, assistantId: String, text: String, error: UiError?) {
        update(key) { finishSendState(it, assistantId, text, error).copy(uploadingAttachments = false) }
    }

    private fun finishBusy(
        key: String,
        text: String,
        error: UiError?,
        delivered: Boolean,
        sawOurUser: Boolean,
        baseline: SendBaseline,
    ) {
        update(key) { finishBusySendState(it, text, error, delivered, sawOurUser, baseline) }
    }

    private fun markPendingDelivered(key: String, text: String, baseline: SendBaseline) {
        update(key) { state ->
            val pending = state.pendingBusy ?: PendingBusyWait(text, baseline)
            state.copy(pendingBusy = pending.copy(delivered = true))
        }
    }

    private suspend fun runSend(
        key: String,
        assistantId: String,
        text: String,
        attachments: List<LocalAttachment>,
        baseMessages: List<ChatMessage>,
        baseline: SendBaseline,
    ) {
        val applier = RcStreamApplier(text)
        try {
            withTimeout(waitTimeoutMs) {
                if (attachments.isNotEmpty()) update(key) { it.copy(uploadingAttachments = true) }
                gateway.sendStream(key, text, attachments) { event ->
                    update(key) { state -> applier.applyDirect(state, assistantId, event) }
                }
            }
            if (attachments.isNotEmpty()) update(key) { it.copy(uploadingAttachments = false) }
            val answer = stateOf(key)?.messages?.lastOrNull { it.id == assistantId }
            if (answer != null && hasAnswerText(answer.content)) {
                finishSend(key, assistantId, text, null)
            } else {
                val mapped = followAnswerInHistory(
                    fetch = { gateway.fetchHistory(key) },
                    sentText = text,
                    baseline = baseline,
                    isVisible = { visibility.isVisible(key) },
                    attempts = followAttempts,
                    delayMs = followDelayMs,
                )
                if (mapped != null) {
                    update(key) { it.withFetchedHistory(key, mapped) }
                } else if (visibility.isVisible(key)) {
                    finishSend(key, assistantId, text, null)
                } else {
                    update(key) { pauseSendState(it, assistantId).copy(uploadingAttachments = false) }
                }
            }
        } catch (e: TimeoutCancellationException) {
            finishSend(key, assistantId, text, UiError.Timeout)
        } catch (e: CancellationException) {
            throw e
        } catch (e: CloudApiException) {
            if (e.status == 409 && e.upstreamCode == BUSY_CODE && attachments.isNotEmpty()) {
                // Занятый диалог принимает только текст: файл не теряем молча, а объясняем причину.
                finishSend(key, assistantId, text, UiError.AttachmentBusy)
            } else if (e.status == 409 && e.upstreamCode == BUSY_CODE) {
                if (stateOf(key) != null) {
                    update(key) {
                        it.copy(
                            messages = baseMessages,
                            pendingBusy = PendingBusyWait(text, baseline),
                        )
                    }
                }
                runBusySend(key, text, baseline)
            } else {
                finishSend(key, assistantId, text, gateway.mapError(e))
            }
        } catch (e: StreamFailure) {
            finishSend(key, assistantId, text, streamError(e.upstreamMessage, e.code))
        } catch (e: Exception) {
            finishSend(key, assistantId, text, gateway.mapError(e))
        }
    }

    private suspend fun runBusySend(key: String, text: String, baseline: SendBaseline) {
        val applier = RcStreamApplier(text, baseline.ids)
        var delivered = false
        try {
            withTimeout(waitTimeoutMs) {
                gateway.deliverRemote(key, text)
                delivered = true
                markPendingDelivered(key, text, baseline)
                applier.markSent()
                resumeBusyDialog(
                    attempts = attempts,
                    delayMs = retryDelayMs,
                    isVisible = { visibility.isVisible(key) },
                    isAnswered = { applier.answered },
                    fetch = { gateway.resumeStream(key) { event -> applyResume(key, applier, event) } },
                )
            }
            if (!applier.answered && !visibility.isVisible(key)) {
                pauseBusySend(key, applier)
                return
            }
            val error = busySendError(
                messages = stateOf(key)?.messages.orEmpty(),
                sentText = text,
                baseline = baseline,
                applierAnswered = applier.answered,
            )
            finishBusy(key, text, error, delivered, applier.sawOurUser, baseline)
        } catch (e: TimeoutCancellationException) {
            busyFailure(key, text, baseline, delivered, applier, UiError.Timeout)
        } catch (e: CancellationException) {
            throw e
        } catch (e: StreamFailure) {
            busyFailure(key, text, baseline, delivered, applier, streamError(e.upstreamMessage, e.code))
        } catch (e: Exception) {
            busyFailure(key, text, baseline, delivered, applier, gateway.mapError(e))
        }
    }

    private suspend fun runResumedBusy(key: String, pending: PendingBusyWait) {
        val applier = RcStreamApplier(pending.text, pending.baseline.ids)
        if (pending.delivered) applier.markSent()
        if (pending.sawOurUser) applier.markOurQuestionSeen()
        try {
            val finished = withTimeout(waitTimeoutMs) {
                if (!visibility.isVisible(key)) {
                    pauseBusySend(key, applier)
                    true
                } else if (fetchFreshHistory(key, pending)) {
                    true
                } else if (!visibility.isVisible(key)) {
                    pauseBusySend(key, applier)
                    true
                } else {
                    resumeBusyDialog(
                        attempts = attempts,
                        delayMs = retryDelayMs,
                        isVisible = { visibility.isVisible(key) },
                        isAnswered = { applier.answered },
                        fetch = { gateway.resumeStream(key) { event -> applyResume(key, applier, event) } },
                    )
                    false
                }
            }
            if (finished) return
            if (!applier.answered && !visibility.isVisible(key)) {
                pauseBusySend(key, applier)
                return
            }
            val error = busySendError(
                messages = stateOf(key)?.messages.orEmpty(),
                sentText = pending.text,
                baseline = pending.baseline,
                applierAnswered = applier.answered,
            )
            finishBusy(
                key,
                pending.text,
                error,
                pending.delivered,
                pending.sawOurUser || applier.sawOurUser,
                pending.baseline,
            )
        } catch (e: TimeoutCancellationException) {
            busyFailure(key, pending, applier, UiError.Timeout)
        } catch (e: CancellationException) {
            throw e
        } catch (e: StreamFailure) {
            busyFailure(key, pending, applier, streamError(e.upstreamMessage, e.code))
        } catch (e: Exception) {
            busyFailure(key, pending, applier, gateway.mapError(e))
        }
    }

    /** Один раз обновляем историю при возврате: ответ, пришедший пока экран был скрыт, показывается. */
    private suspend fun fetchFreshHistory(key: String, pending: PendingBusyWait): Boolean {
        val mapped = try {
            gateway.fetchHistory(key).mapNotNull { mapHistoryMessage(it) }.distinctBy { it.id }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return false
        }
        if (latestSentAnswer(mapped, pending.text, pending.baseline) == null) return false
        update(key) { it.withFetchedHistory(key, mapped) }
        return true
    }

    private fun busyFailure(
        key: String,
        text: String,
        baseline: SendBaseline,
        delivered: Boolean,
        applier: RcStreamApplier,
        error: UiError,
    ) {
        if (!visibility.isVisible(key)) {
            pauseBusySend(key, applier)
            return
        }
        val effective = effectiveBusyError(key, error)
        finishBusy(key, text, effective, delivered, applier.sawOurUser, baseline)
    }

    private fun busyFailure(
        key: String,
        pending: PendingBusyWait,
        applier: RcStreamApplier,
        error: UiError,
    ) {
        busyFailure(key, pending.text, pending.baseline, pending.delivered, applier, error)
    }

    private fun effectiveBusyError(key: String, error: UiError): UiError {
        if (error != UiError.Network) return error
        val partial = stateOf(key)?.messages?.any {
            it.role == "assistant" && it.streaming && it.content.isNotBlank()
        } == true
        return if (partial) UiError.Interrupted else error
    }
}
