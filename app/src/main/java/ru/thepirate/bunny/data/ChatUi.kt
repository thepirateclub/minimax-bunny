package ru.thepirate.bunny.data

/** Управление перепиской, общее для облачного чата и диалога на привязанном ПК. */
interface ChatUiController {
    val conversations: Map<String, ConversationState>
    val supportsRegenerate: Boolean get() = true
    fun updateDraft(key: String, text: String)
    fun ensureConversationLoaded(key: String, sessionId: String)
    fun loadHistory(key: String, sessionId: String)
    fun loadOlder(key: String, sessionId: String)
    fun sendMessage(key: String, knownSessionId: String? = null)
    fun retry(key: String)
    fun stop(key: String)
    fun regenerate(key: String, assistantMessageId: String)
    fun newChat(key: String)
}

/** Выбор облачной модели: есть только у облачного чата. */
interface ModelPicker {
    val modelsState: ModelsUiState
    val selectedModel: CloudModel?
    fun ensureModelsLoaded()
    fun loadModels()
    fun selectModel(model: CloudModel)
}
