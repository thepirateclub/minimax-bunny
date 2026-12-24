package ru.thepirate.bunny.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ModelSettingsScreenRefreshTest {
    private val moduleDir = listOf(File("."), File("app"))
        .firstOrNull { File(it, "src/main/java/ru/thepirate/bunny/ui/ModelSettingsScreen.kt").isFile }
        ?: error("module directory not found")

    @Test
    fun openingModelScreenReloadsCatalogInsteadOfKeepingCachedList() {
        val source = File(
            moduleDir,
            "src/main/java/ru/thepirate/bunny/ui/ModelSettingsScreen.kt",
        ).readText()
        val effect = Regex("LaunchedEffect\\(loggedIn[^)]*\\)\\s*\\{([\\s\\S]*?)\\n\\s*\\}")
            .find(source)
            ?.groupValues
            ?.get(1)
            ?: error("LaunchedEffect(loggedIn) not found")
        assertFalse(
            "Model screen must not keep the cached list via ensureLoaded()",
            effect.contains("ensureLoaded("),
        )
        assertTrue(
            "Model screen must reload the catalog when opened",
            Regex("""\.\s*load\s*\(""").containsMatchIn(effect),
        )
    }
}
