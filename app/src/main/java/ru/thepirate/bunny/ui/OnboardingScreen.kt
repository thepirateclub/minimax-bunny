package ru.thepirate.bunny.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ru.thepirate.bunny.R
import ru.thepirate.bunny.data.OnboardingStep

/** Описание шага знакомства: текст берётся только из строковых ресурсов. */
data class OnboardingPage(
    val step: OnboardingStep,
    @param:StringRes val titleRes: Int,
    @param:StringRes val textRes: Int,
)

/** Порядок шагов: что делает Bunny, зачем компьютер и пример первой задачи. */
fun onboardingPages(): List<OnboardingPage> = listOf(
    OnboardingPage(
        step = OnboardingStep.WHAT_BUNNY_DOES,
        titleRes = R.string.onboarding_step_one_title,
        textRes = R.string.onboarding_step_one_text,
    ),
    OnboardingPage(
        step = OnboardingStep.WHY_PC_IS_OPTIONAL,
        titleRes = R.string.onboarding_step_two_title,
        textRes = R.string.onboarding_step_two_text,
    ),
    OnboardingPage(
        step = OnboardingStep.FIRST_TASK,
        titleRes = R.string.onboarding_step_three_title,
        textRes = R.string.onboarding_step_three_text,
    ),
)

/** Первое знакомство: три коротких шага, понятный прогресс и пропуск на любом шаге. */
@Composable
fun OnboardingScreen(
    onSkip: () -> Unit,
    onStartWithExample: () -> Unit,
) {
    val pages = remember { onboardingPages() }
    var pageIndex by rememberSaveable { mutableIntStateOf(0) }
    val page = pages[pageIndex.coerceIn(0, pages.lastIndex)]
    val nextStep = page.step.next()
    val isLast = nextStep == null
    val goTo: (OnboardingStep) -> Unit = { step ->
        val target = pages.indexOfFirst { it.step == step }
        if (target >= 0) pageIndex = target
    }
    BackHandler(enabled = pageIndex > 0) {
        page.step.previous()?.let(goTo)
    }
    Scaffold(containerColor = MaterialTheme.colorScheme.background) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.onboarding_step_counter, pageIndex + 1, pages.size),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onSkip) {
                    Text(stringResource(R.string.onboarding_skip))
                }
            }
            StepProgress(current = pageIndex, total = pages.size)
            AnimatedContent(
                targetState = pageIndex,
                transitionSpec = {
                    if (targetState > initialState) {
                        (fadeIn(tween(220)) + slideInHorizontally(tween(260)) { it / 8 }) togetherWith
                            (fadeOut(tween(140)) + slideOutHorizontally(tween(200)) { -it / 8 })
                    } else {
                        (fadeIn(tween(220)) + slideInHorizontally(tween(260)) { -it / 8 }) togetherWith
                            (fadeOut(tween(140)) + slideOutHorizontally(tween(200)) { it / 8 })
                    }
                },
                label = "onboardingStep",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) { index ->
                OnboardingPageContent(page = pages[index.coerceIn(0, pages.lastIndex)])
            }
            BunnyButton(
                text = stringResource(
                    if (isLast) R.string.onboarding_start_example else R.string.onboarding_next,
                ),
                onClick = {
                    val following = page.step.next()
                    if (following == null) {
                        onStartWithExample()
                    } else {
                        goTo(following)
                    }
                },
                icon = if (isLast) ChatIcons.Sparkle else ChatIcons.ChevronRight,
                modifier = Modifier.fillMaxWidth(),
            )
            if (pageIndex > 0) {
                TextButton(onClick = { page.step.previous()?.let(goTo) }) {
                    Text(stringResource(R.string.onboarding_back))
                }
            } else {
                Spacer(Modifier.height(48.dp))
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun StepProgress(current: Int, total: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        repeat(total) { index ->
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(
                        if (index <= current) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                    ),
            )
        }
    }
}

@Composable
private fun OnboardingPageContent(page: OnboardingPage) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        when (page.step) {
            OnboardingStep.WHAT_BUNNY_DOES -> IconBadge(
                icon = ChatIcons.Carrot,
                size = 112.dp,
                iconSize = 64.dp,
                colorIcon = true,
            )
            OnboardingStep.WHY_PC_IS_OPTIONAL -> IconBadge(
                icon = ChatIcons.Monitor,
                size = 96.dp,
                iconSize = 44.dp,
            )
            OnboardingStep.FIRST_TASK -> IconBadge(
                icon = ChatIcons.Edit,
                size = 96.dp,
                iconSize = 44.dp,
            )
        }
        Spacer(Modifier.height(24.dp))
        Text(
            text = stringResource(page.titleRes),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = stringResource(page.textRes),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (page.step == OnboardingStep.FIRST_TASK) {
            Spacer(Modifier.height(20.dp))
            BunnyCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = ChatIcons.Sparkle,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.onboarding_example_prompt),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
        }
    }
}
