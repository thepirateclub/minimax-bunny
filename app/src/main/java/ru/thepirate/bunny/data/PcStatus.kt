package ru.thepirate.bunny.data

/** Единый честный статус связи с ПК: одно и то же значение на всех экранах. */
enum class PcStatus {
    NotPaired,
    Checking,
    Connected,
    Offline,
    NoMainChat,
    Unknown,
}

/** Выбор привязанного ПК: сначала тот, что на связи, иначе первый привязанный. */
internal fun RcUiState.selectedBinding(): RcDeviceBinding? =
    bindings.firstOrNull { it.online == true } ?: bindings.firstOrNull()

/**
 * Статус ПК по уже полученным состояниям контроллеров, без новых флагов и запросов.
 * Ошибка проверки даёт Unknown (никогда не Offline), а Connected требует и свежего
 * признака online, и готового главного чата.
 */
internal fun resolvePcStatus(
    bindings: RcUiState,
    check: RcCheckUiState,
    sessions: RcSessionsUiState,
): PcStatus {
    if (bindings.error != null) return PcStatus.Unknown
    if (!bindings.loaded || bindings.loading) return PcStatus.Checking
    val binding = bindings.selectedBinding() ?: return PcStatus.NotPaired
    when (binding.online) {
        false -> return PcStatus.Offline
        null -> return PcStatus.Unknown
        true -> Unit
    }
    // Ход мастера важнее каталога: пока проверка идёт, статус "проверяем",
    // а её ошибка не превращается в "на связи" из-за найденного в каталоге чата.
    if (check is RcCheckUiState.Waiting || check is RcCheckUiState.Verifying) return PcStatus.Checking
    if (check is RcCheckUiState.Failed) {
        return if (check.failure.knownOffline()) PcStatus.Offline else PcStatus.Unknown
    }
    if (mainChatReady(check, sessions)) return PcStatus.Connected
    if (sessions is RcSessionsUiState.Loading) return PcStatus.Checking
    if (sessions is RcSessionsUiState.Failed) {
        return if (sessions.error == UiError.PcOffline) PcStatus.Offline else PcStatus.Unknown
    }
    return PcStatus.NoMainChat
}

private fun mainChatReady(check: RcCheckUiState, sessions: RcSessionsUiState): Boolean {
    val confirmed = check as? RcCheckUiState.Confirmed
    if (confirmed != null && confirmed.sessionId.isNotBlank()) return true
    val ready = sessions as? RcSessionsUiState.Ready ?: return false
    return ready.sessions.any { it.isMain }
}

private fun RcCheckFailure.knownOffline(): Boolean = when (this) {
    is RcCheckFailure.Ui -> error == UiError.PcOffline
    is RcCheckFailure.Verify -> error == UiError.PcOffline
    else -> false
}
