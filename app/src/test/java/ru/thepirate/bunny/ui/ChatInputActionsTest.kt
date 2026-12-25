package ru.thepirate.bunny.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.thepirate.bunny.data.MessageOutcome
import java.io.File

class ChatInputActionsTest {
    private val moduleDir = listOf(File("."), File("app"))
        .firstOrNull { File(it, "src/main/res/values-ru/strings.xml").isFile }
        ?: error("strings.xml not found")
    private val stringsFile = File(moduleDir, "src/main/res/values-ru/strings.xml")
    private val uiDir = File(moduleDir, "src/main/java/ru/thepirate/bunny/ui")

    private fun entries(): Map<String, String> {
        val xml = stringsFile.readText()
        return Regex("<string name=\"([^\"]+)\">([^<]*)</string>")
            .findAll(xml)
            .associate { it.groupValues[1] to it.groupValues[2] }
    }

    private fun actions(
        role: String = "assistant",
        hasText: Boolean = true,
        streaming: Boolean = false,
        outcome: MessageOutcome? = MessageOutcome.DONE,
        isLatest: Boolean = true,
        sending: Boolean = false,
    ) = answerActions(
        role = role,
        hasText = hasText,
        streaming = streaming,
        outcome = outcome,
        isLatest = isLatest,
        sending = sending,
    )

    @Test
    fun newChatIsOneDirectActionWithoutMenuOrAttachmentLook() {
        val all = entries()
        assertEquals("Новый чат", all["chat_new_chat"])

        val input = File(uiDir, "ChatInput.kt").readText()
        assertFalse("no one-item dropdown", input.contains("DropdownMenu"))
        assertFalse("no plus icon for new chat", input.contains("ChatIcons.Add"))
        assertTrue("visible Russian label", input.contains("stringResource(R.string.chat_new_chat)"))
        assertTrue("direct tap performs new chat", input.contains("bouncyClickable(enabled = enabled, scaleDown = 0.94f, onClick = onNewChat)"))
        assertTrue("new chat button shown only when caller provided it", input.contains("if (onNewChat != null)"))
        val newChatButton = input.substringAfter("private fun NewChatButton")
            .substringBefore("private fun SendStopButton")
        assertFalse(
            "new chat does not look like attaching",
            newChatButton.contains("Paperclip") || newChatButton.contains("AttachButton"),
        )
        assertTrue("attach button only where files can be sent", input.contains("if (chat.supportsAttachments)"))
        assertFalse("new chat label does not promise files", (all["chat_new_chat"] ?: "").contains("файл", ignoreCase = true))

        val chatScreen = File(uiDir, "ChatScreen.kt").readText()
        assertTrue(
            "new chat keeps the same controller call",
            chatScreen.contains("onNewChat = { controller.chat.newChat(ChatController.NEW_CHAT_KEY) }"),
        )
        val conversation = File(uiDir, "ConversationScreen.kt").readText()
        assertTrue("conversation passes new chat straight to input", conversation.contains("onNewChat = onNewChat"))
    }

    @Test
    fun labelsAreRussianAndActionsAreNotIconOnly() {
        val all = entries()
        assertEquals("Копировать", all["chat_action_copy"])
        assertEquals("Остановить", all["chat_stop"])
        assertEquals("Отправить", all["chat_send"])
        assertEquals("Повторить", all["result_repeat"])
        assertEquals("Bunny может ошибаться, проверяйте важное", all["chat_ai_caption"])

        val input = File(uiDir, "ChatInput.kt").readText()
        assertTrue("stop has visible label", input.contains("text = stringResource(R.string.chat_stop)"))
        assertTrue("send icon keeps accessible description", input.contains("contentDescription = stringResource(R.string.chat_send)"))
        assertTrue("stop shown only while sending", input.contains("if (stopping)"))

        val chrome = File(uiDir, "AnswerChrome.kt").readText()
        assertFalse("no icon-only action helper", chrome.contains("ActionIconButton"))
        assertTrue("chip draws label", chrome.contains("Text(") && chrome.contains("text = text"))

        val result = File(uiDir, "ResultCard.kt").readText()
        assertFalse("outcome card has no icon-only copy", result.contains("CardIconButton"))
        assertTrue("copy is a labeled chip", result.contains("R.string.chat_action_copy"))

        val conversation = File(uiDir, "ConversationScreen.kt").readText()
        assertFalse("no icon-only actions under answer", conversation.contains("ActionIconButton"))
        val row = File(uiDir, "AnswerActions.kt").readText()
        assertTrue("copy label under plain answer", row.contains("R.string.chat_action_copy"))
    }

