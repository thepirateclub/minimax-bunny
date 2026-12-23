package ru.thepirate.bunny.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.thepirate.bunny.data.OnboardingStep
import java.io.File

class OnboardingUiTest {
    private val stringsFile = listOf(
        File("src/main/res/values-ru/strings.xml"),
        File("app/src/main/res/values-ru/strings.xml"),
    ).firstOrNull { it.isFile } ?: error("strings.xml not found")

    private fun entries(): Map<String, String> {
        val xml = stringsFile.readText()
        return Regex("<string name=\"([^\"]+)\">([^<]*)</string>")
            .findAll(xml)
            .associate { it.groupValues[1] to it.groupValues[2] }
    }

    @Test
    fun pagesShowThreeStepsInAcceptedOrder() {
        val pages = onboardingPages()
        assertEquals(
            listOf(
                OnboardingStep.WHAT_BUNNY_DOES,
                OnboardingStep.WHY_PC_IS_OPTIONAL,
                OnboardingStep.FIRST_TASK,
            ),
            pages.map { it.step },
        )
        assertEquals(3, pages.map { it.titleRes }.distinct().size)
        assertEquals(3, pages.map { it.textRes }.distinct().size)
    }

    @Test
    fun onboardingControlsAndPromptAreRussian() {
        val all = entries()
        listOf(
            "onboarding_step_counter",
            "onboarding_skip",
            "onboarding_next",
            "onboarding_back",
            "onboarding_start_example",
            "onboarding_step_one_title",
            "onboarding_step_one_text",
            "onboarding_step_two_title",
            "onboarding_step_two_text",
            "onboarding_step_three_title",
            "onboarding_step_three_text",
            "onboarding_example_prompt",
        ).forEach { name ->
            assertTrue("missing string " + name, all[name]?.isNotBlank() == true)
        }
        val prompt = all["onboarding_example_prompt"].orEmpty()
        assertTrue("prompt must be Russian", prompt.any { it in 'А'..'я' || it == 'Ё' || it == 'ё' })
        assertFalse("prompt must not contain Latin", Regex("[A-Za-z]").containsMatchIn(prompt))
        assertTrue("prompt must be a short sentence", prompt.length in 30..120)
        assertTrue("prompt must end with a period", prompt.endsWith("."))
        assertFalse("prompt must not contain technical IDs", prompt.contains("mvs_"))
        val pcText = (all["onboarding_step_two_text"] ?: "") + " " + (all["onboarding_step_two_title"] ?: "")
        assertTrue("PC step must mention optionality", pcText.contains("по желанию") || pcText.contains("необязательно"))
    }
}
