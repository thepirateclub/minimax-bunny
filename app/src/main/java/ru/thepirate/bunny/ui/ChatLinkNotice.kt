package ru.thepirate.bunny.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.UiError

/** Честное сообщение, когда ссылка на чат не открылась. */
internal sealed interface ChatLinkNotice {
    data object Missing : ChatLinkNotice
    data class Unavailable(val error: UiError?) : ChatLinkNotice
}

@Composable
internal fun ChatLinkNoticeDialog(notice: ChatLinkNotice, onDismiss: () -> Unit) {
    val title = when (notice) {
        ChatLinkNotice.Missing -> stringResource(R.string.chat_link_missing_title)
        is ChatLinkNotice.Unavailable -> stringResource(R.string.chat_link_unavailable_title)
    }
    val text = when (notice) {
        ChatLinkNotice.Missing -> stringResource(R.string.chat_link_missing_text)
        is ChatLinkNotice.Unavailable -> if (notice.error != null) {
            stringResource(R.string.chat_link_unavailable_error, errorText(notice.error))
        } else {
            stringResource(R.string.chat_link_unavailable_loading)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.chat_link_notice_close))
            }
        },
    )
}
