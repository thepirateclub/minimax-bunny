package ru.thepirate.bunny.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.RcChatController
import ru.thepirate.bunny.data.RcMainIdState
import ru.thepirate.bunny.data.RcPcSession

/** Ручной ввод ID главного диалога ПК: проверка через GET /session/{id} и добавление в список. */
@Composable
fun MainDialogSection(rcChat: RcChatController, currentMain: RcPcSession?) {
    val mainDialog = rcChat.mainDialog
    val state = mainDialog.state
    var input by remember { mutableStateOf(mainDialog.manualMainId.orEmpty()) }
    Column(modifier = Modifier.padding(vertical = 8.dp)) {
        Text(stringResource(R.string.rc_main_title), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            text = if (currentMain != null) {
                stringResource(
                    R.string.rc_main_current,
                    currentMain.title.ifBlank { stringResource(R.string.chat_untitled) },
                )
            } else {
                stringResource(R.string.rc_main_none)
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            label = { Text(stringResource(R.string.rc_main_id_label)) },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium,
            enabled = state !is RcMainIdState.Checking,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { rcChat.checkManualMainId(input) },
            enabled = input.isNotBlank() && state !is RcMainIdState.Checking,
        ) {
            if (state is RcMainIdState.Checking) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.rc_checking))
                }
            } else {
                Text(stringResource(R.string.rc_main_id_button))
            }
        }
        when (state) {
            RcMainIdState.Idle, RcMainIdState.Checking -> Unit
            RcMainIdState.Empty -> Hint(stringResource(R.string.rc_main_id_empty), MaterialTheme.colorScheme.error)
            RcMainIdState.NotFound -> Hint(stringResource(R.string.rc_main_id_not_found), MaterialTheme.colorScheme.error)
            is RcMainIdState.Valid -> Hint(
                stringResource(
                    R.string.rc_main_id_valid,
                    state.session.title.ifBlank { state.session.sessionId },
                ),
                MaterialTheme.colorScheme.primary,
            )
            is RcMainIdState.NotMain -> Hint(
                stringResource(
                    R.string.rc_main_id_not_main,
                    state.session.title.ifBlank { stringResource(R.string.chat_untitled) },
                    state.session.agentName ?: "?",
                    state.session.visibility ?: "?",
                    state.session.sessionType?.toString() ?: "?",
                ),
                MaterialTheme.colorScheme.error,
            )
            is RcMainIdState.Failed -> Hint(errorText(state.error), MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun Hint(text: String, color: Color) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = color,
        modifier = Modifier.padding(top = 8.dp),
    )
}
