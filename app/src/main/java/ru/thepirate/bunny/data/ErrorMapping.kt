package ru.thepirate.bunny.data

/** Единое преобразование ошибок сети и API в понятные пользователю случаи. */
internal fun toUiError(e: Exception): UiError = when (e) {
    is AuthRequiredException -> UiError.AuthRequired
    is NoAgentException -> UiError.NoAgent
    is NotBoundException -> UiError.NotBound
    is NetworkFailure -> UiError.Network
    is InvalidResponseException -> UiError.InvalidResponse
    is CloudApiException -> when {
        e.status == 401 -> UiError.AuthRequired
        e.upstreamCode == "local_session_busy" -> UiError.SessionBusy
        e.upstreamCode.equals("DEVICE_OFFLINE", ignoreCase = true) -> UiError.PcOffline
        e.baseCode != null -> UiError.Server(e.baseCode)
        e.status in 500..599 -> UiError.Http(e.status)
        e.status == 429 || e.status == 408 || e.status == 504 -> UiError.Http(e.status)
        e.serverMessage != null -> UiError.Upstream(e.serverMessage)
        else -> UiError.Http(e.status)
    }
    is AttachmentTooLargeException -> UiError.AttachmentTooLarge
    is AttachmentUnreadableException -> UiError.AttachmentUnreadable
    is RcAttachmentUploadError -> UiError.AttachmentUploadFailed
    is OAuthFailure -> e.httpStatus?.let { UiError.Http(it) } ?: UiError.Unknown
    else -> UiError.Unknown
}

/** Итог отправки: успех только когда ответ пришёл и что-то содержит; пустое завершение - непонятный ответ, обрыв сети после части ответа - прерванный ответ. */
internal fun finalSendError(error: UiError?, hasPartial: Boolean): UiError? = when {
    error == null && hasPartial -> null
    error == null -> UiError.InvalidResponse
    error == UiError.Network && hasPartial -> UiError.Interrupted
    else -> error
}
