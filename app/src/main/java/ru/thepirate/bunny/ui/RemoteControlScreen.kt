package ru.thepirate.bunny.ui

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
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
import ru.thepirate.bunny.data.RcCheckUiState
import ru.thepirate.bunny.data.RcChatController
import ru.thepirate.bunny.data.RcController
import ru.thepirate.bunny.data.RcPcSession
import ru.thepirate.bunny.data.RcSessionsUiState
import ru.thepirate.bunny.data.RcUiState

/** Привязка телефона к ПК по 4-значному коду Remote Control, проверка связи и диалоги ПК. */
@Composable
fun RemoteControlScreen(controller: BunnyController, onOpenSession: (String) -> Unit) {
    val loggedIn = controller.authState is AuthUiState.LoggedIn
    if (!loggedIn) {
        Box(Modifier.fillMaxSize())
        return
    }
    val rc = controller.rc
    val rcChat = controller.rcChat
    val rcCheck = controller.rcCheck
    val state = rc.state
    var code by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { rc.loadBindings() }
    LaunchedEffect(state.bindings.size) {
        if (state.bindings.isNotEmpty()) {
            code = ""
            rcChat.loadSessions()
        }
    }
    val sessionsState = rcChat.sessionsState
    val sessions = (sessionsState as? RcSessionsUiState.Ready)
        ?.sessions
        ?.distinctBy { it.sessionId }
        .orEmpty()
    val mainSession = sessions.firstOrNull { it.isMain }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    ) {
        if (state.bindings.isEmpty()) {
            item(key = "pairing") {
                PairingSection(rc, state, code) { value -> code = value }
            }
        } else {
            item(key = "bound") { BoundSection(controller) }
            item(key = "main-dialog") { MainDialogSection(rcChat, mainSession) }
            item(key = "check") { ConnectionCheckSection(rcCheck) }
            item(key = "sessions-header") {
                SessionsHeader(
                    rcChat = rcChat,
                    state = sessionsState,
                    count = if (sessionsState is RcSessionsUiState.Ready) sessions.size else null,
                )
            }
            when (sessionsState) {
                RcSessionsUiState.Idle, RcSessionsUiState.Loading -> {
                    item(key = "sessions-loading") { LoadingRow() }
                }

                is RcSessionsUiState.Failed -> {
                    item(key = "sessions-failed") {
                        Column(Modifier.padding(vertical = 8.dp)) {
                            Text(
                                text = errorText(sessionsState.error),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                            TextButton(onClick = { rcChat.loadSessions() }) {
                                Text(stringResource(R.string.chat_retry))
                            }
                        }
                    }
                }

                is RcSessionsUiState.Ready -> {
                    if (sessions.isEmpty()) {
                        item(key = "sessions-empty") {
                            Text(
                                text = stringResource(R.string.rc_sessions_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 8.dp),
                            )
                        }
                    }
                    items(sessions, key = { it.sessionId }) { session ->
                        SessionRow(
                            session = session,
                            selected = rcCheck.selectedSessionId == session.sessionId,
                            onClick = { onOpenSession(session.sessionId) },
                            onSelectForCheck = {
                                rcCheck.selectSession(session.sessionId, session.title)
                            },
                        )
                        HorizontalDivider()
                    }
                    when {
                        sessionsState.loadingMore -> {
                            item(key = "sessions-more-loading") { LoadingMoreRow() }
                        }

                        sessionsState.moreError != null -> {
                            item(key = "sessions-more-error") {
                                Column(Modifier.padding(vertical = 8.dp)) {
                                    Text(
                                        text = errorText(sessionsState.moreError),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                    TextButton(onClick = { rcChat.loadMoreSessions() }) {
                                        Text(stringResource(R.string.chat_retry))
                                    }
                                }
                            }
                        }

                        sessionsState.hasMore -> {
                            item(key = "sessions-more") {
                                TextButton(onClick = { rcChat.loadMoreSessions() }) {
                                    Text(stringResource(R.string.chat_load_more))
                                }
                            }
                        }
                    }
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
        Button(
            onClick = { rc.confirmPairing(code) },
            enabled = code.length == 4 && !state.confirming,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (state.confirming) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
            } else {
                Text(stringResource(R.string.rc_connect))
            }
        }
        val error = state.error
        if (error != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = errorText(error),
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

@Composable
private fun BoundSection(controller: BunnyController) {
    val rc = controller.rc
    val state = rc.state
    Column {
        Text(stringResource(R.string.rc_bound_title), style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.rc_bound_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        state.bindings.forEachIndexed { index, binding ->
            val details = listOfNotNull(
                binding.platform,
                when (binding.online) {
                    true -> stringResource(R.string.rc_device_online)
                    false -> stringResource(R.string.rc_device_offline)
                    null -> null
                },
            ).joinToString(" · ")
            ListItem(
                headlineContent = {
                    Text(binding.deviceName ?: stringResource(R.string.rc_unknown_device))
                },
                supportingContent = if (details.isNotBlank()) {
                    { Text(details) }
                } else {
                    null
                },
            )
            if (index < state.bindings.lastIndex) HorizontalDivider()
        }
        Spacer(Modifier.height(8.dp))
        TextButton(
            onClick = { rc.loadBindings() },
            enabled = !state.loading,
        ) {
            if (state.loading) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.rc_checking))
                }
            } else {
                Text(stringResource(R.string.rc_refresh))
            }
        }
        val error = state.error
        if (error != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = errorText(error),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun ConnectionCheckSection(check: RcCheckController) {
    val state = check.state
    val selectedTitle = check.selectedSessionTitle ?: check.selectedSessionId
    val checkTarget = check.checkSessionTitle ?: check.checkSessionId
        ?: stringResource(R.string.rc_check_target_unknown)
    Column(modifier = Modifier.padding(vertical = 8.dp)) {
        Text(stringResource(R.string.rc_check_title), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            text = if (selectedTitle != null) {
                stringResource(R.string.rc_check_selected, selectedTitle)
            } else {
                stringResource(R.string.rc_check_no_dialog)
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        when (state) {
            RcCheckUiState.Idle, RcCheckUiState.NeedsDialog -> Unit

            is RcCheckUiState.Waiting -> {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.rc_check_waiting, state.code, checkTarget),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }

            is RcCheckUiState.Confirmed -> {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.rc_check_confirmed, checkTarget, state.code),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            is RcCheckUiState.Failed -> {
                Spacer(Modifier.height(8.dp))
                val code = state.code
                Text(
                    text = if (code != null) {
                        stringResource(R.string.rc_check_failed, checkTarget, code)
                    } else {
                        stringResource(R.string.rc_check_failed_nocode)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                val error = state.error
                if (error != null) {
                    Text(
                        text = errorText(error),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { check.checkNow() },
            enabled = state !is RcCheckUiState.Waiting,
        ) {
            Text(stringResource(R.string.rc_check_button))
        }
    }
}

@Composable
private fun SessionsHeader(rcChat: RcChatController, state: RcSessionsUiState, count: Int?) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = if (count != null) {
                stringResource(R.string.rc_sessions_title_count, count)
            } else {
                stringResource(R.string.rc_sessions_title)
            },
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f),
        )
        TextButton(
            onClick = { rcChat.loadSessions() },
            enabled = state !is RcSessionsUiState.Loading,
        ) {
            if (state is RcSessionsUiState.Loading) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.rc_checking))
                }
            } else {
                Text(stringResource(R.string.rc_refresh))
            }
        }
    }
}

@Composable
private fun SessionRow(
    session: RcPcSession,
    selected: Boolean,
    onClick: () -> Unit,
    onSelectForCheck: () -> Unit,
) {
    val details = buildList {
        if (session.isMain) add(stringResource(R.string.rc_sessions_main_badge))
        if (session.running) add(stringResource(R.string.rc_sessions_running))
        session.updatedAtMs?.let { add(formatTimestamp(it)) }
    }.joinToString(" · ")
    ListItem(
        headlineContent = {
            Text(session.title.ifBlank { stringResource(R.string.chat_untitled) })
        },
        supportingContent = if (details.isNotBlank()) {
            { Text(details) }
        } else {
            null
        },
        trailingContent = if (selected) {
            { Text(stringResource(R.string.rc_sessions_selected)) }
        } else {
            {
                TextButton(
                    onClick = onSelectForCheck,
                    contentPadding = PaddingValues(horizontal = 8.dp),
                ) {
                    Text(stringResource(R.string.rc_sessions_use_for_check))
                }
            }
        },
        colors = if (selected) {
            ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
        } else {
            ListItemDefaults.colors()
        },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
private fun LoadingRow() {
    Row(
        modifier = Modifier.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.rc_checking), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun LoadingMoreRow() {
    Row(
        modifier = Modifier.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.chat_loading_more), style = MaterialTheme.typography.bodySmall)
    }
}
