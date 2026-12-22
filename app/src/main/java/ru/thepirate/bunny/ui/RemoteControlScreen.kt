package ru.thepirate.bunny.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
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

/** Привязка телефона к ПК по 4-значному коду Remote Control. */
@Composable
fun RemoteControlScreen(controller: BunnyController) {
    val loggedIn = controller.authState is AuthUiState.LoggedIn
    if (!loggedIn) {
        Box(Modifier.fillMaxSize())
        return
    }
    val rc = controller.rc
    val state = rc.state
    var code by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { rc.loadBindings() }
    LaunchedEffect(state.bindings.size) {
        if (state.bindings.isNotEmpty()) code = ""
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp),
    ) {
        if (state.bindings.isEmpty()) {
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
                onValueChange = { value -> code = value.filter { it.isDigit() }.take(4) },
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
            if (state.error != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = errorText(state.error),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (state.loading) {
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.rc_checking), style = MaterialTheme.typography.bodySmall)
                }
            }
            Spacer(Modifier.height(8.dp))
            TextButton(
                onClick = { rc.loadBindings() },
                enabled = !state.loading && !state.confirming,
            ) {
                Text(stringResource(R.string.rc_refresh))
            }
        } else {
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
            if (state.error != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = errorText(state.error),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}
