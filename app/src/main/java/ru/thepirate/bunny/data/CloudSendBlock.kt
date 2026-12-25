package ru.thepirate.bunny.data

/** Останавливает облачную отправку при выбранной модели ПК: список моделей только с ПК, подмены нет. */
internal class CloudSendBlock(
    private val models: ModelSettingsController,
    private val update: (String, (ConversationState) -> ConversationState) -> Unit,
) {
    fun block(
        key: String,
        text: String,
        knownSessionId: String?,
        existingUserMessageId: String?,
        dropAssistantId: String?,
    ): Boolean {
        val blocked = cloudChatBlockedModel(models.state.assistant) ?: return false
        val pending = BlockedModelSend(text, knownSessionId, existingUserMessageId, dropAssistantId)
        update(key) {
            it.copy(
                blockedModel = blocked,
                blockedSend = pending,
                sendError = null,
            )
        }
        return true
    }

    fun dismiss(key: String) {
        update(key) { it.copy(blockedModel = null, blockedSend = null) }
    }
}
