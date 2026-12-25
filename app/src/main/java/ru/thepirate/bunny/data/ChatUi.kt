package ru.thepirate.bunny.data

/** Управление перепиской, общее для облачного чата и диалога на привязанном ПК. */
interface ChatUiController {
    val conversations: Map<String, ConversationState>
    fun updateDraft(key: String, text: String)
    fun ensureConversationLoaded(key: String, sessionId: String)
    fun loadHistory(key: String, sessionId: String)
    fun loadOlder(key: String, sessionId: String)
    fun sendMessage(key: String, knownSessionId: String? = null)
    fun retry(key: String)
    fun stop(key: String)
    fun repeat(key: String, assistantMessageId: String)
    fun newChat(key: String)
    fun setConversationVisible(key: String) {}
    fun clearConversationVisible(key: String) {}
    fun refreshMissingAnswer(key: String, sessionId: String) {}
    fun dismissBlockedModel(key: String) {}

    /** Отправка файлов с телефона: работает только в диалоге привязанного ПК. */
    val supportsAttachments: Boolean get() = false
    fun addAttachment(key: String, attachment: LocalAttachment) {}
    fun removeAttachment(key: String, id: String) {}

    /** Байты вложения, которое лежит на компьютере: без привязанного ПК файл не достать. */
    suspend fun attachmentBytes(attachment: ChatAttachment): ByteArray? = null
}
