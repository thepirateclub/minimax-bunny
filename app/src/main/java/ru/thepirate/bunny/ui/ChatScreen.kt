package ru.thepirate.bunny.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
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
import ru.thepirate.bunny.data.FestiveSettingsController
import ru.thepirate.bunny.data.PcStatus
import ru.thepirate.bunny.data.placeExamplePrompt

/** Вкладка Bunny: главный диалог ПК, а без ПК - облачный чат с явной подписью. */
@Composable
fun ChatScreen(
    controller: BunnyController,
    onOpenRemoteControl: () -> Unit = {},
    onOpenModels: () -> Unit = {},
    onOpenChatLink: (String) -> Unit = {},
) {
    when (controller.authState) {
        AuthUiState.LoggedIn -> BunnyChatPane(controller, onOpenRemoteControl, onOpenModels, onOpenChatLink)
        else -> LoginPane(controller)
    }
}

@Composable
private fun BunnyChatPane(
    controller: BunnyController,
    onOpenRemoteControl: () -> Unit,
    onOpenModels: () -> Unit,
    onOpenChatLink: (String) -> Unit,
) {
    LaunchedEffect(Unit) { controller.refreshPcState() }
    val status = controller.pcStatus
    val mainId = controller.pairedPcMainDialogId
    val onStatusAction: (PcStatusAction) -> Unit = { action ->
        when (action) {
            PcStatusAction.OpenRemoteControl -> onOpenRemoteControl()
            PcStatusAction.Retry -> controller.retryPcStatus()
            PcStatusAction.None -> Unit
        }
    }
    val bindingsSettled = controller.rc.state.loaded || controller.rc.state.error != null
    val festive = FestiveSettingsController.get(LocalContext.current).enabled
    val examplePrompt = stringResource(R.string.onboarding_example_prompt)
    val targetReady = mainId != null || (bindingsSettled && status != PcStatus.Checking)
    LaunchedEffect(targetReady, mainId) {
        if (!targetReady || !controller.onboarding.takePendingExample()) return@LaunchedEffect
        if (mainId != null) {
            placeExamplePrompt(controller.rcChat, mainId, examplePrompt)
        } else {
            placeExamplePrompt(controller.chat, ChatController.NEW_CHAT_KEY, examplePrompt)
        }
    }
    when {
        !bindingsSettled -> CheckingPane(status)

        mainId != null -> ConversationScreen(
            chat = controller.rcChat,
            loggedIn = true,
            chatKey = mainId,
            sessionId = mainId,
            onNewChat = null,
            onSessionExpired = {},
            onOpenModels = onOpenModels,
            onChatLinkClick = onOpenChatLink,
            festive = festive,
            banner = if (status == PcStatus.Connected) {
                null
            } else {
                {
                    PcStatusCard(
                        status = status,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        onAction = onStatusAction,
                    )
                }
            },
        )

        else -> CloudWithoutPcConversation(controller, status, onStatusAction, onOpenModels, onOpenChatLink, festive)
    }
}

@Composable
private fun CheckingPane(status: PcStatus) {
    val ui = pcStatusUi(status)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        TypingDots(dotSize = 8.dp)
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(ui.labelRes),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(ui.explanationRes),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun CloudWithoutPcConversation(
    controller: BunnyController,
    status: PcStatus,
    onStatusAction: (PcStatusAction) -> Unit,
    onOpenModels: () -> Unit,
    onOpenChatLink: (String) -> Unit,
    festive: Boolean,
) {
    ConversationScreen(
        chat = controller.chat,
        loggedIn = true,
        chatKey = ChatController.NEW_CHAT_KEY,
        sessionId = null,
        onNewChat = { controller.chat.newChat(ChatController.NEW_CHAT_KEY) },
        onSessionExpired = {},
        onOpenModels = onOpenModels,
        onChatLinkClick = onOpenChatLink,
        festive = festive,
        banner = {
            PcStatusCard(
                status = status,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                onAction = onStatusAction,
            )
        },
    )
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
                    icon = UiIcon.Picture(R.drawable.game_carrot),
                    size = 104.dp,
                    iconSize = 58.dp,
                    background = MaterialTheme.colorScheme.primaryContainer,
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
                        clipboard?.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.clip_sign_in_link), link))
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
