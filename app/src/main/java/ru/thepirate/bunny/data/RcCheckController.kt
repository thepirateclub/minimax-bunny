package ru.thepirate.bunny.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import ru.thepirate.bunny.R
import kotlin.random.Random

sealed interface RcCheckUiState {
    data object Idle : RcCheckUiState
    data object NeedsDialog : RcCheckUiState
    data class Waiting(val code: String, val sessionId: String) : RcCheckUiState
    data class Confirmed(val code: String, val sessionId: String) : RcCheckUiState
    data class Failed(val code: String?, val sessionId: String?, val error: UiError?) : RcCheckUiState
}

private class CheckConfirmed : Exception()

/**
 * Проверка связи с привязанным ПК кодом из 9 цифр.
 * Автозапуск один раз на привязку после выбора диалога в списке; повтор - кнопкой.
 * Сообщение уходит только в выбранный диалог тем же путём, что и обычная отправка,
 * включая занятый диалог (409 -> remote-message -> resume).
 */
class RcCheckController internal constructor(
    context: Context,
    private val owner: BunnyController,
    private val api: RcApi = RcApi(),
) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var activeBindingId: Long? = null
    private var job: Job? = null

    var selectedSessionId by mutableStateOf(prefs.getString(KEY_SELECTED_ID, null))
        private set
    var selectedSessionTitle by mutableStateOf(
        prefs.getString(KEY_SELECTED_TITLE, null)?.takeIf { it.isNotBlank() }
    )
        private set
    var checkSessionId by mutableStateOf(
        prefs.getString(KEY_CHECK_SESSION, null)?.takeIf { it.isNotBlank() }
    )
        private set
    var checkSessionTitle by mutableStateOf(
        prefs.getString(KEY_CHECK_TITLE, null)?.takeIf { it.isNotBlank() }
    )
        private set
    var state by mutableStateOf<RcCheckUiState>(initialState(prefs))
        private set

    fun reset() {
        job?.cancel()
        job = null
        activeBindingId = null
        prefs.edit().clear().apply()
        selectedSessionId = null
        selectedSessionTitle = null
        checkSessionId = null
        checkSessionTitle = null
        state = RcCheckUiState.Idle
    }

    /** Вызывается после каждого обновления списка привязок. */
    fun onBindings(bindings: List<RcDeviceBinding>) {
        val binding = bindings.firstOrNull { it.online == true } ?: bindings.firstOrNull()
        if (binding == null) {
            activeBindingId = null
            job?.cancel()
            job = null
            state = if (selectedSessionId == null) RcCheckUiState.NeedsDialog else RcCheckUiState.Idle
            return
        }
        val id = binding.bindingId
        if (activeBindingId != id) {
            activeBindingId = id
            if (prefs.getLong(KEY_BINDING_ID, 0L) != id) {
                job?.cancel()
                job = null
                prefs.edit().clear().putLong(KEY_BINDING_ID, id).apply()
                selectedSessionId = null
                selectedSessionTitle = null
                state = RcCheckUiState.NeedsDialog
                return
            }
            state = restoreState()
        }
        if (state is RcCheckUiState.Confirmed) return
        maybeStartAutoCheck()
    }

    /**
     * Список диалогов ПК загружен. Если пользователь ещё не выбирал диалог вручную,
     * главный диалог (isMain по полям шлюза) подставляется автоматически.
     */
    fun onSessionsLoaded(sessions: List<RcPcSession>) {
        if (!prefs.getBoolean(KEY_SELECTED_MANUAL, false)) {
            val main = sessions.firstOrNull { it.isMain }
            if (main != null) storeSelection(main.sessionId, main.title, manual = false)
        }
        if (state is RcCheckUiState.Confirmed || job?.isActive == true) return
        maybeStartAutoCheck()
    }

    /**
     * Явный выбор диалога для проверки (кнопка "Use for check") запоминается
     * и имеет приоритет над автоопределением главного диалога.
     */
    fun selectSession(sessionId: String, title: String) {
        val id = sessionId.trim()
        if (id.isEmpty()) return
        val targetChanged = selectedSessionId != id
        storeSelection(id, title, manual = true)
        if (targetChanged) {
            // Статус прошлой проверки относится к другому диалогу; повтор не шлём, только по кнопке.
            job?.cancel()
            job = null
            clearCheckResult()
            state = RcCheckUiState.Idle
            prefs.edit().putBoolean(KEY_AUTO_DONE, true).apply()
            return
        }
        if (state is RcCheckUiState.Confirmed || job?.isActive == true) return
        maybeStartAutoCheck()
    }

    private fun clearCheckResult() {
        prefs.edit()
            .remove(KEY_STATUS)
            .remove(KEY_CODE)
            .remove(KEY_CHECK_SESSION)
            .remove(KEY_CHECK_TITLE)
            .apply()
        checkSessionId = null
        checkSessionTitle = null
    }

    private fun storeSelection(sessionId: String, title: String, manual: Boolean) {
        val cleanTitle = title.trim().takeIf { it.isNotEmpty() }
        val same = selectedSessionId == sessionId
        val manualAlready = prefs.getBoolean(KEY_SELECTED_MANUAL, false)
        if (same && cleanTitle == selectedSessionTitle && (!manual || manualAlready)) return
        selectedSessionId = sessionId
        selectedSessionTitle = cleanTitle ?: if (same) selectedSessionTitle else null
        val editor = prefs.edit()
            .putString(KEY_SELECTED_ID, sessionId)
            .putString(KEY_SELECTED_TITLE, selectedSessionTitle.orEmpty())
        if (manual) editor.putBoolean(KEY_SELECTED_MANUAL, true)
        editor.apply()
    }

    private fun maybeStartAutoCheck() {
        if (state is RcCheckUiState.Confirmed || job?.isActive == true) return
        val selected = selectedSessionId
        if (selected.isNullOrBlank()) {
            if (activeBindingId != null &&
                state !is RcCheckUiState.Waiting &&
                state !is RcCheckUiState.Failed
            ) {
                state = RcCheckUiState.NeedsDialog
            }
            return
        }
        val bindingId = activeBindingId ?: return
        val status = prefs.getString(KEY_STATUS, null)
        if (status == null) {
            // Автопроверка один раз на привязку; дальше только кнопка "Check connection".
            if (!prefs.getBoolean(KEY_AUTO_DONE, false)) {
                startCheck(bindingId, selected, newCode())
            } else if (state is RcCheckUiState.NeedsDialog) {
                state = RcCheckUiState.Idle
            }
        } else if (status == STATUS_WAITING) {
            // Ожидание прервано перезапуском: не дублируем отправку, нужен ручной повтор.
            val code = prefs.getString(KEY_CODE, null)
            markFailed(code, prefs.getString(KEY_CHECK_SESSION, null) ?: selected, UiError.Timeout)
        }
    }

    /** Ручной повтор проверки кнопкой. Без выбранного диалога ничего не отправляет. */
    fun checkNow() {
        if (owner.authState !is AuthUiState.LoggedIn) return
        if (job?.isActive == true) return
        val bindingId = currentBindingId()
        if (bindingId == null) {
            state = RcCheckUiState.Failed(null, null, UiError.NotBound)
            return
        }
        val sessionId = selectedSessionId
        if (sessionId.isNullOrBlank()) {
            state = RcCheckUiState.NeedsDialog
            return
        }
        activeBindingId = bindingId
        if (prefs.getLong(KEY_BINDING_ID, 0L) == 0L) {
            prefs.edit().putLong(KEY_BINDING_ID, bindingId).apply()
        }
        startCheck(bindingId, sessionId, newCode())
    }

    private fun currentBindingId(): Long? {
        activeBindingId?.let { return it }
        val bindings = owner.rc.state.bindings
        return (bindings.firstOrNull { it.online == true } ?: bindings.firstOrNull())?.bindingId
    }

    private fun startCheck(bindingId: Long, sessionId: String, code: String) {
        val message = appContext.getString(R.string.rc_check_message, code)
        job?.cancel()
        persist(STATUS_WAITING, code, sessionId, bindingId)
        state = RcCheckUiState.Waiting(code, sessionId)
        job = scope.launch {
            try {
                val confirmed = withTimeout(CHECK_TIMEOUT_MS) {
                    sendAndWait(bindingId, sessionId, message)
                }
                if (confirmed) {
                    persist(STATUS_CONFIRMED, code, sessionId, bindingId)
                    state = RcCheckUiState.Confirmed(code, sessionId)
                } else {
                    markFailed(code, sessionId, UiError.Timeout)
                }
            } catch (e: TimeoutCancellationException) {
                markFailed(code, sessionId, UiError.Timeout)
            } catch (e: CancellationException) {
                throw e
            } catch (e: StreamFailure) {
                markFailed(code, sessionId, streamError(e.upstreamMessage, e.code))
            } catch (e: Exception) {
                markFailed(code, sessionId, owner.mapError(e))
            }
        }
    }

    private suspend fun sendAndWait(bindingId: Long, sessionId: String, message: String): Boolean {
        val answeredDirect = try {
            owner.authorized { token ->
                val deviceId = RcIdentity.deviceId(appContext)
                try {
                    val answered = waitDirect(token, deviceId, bindingId, sessionId, message)
                    answered
                } catch (e: CloudApiException) {
                    if (e.status == 409 && e.upstreamCode == BUSY_CODE) {
                        // Занятый диалог: доставляем через remote-message.
                        api.sendRemoteMessage(
                            accessToken = token,
                            deviceId = deviceId,
                            bindingId = bindingId,
                            sessionId = sessionId,
                            content = message,
                            senderSessionId = "rc-phone:" + deviceId,
                            senderDeviceName = RcIdentity.deviceName(),
                        )
                        false
                    } else {
                        throw e
                    }
                } catch (e: StreamFailure) {
                    // Событие ошибки в потоке не отменяет доставку; подтверждаем по истории.
                    false
                }
            }
        } catch (e: CheckConfirmed) {
            true
        }
        if (answeredDirect) return true
        while (true) {
            val confirmed = owner.authorized { token ->
                historyHasAnswer(
                    token = token,
                    deviceId = RcIdentity.deviceId(appContext),
                    bindingId = bindingId,
                    sessionId = sessionId,
                    message = message,
                )
            }
            if (confirmed) return true
            delay(HISTORY_POLL_MS)
        }
    }

    private suspend fun waitDirect(
        token: String,
        deviceId: String,
        bindingId: Long,
        sessionId: String,
        message: String,
    ): Boolean {
        val applier = RcStreamApplier(message)
        var conversation = checkConversation()
        api.sendMessageStream(token, deviceId, bindingId, sessionId, message).collect { event ->
            conversation = applier.applyDirect(conversation, CHECK_ASSISTANT_ID, event)
            if (hasAnswer(conversation)) throw CheckConfirmed()
        }
        return hasAnswer(conversation)
    }

    /** Ответ ассистента после нашего сообщения с кодом в истории диалога. */
    private suspend fun historyHasAnswer(
        token: String,
        deviceId: String,
        bindingId: Long,
        sessionId: String,
        message: String,
    ): Boolean {
        val page = api.listMessages(
            accessToken = token,
            deviceId = deviceId,
            bindingId = bindingId,
            sessionId = sessionId,
            before = null,
            limit = HISTORY_LIMIT,
        )
        val messages = page.items
        val sent = message.trim()
        val index = messages.indexOfFirst { it.role.equals("user", ignoreCase = true) && it.content.trim() == sent }
        if (index < 0) return false
        return messages.drop(index + 1).any {
            it.role.equals("assistant", ignoreCase = true) && it.content.trim().isNotEmpty()
        }
    }

    private fun checkConversation(): ConversationState = ConversationState(
        messages = listOf(
            ChatMessage(
                id = CHECK_ASSISTANT_ID,
                role = "assistant",
                content = "",
                timestampMs = System.currentTimeMillis(),
                streaming = true,
            )
        )
    )

    private fun hasAnswer(conversation: ConversationState): Boolean =
        conversation.messages.any { it.role == "assistant" && it.content.isNotBlank() }

    private fun markFailed(code: String?, sessionId: String?, error: UiError?) {
        persist(STATUS_FAILED, code, sessionId, activeBindingId ?: prefs.getLong(KEY_BINDING_ID, 0L))
        state = RcCheckUiState.Failed(code, sessionId, error)
    }

    private fun persist(status: String, code: String?, sessionId: String?, bindingId: Long) {
        val previousTitle = prefs.getString(KEY_CHECK_TITLE, null)
        val title = if (sessionId != null && sessionId == selectedSessionId) {
            selectedSessionTitle ?: previousTitle
        } else {
            previousTitle
        }
        checkSessionId = sessionId?.takeIf { it.isNotBlank() }
        checkSessionTitle = title?.takeIf { it.isNotBlank() }
        prefs.edit()
            .putLong(KEY_BINDING_ID, bindingId)
            .putString(KEY_STATUS, status)
            .putString(KEY_CODE, code)
            .putString(KEY_CHECK_SESSION, sessionId)
            .putString(KEY_CHECK_TITLE, title.orEmpty())
            .putBoolean(KEY_AUTO_DONE, true)
            .apply()
    }

    private fun restoreState(): RcCheckUiState {
        val status = prefs.getString(KEY_STATUS, null)
        val code = prefs.getString(KEY_CODE, null)
        val session = prefs.getString(KEY_CHECK_SESSION, null)
        return when (status) {
            STATUS_CONFIRMED -> RcCheckUiState.Confirmed(code.orEmpty(), session.orEmpty())
            STATUS_WAITING -> {
                prefs.edit().putString(KEY_STATUS, STATUS_FAILED).apply()
                RcCheckUiState.Failed(code, session, UiError.Timeout)
            }
            STATUS_FAILED -> RcCheckUiState.Failed(code, session, null)
            else -> if (selectedSessionId == null) RcCheckUiState.NeedsDialog else RcCheckUiState.Idle
        }
    }

    private fun newCode(): String = (100_000_000 + Random.nextInt(900_000_000)).toString()

    private companion object {
        const val PREFS_NAME = "bunny_rc_check"
        const val KEY_BINDING_ID = "binding_id"
        const val KEY_SELECTED_ID = "selected_session_id"
        const val KEY_SELECTED_TITLE = "selected_session_title"
        const val KEY_SELECTED_MANUAL = "selected_manual"
        const val KEY_AUTO_DONE = "auto_done"
        const val KEY_STATUS = "status"
        const val KEY_CODE = "code"
        const val KEY_CHECK_SESSION = "check_session_id"
        const val KEY_CHECK_TITLE = "check_session_title"
        const val STATUS_WAITING = "waiting"
        const val STATUS_CONFIRMED = "confirmed"
        const val STATUS_FAILED = "failed"
        const val CHECK_ASSISTANT_ID = "check-a"
        const val CHECK_TIMEOUT_MS = 300_000L
        const val BUSY_CODE = "local_session_busy"
        const val HISTORY_POLL_MS = 2_000L
        const val HISTORY_LIMIT = 50

        fun initialState(prefs: android.content.SharedPreferences): RcCheckUiState {
            if (prefs.getString(KEY_STATUS, null) != STATUS_CONFIRMED) return RcCheckUiState.Idle
            return RcCheckUiState.Confirmed(
                code = prefs.getString(KEY_CODE, "").orEmpty(),
                sessionId = prefs.getString(KEY_CHECK_SESSION, "").orEmpty(),
            )
        }
    }
}