    @Test
    fun actionsAvailableOnlyWhenGenuinelySupported() {
        val idle = chatInputState(enabled = true, draft = "", sending = false)
        assertFalse(idle.canSend)
        assertFalse(idle.canStop)
        assertTrue(idle.canNewChat)

        val typed = chatInputState(enabled = true, draft = "Привет", sending = false)
        assertTrue(typed.canSend)
        assertFalse(typed.canStop)
        assertTrue(typed.canNewChat)

        val blank = chatInputState(enabled = true, draft = "   ", sending = false)
        assertFalse(blank.canSend)
        assertTrue(blank.canNewChat)

        val streaming = chatInputState(enabled = true, draft = "Привет", sending = true)
        assertFalse("no send while answer is running", streaming.canSend)
        assertTrue("stop only while running", streaming.canStop)
        assertFalse("new chat unavailable while running", streaming.canNewChat)

        val streamingEmpty = chatInputState(enabled = true, draft = "", sending = true)
        assertFalse(streamingEmpty.canSend)
        assertTrue(streamingEmpty.canStop)

        val loading = chatInputState(enabled = false, draft = "Привет", sending = false)
        assertFalse(loading.canSend)
        assertFalse(loading.canStop)
        assertFalse(loading.canNewChat)

        val filesOnly = chatInputState(enabled = true, draft = "", sending = false, hasAttachments = true)
        assertTrue("files alone can be sent", filesOnly.canSend)
        assertFalse(filesOnly.canStop)

        val filesWhileStreaming = chatInputState(enabled = true, draft = "", sending = true, hasAttachments = true)
        assertFalse("no send while answer is running", filesWhileStreaming.canSend)

        val filesWhileLoading = chatInputState(enabled = false, draft = "", sending = false, hasAttachments = true)
        assertFalse("no send before the dialog is ready", filesWhileLoading.canSend)
    }

    @Test
    fun completedFailedAndStreamingAnswerActions() {
        val completed = actions()
        assertTrue("copy for completed text", completed.canCopy)
        assertFalse("no retry after success", completed.canRetry)

        val streaming = actions(
            streaming = true,
            outcome = null,
            sending = true,
        )
        assertFalse("no copy of unfinished answer", streaming.canCopy)
        assertFalse("no retry while streaming", streaming.canRetry)

        val oldDone = actions(isLatest = false)
        assertTrue("old answer can still be copied", oldDone.canCopy)

        val emptyAnswer = actions(hasText = false, outcome = MessageOutcome.DONE)
        assertFalse("no copy without text", emptyAnswer.canCopy)

        val failedWithText = actions(outcome = MessageOutcome.FAILED)
        assertTrue("repeat after failure", failedWithText.canRetry)
        assertTrue("partial failure text is copyable", failedWithText.canCopy)

        val failedEmpty = actions(outcome = MessageOutcome.FAILED, hasText = false)
        assertFalse("no copy for empty failed answer", failedEmpty.canCopy)
        assertTrue(failedEmpty.canRetry)

        val stopped = actions(outcome = MessageOutcome.STOPPED)
        assertTrue("repeat after stop", stopped.canRetry)

        val sendingAfterDone = actions(sending = true)
        assertTrue("copy stays available on old text", sendingAfterDone.canCopy)
        assertFalse(sendingAfterDone.canRetry)

        val pcChat = actions(outcome = MessageOutcome.FAILED)
        assertTrue("pc chat can repeat failed answer", pcChat.canRetry)

        val userMessage = actions(role = "user", outcome = null)
        assertFalse(userMessage.canCopy)
    }

