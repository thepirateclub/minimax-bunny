package ru.thepirate.bunny.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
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

sealed interface MessagesUiState {
    data object Loading : MessagesUiState
    data class Ready(
        val messages: List<CloudMessage>,
        val nextCursor: String?,
        val hasMore: Boolean,
        val loadingOlder: Boolean = false,
        val olderError: UiError? = null,
    ) : MessagesUiState
    data class Failed(val error: UiError) : MessagesUiState
}

private class AuthRequiredException : Exception()
private class NoAgentException : Exception()

/** Состояние входа и облачных чатов; живёт в процессе приложения. */
class BunnyController private constructor(context: Context) {
    private val store = SessionStore(context)
    private val oauth = OAuthClient()
    private val api = CloudApi()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val refreshMutex = Mutex()
    private val agentMutex = Mutex()
    private val messageJobs = mutableMapOf<String, Job>()
    private var loginJob: Job? = null
    private var sessionsJob: Job? = null
    private var agentName: String? = null

    var authState by mutableStateOf<AuthUiState>(AuthUiState.LoggedOut)
        private set
    var sessionsState by mutableStateOf<SessionsUiState>(SessionsUiState.Idle)
        private set
    val messagesState = mutableStateMapOf<String, MessagesUiState>()

    /** Общий чат с Bunny и переписка в старых облачных чатах. */
    val chat = ChatController(this, api)

    init {
        if (store.load() != null) {
            authState = AuthUiState.LoggedIn
            loadSessions()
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
                        authState = AuthUiState.Failed(UiError.Unknown)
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
        messagesState.clear()
        chat.reset()
        sessionsState = SessionsUiState.Idle
        authState = AuthUiState.LoggedIn
        loadSessions()
    }

    fun logout() {
        loginJob?.cancel()
        loginJob = null
        sessionsJob?.cancel()
        messageJobs.values.forEach { it.cancel() }
        messageJobs.clear()
        val tokens = store.load()
        store.clear()
        agentName = null
        authState = AuthUiState.LoggedOut
        sessionsState = SessionsUiState.Idle
        messagesState.clear()
        chat.reset()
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

    fun ensureMessages(sessionId: String) {
        val existing = messagesState[sessionId]
        if (existing is MessagesUiState.Ready || existing === MessagesUiState.Loading) return
        reloadMessages(sessionId)
    }

    fun reloadMessages(sessionId: String) {
        if (sessionId.isBlank()) {
            messagesState[sessionId] = MessagesUiState.Failed(UiError.InvalidResponse)
            return
        }
        messageJobs[sessionId]?.cancel()
        messagesState[sessionId] = MessagesUiState.Loading
        messageJobs[sessionId] = scope.launch {
            try {
                val page = fetchMessages(sessionId, null)
                messagesState[sessionId] = MessagesUiState.Ready(page.items, page.nextCursor, page.hasMore)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                messagesState[sessionId] = MessagesUiState.Failed(mapError(e))
            }
        }
    }

    fun loadOlderMessages(sessionId: String) {
        val current = messagesState[sessionId] as? MessagesUiState.Ready ?: return
        if (current.loadingOlder || !current.hasMore || current.nextCursor == null) return
        messagesState[sessionId] = current.copy(loadingOlder = true, olderError = null)
        messageJobs[sessionId]?.cancel()
        messageJobs[sessionId] = scope.launch {
            try {
                val page = fetchMessages(sessionId, current.nextCursor)
                val base = messagesState[sessionId] as? MessagesUiState.Ready ?: current
                messagesState[sessionId] = base.copy(
                    messages = (page.items + base.messages).distinctBy { it.msgId },
                    nextCursor = page.nextCursor,
                    hasMore = page.hasMore,
                    loadingOlder = false,
                    olderError = null,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val base = messagesState[sessionId] as? MessagesUiState.Ready ?: current
                messagesState[sessionId] = base.copy(loadingOlder = false, olderError = mapError(e))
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

    private suspend fun fetchMessages(sessionId: String, before: String?): CloudPage<CloudMessage> = withAuth { token ->
        api.listMessages(token, sessionId, before, MESSAGE_PAGE_SIZE)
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
        authState = AuthUiState.LoggedOut
        sessionsState = SessionsUiState.Idle
    }

    internal fun mapError(e: Exception): UiError = when (e) {
        is AuthRequiredException -> UiError.AuthRequired
        is NoAgentException -> UiError.NoAgent
        is NetworkFailure -> UiError.Network
        is InvalidResponseException -> UiError.InvalidResponse
        is CloudApiException -> when {
            e.status == 401 -> UiError.AuthRequired
            e.baseCode != null -> UiError.Server(e.baseCode)
            e.serverMessage != null -> UiError.Upstream(e.serverMessage)
            else -> UiError.Http(e.status)
        }
        is OAuthFailure -> e.httpStatus?.let { UiError.Http(it) } ?: UiError.Unknown
        else -> UiError.Unknown
    }

    companion object {
        private const val SESSION_PAGE_SIZE = 30
        private const val MESSAGE_PAGE_SIZE = 50
        private const val EXPIRY_MARGIN_MS = 60_000L

        @Volatile
        private var instance: BunnyController? = null

        fun get(context: Context): BunnyController =
            instance ?: synchronized(this) {
                instance ?: BunnyController(context.applicationContext).also { instance = it }
            }
    }
}
