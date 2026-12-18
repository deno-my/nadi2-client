package com.nadi2.client.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runComposeUiTest
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.data.onboarding.SurveyUse
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.Test
import kotlin.test.assertEquals

/** Every state of a new account's steps, drawn from its state alone. */
@OptIn(ExperimentalTestApi::class)
class OnboardingUiTest {
    private val pressed = mutableListOf<String>()
    private val actions = OnboardingActions(
        chooseUse = { pressed += it.name },
        chooseTeam = { pressed += it.name },
        continueSurvey = { pressed += "continue" },
        choosePlan = { pressed += it.name },
        confirmPlan = { pressed += "confirm" },
        checkPayment = { pressed += "check" },
        loadPlans = { pressed += "plans" },
        restore = { pressed += "restore" },
        connectOwn = { pressed += "own" },
        useCredit = { pressed += "credit" },
        decideLater = { pressed += "later" },
        makeFirstBot = { pressed += "bot" },
        leaveFirstBot = { pressed += "leave" },
        signOut = { pressed += "out" },
    )
    private val offers = listOf(PlanOffer(PlanChoice.FREE), PlanOffer(PlanChoice.MONTHLY, "$5"), PlanOffer(PlanChoice.YEARLY, "$50", monthsFree = 2))

    private fun page(state: OnboardingUiState, store: Boolean = false, forms: List<Nadi2FormFactor> = Nadi2FormFactor.entries, test: ComposeUiTest.() -> Unit) = forms.forEach { form ->
        runComposeUiTest {
            setContent { Page(form, state, store) }
            waitForIdle()
            test()
        }
    }

    @Composable
    private fun Page(form: Nadi2FormFactor, state: OnboardingUiState, store: Boolean) = Nadi2Theme(formFactor = form) { OnboardingContent(state, actions, soldInStore = store) }

    @Test
    fun theSurveyAsksForTheTeamOnlyWhenItIsForWork() {
        page(OnboardingUiState(OnboardingStep.SURVEY)) {
            for (text in listOf("Welcome to Nadi Bot", "Personal", "Work", "Both", "Optional", "Continue")) onNodeWithText(text).assertExists()
            onNodeWithText("How big is your team?").assertDoesNotExist()
            onNodeWithText("Work").performScrollTo().performClick()
            onNodeWithText("Continue").performClick()
        }
        assertEquals(listOf("WORK", "continue", "WORK", "continue"), pressed)
        page(OnboardingUiState(OnboardingStep.SURVEY, use = SurveyUse.WORK)) {
            onNodeWithText("Work").assertIsSelected()
            for (size in listOf("1", "2–10", "11–50", "51–200", "200+")) onNodeWithText(size).assertExists()
        }
    }

    @Test
    fun freeStartsFree() = page(OnboardingUiState(OnboardingStep.PLAN, offers = offers, choice = PlanChoice.FREE)) {
        onNodeWithText("$0", substring = true).assertExists()
        onNodeWithText("$5 / month", substring = true).assertExists()
        onNodeWithText("2 months free", substring = true).assertExists()
        onNodeWithText("Start free").assertExists()
        onNodeWithText("is charged today", substring = true).assertDoesNotExist()
    }

    @Test
    fun aComputerSaysWhatIsChargedAndHasNoStoreButtons() = page(OnboardingUiState(OnboardingStep.PLAN, offers = offers, choice = PlanChoice.MONTHLY), forms = listOf(Nadi2FormFactor.DESKTOP)) {
        onNodeWithText("Subscribe").assertExists()
        onNodeWithText("$5 is charged today, then every month until you cancel.").assertExists()
        onNodeWithText("Restore purchases").assertDoesNotExist()
    }

    @Test
    fun anIphoneShowsTheStoresTerms() = page(OnboardingUiState(OnboardingStep.PLAN, offers = offers, choice = PlanChoice.YEARLY), store = true, forms = listOf(Nadi2FormFactor.TOUCH)) {
        onNodeWithText("$50/year. Payment is charged to your Apple Account", substring = true).assertExists()
        for (text in listOf("Restore purchases", "Terms", "Privacy")) onNodeWithText(text).assertExists()
    }

    @Test
    fun whilePayingInTheBrowserItWaitsAndCanBeAsked() = page(OnboardingUiState(OnboardingStep.PLAN, offers = offers, choice = PlanChoice.MONTHLY, paying = true), forms = listOf(Nadi2FormFactor.DESKTOP)) {
        onNodeWithText("Finish paying in your browser.", substring = true).assertExists()
        onNodeWithText("Check again").performScrollTo().performClick()
        assertEquals(listOf("check"), pressed)
    }

    @Test
    fun missingPricesCanBeAskedForAgain() = page(OnboardingUiState(OnboardingStep.PLAN, offers = offers.take(1), choice = PlanChoice.FREE, plansMissing = true), store = true) {
        onNodeWithText("Could not load the paid plans.").assertExists()
        onNodeWithText("Try again").assertExists()
    }

    @Test
    fun theAiIsOnesOwnOrCreditOrLater() {
        page(OnboardingUiState(OnboardingStep.AI, creditOffered = true)) {
            onNodeWithText("Connect your own AI", substring = true).performClick()
            onNodeWithText("Nadi Bot Credit", substring = true).performClick()
            onNodeWithText("Decide later").performClick()
        }
        assertEquals(listOf("own", "credit", "later"), pressed.take(3))
        page(OnboardingUiState(OnboardingStep.AI)) { onNodeWithText("Nadi Bot Credit", substring = true).assertDoesNotExist() }
    }

    @Test
    fun aFirstBotThatFailedCanBeTriedAgainOrLeft() {
        page(OnboardingUiState(OnboardingStep.FIRST_BOT, error = Nadi2Error.Http(500, "x"))) {
            onNodeWithText("Could not create your bot").assertExists()
            onNodeWithText("Try again").performClick()
            onNodeWithText("Go to your chats").performClick()
        }
        assertEquals(listOf("bot", "leave"), pressed.take(2))
    }

    @Test
    fun whileTheFirstBotIsMadeItSaysSo() = page(OnboardingUiState(OnboardingStep.FIRST_BOT, busy = true)) { onNodeWithContentDescription("Getting your first bot ready").assertIsDisplayed() }

    @Test
    fun signingOutIsAlwaysThereAndAsksFirst() = page(OnboardingUiState(OnboardingStep.AI)) {
        onNodeWithContentDescription("Account").performClick()
        waitForIdle()
        onNodeWithText("Sign out?").assertExists()
        assertEquals(emptyList(), pressed)
    }
}
