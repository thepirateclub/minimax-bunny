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
    data class Waiting(
        val code: String,
        val sessionId: String,
        val sessionTitle: String?,
    ) : RcCheckUiState

    data class Verifying(
        val code: String,
        val sessionId: String,
        val sessionTitle: String?,
    ) : RcCheckUiState

    data class Confirmed(
        val code: String,
        val sessionId: String,
        val sessionTitle: String?,
    ) : RcCheckUiState

    data class Failed(val failure: RcCheckFailure) : RcCheckUiState
}

/** Понятная причина, по которой главный диалог не найден и не сохранён. */
sealed interface RcCheckFailure {
    data object NoTarget : RcCheckFailure
    data object Timeout : RcCheckFailure
    data object NoCode : RcCheckFailure
    data object NoId : RcCheckFailure
    data class NotFound(val sessionId: String) : RcCheckFailure
    data class NotMain(val sessionId: String) : RcCheckFailure
    data class Ui(val error: UiError) : RcCheckFailure
    data class Verify(val error: UiError) : RcCheckFailure
}

private data class DirectOutcome(val text: String?, val complete: Boolean)

private sealed interface VerifyOutcome {
    data class Saved(val meta: RcPcSession) : VerifyOutcome
    data class Rejected(val failure: RcCheckFailure) : VerifyOutcome
}

/**
 * Поиск главного диалога ПК одним сценарием: отправляет в целевой диалог промпт с кодом,
 * дожидается ответа Bunny, находит в ответе код и ID вида mvs_, проверяет ID через
 * GET /session/{id} и строгий признак главного диалога, затем сохраняет его.
 * Автозапуск один раз на привязку, дальше по кнопке.
 */
