package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.data.bots.ModelChoice
import com.nadi2.client.data.onboarding.OrganizationInvitation
import com.nadi2.client.data.onboarding.PlanStatus
import com.nadi2.client.data.onboarding.StoreCredit
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.Test
import kotlin.test.assertEquals

/** Every state of a new account's steps, drawn from its state alone. */
@OptIn(ExperimentalTestApi::class)
class OnboardingUiTest {
    private val pressed = mutableListOf<String>()
    private val actions = OnboardingActions(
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
        manageBilling = { pressed += "manage" },
        chooseModel = { pressed += it.id },
        confirmModel = { pressed += "model" },
        back = { pressed += "back" },
        addCredit = { pressed += "add $it" },
        skipCredit = { pressed += "skip" },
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
    fun aPhoneShowsTheBotsOverItsPlansAndAScreenReaderPassesThemBy() {
        val state = OnboardingUiState(OnboardingStep.PLAN, offers = offers.drop(1), choice = PlanChoice.MONTHLY)
        page(state, store = true, forms = listOf(Nadi2FormFactor.TOUCH)) {
            val row = onNodeWithTag(BOT_ROW_TAG).assertIsDisplayed().fetchSemanticsNode()
            assertEquals(setOf(SemanticsProperties.TestTag, SemanticsProperties.HideFromAccessibility), row.config.map { it.key }.toSet())
            assertEquals(0, row.children.size)
            onNodeWithContentDescription("Nadi Bot").assertDoesNotExist()
        }
        page(state, forms = listOf(Nadi2FormFactor.DESKTOP)) { onNodeWithTag(BOT_ROW_TAG, useUnmergedTree = true).assertDoesNotExist() }
    }

    @Test
    fun onASmallIphoneWithLargeTextEverythingNeededToBuyCanBeReached() {
        val state = OnboardingUiState(OnboardingStep.PLAN, offers = offers.drop(1), choice = PlanChoice.MONTHLY)
        for (text in listOf(1f, 2f, 3f)) for ((width, height) in listOf(320.dp to 548.dp, 375.dp to 647.dp)) runComposeUiTest {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f, text)) {
                    Box(Modifier.requiredSize(width, height)) { Page(Nadi2FormFactor.TOUCH, state, store = true) }
                }
            }
            waitForIdle()
            // Subscribe is there at once; the rest is a scroll away at most.
            onNodeWithText("Subscribe").assertIsDisplayed()
            for (words in listOf("Monthly", "Yearly", "Restore purchases", "Terms", "Privacy")) onNodeWithText(words, substring = true).performScrollTo().assertIsDisplayed()
            onNodeWithText("Payment is charged to your Apple Account", substring = true).performScrollTo().assertIsDisplayed()
            pressed.clear()
            onNodeWithText("Restore purchases").performScrollTo().performClick()
            onNodeWithText("Subscribe").performScrollTo().performClick()
            assertEquals(listOf("restore", "confirm"), pressed)
        }
    }

    @Test
    fun whilePayingInTheBrowserItWaitsAndCanBeAsked() = page(OnboardingUiState(OnboardingStep.PLAN, offers = offers, choice = PlanChoice.MONTHLY, paying = true), forms = listOf(Nadi2FormFactor.DESKTOP)) {
        onNodeWithText("Finish paying in your browser.", substring = true).assertExists()
        onNodeWithText("Check again").performClick()
        assertEquals(listOf("check"), pressed)
    }

    @Test
    fun missingPricesCanBeAskedForAgain() = page(OnboardingUiState(OnboardingStep.PLAN, offers = offers.take(1), choice = PlanChoice.FREE, plansMissing = true), store = true) {
        onNodeWithText("Could not load the paid plans.").assertExists()
        onNodeWithText("Try again").assertExists()
    }

    @Test
    fun anInvitationSaysWhyNobodyJoinedAndOffersAgainWhatCanHelp() {
        fun refused(code: String) = OnboardingUiState(
            OnboardingStep.PLAN, offers = offers, choice = PlanChoice.MONTHLY, invitations = listOf(OrganizationInvitation("i1", "Bakery")), notJoined = mapOf("i1" to Nadi2Error.Http(409, "server words", code)),
        )
        page(refused("JOIN_TRY_AGAIN")) {
            onNodeWithText("Joining didn't finish. Try again in a few minutes.").assertExists()
            onNodeWithText("Try again").assertExists()
        }
        for ((code, said) in listOf("JOIN_NEEDS_OWNER" to "You can't join this organization right now. Ask its owner for help.", "TEAM_PLAN_REQUIRED" to "This organization can't take new members right now. Ask its owner for help.")) page(refused(code)) {
            onNodeWithText(said).assertExists()
            for (hidden in listOf("Join", "Try again", "server words")) onNodeWithText(hidden).assertDoesNotExist()
        }
        page(OnboardingUiState(OnboardingStep.PLAN, offers = offers, choice = PlanChoice.MONTHLY, invitations = listOf(OrganizationInvitation("i1", "Bakery")), joining = "i1", busy = true)) { onNodeWithText("Join").assertIsNotEnabled() }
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

    private val unpaid = PlanStatus(false, "unpaid", canManage = true, hasCustomer = true)

    @Test
    fun anUnpaidPlanIsManagedAndCheckedAgain() = page(OnboardingUiState(OnboardingStep.PLAN, plan = unpaid)) {
        onNodeWithText("Subscribe to Nadi Bot").assertExists()
        onNodeWithText("Your last payment didn’t go through").assertExists()
        onNodeWithText("Subscribe").assertDoesNotExist()
        onNodeWithText("Manage billing").performClick()
        onNodeWithText("Check again").performClick()
        assertEquals(listOf("manage", "check"), pressed.takeLast(2))
    }

    @Test
    fun aMemberReadsThatTheOwnerChooses() = page(OnboardingUiState(OnboardingStep.PLAN, plan = PlanStatus(false, "none", canManage = false))) {
        onNodeWithText("Only the owner of this account can choose a plan.").assertExists()
        onNodeWithText("Manage billing").assertDoesNotExist()
        onNodeWithText("Check again").assertExists()
    }

    @Test
    fun theMainModelIsPickedFromAShortListThatOpens() {
        val models = (1..7).map { ModelChoice("anthropic", "m$it", "Model $it", recommended = false, credit = true, creditOfferingId = "o$it") }
        page(OnboardingUiState(OnboardingStep.MODEL, models = models, starter = models[0], model = models[0])) {
            onNodeWithText("Default").assertExists()
            onNodeWithText("Model 7").assertDoesNotExist()
            onNodeWithText("Show all models").performScrollTo().performClick()
            onNodeWithText("Model 7", substring = true).performScrollTo().performClick()
            onNodeWithText("Continue").performClick()
            onNodeWithText("Back").performClick()
        }
        assertEquals(listOf("m7", "model", "back"), pressed.take(3))
    }

    @Test
    fun creditShowsWhatItCostsWithTheFee() = page(OnboardingUiState(OnboardingStep.CREDIT, credit = CreditOffer(1.0, 500)), forms = listOf(Nadi2FormFactor.DESKTOP)) {
        onNodeWithText("Balance $1.00. Credit never expires.").assertExists()
        onNodeWithText("$21.00", substring = true).assertExists()
        onNodeWithText("$50").performClick()
        onNodeWithText("$52.50", substring = true).assertExists()
        onNodeWithText("Continue to checkout").performClick()
        onNodeWithText("Skip").performClick()
        assertEquals(listOf("add 50", "skip"), pressed)
    }

    @Test
    fun anIphoneSellsTheStoresAmounts() = page(OnboardingUiState(OnboardingStep.CREDIT, credit = CreditOffer(1.0, 500, listOf(StoreCredit(10, "RM 49.90"), StoreCredit(20, "RM 99.90")))), store = true, forms = listOf(Nadi2FormFactor.TOUCH)) {
        onNodeWithText("RM 99.90, bought through the App Store.").assertExists()
        onNodeWithText("Other").assertDoesNotExist()
        onNodeWithText("$10").performClick()
        onNodeWithText("Add $10 credit").performClick()
        assertEquals(listOf("add 10"), pressed)
    }

    @Test
    fun readyNamesTheFreeCreditOnlyWhenThereIsSome() {
        page(OnboardingUiState(OnboardingStep.READY, welcomeCreditCents = 100)) { onNodeWithText("$1.00 of free credit", substring = true).assertExists() }
        page(OnboardingUiState(OnboardingStep.READY)) {
            onNodeWithText("You’re ready.").assertExists()
            onNodeWithText("free credit", substring = true).assertDoesNotExist()
        }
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
