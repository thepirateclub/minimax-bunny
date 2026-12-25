package ru.thepirate.bunny.data

/** Применение событий SSE к переписке диалога ПК: прямой поток и поток resume. */
internal class RcStreamApplier(
    private val sentText: String,
    private val knownIds: Set<String> = emptySet(),
) {
    private var thinkingOpen = false
    private var awaitingAnswer = false
    private var sent = false
    private var localCounter = 0L

    var sawOurUser = false
        private set
    var answered = false
        private set

    /** В resume пришёл вопрос другого хода ПК: его ответ не наш, пока не прозвучит наш вопрос. */
    private var foreignTurn = false

    /** Наше сообщение доставлено в диалог ПК: живой текст ответа засчитывается и без эха UserMessage. */
    fun markSent() {
        sent = true
    }

    /** Наш вопрос уже был подтверждён эхом до паузы: после возврата снова ждём ответ на него. */
    fun markOurQuestionSeen() {
        sawOurUser = true
        awaitingAnswer = true
        foreignTurn = false
    }

    /** Поток POST /session/{id}/message: ответ пишется в локальный placeholder. */
    fun applyDirect(state: ConversationState, assistantId: String, event: StreamEvent): ConversationState {
        return when (event) {
            is StreamEvent.TextDelta -> {
                thinkingOpen = false
                updateAssistant(state, assistantId) { it.copy(content = it.content + event.text) }
            }

            is StreamEvent.ThinkingDelta -> {
                if (event.text.isBlank()) {
                    if (thinkingOpen) {
                        state
                    } else {
                        thinkingOpen = true
                        updateAssistant(state, assistantId) { it.copy(thinkingCount = it.thinkingCount + 1) }
                    }
                } else {
                    val first = !thinkingOpen
                    thinkingOpen = true
                    updateAssistant(state, assistantId) {
                        it.copy(
                            thinkingCount = if (first) it.thinkingCount + 1 else it.thinkingCount,
                            thinkingContent = it.thinkingContent + event.text,
                        )
                    }
                }
            }

            is StreamEvent.ToolCallUpdate -> {
                thinkingOpen = false
                updateAssistant(state, assistantId) { message ->
                    message.copy(toolCalls = upsertToolCall(message.toolCalls, event.call))
                }
            }

            is StreamEvent.CompleteMessage -> {
                thinkingOpen = false
                if (event.role != "assistant") {
                    state
                } else {
                    val content = stripFinalTags(event.content)
                    updateAssistant(state, assistantId) { message ->
                        val calls = if (event.toolCalls.isNotEmpty()) {
                            event.toolCalls.mapIndexed { index, call -> toChatToolCall(call, "stream-$index") }
                        } else {
                            message.toolCalls
                        }
                        message.copy(
                            content = content.takeIf { it.isNotBlank() } ?: message.content,
                            thinkingCount = if (event.thinkingContent.isNotBlank() && message.thinkingCount == 0) {
                                1
                            } else {
                                message.thinkingCount
                            },
                            thinkingContent = if (event.thinkingContent.isNotBlank() && message.thinkingContent.isBlank()) {
                                event.thinkingContent
                            } else {
                                message.thinkingContent
                            },
                            toolCalls = calls,
                        )
                    }
                }
            }

            is StreamEvent.SessionStatus -> {
                if (event.type == "error") throw StreamFailure(event.message, event.errorCode)
                state
            }

            is StreamEvent.Failure -> throw StreamFailure(event.message, event.errorCode)

            StreamEvent.Done, StreamEvent.Heartbeat, is StreamEvent.MessageFinished,
            is StreamEvent.UserMessage -> state
        }
    }

    /** Поток POST /session/{id}/resume: сообщения добавляются по их серверным идентификаторам. */
    fun applyResume(state: ConversationState, event: StreamEvent): ConversationState {
        if (event is StreamEvent.UserMessage) return onUserMessage(state, event.content)
        if (foreignTurn && !awaitingAnswer) return state
        return when (event) {
            is StreamEvent.TextDelta -> {
                thinkingOpen = false
                if (countsAsAnswer(event.msgId, event.text)) answered = true
                onTextDelta(state, event)
            }

            is StreamEvent.ThinkingDelta -> {
                if (event.text.isBlank()) {
                    if (thinkingOpen) {
                        state
                    } else {
                        thinkingOpen = true
                        onThinkingStart(state, "")
                    }
                } else {
                    val first = !thinkingOpen
                    thinkingOpen = true
                    onThinkingStart(state, event.text, first)
                }
            }

            is StreamEvent.ToolCallUpdate -> {
                thinkingOpen = false
                onToolUpdate(state, event.call)
            }

            is StreamEvent.CompleteMessage -> {
                thinkingOpen = false
                onComplete(state, event)
            }

            is StreamEvent.SessionStatus -> {
                if (event.type == "error") throw StreamFailure(event.message, event.errorCode)
                state
            }

            is StreamEvent.Failure -> throw StreamFailure(event.message, event.errorCode)

            StreamEvent.Done, StreamEvent.Heartbeat, is StreamEvent.MessageFinished,
            is StreamEvent.UserMessage -> state
        }
    }

    private fun updateAssistant(
        state: ConversationState,
        id: String,
        transform: (ChatMessage) -> ChatMessage,
    ): ConversationState {
        val index = state.messages.indexOfLast { it.id == id }
        if (index < 0) return state
        val messages = state.messages.toMutableList()
        messages[index] = transform(messages[index])
        return state.copy(messages = messages)
    }

    private fun onUserMessage(state: ConversationState, raw: String): ConversationState {
        val content = raw.trim()
        if (content.isEmpty()) return state
        if (content != sentText.trim()) {
            // Это вопрос другого хода ПК (например, предыдущего): его ответ нам не принадлежит.
            foreignTurn = true
            awaitingAnswer = false
            return state
        }
        sawOurUser = true
        awaitingAnswer = true
        foreignTurn = false
        val lastUser = state.messages.lastOrNull { it.role == "user" }
        if (lastUser != null && lastUser.content.trim() == content) return state
        val message = ChatMessage(
            id = "local-u-${++localCounter}",
            role = "user",
            content = content,
            timestampMs = System.currentTimeMillis(),
        )
        return state.copy(messages = state.messages + message)
    }

    private fun onTextDelta(state: ConversationState, event: StreamEvent.TextDelta): ConversationState {
        val msgId = event.msgId?.trim()?.takeIf { it.isNotEmpty() }
        val messages = state.messages.toMutableList()
        if (msgId != null) {
            val index = messages.indexOfFirst { it.id == msgId }
            if (index >= 0) {
                val current = messages[index]
                if (!current.streaming) return state
                messages[index] = current.copy(content = current.content + event.text)
                return state.copy(messages = messages)
            }
        }
        val localIndex = messages.indexOfLast {
            it.role == "assistant" && it.streaming && it.id.startsWith("local-")
        }
        if (localIndex >= 0) {
            val current = messages[localIndex]
            messages[localIndex] = current.copy(
                id = msgId ?: current.id,
                content = current.content + event.text,
                streaming = true,
            )
            return state.copy(messages = messages)
        }
        messages.add(
            ChatMessage(
                id = msgId ?: nextLocalAssistantId(),
                role = "assistant",
                content = event.text,
                timestampMs = System.currentTimeMillis(),
                streaming = true,
            )
        )
        return state.copy(messages = messages)
    }

    private fun onThinkingStart(state: ConversationState, text: String, first: Boolean = true): ConversationState {
        val messages = state.messages.toMutableList()
        val lastIndex = messages.indexOfLast { it.role == "assistant" && it.streaming }
        if (lastIndex >= 0) {
            val current = messages[lastIndex]
            messages[lastIndex] = current.copy(
                thinkingCount = if (first) current.thinkingCount + 1 else current.thinkingCount,
                thinkingContent = current.thinkingContent + text,
            )
            return state.copy(messages = messages)
        }
        messages.add(
            ChatMessage(
                id = nextLocalAssistantId(),
                role = "assistant",
                content = "",
                thinkingCount = 1,
                thinkingContent = text,
                timestampMs = System.currentTimeMillis(),
                streaming = true,
            )
        )
        return state.copy(messages = messages)
    }

    private fun onToolUpdate(state: ConversationState, call: StreamToolCall): ConversationState {
        val messages = state.messages.toMutableList()
        val index = messages.indexOfLast { it.role == "assistant" && it.streaming }
        if (index >= 0) {
            val current = messages[index]
            messages[index] = current.copy(toolCalls = upsertToolCall(current.toolCalls, call))
            return state.copy(messages = messages)
        }
        messages.add(
            ChatMessage(
                id = nextLocalAssistantId(),
                role = "assistant",
                content = "",
                toolCalls = upsertToolCall(emptyList(), call),
                timestampMs = System.currentTimeMillis(),
                streaming = true,
            )
        )
        return state.copy(messages = messages)
    }

    private fun onComplete(state: ConversationState, event: StreamEvent.CompleteMessage): ConversationState {
        if (event.role != "assistant") return state
        val msgId = event.msgId?.trim()?.takeIf { it.isNotEmpty() } ?: return state
        val content = stripFinalTags(event.content)
        val calls = if (event.toolCalls.isNotEmpty()) {
            event.toolCalls.mapIndexed { index, call -> toChatToolCall(call, "stream-$index") }
        } else {
            null
        }
        val messages = state.messages.toMutableList()
        var index = messages.indexOfFirst { it.id == msgId }
        if (index < 0) {
            val localIndex = messages.indexOfLast {
                it.role == "assistant" && it.streaming && it.id.startsWith("local-")
            }
            if (localIndex >= 0) {
                messages[localIndex] = messages[localIndex].copy(id = msgId)
                index = localIndex
            }
        }
        var fresh = false
        var changedText = false
        if (index >= 0) {
            val current = messages[index]
            if (current.streaming) {
                fresh = true
                val mergedContent = content.takeIf { it.isNotBlank() } ?: current.content
                messages[index] = current.copy(
                    content = mergedContent,
                    thinkingCount = if (event.thinkingContent.isNotBlank()) {
                        maxOf(current.thinkingCount, 1)
                    } else {
                        current.thinkingCount
                    },
                    thinkingContent = if (event.thinkingContent.isNotBlank() && current.thinkingContent.isBlank()) {
                        event.thinkingContent
                    } else {
                        current.thinkingContent
                    },
                    toolCalls = calls ?: current.toolCalls,
                    streaming = false,
                    durationMs = elapsedSince(current),
                    outcome = answerOutcome(mergedContent),
                )
            } else if (content.isNotBlank() && content != current.content && content.length >= current.content.length) {
                changedText = true
                messages[index] = current.copy(
                    content = content,
                    thinkingCount = if (event.thinkingContent.isNotBlank()) {
                        maxOf(current.thinkingCount, 1)
                    } else {
                        current.thinkingCount
                    },
                    thinkingContent = if (event.thinkingContent.isNotBlank() && current.thinkingContent.isBlank()) {
                        event.thinkingContent
                    } else {
                        current.thinkingContent
                    },
                    toolCalls = calls ?: current.toolCalls,
                    outcome = if (hasAnswerText(content)) MessageOutcome.DONE else current.outcome,
                )
            }
        } else {
            fresh = true
            messages.add(
                ChatMessage(
                    id = msgId,
                    role = "assistant",
                    content = content,
                    thinkingCount = if (event.thinkingContent.isNotBlank()) 1 else 0,
                    thinkingContent = event.thinkingContent,
                    toolCalls = calls.orEmpty(),
                    timestampMs = System.currentTimeMillis(),
                    outcome = answerOutcome(content),
                )
            )
        }
        val finalContent = if (index >= 0) messages[index].content else content
        val finalId = if (index >= 0) messages[index].id else msgId
        if ((fresh || changedText) && hasAnswerText(finalContent)) {
            val newMessage = finalId !in knownIds
            if (awaitingAnswer || (sent && !foreignTurn && newMessage)) answered = true
        }
        return state.copy(messages = messages)
    }

    private fun countsAsAnswer(msgId: String?, text: String): Boolean {
        if (!hasAnswerText(text)) return false
        if (awaitingAnswer) return true
        if (!sent || foreignTurn) return false
        val id = msgId?.trim()?.takeIf { it.isNotEmpty() }
        return id == null || id !in knownIds
    }

    private fun nextLocalAssistantId(): String = "local-a-${++localCounter}"

    private fun elapsedSince(message: ChatMessage): Long? =
        message.timestampMs?.let { (System.currentTimeMillis() - it).coerceAtLeast(0L) }
}
