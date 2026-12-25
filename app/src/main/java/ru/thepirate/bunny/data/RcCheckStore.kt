package ru.thepirate.bunny.data

import android.content.Context

/** Постоянное состояние поиска главного диалога ПК (SharedPreferences bunny_rc_check). */
internal class RcCheckStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun clear() {
        prefs.edit().clear().apply()
    }

    fun bindingId(): Long = prefs.getLong(KEY_BINDING_ID, 0L)

    fun resetForBinding(bindingId: Long) {
        prefs.edit().clear().putLong(KEY_BINDING_ID, bindingId).apply()
    }

    fun status(): String? = prefs.getString(KEY_STATUS, null)

    fun autoDone(): Boolean = prefs.getBoolean(KEY_AUTO_DONE, false)

    fun loadState(): RcCheckUiState {
        val status = prefs.getString(KEY_STATUS, null)
        val code = prefs.getString(KEY_CODE, null)
        val sessionId = prefs.getString(KEY_CHECK_SESSION, null)?.takeIf { it.isNotBlank() }
        val title = prefs.getString(KEY_CHECK_TITLE, null)?.takeIf { it.isNotBlank() }
        return when (status) {
            STATUS_CONFIRMED -> RcCheckUiState.Confirmed(code.orEmpty(), sessionId.orEmpty(), title)
            STATUS_WAITING -> {
                // Ожидание прервано перезапуском приложения: повторно сообщение не шлём.
                saveFailed(bindingId(), RcCheckFailure.Timeout)
                RcCheckUiState.Failed(RcCheckFailure.Timeout)
            }
            STATUS_FAILED -> RcCheckUiState.Failed(loadFailure())
            else -> RcCheckUiState.Idle
        }
    }

    fun saveWaiting(bindingId: Long, code: String, sessionId: String, title: String?) {
        prefs.edit()
            .putLong(KEY_BINDING_ID, bindingId)
            .putString(KEY_STATUS, STATUS_WAITING)
            .putString(KEY_CODE, code)
            .putString(KEY_CHECK_SESSION, sessionId)
            .putString(KEY_CHECK_TITLE, title.orEmpty())
            .putBoolean(KEY_AUTO_DONE, true)
            .remove(KEY_FAILURE_KIND)
            .remove(KEY_FAILURE_ID)
            .remove(KEY_FAILURE_UI)
            .apply()
    }

    fun saveConfirmed(bindingId: Long, code: String, sessionId: String, title: String?) {
        prefs.edit()
            .putLong(KEY_BINDING_ID, bindingId)
            .putString(KEY_STATUS, STATUS_CONFIRMED)
            .putString(KEY_CODE, code)
            .putString(KEY_CHECK_SESSION, sessionId)
            .putString(KEY_CHECK_TITLE, title.orEmpty())
            .putBoolean(KEY_AUTO_DONE, true)
            .remove(KEY_FAILURE_KIND)
            .remove(KEY_FAILURE_ID)
            .remove(KEY_FAILURE_UI)
            .apply()
    }

    fun saveFailed(bindingId: Long, failure: RcCheckFailure) {
        val editor = prefs.edit()
            .putLong(KEY_BINDING_ID, bindingId)
            .putString(KEY_STATUS, STATUS_FAILED)
            .putBoolean(KEY_AUTO_DONE, true)
            .putString(KEY_FAILURE_KIND, failureKind(failure))
            .remove(KEY_FAILURE_ID)
            .remove(KEY_FAILURE_UI)
        when (failure) {
            is RcCheckFailure.NotFound -> editor.putString(KEY_FAILURE_ID, failure.sessionId)
            is RcCheckFailure.NotMain -> editor.putString(KEY_FAILURE_ID, failure.sessionId)
            is RcCheckFailure.Ui -> editor.putString(KEY_FAILURE_UI, encodeUiError(failure.error))
            is RcCheckFailure.Verify -> editor.putString(KEY_FAILURE_UI, encodeUiError(failure.error))
            else -> Unit
        }
        editor.apply()
    }

    private fun loadFailure(): RcCheckFailure = when (prefs.getString(KEY_FAILURE_KIND, null)) {
        KIND_NO_TARGET -> RcCheckFailure.NoTarget
        KIND_TIMEOUT -> RcCheckFailure.Timeout
        KIND_NO_CODE -> RcCheckFailure.NoCode
        KIND_NO_ID -> RcCheckFailure.NoId
        KIND_NOT_FOUND -> RcCheckFailure.NotFound(prefs.getString(KEY_FAILURE_ID, null).orEmpty())
        KIND_NOT_MAIN -> RcCheckFailure.NotMain(prefs.getString(KEY_FAILURE_ID, null).orEmpty())
        KIND_UI -> RcCheckFailure.Ui(decodeUiError(prefs.getString(KEY_FAILURE_UI, null)))
        KIND_VERIFY_UI -> RcCheckFailure.Verify(decodeUiError(prefs.getString(KEY_FAILURE_UI, null)))
        else -> RcCheckFailure.Ui(UiError.Unknown)
    }

    private fun failureKind(failure: RcCheckFailure): String = when (failure) {
        RcCheckFailure.NoTarget -> KIND_NO_TARGET
        RcCheckFailure.Timeout -> KIND_TIMEOUT
        RcCheckFailure.NoCode -> KIND_NO_CODE
        RcCheckFailure.NoId -> KIND_NO_ID
        is RcCheckFailure.NotFound -> KIND_NOT_FOUND
        is RcCheckFailure.NotMain -> KIND_NOT_MAIN
        is RcCheckFailure.Ui -> KIND_UI
        is RcCheckFailure.Verify -> KIND_VERIFY_UI
    }

    private fun encodeUiError(error: UiError): String = when (error) {
        UiError.Network -> "network"
        UiError.AuthRequired -> "auth"
        UiError.InvalidResponse -> "invalid"
        UiError.NoAgent -> "no_agent"
        UiError.LoginDenied -> "login_denied"
        UiError.LoginExpired -> "login_expired"
        UiError.Timeout -> "timeout"
        UiError.NotBound -> "not_bound"
        UiError.SessionBusy -> "busy"
        UiError.PcOffline -> "offline"
        UiError.PcModelUnavailable -> "pc_model_unavailable"
        UiError.PcTaskModelUnavailable -> "pc_task_model_unavailable"
        UiError.ChatModelUnavailable -> "chat_model_unavailable"
        UiError.Interrupted -> "interrupted"
        UiError.AttachmentTooLarge -> "attachment_too_large"
        UiError.AttachmentTotalTooLarge -> "attachment_total_too_large"
        UiError.AttachmentUnreadable -> "attachment_unreadable"
        UiError.AttachmentUploadFailed -> "attachment_upload_failed"
        UiError.AttachmentBusy -> "attachment_busy"
        UiError.Unknown -> "unknown"
        is UiError.Http -> "http:" + error.status
        is UiError.Server -> "server:" + (error.code?.toString() ?: "")
        is UiError.Upstream -> "upstream:" + error.text
    }

    private fun decodeUiError(raw: String?): UiError {
        val value = raw.orEmpty()
        if (value.startsWith("http:")) return UiError.Http(value.removePrefix("http:").toIntOrNull() ?: 0)
        if (value.startsWith("server:")) return UiError.Server(value.removePrefix("server:").toIntOrNull())
        if (value.startsWith("upstream:")) return UiError.Upstream(value.removePrefix("upstream:"))
        return when (value) {
            "network" -> UiError.Network
            "auth" -> UiError.AuthRequired
            "invalid" -> UiError.InvalidResponse
            "no_agent" -> UiError.NoAgent
            "login_denied" -> UiError.LoginDenied
            "login_expired" -> UiError.LoginExpired
            "timeout" -> UiError.Timeout
            "not_bound" -> UiError.NotBound
            "busy" -> UiError.SessionBusy
            "offline" -> UiError.PcOffline
            "pc_model_unavailable" -> UiError.PcModelUnavailable
            "pc_task_model_unavailable" -> UiError.PcTaskModelUnavailable
            "chat_model_unavailable" -> UiError.ChatModelUnavailable
            "interrupted" -> UiError.Interrupted
            "attachment_too_large" -> UiError.AttachmentTooLarge
            "attachment_total_too_large" -> UiError.AttachmentTotalTooLarge
            "attachment_unreadable" -> UiError.AttachmentUnreadable
            "attachment_upload_failed" -> UiError.AttachmentUploadFailed
            "attachment_busy" -> UiError.AttachmentBusy
            else -> UiError.Unknown
        }
    }

    private companion object {
        const val PREFS_NAME = "bunny_rc_check"
        const val KEY_BINDING_ID = "binding_id"
        const val KEY_AUTO_DONE = "auto_done"
        const val KEY_STATUS = "status"
        const val KEY_CODE = "code"
        const val KEY_CHECK_SESSION = "check_session_id"
        const val KEY_CHECK_TITLE = "check_session_title"
        const val KEY_FAILURE_KIND = "failure_kind"
        const val KEY_FAILURE_ID = "failure_id"
        const val KEY_FAILURE_UI = "failure_ui"
        const val STATUS_WAITING = "waiting"
        const val STATUS_CONFIRMED = "confirmed"
        const val STATUS_FAILED = "failed"
        const val KIND_NO_TARGET = "no_target"
        const val KIND_TIMEOUT = "timeout"
        const val KIND_NO_CODE = "no_code"
        const val KIND_NO_ID = "no_id"
        const val KIND_NOT_FOUND = "not_found"
        const val KIND_NOT_MAIN = "not_main"
        const val KIND_UI = "ui"
        const val KIND_VERIFY_UI = "verify_ui"
    }
}
