package ru.thepirate.bunny.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Три шага первого знакомства: порядок важен и проверяется тестом. */
enum class OnboardingStep {
    WHAT_BUNNY_DOES,
    WHY_PC_IS_OPTIONAL,
    FIRST_TASK,
    ;

    fun next(): OnboardingStep? = entries.getOrNull(ordinal + 1)

    fun previous(): OnboardingStep? = entries.getOrNull(ordinal - 1)
}

/** Итог знакомства: пройдено до конца или пропущено. Хранится только на устройстве. */
enum class OnboardingOutcome { COMPLETED, SKIPPED }

/** Локальное хранилище выбора; сеть и аккаунт не используются. */
interface OnboardingStorage {
    fun readOutcome(): OnboardingOutcome?
    fun writeOutcome(outcome: OnboardingOutcome)
    fun readPendingExample(): Boolean
    fun writePendingExample(pending: Boolean)
}

class PrefsOnboardingStorage(context: Context) : OnboardingStorage {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun readOutcome(): OnboardingOutcome? {
        val saved = prefs.getString(KEY_OUTCOME, null) ?: return null
        return OnboardingOutcome.entries.firstOrNull { it.name == saved }
    }

    override fun writeOutcome(outcome: OnboardingOutcome) {
        prefs.edit().putString(KEY_OUTCOME, outcome.name).apply()
    }

    override fun readPendingExample(): Boolean = prefs.getBoolean(KEY_PENDING_EXAMPLE, false)

    override fun writePendingExample(pending: Boolean) {
        prefs.edit().putBoolean(KEY_PENDING_EXAMPLE, pending).apply()
    }

    private companion object {
        const val PREFS_NAME = "bunny_onboarding"
        const val KEY_OUTCOME = "outcome"
        const val KEY_PENDING_EXAMPLE = "pending_example"
    }
}

/** Выбор пользователя: после прохождения или пропуска знакомство больше не показывается. */
class OnboardingStore(private val storage: OnboardingStorage) {
    fun outcome(): OnboardingOutcome? = storage.readOutcome()

    fun isFinished(): Boolean = storage.readOutcome() != null

    fun skip() {
        storage.writeOutcome(OnboardingOutcome.SKIPPED)
    }

    fun completeWithExample() {
        storage.writeOutcome(OnboardingOutcome.COMPLETED)
        storage.writePendingExample(true)
    }

    /** Отдаёт флаг примера один раз, чтобы не подставлять его повторно. */
    fun takePendingExample(): Boolean {
        if (!storage.readPendingExample()) return false
        storage.writePendingExample(false)
        return true
    }
}

/** Кладёт пример задачи в поле ввода и ничего не отправляет. */
fun placeExamplePrompt(chat: ChatUiController, key: String, prompt: String) {
    chat.updateDraft(key, prompt)
}

/** Состояние знакомства в процессе приложения: показывается, пока выбор не сохранён. */
class OnboardingController private constructor(context: Context) {
    private val store = OnboardingStore(PrefsOnboardingStorage(context.applicationContext))

    var finished by mutableStateOf(store.isFinished())
        private set

    fun skip() {
        store.skip()
        finished = true
    }

    fun completeWithExample() {
        store.completeWithExample()
        finished = true
    }

    fun takePendingExample(): Boolean = store.takePendingExample()

    companion object {
        @Volatile
        private var instance: OnboardingController? = null

        fun get(context: Context): OnboardingController =
            instance ?: synchronized(this) {
                instance ?: OnboardingController(context).also { instance = it }
            }
    }
}
