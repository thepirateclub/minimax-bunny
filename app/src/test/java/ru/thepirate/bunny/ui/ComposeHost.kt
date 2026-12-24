package ru.thepirate.bunny.ui

import android.app.Application
import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.rules.ActivityScenarioRule
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.robolectric.Shadows
import ru.thepirate.bunny.data.ReplyStats

/**
 * Носитель композиции для поведенческих тестов интерфейса. В манифест приложения не входит:
 * активность регистрируется у Robolectric на время теста, поэтому манифест и зависимости продукта не меняются.
 */
class ComposeHostActivity : ComponentActivity()

/** Правило Compose UI test на тестовой активности и цепочка правил JUnit, которая сначала её регистрирует. */
class ComposeHost(
    val compose: AndroidComposeTestRule<ActivityScenarioRule<ComposeHostActivity>, ComposeHostActivity>,
    private val chain: RuleChain,
) : TestRule by chain

fun composeHostRule(): ComposeHost {
    val compose = createAndroidComposeRule<ComposeHostActivity>()
    val register = object : ExternalResource() {
        override fun before() {
            val app = ApplicationProvider.getApplicationContext<Application>()
            Shadows.shadowOf(app.packageManager)
                .addActivityIfNotPresent(ComponentName(app, ComposeHostActivity::class.java))
        }
    }
    return ComposeHost(compose, RuleChain.outerRule(register).around(compose))
}

/**
 * Сбрасывает синглтон статистики ответов. Рекорд живёт в процессе, а тесты не должны влиять друг на друга,
 * поэтому каждый тест рекорда начинает с пустого хранилища.
 */
fun resetReplyStats() {
    val field = ReplyStats::class.java.getDeclaredField("instance")
    field.isAccessible = true
    field.set(null, null)
}
