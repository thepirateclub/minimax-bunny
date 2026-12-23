package ru.thepirate.bunny.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.AuthUiState
import ru.thepirate.bunny.data.BunnyController
import ru.thepirate.bunny.data.RcCheckController
import ru.thepirate.bunny.data.RcCheckFailure
import ru.thepirate.bunny.data.RcCheckStage
import ru.thepirate.bunny.data.RcCheckUiState
import ru.thepirate.bunny.data.RcController
import ru.thepirate.bunny.data.RcDeviceBinding
import ru.thepirate.bunny.data.RcSessionsUiState
import ru.thepirate.bunny.data.RcUiState
import ru.thepirate.bunny.data.UiError
import ru.thepirate.bunny.data.stage

/** Связь телефона с ПК по 4-значному коду Remote Control и мастер подключения главного чата. */
@Composable
fun RemoteControlScreen(controller: BunnyController) {
    val loggedIn = controller.authState is AuthUiState.LoggedIn
    if (!loggedIn) {
        Box(Modifier.fillMaxSize())
        return
    }
    val rc = controller.rc
    val rcChat = controller.rcChat
    val rcCheck = controller.rcCheck
    val state = rc.state
    val confirmed = rcCheck.state is RcCheckUiState.Confirmed
    var code by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { rc.loadBindings() }
    LaunchedEffect(confirmed, state.bindings.size) {
        if (state.bindings.isNotEmpty()) {
            code = ""
            // Диалоги ПК нужны мастеру до успеха; после успеха экран показывает только ПК.
            if (!confirmed) rcChat.loadSessions()
        }
    }
    val pc = selectedBinding(state.bindings)
    val loadError = state.error
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    ) {
        when {
            confirmed && pc != null -> {
                item(key = "wizard-done") { ConnectedPcScreen(pc) }
            }
            confirmed && loadError != null -> {
                item(key = "pc-error") { PcLoadError(loadError) { rc.loadBindings() } }
            }
            confirmed && (state.loading || !state.loaded) -> {
                item(key = "pc-loading") {
                    LoadingRow(stringResource(R.string.rc_wizard_pc_loading))
                }
            }
            state.bindings.isEmpty() -> {
                item(key = "pairing") {
                    PairingSection(rc, state, code) { value -> code = value }
                }
            }
            else -> {
                item(key = "wizard") {
                    MainChatWizard(check = rcCheck, sessionsState = rcChat.sessionsState, pc = pc)
                }
            }
        }
    }
}

