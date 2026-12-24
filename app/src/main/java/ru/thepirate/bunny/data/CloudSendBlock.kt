package ru.thepirate.bunny.data

/** Останавливает облачную отправку при выбранной модели ПК и даёт явный выбор пользователю. */
internal class CloudSendBlock(
    private val models: ModelSettingsController,
    private val stateOf: (String) -> ConversationState?,
    private val update: (String, (ConversationState) -> ConversationState) -> Unit,
    private val send: (String, BlockedModelSend) -> Unit,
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
                blockedFallback = models.accountFallbackModel(),
                blockedSend = pending,
                sendError = null,
            )
        }
        return true
    }

    fun sendWithAccountModel(key: String, knownSessionId: String?) {
        val state = stateOf(key) ?: return
        if (state.sending) return
        val pending = state.blockedSend ?: return
        val fallback = state.blockedFallback ?: return
        val error = models.selectForCloudSend(fallback)
        if (error != null) {
            update(key) { it.copy(sendError = error) }
            return
        }
        update(key) { it.copy(blockedModel = null, blockedFallback = null, blockedSend = null, sendError = null) }
        send(key, pending.copy(knownSessionId = knownSessionId ?: pending.knownSessionId))
    }

    fun dismiss(key: String) {
        update(key) { it.copy(blockedModel = null, blockedFallback = null, blockedSend = null) }
    }
}
