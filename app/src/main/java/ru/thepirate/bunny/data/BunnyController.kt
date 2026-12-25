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
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface AuthUiState {
    data object LoggedOut : AuthUiState
    data object Starting : AuthUiState
    data class Waiting(val device: DeviceAuthorization) : AuthUiState
    data class Failed(val error: UiError) : AuthUiState
    data object LoggedIn : AuthUiState
}

sealed interface SessionsUiState {
    data object Idle : SessionsUiState
    data object Loading : SessionsUiState
    data class Ready(
        val sessions: List<CloudSession>,
        val nextCursor: String?,
        val hasMore: Boolean,
        val loadingMore: Boolean = false,
        val moreError: UiError? = null,
    ) : SessionsUiState
    data class Failed(val error: UiError) : SessionsUiState
}

internal class AuthRequiredException : Exception()
internal class NoAgentException : Exception()

/** Состояние входа и облачных чатов; живёт в процессе приложения. */
class BunnyController internal constructor(
    context: Context,
    private val api: CloudApi = CloudApi(),
    rcApi: RcApi = RcApi(),
) {
    private val store = SessionStore(context)
    private val oauth = OAuthClient()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val refreshMutex = Mutex()
    private val agentMutex = Mutex()
    private var loginJob: Job? = null
    private var sessionsJob: Job? = null
    private var agentName: String? = null

    var authState by mutableStateOf<AuthUiState>(AuthUiState.LoggedOut)
        private set
    var sessionsState by mutableStateOf<SessionsUiState>(SessionsUiState.Idle)
        private set

    /** Выбор моделей Bunny assistant и Task model из облачного config. Создаётся до чата: чат при создании читает models. */
    val models = ModelSettingsController(context.applicationContext, this, rcApi)

    /** Общий чат с Bunny и переписка в старых облачных чатах. */
    val chat = chatController(this, api)

    /** Привязка к ПК через Remote Control. */
    val rc = RcController(context.applicationContext, this, rcApi)

    /** Диалоги Bunny на привязанном ПК и переписка в них. */
    val rcChat = RcChatController(context.applicationContext, this, rcApi)

    /** Проверка связи с ПК кодом из 9 цифр после привязки. */
    val rcCheck = RcCheckController(context.applicationContext, this, rcApi)

    /** ID главного диалога ПК: подтверждённый мастером или найденный в каталоге ПК. */
    val mainDialogId: String?
        get() = (rcCheck.state as? RcCheckUiState.Confirmed)
            ?.sessionId
            ?.takeIf { it.isNotBlank() }
            ?: (rcChat.sessionsState as? RcSessionsUiState.Ready)
                ?.sessions
                ?.firstOrNull { it.isMain }
                ?.sessionId

    /** Главный диалог ПК, если ПК привязан: стартовый экран Bunny открывает его сразу. */
    val pairedPcMainDialogId: String?
        get() = if (rc.state.bindings.isNotEmpty()) mainDialogId else null

    /** Единый честный статус ПК по уже полученным состояниям: без новых флагов и опроса. */
    val pcStatus: PcStatus
        get() = resolvePcStatus(rc.state, rcCheck.state, rcChat.sessionsState)

    /** Ручная повторная проверка статуса существующими запросами, без фонового опроса. */
    fun retryPcStatus() {
        val bindings = rc.state
        val online = bindings.selectedBinding()?.online
        when {
            bindings.error != null || online != true -> rc.loadBindings()
            rcCheck.state is RcCheckUiState.Failed -> rcCheck.retry()
            rcChat.sessionsState is RcSessionsUiState.Failed -> rcChat.loadSessions()
            else -> rc.loadBindings()
        }
    }

    /** Обновление привязок и уже загруженного каталога ПК при открытии экрана. */
    fun refreshPcState() {
        if (authState !is AuthUiState.LoggedIn) return
        rc.loadBindings()
        rcChat.refreshSessions()
    }

    /** Возврат в приложение: свежий статус ПК, каталог и синхронизация открытого диалога. */
    fun onAppResumed() {
        if (authState !is AuthUiState.LoggedIn) return
        refreshPcState()
        rcChat.onAppResumed()
    }

    /** Приложение ушло в фон: опрос открытого диалога прекращается. */
    fun onAppBackgrounded() {
        rcChat.onAppBackgrounded()
    }

    /** Относится ли диалог к главному диалогу ПК. */
    fun isMainDialogSession(sessionId: String?): Boolean =
        sessionId != null && sessionId == mainDialogId

    /** Первое знакомство: показывается один раз до прохождения или пропуска. */
    val onboarding = OnboardingController.get(context.applicationContext)

    init {
        if (store.load() != null) {
            authState = AuthUiState.LoggedIn
            loadSessions()
            models.ensureLoaded()
        }
    }

    fun startLogin() {
        loginJob?.cancel()
        loginJob = scope.launch {
            authState = AuthUiState.Starting
            val pkce = oauth.createPkce()
            val device = try {
                oauth.requestDeviceCode(pkce.challenge)
            } catch (e: NetworkFailure) {
                authState = AuthUiState.Failed(UiError.Network)
                return@launch
            } catch (e: OAuthFailure) {
                authState = AuthUiState.Failed(mapError(e))
                return@launch
            } catch (e: Exception) {
                authState = AuthUiState.Failed(UiError.Unknown)
                return@launch
            }
            authState = AuthUiState.Waiting(device)
            val deadline = System.currentTimeMillis() + device.expiresInSec * 1000L
            var intervalMs = device.intervalSec.coerceAtLeast(1) * 1000L
            while (isActive) {
                delay(intervalMs)
                if (System.currentTimeMillis() >= deadline) {
                    authState = AuthUiState.Failed(UiError.LoginExpired)
                    return@launch
                }
                val result = try {
                    oauth.pollToken(device.deviceCode, pkce.verifier)
                } catch (e: NetworkFailure) {
                    authState = AuthUiState.Failed(UiError.Network)
                    return@launch
                }
                when (result) {
                    is OAuthClient.PollResult.Success -> {
                        onLoggedIn(result.tokens)
                        return@launch
                    }
                    OAuthClient.PollResult.Pending -> Unit
                    OAuthClient.PollResult.SlowDown -> intervalMs += 5000L
                    OAuthClient.PollResult.Denied -> {
                        authState = AuthUiState.Failed(UiError.LoginDenied)
                        return@launch
                    }
                    OAuthClient.PollResult.Expired -> {
                        authState = AuthUiState.Failed(UiError.LoginExpired)
                        return@launch
                    }
                    is OAuthClient.PollResult.Failed -> {
                        authState = AuthUiState.Failed(pollError(result))
                        return@launch
                    }
                }
            }
        }
    }

    fun cancelLogin() {
        loginJob?.cancel()
        loginJob = null
        if (authState !is AuthUiState.LoggedIn) {
            authState = AuthUiState.LoggedOut
        }
    }

    private fun onLoggedIn(tokens: TokenSet) {
        store.save(tokens)
        agentName = null
        chat.reset()
        rc.reset()
        rcChat.reset()
        rcCheck.reset()
        models.reset()
        sessionsState = SessionsUiState.Idle
        authState = AuthUiState.LoggedIn
        loadSessions()
        models.ensureLoaded()
    }

    fun logout() {
        loginJob?.cancel()
        loginJob = null
        sessionsJob?.cancel()
        val tokens = store.load()
        store.clear()
        agentName = null
        authState = AuthUiState.LoggedOut
        sessionsState = SessionsUiState.Idle
        chat.reset()
        rc.reset()
        rcChat.reset()
        rcCheck.reset()
        models.reset()
        if (tokens != null) {
            scope.launch {
                try {
                    oauth.revoke(tokens.refreshToken)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Отзыв токена необязателен: локально токены уже удалены.
                }
            }
        }
    }

    fun loadSessions() {
        if (authState !is AuthUiState.LoggedIn) return
        sessionsJob?.cancel()
        sessionsState = SessionsUiState.Loading
        sessionsJob = scope.launch {
            try {
                val page = fetchSessions(null)
                sessionsState = SessionsUiState.Ready(page.items, page.nextCursor, page.hasMore)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                sessionsState = SessionsUiState.Failed(mapError(e))
            }
        }
    }

    fun loadMoreSessions() {
        val current = sessionsState as? SessionsUiState.Ready ?: return
        if (current.loadingMore || !current.hasMore || current.nextCursor == null) return
        sessionsJob?.cancel()
        sessionsState = current.copy(loadingMore = true, moreError = null)
        sessionsJob = scope.launch {
            try {
                val page = fetchSessions(current.nextCursor)
                sessionsState = current.copy(
                    sessions = (current.sessions + page.items).distinctBy { it.sessionId },
                    nextCursor = page.nextCursor,
                    hasMore = page.hasMore,
                    loadingMore = false,
                    moreError = null,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val error = mapError(e)
                if (error == UiError.AuthRequired) {
                    sessionsState = SessionsUiState.Failed(error)
                } else {
                    sessionsState = current.copy(loadingMore = false, moreError = error)
                }
            }
        }
    }

    fun sessionTitle(sessionId: String?): String? {
        if (sessionId == null) return null
        val state = sessionsState as? SessionsUiState.Ready ?: return null
        return state.sessions.firstOrNull { it.sessionId == sessionId }?.title?.takeIf { it.isNotBlank() }
    }

    private suspend fun fetchSessions(cursor: String?): CloudPage<CloudSession> = withAuth { token ->
        val agent = ensureAgent(token)
        api.listSessions(token, agent, cursor, SESSION_PAGE_SIZE)
    }

    internal suspend fun resolveAgent(token: String): String = ensureAgent(token)

    private suspend fun ensureAgent(token: String): String {
        agentName?.let { return it }
        return agentMutex.withLock {
            agentName?.let { return@withLock it }
            val agents = api.listAgents(token)
            // Только агент Bunny (роль mavis) на облаке; чаты чужого агента не подставляем.
            val chosen = agents.firstOrNull { it.role == "mavis" } ?: throw NoAgentException()
            agentName = chosen.name
            chosen.name
        }
    }

    internal suspend fun <T> authorized(block: suspend (String) -> T): T = withAuth(block)

    private suspend fun <T> withAuth(block: suspend (String) -> T): T {
        val stored = store.load() ?: throw AuthRequiredException()
        val active = ensureUsableToken(stored)
        try {
            return block(active.accessToken)
        } catch (e: CloudApiException) {
            if (e.status != 401) throw e
            val refreshed = refreshTokens(active.accessToken) ?: throw AuthRequiredException()
            try {
                return block(refreshed.accessToken)
            } catch (e2: CloudApiException) {
                if (e2.status == 401) {
                    markLoggedOut()
                    throw AuthRequiredException()
                }
                throw e2
            }
        }
    }

    private suspend fun ensureUsableToken(tokens: TokenSet): TokenSet {
        if (tokens.expiresAtMs - System.currentTimeMillis() > EXPIRY_MARGIN_MS) return tokens
        return refreshTokens(tokens.accessToken) ?: throw AuthRequiredException()
    }

    private suspend fun refreshTokens(failedAccessToken: String): TokenSet? {
        return refreshMutex.withLock {
            val current = store.load() ?: return@withLock null
            if (current.accessToken.isNotBlank() && current.accessToken != failedAccessToken) {
                return@withLock current
            }
            if (current.refreshToken.isBlank()) {
                markLoggedOut()
                return@withLock null
            }
            when (val result = oauth.refresh(current.refreshToken)) {
                is OAuthClient.RefreshResult.Success -> {
                    store.save(result.tokens)
                    result.tokens
                }
                OAuthClient.RefreshResult.Rejected -> {
                    markLoggedOut()
                    null
                }
                is OAuthClient.RefreshResult.Failed -> throw OAuthFailure("refresh_failed", result.httpStatus)
            }
        }
    }

    private fun markLoggedOut() {
        store.clear()
        agentName = null
        chat.reset()
        rc.reset()
        rcChat.reset()
        rcCheck.reset()
        models.reset()
        authState = AuthUiState.LoggedOut
        sessionsState = SessionsUiState.Idle
    }

    internal fun mapError(e: Exception): UiError = toUiError(e)

    private fun pollError(result: OAuthClient.PollResult.Failed): UiError = when {
        result.reason == "invalid_token_response" -> UiError.InvalidResponse
        result.httpStatus != null -> UiError.Http(result.httpStatus)
        else -> UiError.Unknown
    }

    companion object {
        private const val SESSION_PAGE_SIZE = 30
        private const val EXPIRY_MARGIN_MS = 60_000L

        @Volatile
        private var instance: BunnyController? = null

        fun get(context: Context): BunnyController =
            instance ?: synchronized(this) {
                instance ?: BunnyController(context.applicationContext).also { instance = it }
            }
    }
}
