package ru.thepirate.bunny.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.UiError

/** Контекст показа: при подтверждении кода важнее подсказка про код на компьютере. */
enum class ErrorContext { General, Pairing }

internal fun errorMessageRes(error: UiError, context: ErrorContext = ErrorContext.General): Int = when (error) {
    UiError.Network -> R.string.error_network
    UiError.AuthRequired -> R.string.error_auth
    UiError.InvalidResponse -> if (context == ErrorContext.Pairing) {
        R.string.error_pairing_invalid_response
    } else {
        R.string.error_invalid_response
    }
    UiError.NoAgent -> R.string.error_no_agent
    UiError.LoginDenied -> R.string.login_denied
    UiError.LoginExpired -> R.string.login_expired
    UiError.Timeout -> R.string.error_timeout
    UiError.NotBound -> R.string.error_no_bound_pc
    UiError.SessionBusy -> R.string.error_session_busy
    UiError.PcOffline -> R.string.error_pc_offline
    UiError.PcModelUnavailable -> R.string.models_pc_unavailable
    UiError.PcTaskModelUnavailable -> R.string.models_task_pc_unavailable
    UiError.ChatModelUnavailable -> R.string.error_chat_model_account_failed
    UiError.Interrupted -> R.string.error_interrupted
    UiError.AttachmentTooLarge -> R.string.error_attachment_too_large
    UiError.AttachmentTotalTooLarge -> R.string.error_attachment_total_too_large
    UiError.AttachmentUnreadable -> R.string.error_attachment_unreadable
    UiError.AttachmentUploadFailed -> R.string.error_attachment_upload_failed
    UiError.AttachmentBusy -> R.string.error_attachment_busy
    UiError.Unknown -> R.string.error_unknown
    is UiError.Http -> httpMessageRes(error.status, context)
    is UiError.Server, is UiError.Upstream -> if (context == ErrorContext.Pairing) {
        R.string.error_pairing_refused
    } else {
        R.string.error_http
    }
}

private fun httpMessageRes(status: Int, context: ErrorContext): Int = when {
    status == 401 -> R.string.error_auth
    status == 408 || status == 504 -> R.string.error_server_timeout
    status == 429 -> R.string.error_rate_limited
    status in 500..599 -> R.string.error_server
    status in 400..499 -> if (context == ErrorContext.Pairing) {
        R.string.error_pairing_refused
    } else {
        R.string.error_http
    }
    else -> R.string.error_unknown
}

@Composable
fun errorText(error: UiError, context: ErrorContext = ErrorContext.General): String =
    stringResource(errorMessageRes(error, context))
