package ru.thepirate.bunny.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.UiError

@Composable
fun errorText(error: UiError): String = when (error) {
    UiError.Network -> stringResource(R.string.error_network)
    UiError.AuthRequired -> stringResource(R.string.error_auth)
    UiError.InvalidResponse -> stringResource(R.string.error_invalid_response)
    UiError.NoAgent -> stringResource(R.string.error_no_agent)
    UiError.LoginDenied -> stringResource(R.string.login_denied)
    UiError.LoginExpired -> stringResource(R.string.login_expired)
    is UiError.Http -> stringResource(R.string.error_http, error.status)
    is UiError.Upstream -> error.text.ifBlank { stringResource(R.string.error_server) }
    is UiError.Server -> if (error.code != null) {
        stringResource(R.string.error_server_code, error.code)
    } else {
        stringResource(R.string.error_server)
    }
    UiError.Timeout -> stringResource(R.string.error_timeout)
    UiError.NotBound -> stringResource(R.string.error_no_bound_pc)
    UiError.SessionBusy -> stringResource(R.string.error_session_busy)
    UiError.Unknown -> stringResource(R.string.error_unknown)
}