class RcCheckController internal constructor(
    context: Context,
    private val owner: BunnyController,
    private val api: RcApi = RcApi(),
) {
    private val appContext = context.applicationContext
    private val store = RcCheckStore(appContext)
    private val mainStore = RcMainDialogStore(appContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var activeBindingId: Long? = null
    private var job: Job? = null
    private var pendingStart = false
    private var sessionsLoaded = false
    private var sessions: List<RcPcSession> = emptyList()
    private var assignerIds: List<String> = emptyList()

    var state by mutableStateOf<RcCheckUiState>(store.loadState())
        private set

    fun reset() {
        job?.cancel()
        job = null
        activeBindingId = null
        pendingStart = false
        sessionsLoaded = false
        sessions = emptyList()
        assignerIds = emptyList()
        store.clear()
        state = RcCheckUiState.Idle
    }

    /** Вызывается после каждого обновления списка привязок. */
    fun onBindings(bindings: List<RcDeviceBinding>) {
        val binding = bindings.firstOrNull { it.online == true } ?: bindings.firstOrNull()
        if (binding == null) {
            activeBindingId = null
            pendingStart = false
            job?.cancel()
            job = null
            return
        }
        val id = binding.bindingId
        if (activeBindingId != id) {
            activeBindingId = id
            pendingStart = false
            sessionsLoaded = false
            sessions = emptyList()
            assignerIds = emptyList()
            if (store.bindingId() != id) {
                job?.cancel()
                job = null
                store.resetForBinding(id)
                state = RcCheckUiState.Idle
                return
            }
            state = store.loadState()
        }
        if (state is RcCheckUiState.Confirmed || state is RcCheckUiState.Verifying) return
        maybeStartAutoCheck()
    }

    /** Полный список диалогов ПК загружен: запоминаем кандидатов и запускаем автопроверку. */
    fun onSessionsLoaded(sessions: List<RcPcSession>, assignerIds: List<String>) {
        this.sessions = sessions
        this.assignerIds = assignerIds
        sessionsLoaded = true
        if (state is RcCheckUiState.Confirmed || job?.isActive == true) return
        if (pendingStart) {
            pendingStart = false
            val bindingId = activeBindingId ?: currentBindingId()
            if (bindingId == null) {
                state = RcCheckUiState.Failed(RcCheckFailure.Ui(UiError.NotBound))
                return
            }
            val target = resolveTarget()
            if (target == null) {
                fail(bindingId, RcCheckFailure.NoTarget)
                return
            }
            startCheck(bindingId, target, titleOf(target), newCode())
            return
        }
        maybeStartAutoCheck()
    }

    /** Ручной запуск кнопкой. */
    fun checkNow() {
        if (owner.authState !is AuthUiState.LoggedIn) return
        if (job?.isActive == true) return
        val bindingId = currentBindingId()
        if (bindingId == null) {
            state = RcCheckUiState.Failed(RcCheckFailure.Ui(UiError.NotBound))
            return
        }
        activeBindingId = bindingId
        if (store.bindingId() != bindingId) store.resetForBinding(bindingId)
        val target = resolveTarget()
        if (target == null) {
            state = RcCheckUiState.Failed(RcCheckFailure.NoTarget)
            return
        }
        startCheck(bindingId, target, titleOf(target), newCode())
    }

    /** Повтор по кнопке: если список диалогов не загружен, сначала перезагружает его. */
    fun retry() {
        if (owner.authState !is AuthUiState.LoggedIn) return
        if (job?.isActive == true) return
        if (sessions.isEmpty()) {
            pendingStart = true
            state = RcCheckUiState.Idle
            owner.rcChat.loadSessions()
            return
        }
        checkNow()
    }

    /**
     * Куда отправлять промпт: 1) кандидат из назначений задач ПК (assignment.assigner_session_id
     * или purpose bunny-assignment:<id>), 2) сохранённый ранее и подтверждённый каталогом ID,
     * 3) диалог, помеченный строгим признаком, 4) самый свежий диалог списка ПК.
     */
    private fun resolveTarget(): String? {
        val list = sessions
        val assigned = assignerIds.firstOrNull { id -> list.any { it.isMain && it.sessionId == id } }
            ?: assignerIds.firstOrNull { id -> list.any { it.sessionId == id } }
            ?: assignerIds.firstOrNull()
        if (!assigned.isNullOrBlank()) return assigned
        val stored = mainStore.get()
        if (!stored.isNullOrBlank() && list.any { it.sessionId == stored && it.isMain }) return stored
        list.firstOrNull { it.isMain }?.let { return it.sessionId }
        return list.maxByOrNull { it.updatedAtMs ?: Long.MIN_VALUE }?.sessionId
    }

    private fun titleOf(sessionId: String): String? =
        sessions.firstOrNull { it.sessionId == sessionId }?.title?.takeIf { it.isNotBlank() }

    private fun maybeStartAutoCheck() {
        if (job?.isActive == true) return
        if (state is RcCheckUiState.Confirmed || state is RcCheckUiState.Verifying) return
        val bindingId = activeBindingId ?: return
        if (store.status() != null || store.autoDone()) return
        if (!sessionsLoaded) return
        val target = resolveTarget()
        if (target == null) {
            fail(bindingId, RcCheckFailure.NoTarget)
            return
        }
        startCheck(bindingId, target, titleOf(target), newCode())
    }

    private fun currentBindingId(): Long? {
        activeBindingId?.let { return it }
        val bindings = owner.rc.state.bindings
        return (bindings.firstOrNull { it.online == true } ?: bindings.firstOrNull())?.bindingId
    }

    /** Сообщение проверки связи берётся из ресурсов с текущим языком интерфейса. */
    private fun localizedCheckMessage(code: String): String {
        val language = LanguageSettingsController.get(appContext).language
        val config = android.content.res.Configuration(appContext.resources.configuration)
        config.setLocale(language.locale)
        val localized = appContext.createConfigurationContext(config)
        return localized.getString(R.string.rc_check_message, code)
    }

    private fun startCheck(bindingId: Long, sessionId: String, title: String?, code: String) {
        val message = localizedCheckMessage(code)
        job?.cancel()
        activeBindingId = bindingId
        pendingStart = false
        store.saveWaiting(bindingId, code, sessionId, title)
        state = RcCheckUiState.Waiting(code, sessionId, title)
        job = scope.launch {
            var lastAnswer: String? = null
            try {
                val answer = withTimeout(CHECK_TIMEOUT_MS) {
                    awaitAnswer(bindingId, sessionId, message, code) { text -> lastAnswer = text }
                }
                val parsed = parseCheckAnswer(answer, code)
                when {
                    !parsed.hasCode -> fail(bindingId, RcCheckFailure.NoCode)
                    parsed.candidateIds.isEmpty() -> fail(bindingId, RcCheckFailure.NoId)
                    else -> {
                        val verifyingSince = System.currentTimeMillis()
                        state = RcCheckUiState.Verifying(code, sessionId, title)
                        verifyAndSave(bindingId, code, parsed.candidateIds, verifyingSince)
                    }
                }
            } catch (e: TimeoutCancellationException) {
                fail(bindingId, timeoutFailure(lastAnswer, code))
            } catch (e: CancellationException) {
                throw e
            } catch (e: StreamFailure) {
                fail(bindingId, RcCheckFailure.Ui(streamError(e.upstreamMessage, e.code)))
            } catch (e: Exception) {
                fail(bindingId, RcCheckFailure.Ui(owner.mapError(e)))
            }
        }
    }

    private fun timeoutFailure(answer: String?, code: String): RcCheckFailure {
        val parsed = answer?.let { parseCheckAnswer(it, code) } ?: return RcCheckFailure.Timeout
        return when {
            !parsed.hasCode -> RcCheckFailure.NoCode
            parsed.candidateIds.isEmpty() -> RcCheckFailure.NoId
            else -> RcCheckFailure.Timeout
        }
    }

    /**
     * Отправка и ожидание ответа. Свободный диалог отвечает потоком POST /message; занятый
     * (409) получает сообщение через remote-message, а ответ дочитывается опросом истории.
     */
    private suspend fun awaitAnswer(
        bindingId: Long,
        sessionId: String,
        message: String,
        code: String,
        onAnswer: (String) -> Unit,
    ): String {
        val direct = try {
            sendDirect(bindingId, sessionId, message)
        } catch (e: CloudApiException) {
            if (e.status == 409 && e.upstreamCode == BUSY_CODE) {
                sendRemote(bindingId, sessionId, message)
                DirectOutcome(null, complete = false)
            } else {
                throw e
            }
        }
        val directText = direct.text
        if (directText != null) {
            onAnswer(directText)
            if (direct.complete) return directText
            val parsed = parseCheckAnswer(directText, code)
            if (parsed.hasCode && parsed.candidateIds.isNotEmpty()) return directText
        }
        while (true) {
            val text = historyAnswer(bindingId, sessionId, message)
            if (text != null) {
                onAnswer(text)
                val parsed = parseCheckAnswer(text, code)
                if (parsed.hasCode && parsed.candidateIds.isNotEmpty()) return text
            }
            delay(HISTORY_POLL_MS)
        }
    }

    private suspend fun sendDirect(bindingId: Long, sessionId: String, message: String): DirectOutcome {
        val applier = RcStreamApplier(message)
        var conversation = checkConversation()
        var complete = true
        try {
            owner.authorized { token ->
                api.sendMessageStream(token, deviceId(), bindingId, sessionId, message).collect { event ->
                    conversation = applier.applyDirect(conversation, CHECK_ASSISTANT_ID, event)
                }
            }
        } catch (e: StreamFailure) {
            // Событие ошибки в потоке: сообщение могло дойти, ответ дочитываем из истории.
            complete = false
        }
        val text = conversation.messages.firstOrNull { it.id == CHECK_ASSISTANT_ID }
            ?.content
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        return DirectOutcome(text, complete)
    }

    private suspend fun sendRemote(bindingId: Long, sessionId: String, message: String) {
        val deviceId = deviceId()
        owner.authorized { token ->
            api.sendRemoteMessage(
                accessToken = token,
                deviceId = deviceId,
                bindingId = bindingId,
                sessionId = sessionId,
                content = message,
                senderSessionId = "rc-phone:" + deviceId,
                senderDeviceName = RcIdentity.deviceName(),
            )
        }
    }

    /** Текст ответа ассистента после нашего сообщения с кодом в истории диалога. */
    private suspend fun historyAnswer(bindingId: Long, sessionId: String, message: String): String? {
        val page = owner.authorized { token ->
            api.listMessages(token, deviceId(), bindingId, sessionId, null, HISTORY_LIMIT)
        }
        val messages = page.items
        val sent = message.trim()
        val index = messages.indexOfLast {
            it.role.equals("user", ignoreCase = true) && it.content.trim() == sent
        }
        if (index < 0) return null
        val text = messages.drop(index + 1)
            .filter { it.role.equals("assistant", ignoreCase = true) }
            .map { stripFinalTags(it.content).trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
        return text.takeIf { it.isNotEmpty() }
    }

    private suspend fun verifyAndSave(
        bindingId: Long,
        code: String,
        ids: List<String>,
        verifyingSince: Long,
    ) {
        try {
            when (val outcome = verifyCandidates(bindingId, ids)) {
                is VerifyOutcome.Rejected -> fail(bindingId, outcome.failure)
                is VerifyOutcome.Saved -> {
                    val meta = outcome.meta
                    val title = meta.title.takeIf { it.isNotBlank() } ?: titleOf(meta.sessionId)
                    owner.rcChat.adoptMainDialog(meta)
                    store.saveConfirmed(bindingId, code, meta.sessionId, title)
                    val remain = MIN_VERIFY_STEP_MS - (System.currentTimeMillis() - verifyingSince)
                    if (remain > 0) delay(remain)
                    state = RcCheckUiState.Confirmed(code, meta.sessionId, title)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            fail(bindingId, RcCheckFailure.Verify(owner.mapError(e)))
        }
    }

    private suspend fun verifyCandidates(bindingId: Long, ids: List<String>): VerifyOutcome {
        var firstFailure: RcCheckFailure? = null
        for (id in ids) {
            val meta = fetchCandidate(bindingId, id)
            if (meta == null) {
                if (firstFailure == null) firstFailure = RcCheckFailure.NotFound(id)
                continue
            }
            if (!isMainDialog(meta.sessionType, meta.visibility, meta.agentName)) {
                if (firstFailure == null) firstFailure = RcCheckFailure.NotMain(meta.sessionId)
                continue
            }
            return VerifyOutcome.Saved(meta)
        }
        return VerifyOutcome.Rejected(firstFailure ?: RcCheckFailure.NotFound(ids.first()))
    }

    /** GET /remote-control/session/{id}; 404 означает, что такого диалога на ПК нет. */
    private suspend fun fetchCandidate(bindingId: Long, id: String): RcPcSession? = try {
        owner.authorized { token -> api.getSession(token, deviceId(), bindingId, id) }
    } catch (e: CloudApiException) {
        if (e.status == 404 || e.baseCode == 404) null else throw e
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

    private fun fail(bindingId: Long, failure: RcCheckFailure) {
        store.saveFailed(bindingId, failure)
        state = RcCheckUiState.Failed(failure)
    }

    private fun deviceId(): String = RcIdentity.deviceId(appContext)

    private fun newCode(): String = (100_000_000 + Random.nextInt(900_000_000)).toString()

    private companion object {
        const val CHECK_ASSISTANT_ID = "check-a"
        const val CHECK_TIMEOUT_MS = 300_000L
        const val BUSY_CODE = "local_session_busy"
        const val HISTORY_POLL_MS = 2_000L
        const val HISTORY_LIMIT = 50
        const val MIN_VERIFY_STEP_MS = 700L
    }
}

/** Шаг мастера, к которому относится ошибка. */
enum class RcCheckStage { Connection, SessionId }

internal fun RcCheckFailure.stage(): RcCheckStage = when (this) {
    RcCheckFailure.NoTarget,
    RcCheckFailure.Timeout,
    RcCheckFailure.NoCode,
    is RcCheckFailure.Ui -> RcCheckStage.Connection

    RcCheckFailure.NoId,
    is RcCheckFailure.NotFound,
    is RcCheckFailure.NotMain,
    is RcCheckFailure.Verify -> RcCheckStage.SessionId
}