    @Test
    fun donePlaqueAndWriteMoreStayRemoved() {
        val result = File(uiDir, "ResultCard.kt").readText()
        assertFalse("no write more chip in result card", result.contains("result_write_more"))
        assertFalse("no done title in result card", result.contains("result_done"))
        val conversation = File(uiDir, "ConversationScreen.kt").readText()
        assertFalse("conversation never passes write more", conversation.contains("onWriteMore"))
        assertFalse("conversation never compiles removed done card", conversation.contains("outcome = MessageOutcome.DONE"))
        val rules = File(uiDir, "AnswerActions.kt").readText()
        assertFalse("no write more availability rule", rules.contains("canWriteMore"))
        val answerActionsBlock = rules.substringAfter("data class AnswerActions(").substringBefore(")")
        assertEquals(
            setOf("canCopy", "canRetry"),
            Regex("val (can\\w+): Boolean").findAll(answerActionsBlock).map { it.groupValues[1] }.toSet(),
        )
        assertFalse("no again affordability left", rules.contains("canAgain"))
        assertFalse("no open result affordability left", rules.contains("canOpenResult"))
        assertFalse("result card has no open result chip", result.contains("onOpenResult"))
        assertFalse("result card has no again chip", result.contains("onRegenerate"))
        assertFalse("no result link search left", result.contains("firstResultLink"))
        val resultCardDecl = result.substringBefore("{", result)
        assertTrue("outcome card is not public", resultCardDecl.contains("internal fun OutcomeCard"))
        assertFalse("done branch cannot render a false card", result.contains("MessageOutcome.DONE -> R.string.result_no_answer"))
        assertTrue("done branch is closed", result.contains("error("))
        assertFalse("conversation never passes open result", conversation.contains("onOpenResult"))
        assertFalse("conversation never searches result link", conversation.contains("firstResultLink"))
        val input = File(uiDir, "ChatInput.kt").readText()
        assertFalse("no focus request left in input bar", input.contains("focusRequest"))
        assertFalse("no unused LaunchedEffect import", input.contains("LaunchedEffect"))
        assertFalse("no unused remember import", input.contains("remember"))
        val waitLogic = File(uiDir, "WaitLogic.kt").readText()
        assertTrue("empty success does not fire arrival notice", waitLogic.contains("outcome == MessageOutcome.DONE && hasText"))
        val en = File(moduleDir, "src/main/res/values/strings.xml").readText()
        val ru = File(moduleDir, "src/main/res/values-ru/strings.xml").readText()
        assertFalse("done string removed from English", en.contains("result_done"))
        assertFalse("done string removed from Russian", ru.contains("result_done"))
        assertFalse("write more string removed from English", en.contains("result_write_more"))
        assertFalse("write more string removed from Russian", ru.contains("result_write_more"))
        assertFalse("open result string removed from English", en.contains("result_open"))
        assertFalse("open result string removed from Russian", ru.contains("result_open"))
        assertFalse("again string removed from English", en.contains("chat_action_regenerate"))
        assertFalse("again string removed from Russian", ru.contains("chat_action_regenerate"))
        assertFalse("link failure string removed from English", en.contains("result_link_failed"))
        assertFalse("link failure string removed from Russian", ru.contains("result_link_failed"))
        val outcome = File(moduleDir, "src/main/java/ru/thepirate/bunny/data/ChatModels.kt").readText()
        assertTrue("done outcome stays in data model", outcome.contains("DONE"))
    }

    @Test
    fun sendingAndStopBehaviorStaysTheSame() {
        val input = File(uiDir, "ChatInput.kt").readText()
        assertTrue("send calls the same controller method", input.contains("chat.sendMessage(key, sessionId)"))
        assertTrue("send blocked when not allowed", input.contains("if (controls.canSend) chat.sendMessage(key, sessionId)"))
        assertTrue("stop calls the same controller method", input.contains("if (controls.canStop) chat.stop(key)"))
        assertTrue(
            "send availability follows tested state",
            input.contains("hasAttachments = state.pendingAttachments.isNotEmpty()"),
        )
        assertTrue("ime send still works", input.contains("KeyboardActions(onSend = { send() })"))
        assertTrue("stop only on stop action", input.contains("canStop = controls.canStop"))

        val conversation = File(uiDir, "ConversationScreen.kt").readText()
        val rules = File(uiDir, "AnswerActions.kt").readText()
        assertTrue("conversation uses tested availability rules", conversation.contains("val actions = answerActions("))
        assertTrue(rules.contains("canSend = enabled && (draft.isNotBlank() || hasAttachments) && !sending"))
        assertTrue(rules.contains("canStop = sending"))
        assertTrue(rules.contains("canNewChat = enabled && !sending"))

        val controller = File(moduleDir, "src/main/java/ru/thepirate/bunny/data/ChatController.kt").readText()
        assertTrue("controller still guards send", controller.contains("override fun sendMessage(key: String, knownSessionId: String?)"))
        assertTrue("controller still guards stop", controller.contains("if (!state.sending) return"))
    }
}
