package ru.thepirate.bunny.data

data class TokenSet(
    val accessToken: String,
    val refreshToken: String,
    val expiresAtMs: Long,
    val scope: String,
)

data class DeviceAuthorization(
    val deviceCode: String,
    val userCode: String,
    val verificationUri: String,
    val verificationUriComplete: String?,
    val expiresInSec: Int,
    val intervalSec: Int,
)

data class CloudAgent(val name: String, val role: String?)

data class CloudSession(
    val sessionId: String,
    val title: String,
    val agentName: String?,
    val createdAtMs: Long?,
    val updatedAtMs: Long?,
    val archived: Boolean,
    val status: String?,
)

data class CloudToolCall(
    val toolName: String,
    val toolCallId: String,
    val status: Int?,
    val args: String?,
    val result: String?,
)

data class CloudMessage(
    val msgId: String,
    val role: String,
    val timestampMs: Long?,
    val content: String,
    val msgType: Int?,
    val thinkingContent: String,
    val toolCalls: List<CloudToolCall>,
    val attachments: List<ChatAttachment> = emptyList(),
)

/** Источник модели: облачный config аккаунта или каталог моделей привязанного ПК. */
enum class ModelOrigin { ACCOUNT, PC }

data class CloudModel(
    val providerId: String,
    val modelId: String,
    val displayName: String,
    /** Каталог ПК отмечает выбранную модель главного диалога. */
    val selected: Boolean,
    val variant: String?,
    val origin: ModelOrigin = ModelOrigin.PC,
    /** Имя провайдера из каталога (provider_name); если нет, группа берётся из provider_id. */
    val providerName: String? = null,
    /** Варианты рассуждения из ответа ПК (supported_variants), в порядке ответа. */
    val supportedVariants: List<String> = emptyList(),
    /** Режим рассуждения из thinking_config: switchable, forced_on, forced_off или hidden. */
    val thinkingMode: String? = null,
    /** Значение по умолчанию из thinking_config.default_value ("true" или "false"). */
    val thinkingDefault: String? = null,
    /** Уровни усилий рассуждения из ответа ПК (effort_options), в порядке ответа. */
    val effortOptions: List<String> = emptyList(),
    /** Уровень по умолчанию из ответа ПК (default_effort). */
    val defaultEffort: String? = null,
    /** Текущий уровень усилий из ответа ПК (thinking.effort). */
    val thinkingEffort: String? = null,
)

data class CloudPage<T>(
    val items: List<T>,
    val nextCursor: String?,
    val hasMore: Boolean,
)

sealed interface UiError {
    data object Network : UiError
    data object AuthRequired : UiError
    data object InvalidResponse : UiError
    data object NoAgent : UiError
    data object LoginDenied : UiError
    data object LoginExpired : UiError
    data class Http(val status: Int) : UiError
    data class Server(val code: Int?) : UiError
    data class Upstream(val text: String) : UiError
    data object Timeout : UiError
    data object NotBound : UiError
    data object SessionBusy : UiError
    data object PcOffline : UiError
    data object PcModelUnavailable : UiError
    data object PcTaskModelUnavailable : UiError
    data object ChatModelUnavailable : UiError
    data object Interrupted : UiError
    data object AttachmentTooLarge : UiError
    data object AttachmentTotalTooLarge : UiError
    data object AttachmentUnreadable : UiError
    data object AttachmentUploadFailed : UiError
    data object AttachmentBusy : UiError
    data object Unknown : UiError
}
