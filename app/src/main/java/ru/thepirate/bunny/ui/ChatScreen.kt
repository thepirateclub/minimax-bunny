package ru.thepirate.bunny.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.AuthUiState
import ru.thepirate.bunny.data.BunnyController
import ru.thepirate.bunny.data.ChatController

/** Вкладка Bunny: главный диалог ПК, а без ПК - облачный чат с явной подписью. */
@Composable
fun ChatScreen(controller: BunnyController) {
    when (controller.authState) {
        AuthUiState.LoggedIn -> BunnyChatPane(controller)
        else -> LoginPane(controller)
    }
}

@Composable
private fun BunnyChatPane(controller: BunnyController) {
    val rcState = controller.rc.state
    LaunchedEffect(Unit) { controller.rc.ensureBindingsLoaded() }
    val mainId = controller.pairedPcMainDialogId
    val bindingsChecked = rcState.loaded || rcState.error != null
    when {
        !bindingsChecked -> Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            LoadingState(text = stringResource(R.string.chat_checking_pc))
        }

        mainId != null -> ConversationScreen(
            chat = controller.rcChat,
            loggedIn = true,
            chatKey = mainId,
            sessionId = mainId,
            onNewChat = null,
            onSessionExpired = {},
        )

        else -> CloudWithoutPcConversation(controller, rcState.error != null)
    }
}

@Composable
private fun CloudWithoutPcConversation(controller: BunnyController, checkFailed: Boolean) {
    val message = when {
        checkFailed -> stringResource(R.string.chat_off_pc_check_failed)
        controller.rc.state.bindings.isEmpty() -> stringResource(R.string.chat_off_pc_no_pc)
        else -> stringResource(R.string.chat_off_pc_no_main)
    }
    ConversationScreen(
        chat = controller.chat,
        loggedIn = true,
        chatKey = ChatController.NEW_CHAT_KEY,
        sessionId = null,
        onNewChat = { controller.chat.newChat(ChatController.NEW_CHAT_KEY) },
        onSessionExpired = {},
        banner = { OffPcBanner(message) },
    )
}

@Composable
private fun OffPcBanner(message: String) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconBadge(
                icon = ChatIcons.Monitor,
                size = 34.dp,
                iconSize = 17.dp,
                background = MaterialTheme.colorScheme.tertiaryContainer,
                tint = MaterialTheme.colorScheme.onTertiaryContainer,
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.chat_off_pc_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun LoginPane(controller: BunnyController) {
    val state = controller.authState
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        when (state) {
            AuthUiState.LoggedOut -> {
                IconBadge(
                    icon = ChatIcons.Carrot,
                    size = 104.dp,
                    iconSize = 58.dp,
                    background = MaterialTheme.colorScheme.primaryContainer,
                    colorIcon = true,
                )
                Spacer(Modifier.height(26.dp))
                Text(
                    text = stringResource(R.string.sign_in_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.sign_in_description),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(26.dp))
                BunnyButton(
                    text = stringResource(R.string.sign_in_button),
                    onClick = { controller.startLogin() },
                    icon = ChatIcons.Link,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            AuthUiState.Starting -> {
                LoadingState(text = stringResource(R.string.sign_in_requesting))
            }

            is AuthUiState.Waiting -> {
                val device = state.device
                val link = device.verificationUriComplete?.takeIf { it.isNotBlank() } ?: device.verificationUri
                IconBadge(
                    icon = ChatIcons.Link,
                    size = 72.dp,
                    iconSize = 32.dp,
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.sign_in_page_prompt),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(12.dp))
                BunnyCard(modifier = Modifier.fillMaxWidth()) {
                    SelectionContainer {
                        Text(
                            text = device.userCode,
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 4.sp,
                            color = MaterialTheme.colorScheme.primary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    SelectionContainer {
                        Text(
                            text = device.verificationUri,
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                BunnyButton(
                    text = stringResource(R.string.sign_in_open_browser),
                    onClick = {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(link))
                        try {
                            context.startActivity(intent)
                        } catch (e: ActivityNotFoundException) {
                            // Браузер не найден: ссылку можно скопировать кнопкой ниже.
                        }
                    },
                    icon = ChatIcons.Link,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                BunnyButton(
                    text = stringResource(R.string.sign_in_copy_link),
                    onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        clipboard?.setPrimaryClip(ClipData.newPlainText("sign-in link", link))
                        Toast.makeText(context, R.string.sign_in_link_copied, Toast.LENGTH_SHORT).show()
                    },
                    icon = ChatIcons.Copy,
                    primary = false,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(20.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TypingDots()
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.sign_in_waiting), style = MaterialTheme.typography.bodyMedium)
                }
                Spacer(Modifier.height(4.dp))
                TextButton(onClick = { controller.cancelLogin() }) {
                    Text(stringResource(R.string.sign_in_cancel))
                }
            }

            is AuthUiState.Failed -> {
                ErrorState(
                    message = errorText(state.error),
                    retryLabel = stringResource(R.string.sign_in_retry),
                    onRetry = { controller.startLogin() },
                )
                TextButton(onClick = { controller.cancelLogin() }) {
                    Text(stringResource(R.string.sign_in_cancel))
                }
            }

            AuthUiState.LoggedIn -> Unit
        }
    }
}
