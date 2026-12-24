package ru.thepirate.bunny.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.ChatUiController
import ru.thepirate.bunny.data.ConversationState

/** Честная подсказка, когда для облачного чата выбрана модель ПК. */
@Composable
fun ModelBlockedBar(
    chat: ChatUiController,
    key: String,
    sessionId: String?,
    state: ConversationState,
    onOpenModels: (() -> Unit)?,
) {
    val blocked = state.blockedModel ?: return
    val fallback = state.blockedFallback
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(
                text = stringResource(R.string.chat_model_pc_unavailable, humanModelName(blocked)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            if (fallback != null || onOpenModels != null) {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (fallback != null) {
                        BunnyButton(
                            text = stringResource(
                                R.string.chat_send_with_account_model,
                                humanModelName(fallback),
                            ),
                            onClick = { chat.sendWithAccountModel(key, sessionId) },
                            compact = true,
                        )
                    }
                    if (onOpenModels != null) {
                        BunnyButton(
                            text = stringResource(R.string.chat_change_model),
                            onClick = {
                                chat.dismissBlockedModel(key)
                                onOpenModels()
                            },
                            primary = false,
                            compact = true,
                        )
                    }
                }
            }
        }
    }
}