@Composable
private fun PairingSection(
    rc: RcController,
    state: RcUiState,
    code: String,
    onCodeChange: (String) -> Unit,
) {
    Column {
        Text(stringResource(R.string.rc_title), style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.rc_instructions),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            value = code,
            onValueChange = { value -> onCodeChange(value.filter { it.isDigit() }.take(4)) },
            label = { Text(stringResource(R.string.rc_code_label)) },
            singleLine = true,
            enabled = !state.confirming,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.NumberPassword,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(
                onDone = { if (code.length == 4 && !state.confirming) rc.confirmPairing(code) },
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        BunnyButton(
            text = stringResource(R.string.rc_connect),
            onClick = { rc.confirmPairing(code) },
            enabled = code.length == 4 && !state.confirming,
            loading = state.confirming,
            modifier = Modifier.fillMaxWidth(),
        )
        val pairingError = state.pairingError
        val error = pairingError ?: state.error
        if (error != null) {
            Spacer(Modifier.height(8.dp))
            val context = if (pairingError != null) ErrorContext.Pairing else ErrorContext.General
            Text(
                text = errorText(error, context),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        if (state.loading) {
            Spacer(Modifier.height(12.dp))
            LoadingRow()
        }
        Spacer(Modifier.height(8.dp))
        TextButton(
            onClick = { rc.loadBindings() },
            enabled = !state.loading && !state.confirming,
        ) {
            Text(stringResource(R.string.rc_refresh))
        }
    }
}

/** Мастер подключения главного чата: проверка связи кодом, затем автоматическая проверка ID. */
@Composable
private fun MainChatWizard(
    check: RcCheckController,
    sessionsState: RcSessionsUiState,
    pc: RcDeviceBinding?,
) {
    val state = check.state
    val connectionStep = connectionStep(state, sessionsState)
    val sessionStep = sessionStep(state)
    Column {
        Text(stringResource(R.string.rc_wizard_title), style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.rc_wizard_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (pc != null) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.rc_pc_name),
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.width(12.dp))
                PcStatusLine(pc)
            }
            if (pc.online == false) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.rc_wizard_pc_offline_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        StepRow(1, stringResource(R.string.rc_wizard_step_connection_title), connectionStep)
        Spacer(Modifier.height(12.dp))
        StepRow(2, stringResource(R.string.rc_wizard_step_session_title), sessionStep)
        Spacer(Modifier.height(16.dp))
        when {
            state is RcCheckUiState.Failed -> {
                BunnyButton(
                    text = stringResource(R.string.rc_wizard_retry),
                    onClick = { check.retry() },
                    icon = ChatIcons.Refresh,
                )
            }
            state is RcCheckUiState.Idle && sessionsState is RcSessionsUiState.Failed -> {
                BunnyButton(
                    text = stringResource(R.string.rc_wizard_retry),
                    onClick = { check.retry() },
                    icon = ChatIcons.Refresh,
                )
            }
            state is RcCheckUiState.Idle && sessionsState is RcSessionsUiState.Ready -> {
                if (sessionsState.sessions.isEmpty()) {
                    BunnyButton(
                        text = stringResource(R.string.rc_wizard_retry),
                        onClick = { check.retry() },
                        icon = ChatIcons.Refresh,
                    )
                } else {
                    BunnyButton(
                        text = stringResource(R.string.rc_wizard_start),
                        onClick = { check.checkNow() },
                        icon = ChatIcons.Play,
                    )
                }
            }
        }
    }
}

@Composable
private fun ConnectedPcScreen(pc: RcDeviceBinding) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon = ChatIcons.Check, size = 34.dp, iconSize = 18.dp)
            Spacer(Modifier.width(10.dp))
            Text(
                text = stringResource(R.string.rc_wizard_success_title),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.rc_wizard_success_message),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(20.dp))
        BunnyCard(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(
                    icon = ChatIcons.Monitor,
                    size = 42.dp,
                    iconSize = 20.dp,
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.rc_pc_name),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Spacer(Modifier.height(4.dp))
                    PcStatusLine(pc)
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = when (pc.online) {
                    false -> stringResource(R.string.rc_wizard_pc_caption_offline)
                    else -> stringResource(R.string.rc_wizard_pc_caption_online)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PcStatusLine(pc: RcDeviceBinding) {
    val online = pc.online
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .background(
                    color = when (online) {
                        true -> MaterialTheme.colorScheme.primary
                        false -> MaterialTheme.colorScheme.error
                        null -> MaterialTheme.colorScheme.outline
                    },
                    shape = CircleShape,
                ),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = when (online) {
                true -> stringResource(R.string.rc_device_online)
                false -> stringResource(R.string.rc_device_offline)
                null -> stringResource(R.string.rc_status_unknown)
            },
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun PcLoadError(error: UiError, onRetry: () -> Unit) {
    Column(modifier = Modifier.padding(top = 12.dp)) {
        Text(
            text = stringResource(R.string.rc_wizard_pc_load_failed, errorText(error)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
        )
        Spacer(Modifier.height(8.dp))
        BunnyButton(
            text = stringResource(R.string.rc_wizard_retry),
            onClick = onRetry,
            icon = ChatIcons.Refresh,
        )
    }
}

private enum class StepStatus { Pending, Active, Done, Failed }

private data class StepInfo(
    val status: StepStatus,
    val text: String,
    val hint: String? = null,
)

@Composable
private fun connectionStep(state: RcCheckUiState, sessionsState: RcSessionsUiState): StepInfo = when (state) {
    RcCheckUiState.Idle -> when (sessionsState) {
        RcSessionsUiState.Idle, RcSessionsUiState.Loading -> StepInfo(
            StepStatus.Active,
            stringResource(R.string.rc_wizard_step_connection_preparing),
        )
        is RcSessionsUiState.Failed -> StepInfo(
            StepStatus.Failed,
            stringResource(R.string.rc_wizard_sessions_failed, errorText(sessionsState.error)),
        )
        is RcSessionsUiState.Ready -> if (sessionsState.sessions.isEmpty()) {
            StepInfo(StepStatus.Failed, stringResource(R.string.rc_main_error_notarget))
        } else {
            StepInfo(
                StepStatus.Pending,
                stringResource(R.string.rc_wizard_step_connection_ready),
            )
        }
    }
    is RcCheckUiState.Waiting -> StepInfo(
        status = StepStatus.Active,
        text = stringResource(
            R.string.rc_wizard_step_connection_waiting,
            state.code,
            state.sessionTitle ?: stringResource(R.string.rc_wizard_target_chat),
        ),
        hint = stringResource(R.string.rc_wizard_step_connection_hint),
    )
    is RcCheckUiState.Verifying, is RcCheckUiState.Confirmed -> StepInfo(
        StepStatus.Done,
        stringResource(R.string.rc_wizard_step_connection_done),
    )
    is RcCheckUiState.Failed -> if (state.failure.stage() == RcCheckStage.Connection) {
        StepInfo(StepStatus.Failed, failureText(state.failure))
    } else {
        StepInfo(StepStatus.Done, stringResource(R.string.rc_wizard_step_connection_done))
    }
}

@Composable
private fun sessionStep(state: RcCheckUiState): StepInfo = when (state) {
    RcCheckUiState.Idle, is RcCheckUiState.Waiting -> StepInfo(
        StepStatus.Pending,
        stringResource(R.string.rc_wizard_step_session_pending),
    )
    is RcCheckUiState.Verifying -> StepInfo(
        StepStatus.Active,
        stringResource(R.string.rc_wizard_step_session_active),
    )
    is RcCheckUiState.Confirmed -> StepInfo(
        StepStatus.Done,
        stringResource(R.string.rc_wizard_step_session_done),
    )
    is RcCheckUiState.Failed -> if (state.failure.stage() == RcCheckStage.SessionId) {
        StepInfo(StepStatus.Failed, failureText(state.failure))
    } else {
        StepInfo(StepStatus.Pending, stringResource(R.string.rc_wizard_step_session_pending))
    }
}

@Composable
private fun StepRow(number: Int, title: String, step: StepInfo) {
    Row(modifier = Modifier.fillMaxWidth()) {
        StepMarker(number, step.status)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(2.dp))
            Text(
                text = step.text,
                style = MaterialTheme.typography.bodySmall,
                color = when (step.status) {
                    StepStatus.Failed -> MaterialTheme.colorScheme.error
                    StepStatus.Done -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            if (step.hint != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = step.hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun StepMarker(number: Int, status: StepStatus) {
    if (status == StepStatus.Active) {
        CircularProgressIndicator(
            modifier = Modifier
                .padding(top = 2.dp)
                .size(20.dp),
            strokeWidth = 2.dp,
        )
        return
    }
    val background = when (status) {
        StepStatus.Done -> MaterialTheme.colorScheme.primary
        StepStatus.Failed -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val foreground = when (status) {
        StepStatus.Done -> MaterialTheme.colorScheme.onPrimary
        StepStatus.Failed -> MaterialTheme.colorScheme.onError
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Box(
        modifier = Modifier
            .size(22.dp)
            .background(background, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        when (status) {
            StepStatus.Done -> Icon(ChatIcons.Check, null, Modifier.size(13.dp), tint = foreground)
            StepStatus.Failed -> Icon(ChatIcons.Close, null, Modifier.size(12.dp), tint = foreground)
            else -> Text(number.toString(), style = MaterialTheme.typography.labelMedium, color = foreground)
        }
    }
}

@Composable
private fun failureText(failure: RcCheckFailure): String = when (failure) {
    RcCheckFailure.NoTarget -> stringResource(R.string.rc_main_error_notarget)
    RcCheckFailure.Timeout -> stringResource(R.string.rc_main_error_timeout)
    RcCheckFailure.NoCode -> stringResource(R.string.rc_main_error_nocode)
    RcCheckFailure.NoId -> stringResource(R.string.rc_main_error_noid)
    is RcCheckFailure.NotFound -> stringResource(R.string.rc_main_error_notfound)
    is RcCheckFailure.NotMain -> stringResource(R.string.rc_main_error_notmain)
    is RcCheckFailure.Ui -> errorText(failure.error)
    is RcCheckFailure.Verify -> errorText(failure.error)
}

private fun selectedBinding(bindings: List<RcDeviceBinding>): RcDeviceBinding? =
    bindings.firstOrNull { it.online == true } ?: bindings.firstOrNull()

@Composable
private fun LoadingRow(text: String = stringResource(R.string.rc_checking)) {
    Row(
        modifier = Modifier.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodySmall)
    }
}
