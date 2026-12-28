package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nadi2.client.core.AppInfo
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.currentClientKind
import com.nadi2.client.core.getOrNull
import com.nadi2.client.core.map
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.billing.AppApiBilling
import com.nadi2.client.data.billing.creditBalance
import com.nadi2.client.data.bots.ModelChoice
import com.nadi2.client.data.models.AppApiModelRoles
import com.nadi2.client.data.models.AppApiProviderRepository
import com.nadi2.client.data.onboarding.AppApiOnboarding
import com.nadi2.client.data.onboarding.InvitationsApi
import com.nadi2.client.data.onboarding.OrganizationInvitation
import com.nadi2.client.data.onboarding.SurveyUse
import com.nadi2.client.data.onboarding.TeamSize
import com.nadi2.client.data.serverRoutes
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.BrandMark
import com.nadi2.client.ui.components.BusyIcon
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.CheckRow
import com.nadi2.client.ui.components.ConfirmDialog
import com.nadi2.client.ui.components.ErrorLine
import com.nadi2.client.ui.components.FormButton
import com.nadi2.client.ui.components.FormField
import com.nadi2.client.ui.components.FormFieldKind
import com.nadi2.client.ui.components.FormLink
import com.nadi2.client.ui.components.FormTitle
import com.nadi2.client.ui.components.GlassButton
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.SkyCard
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.ai_cannot_run
import com.nadi2.client.ui.resources.ai_credit
import com.nadi2.client.ui.resources.ai_credit_detail
import com.nadi2.client.ui.resources.ai_detail
import com.nadi2.client.ui.resources.ai_later
import com.nadi2.client.ui.resources.ai_own
import com.nadi2.client.ui.resources.ai_own_detail
import com.nadi2.client.ui.resources.ai_title
import com.nadi2.client.ui.resources.billing_add_checkout
import com.nadi2.client.ui.resources.billing_buying
import com.nadi2.client.ui.resources.billing_elsewhere_apple
import com.nadi2.client.ui.resources.billing_elsewhere_google
import com.nadi2.client.ui.resources.billing_manage_web
import com.nadi2.client.ui.resources.plan_add_credit
import com.nadi2.client.ui.resources.plan_add_credit_detail
import com.nadi2.client.ui.resources.plan_also_month
import com.nadi2.client.ui.resources.plan_also_year
import com.nadi2.client.ui.resources.plan_approval
import com.nadi2.client.ui.resources.plan_charged_month
import com.nadi2.client.ui.resources.plan_charged_today
import com.nadi2.client.ui.resources.plan_charged_year
import com.nadi2.client.ui.resources.plan_check
import com.nadi2.client.ui.resources.plan_failed
import com.nadi2.client.ui.resources.plan_feature_apps
import com.nadi2.client.ui.resources.plan_feature_computer
import com.nadi2.client.ui.resources.plan_feature_key
import com.nadi2.client.ui.resources.plan_feature_routines
import com.nadi2.client.ui.resources.plan_free
import com.nadi2.client.ui.resources.plan_free_days_month
import com.nadi2.client.ui.resources.plan_free_days_year
import com.nadi2.client.ui.resources.plan_free_detail
import com.nadi2.client.ui.resources.plan_free_price
import com.nadi2.client.ui.resources.plan_includes
import com.nadi2.client.ui.resources.plan_invited
import com.nadi2.client.ui.resources.plan_join
import com.nadi2.client.ui.resources.plan_later_month
import com.nadi2.client.ui.resources.plan_later_year
import com.nadi2.client.ui.resources.plan_monthly
import com.nadi2.client.ui.resources.plan_months_free
import com.nadi2.client.ui.resources.plan_nothing_to_restore
import com.nadi2.client.ui.resources.plan_owner_only
import com.nadi2.client.ui.resources.plan_paying
import com.nadi2.client.ui.resources.plan_payment_failed
import com.nadi2.client.ui.resources.plan_payment_failed_detail
import com.nadi2.client.ui.resources.plan_per_month
import com.nadi2.client.ui.resources.plan_per_year
import com.nadi2.client.ui.resources.plan_prices_missing
import com.nadi2.client.ui.resources.plan_privacy
import com.nadi2.client.ui.resources.plan_restore
import com.nadi2.client.ui.resources.plan_start_free
import com.nadi2.client.ui.resources.plan_store_terms_month
import com.nadi2.client.ui.resources.plan_store_terms_year
import com.nadi2.client.ui.resources.plan_subscribe
import com.nadi2.client.ui.resources.plan_terms
import com.nadi2.client.ui.resources.plan_title
import com.nadi2.client.ui.resources.plan_title_subscribe
import com.nadi2.client.ui.resources.plan_yearly
import com.nadi2.client.ui.resources.settings_sign_out
import com.nadi2.client.ui.resources.settings_sign_out_confirm_computer
import com.nadi2.client.ui.resources.settings_sign_out_confirm_device
import com.nadi2.client.ui.resources.settings_sign_out_confirm_title
import com.nadi2.client.ui.resources.start_account
import com.nadi2.client.ui.resources.start_bot_failed
import com.nadi2.client.ui.resources.start_continue
import com.nadi2.client.ui.resources.start_open_chats
import com.nadi2.client.ui.resources.start_preparing
import com.nadi2.client.ui.resources.start_try_again
import com.nadi2.client.ui.resources.survey_both
import com.nadi2.client.ui.resources.survey_optional
import com.nadi2.client.ui.resources.survey_personal
import com.nadi2.client.ui.resources.survey_reason
import com.nadi2.client.ui.resources.survey_source
import com.nadi2.client.ui.resources.survey_team
import com.nadi2.client.ui.resources.survey_title
import com.nadi2.client.ui.resources.survey_use
import com.nadi2.client.ui.resources.survey_work
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** What the pages of [OnboardingContent] can do. */
class OnboardingActions(
    val source: TextFieldState = TextFieldState(),
    val reason: TextFieldState = TextFieldState(),
    val chooseUse: (SurveyUse) -> Unit = {},
    val chooseTeam: (TeamSize) -> Unit = {},
    val continueSurvey: () -> Unit = {},
    val choosePlan: (PlanChoice) -> Unit = {},
    val confirmPlan: () -> Unit = {},
    val checkPayment: () -> Unit = {},
    val loadPlans: () -> Unit = {},
    val restore: () -> Unit = {},
    val connectOwn: () -> Unit = {},
    val useCredit: () -> Unit = {},
    val decideLater: () -> Unit = {},
    val makeFirstBot: () -> Unit = {},
    val leaveFirstBot: () -> Unit = {},
    val signOut: () -> Unit = {},
    val manageBilling: () -> Unit = {},
    val chooseModel: (ModelChoice) -> Unit = {},
    val confirmModel: () -> Unit = {},
    val loadModels: () -> Unit = {},
    val back: () -> Unit = {},
    val addCredit: (Int) -> Unit = {},
    val loadPacks: () -> Unit = {},
    val skipCredit: () -> Unit = {},
    val leaveReady: () -> Unit = {},
    val setAddsCredit: (Boolean) -> Unit = {},
    val setCreditDollars: (Int?) -> Unit = {},
    val acceptInvitation: (OrganizationInvitation) -> Unit = {},
)

/**
 * A new account's first steps, over the whole app until [onDone]. [sale] is where this app sells a
 * plan, and [checks] goes up when a purchase arrived by itself, which may have started the plan.
 */
@Composable
fun OnboardingScreen(session: SessionManager, sale: PlanSale, checks: Int, onSpace: (String) -> Unit, onDone: (OnboardingEnd) -> Unit) {
    val browser = LocalUriHandler.current
    val done by rememberUpdatedState(onDone)
    // The check can be over while this is still being composed, and Compose drops a change of state made then.
    val end = remember { CompletableDeferred<OnboardingEnd>() }
    LaunchedEffect(end) { done(end.await()) }
    val scope = rememberCoroutineScope()
    val model = viewModel(key = "onboarding") {
        OnboardingViewModel(
            api = AppApiOnboarding(session.appTransport()),
            loadNewcomer = {
                session.appApi().me().map {
                    Newcomer(needsSurvey = it.needsSignupSurvey == true, needsModel = it.needsModel, billing = it.billingEnabled, credits = it.modelCreditsEnabled == true)
                }
            },
            loadRoutes = { serverRoutes(session.appTransport()) },
            sale = sale,
            openUrl = { runCatching { browser.openUri(it) } },
            onDone = { end.complete(it) },
            billing = AppApiBilling(session.appTransport()),
            modelRoles = AppApiModelRoles(session.appTransport()),
            loadBalance = { session.appTransport().creditBalance().getOrNull()?.balanceUsd },
            loadInvitations = { InvitationsApi(session.appTransport()).pending().getOrNull().orEmpty() },
            join = { invitation -> InvitationsApi(session.appTransport()).accept(invitation.id).map { onSpace(it) } },
            signedInAs = { session.state.value to session.homeSpace.value },
        )
    }
    val state by model.state.collectAsStateWithLifecycle()
    // Back from the browser, or from another app: the plan may have started meanwhile.
    val window = LocalWindowInfo.current
    LaunchedEffect(state.paying) { if (state.paying) snapshotFlow { window.isWindowFocused }.drop(1).collect { if (it) model.checkPayment() } }
    LaunchedEffect(checks) { if (checks > 0) model.checkPayment() }
    var connecting by remember { mutableStateOf(false) }
    val actions = remember(model) {
        OnboardingActions(
            model.source, model.reason, model::chooseUse, model::chooseTeam, model::continueSurvey, model::choosePlan, model::confirmPlan, model::checkPayment, model::loadPlans,
            model::restorePurchases, { connecting = true }, model::useCredit, model::decideLater, model::makeFirstBot, model::leaveFirstBot, { scope.launch { session.signOut() } },
            model::manageBilling, model::chooseModel, model::confirmModel, model::loadModels, model::back, model::addCredit, model::loadPacks, model::skipCredit, model::leaveReady,
            model::setAddsCredit, model::setCreditDollars, model::acceptInvitation,
        )
    }
    SystemBack(enabled = state.step == OnboardingStep.MODEL, onBack = model::back)
    OnboardingContent(state, actions, soldInStore = sale is PlanSale.Store)
    if (connecting) {
        val repository = remember { AppApiProviderRepository(session.appTransport(), currentClientKind().removeSuffix("-native")) }
        ProviderSheetHost(repository, onConnected = { model.providerConnected() }, onDismiss = { connecting = false }, setsMainModel = true)
    }
}

/** The step [state] is at. On a computer it is a card in the sky; on a phone it fills the screen. */
@Composable
fun OnboardingContent(state: OnboardingUiState, actions: OnboardingActions, soldInStore: Boolean) {
    var leaving by remember { mutableStateOf(false) }
    val account: @Composable () -> Unit = { AccountCorner { leaving = true } }
    // The step's place among those this account goes through.
    val progress = state.step?.let { step -> state.parts.indexOf(step).takeIf { it >= 0 }?.let { StepsDone(it, state.parts.size) } }
    // A step starts at its top, whatever the one before was scrolled to.
    key(state.step) {
        when (state.step) {
            null -> StartingUp()
            OnboardingStep.SURVEY -> StepPage(account, progress, footer = { FormButton(stringResource(Res.string.start_continue), actions.continueSurvey, busy = state.busy) }) { Survey(state, actions) }
            OnboardingStep.PLAN -> StepPage(account, progress = null, footer = { PlanStepFooter(state, actions, soldInStore) }) { Plan(state, actions) }
            OnboardingStep.AI -> StepPage(account, progress, footer = { FormLink(stringResource(Res.string.ai_later), { if (!state.busy) actions.decideLater() }, quiet = true) }) { SetUpAi(state, actions) }
            OnboardingStep.MODEL -> StepPage(account, progress, footer = { ModelFooter(state, actions) }) { ChooseModel(state, actions) }
            OnboardingStep.CREDIT -> CreditStep(state, actions, soldInStore) { footer, content -> StepPage(account, progress, footer, content) }
            OnboardingStep.READY -> StepPage(account, progress, footer = { FormButton(stringResource(Res.string.start_continue), actions.leaveReady, busy = state.busy) }) { Ready(state) }
            OnboardingStep.FIRST_BOT -> FirstBot(state, actions, account)
        }
    }
    if (leaving) {
        ConfirmDialog(
            title = stringResource(Res.string.settings_sign_out_confirm_title),
            message = stringResource(if (Nadi2Theme.isDesktop) Res.string.settings_sign_out_confirm_computer else Res.string.settings_sign_out_confirm_device),
            confirmLabel = stringResource(Res.string.settings_sign_out),
            destructive = true,
            onConfirm = {
                leaving = false
                actions.signOut()
            },
            onDismiss = { leaving = false },
        )
    }
}

/** The way out of these steps: signing out. */
@Composable
private fun AccountCorner(onClick: () -> Unit) {
    val label = stringResource(Res.string.start_account)
    if (!Nadi2Theme.isDesktop) {
        GlassButton(Nadi2Icons.User, label, onClick, iconSize = 20.dp)
        return
    }
    Box(Modifier.size(30.dp).clip(CircleShape).background(Nadi2Theme.colors.dialog).clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Nadi2Icon(Nadi2Icons.User, 17.dp, Nadi2Theme.colors.mutedForeground, contentDescription = label)
    }
}

/** How many of [parts] come before the step on screen. */
private class StepsDone(val before: Int, val parts: Int)

/** Null [progress] leaves the bar out, and the page starts beside the account button. */
@Composable
private fun StepPage(account: @Composable () -> Unit, progress: StepsDone?, footer: @Composable ColumnScope.() -> Unit, content: @Composable ColumnScope.() -> Unit) {
    if (Nadi2Theme.isDesktop) {
        SkyCard(480.dp, corner = account) {
            if (progress != null) StepProgress(progress)
            content()
            Spacer(Modifier.height(20.dp))
            footer()
        }
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(Nadi2Theme.colors.background).safeDrawingPadding()) {
        val footerHeight = maxHeight * 0.55f
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = if (progress == null) 14.dp else 54.dp, bottom = Nadi2Spacing.lg)) {
                if (progress != null) StepProgress(progress, Modifier.padding(end = 64.dp))
                content()
            }
            // With large text on a small phone the footer scrolls too, and leaves the page some room.
            Column(Modifier.fillMaxWidth().heightIn(max = footerHeight).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) { footer() }
        }
        Box(Modifier.align(Alignment.TopEnd).padding(end = 16.dp, top = 1.dp)) { account() }
    }
}

@Composable
private fun StepProgress(done: StepsDone, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    Row(
        modifier.fillMaxWidth().semantics { progressBarRangeInfo = ProgressBarRangeInfo(done.before + 1f, 0f..done.parts.toFloat(), (done.parts - 1).coerceAtLeast(0)) },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        repeat(done.parts) { Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(4.dp)).background(if (it <= done.before) colors.mutedForeground else colors.secondary)) }
    }
}

@Composable
internal fun StepTitle(text: String) = FormTitle(text, Modifier.padding(top = if (Nadi2Theme.isDesktop) 18.dp else 22.dp), align = TextAlign.Start)

// ---- survey ----

@Composable
private fun Question(text: String) {
    val desktop = Nadi2Theme.isDesktop
    Text(
        text,
        Modifier.padding(top = if (desktop) 18.dp else 20.dp, bottom = if (desktop) 8.dp else 9.dp),
        color = Nadi2Theme.colors.foreground,
        style = (if (desktop) sized(14, 20) else sized(16, 21)).copy(fontWeight = FontWeight.Medium),
    )
}

@Composable
private fun Survey(state: OnboardingUiState, actions: OnboardingActions) {
    val desktop = Nadi2Theme.isDesktop
    StepTitle(stringResource(Res.string.survey_title, AppInfo.NAME))
    Question(stringResource(Res.string.survey_use, AppInfo.NAME))
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        for ((use, label, icon) in listOf(
            Triple(SurveyUse.PERSONAL, Res.string.survey_personal, Nadi2Icons.User),
            Triple(SurveyUse.WORK, Res.string.survey_work, Nadi2Icons.Briefcase),
            Triple(SurveyUse.BOTH, Res.string.survey_both, Nadi2Icons.Layers),
        )) {
            Choice(state.use == use, { actions.chooseUse(use) }, RoundedCornerShape(12.dp), Modifier.weight(1f).height(if (desktop) 74.dp else 78.dp)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Nadi2Icon(icon, if (desktop) 20.dp else 22.dp, Nadi2Theme.colors.mutedForeground)
                    Text(stringResource(label), color = Nadi2Theme.colors.foreground, style = (if (desktop) sized(14, 20) else sized(17, 22)).copy(fontWeight = FontWeight.Medium), maxLines = 1)
                }
            }
        }
    }
    if (state.use == SurveyUse.WORK || state.use == SurveyUse.BOTH) {
        Question(stringResource(Res.string.survey_team))
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(if (desktop) 8.dp else 6.dp)) {
            for ((size, label) in TeamSize.entries.zip(listOf("1", "2–10", "11–50", "51–200", "200+"))) {
                val on = state.teamSize == size
                // As wide as its words ask for, and all of them together as wide as the page.
                Choice(on, { actions.chooseTeam(size) }, CircleShape, Modifier.weight(0.6f + label.length * 0.2f).height(if (desktop) 34.dp else 44.dp)) {
                    Text(label, color = Nadi2Theme.colors.foreground, style = (if (desktop) sized(14, 20) else sized(15, 20)).copy(fontWeight = if (on) FontWeight.Medium else FontWeight.Normal), maxLines = 1, softWrap = false)
                }
            }
        }
    }
    val source = stringResource(Res.string.survey_source)
    Question(source)
    FormField(actions.source, null, "", FormFieldKind.TEXT, description = source, maxLength = 500)
    val reason = stringResource(Res.string.survey_reason, AppInfo.NAME)
    Question(reason)
    FormField(actions.reason, null, stringResource(Res.string.survey_optional), FormFieldKind.LONG_TEXT, description = reason, maxLength = 2_000)
}

/** One of a few answers: outlined, and darker and filled when it is the one. */
@Composable
private fun Choice(selected: Boolean, onSelect: () -> Unit, shape: Shape, modifier: Modifier, content: @Composable () -> Unit) {
    val colors = Nadi2Theme.colors
    Box(
        modifier
            .clip(shape)
            .background(if (selected) colors.secondary else colors.dialog)
            .hairline(if (selected) colors.foreground else colors.input, shape, if (selected) 1.5.dp else 1.dp)
            .selectable(selected, role = Role.RadioButton, onClick = onSelect),
        contentAlignment = Alignment.Center,
    ) { content() }
}

// ---- plan ----

@Composable
private fun ColumnScope.Plan(state: OnboardingUiState, actions: OnboardingActions) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    Invitations(state, actions)
    if (desktop) BrandMark(48.dp, Modifier.align(Alignment.CenterHorizontally)) else BotRow(Modifier.align(Alignment.CenterHorizontally))
    FormTitle(stringResource(if (state.offers.any { it.choice == PlanChoice.FREE }) Res.string.plan_title else Res.string.plan_title_subscribe, AppInfo.NAME), Modifier.padding(top = 14.dp, bottom = 18.dp))
    // Someone else pays, so there is nothing to compare.
    if (state.plan?.canManage == false) return SmallNote(stringResource(Res.string.plan_owner_only))
    // The amounts take their place, as together they are too long to read.
    if (!state.withCredit) Column(Modifier.padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(if (desktop) 9.dp else 11.dp)) {
        for (feature in listOf(
            stringResource(Res.string.plan_feature_computer),
            stringResource(Res.string.plan_feature_routines),
            stringResource(Res.string.plan_feature_key, AppInfo.NAME),
            stringResource(Res.string.plan_feature_apps),
        )) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Nadi2Icon(Nadi2Icons.Check, 17.dp, colors.mutedForeground, Modifier.padding(top = 2.dp))
                Text(feature, color = colors.foreground, style = if (desktop) sized(14, 20) else sized(16, 21))
            }
        }
    }
    PlanCards(state, actions)
    PlanExtras(state, actions)
    if (state.plan?.resumable == true) PaymentFailed()
}

private class RowBot(val color: String, val shape: Int, val size: Dp)

private val RowBots = listOf(
    RowBot("#3B82F6", 1, 40.dp), RowBot("#3EC5A8", 3, 52.dp), RowBot("#F5A03C", 0, 64.dp), RowBot("#9B5CF6", 2, 52.dp), RowBot("#D9508A", 4, 40.dp),
)

/** A few bots side by side over a phone's plans, the middle one in front. Only a picture, so a screen reader passes it by. */
@Composable
private fun BotRow(modifier: Modifier) = Row(modifier.height(68.dp).clearAndSetSemantics {
    hideFromAccessibility()
    testTag = BOT_ROW_TAG
}, horizontalArrangement = Arrangement.spacedBy((-10).dp), verticalAlignment = Alignment.Bottom) {
    RowBots.forEachIndexed { i, bot -> BotAvatar("${bot.color}::shape_${bot.shape}", "plans-$i", bot.size, Modifier.zIndex(if (i == RowBots.size / 2) 2f else (i % 2).toFloat())) }
}

internal const val BOT_ROW_TAG = "bot-row"

/** The card was refused: said over the button to the page that changes it. */
@Composable
private fun PaymentFailed() = WarningBox(stringResource(Res.string.plan_payment_failed), stringResource(Res.string.plan_payment_failed_detail))

/** Something about the plan to put right, with the buttons for it under the words. */
@Composable
internal fun WarningBox(title: String, detail: String, buttons: @Composable ColumnScope.() -> Unit = {}) {
    val colors = Nadi2Theme.colors
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(colors.warning.copy(alpha = 0.10f)).padding(horizontal = 14.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Nadi2Icon(Nadi2Icons.CircleAlert, 17.dp, colors.warning, Modifier.padding(top = 2.dp))
        Column {
            Text(title, color = colors.foreground, style = Nadi2Theme.type.body.copy(fontWeight = FontWeight.SemiBold))
            Text(detail, color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
            buttons()
        }
    }
}

/** Organizations that wait for the person, over the plans: one of them may pay already. */
@Composable
private fun Invitations(state: OnboardingUiState, actions: OnboardingActions) {
    val colors = Nadi2Theme.colors
    // Below the account button, which floats over the page of a phone.
    if (state.invitations.isNotEmpty() && !Nadi2Theme.isDesktop) Spacer(Modifier.height(48.dp))
    for (invitation in state.invitations) Row(
        Modifier.padding(bottom = 18.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(colors.secondary).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(Res.string.plan_invited, invitation.organizationName), Modifier.weight(1f), color = colors.foreground, style = Nadi2Theme.type.body.copy(fontWeight = FontWeight.Medium))
        Nadi2Button(stringResource(Res.string.plan_join), { actions.acceptInvitation(invitation) }, size = ButtonSize.SMALL, enabled = !state.busy)
    }
}

/** What a paid plan includes each month, in cents. The server does not say it, so it is written here as on the web. */
private const val INCLUDED_CREDIT_CENTS = 500

/** Under the plans: what the chosen one starts with, and in the browser credit to pay for together with it. */
@Composable
internal fun PlanExtras(state: OnboardingUiState, actions: OnboardingActions) {
    val offer = state.offers.firstOrNull { it.choice == state.choice } ?: return
    val desktop = Nadi2Theme.isDesktop
    val days = state.freeDays
    val month = offer.choice == PlanChoice.MONTHLY
    val includes = stringResource(Res.string.plan_includes, priceText(INCLUDED_CREDIT_CENTS))
    if (offer.choice != PlanChoice.FREE) {
        val free = if (days > 0) pluralStringResource(if (month) Res.plurals.plan_free_days_month else Res.plurals.plan_free_days_year, days, days, offer.price.orEmpty()) else null
        Text(listOfNotNull(free, includes).joinToString(" "), Modifier.padding(top = 14.dp), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.body)
    }
    if (!state.sellsCreditToo) return
    CheckRow(
        stringResource(Res.string.plan_add_credit), state.addsCredit, actions.setAddsCredit, Modifier.padding(top = 16.dp), detail = stringResource(Res.string.plan_add_credit_detail),
        style = Nadi2Theme.type.body.copy(fontWeight = FontWeight.Medium),
    )
    if (!state.addsCredit) return
    CreditAmounts(actions.setCreditDollars, actions.confirmPlan, Modifier.padding(top = 14.dp))
    Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { CreditLines(state.creditDollars, state.plan?.processingFeeBps ?: 0, stringResource(Res.string.plan_charged_today)) }
}

/** The days before the first charge. A store's plan has its own, which the store says. */
private val OnboardingUiState.freeDays: Int get() = if (sellsCreditToo) plan?.freeDays ?: 0 else 0

@Composable
private fun SmallNote(text: String) = Text(text, Modifier.fillMaxWidth(), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.body, textAlign = TextAlign.Center)

/** Under the plans: buying one, the page to put a payment right on, or only a way to look again. */
@Composable
private fun PlanStepFooter(state: OnboardingUiState, actions: OnboardingActions, soldInStore: Boolean) {
    val plan = state.plan
    val bought = plan?.soldByStore == true
    val manages = plan != null && plan.canManage && if (bought) soldInStore && plan.subscriptionStore == "app_store" else plan.fixableOnTheWeb
    val sells = state.offers.isNotEmpty() || state.plansMissing
    if (sells) PlanFooter(state, actions, soldInStore)
    if (bought && !manages) SmallNote(stringResource(if (plan.subscriptionStore == "google_play") Res.string.billing_elsewhere_google else Res.string.billing_elsewhere_apple))
    if (manages) {
        if (sells) Spacer(Modifier.height(10.dp))
        FormButton(stringResource(Res.string.billing_manage_web), actions.manageBilling, primary = !sells, busy = state.busy && !sells, enabled = !state.busy || !sells)
    }
    if (!sells) {
        state.error?.let { ErrorLine(it.userText()) }
        Spacer(Modifier.height(if (Nadi2Theme.isDesktop) 12.dp else 4.dp))
        FormLink(stringResource(Res.string.plan_check), { if (!state.busy) actions.checkPayment() }, Modifier.fillMaxWidth(), quiet = true)
    }
}

/** The plans to pick from, and a way to read them again when the store did not give its prices. */
@Composable
internal fun ColumnScope.PlanCards(state: OnboardingUiState, actions: OnboardingActions) {
    val colors = Nadi2Theme.colors
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        state.offers.forEach { offer -> PlanCard(offer, offer.choice == state.choice, enabled = !state.busy) { actions.choosePlan(offer.choice) } }
    }
    if (state.plansMissing) {
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Res.string.plan_prices_missing), Modifier.weight(1f), color = colors.mutedForeground, style = Nadi2Theme.type.caption)
            Nadi2Button(stringResource(Res.string.start_try_again), actions.loadPlans, variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL, busy = state.busy)
        }
    }
}

@Composable
private fun PlanCard(offer: PlanOffer, selected: Boolean, enabled: Boolean, onSelect: () -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val shape = RoundedCornerShape(14.dp)
    val name = (if (desktop) sized(15, 22) else sized(17, 22)).copy(fontWeight = FontWeight.Medium)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.dialog)
            .hairline(if (selected) colors.foreground else colors.input, shape, if (selected) 1.5.dp else 1.dp)
            .selectable(selected, enabled, Role.RadioButton, onClick = onSelect)
            .padding(horizontal = if (desktop) 16.dp else 14.dp, vertical = if (desktop) 13.dp else 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.padding(top = if (desktop) 3.dp else 1.dp).size(if (desktop) 16.dp else 20.dp)
                .hairline(if (selected) colors.foreground else colors.input, CircleShape, 1.5.dp),
            contentAlignment = Alignment.Center,
        ) { if (selected) Box(Modifier.size(if (desktop) 8.dp else 10.dp).clip(CircleShape).background(colors.foreground)) }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                Text(stringResource(when (offer.choice) { PlanChoice.FREE -> Res.string.plan_free; PlanChoice.MONTHLY -> Res.string.plan_monthly; PlanChoice.YEARLY -> Res.string.plan_yearly }), color = colors.foreground, style = name)
                if (offer.choice == PlanChoice.FREE) Text(stringResource(Res.string.plan_free_price), color = colors.mutedForeground, style = name.copy(fontWeight = FontWeight.Normal))
                if (offer.monthsFree > 1) {
                    Text(
                        stringResource(Res.string.plan_months_free, offer.monthsFree),
                        Modifier.clip(RoundedCornerShape(6.dp)).background(colors.success.copy(alpha = 0.12f)).padding(horizontal = 7.dp, vertical = 1.dp),
                        color = colors.success,
                        style = sized(12, 18).copy(fontWeight = FontWeight.Medium),
                    )
                }
            }
            val price = offer.price.orEmpty()
            Text(
                when (offer.choice) {
                    PlanChoice.FREE -> stringResource(Res.string.plan_free_detail)
                    PlanChoice.MONTHLY -> stringResource(Res.string.plan_per_month, price)
                    PlanChoice.YEARLY -> stringResource(Res.string.plan_per_year, price)
                },
                Modifier.padding(top = 2.dp),
                color = colors.mutedForeground,
                style = if (desktop) sized(13, 18) else sized(14, 19),
            )
        }
    }
}

/** The button for the chosen plan, what it costs, and what happened. */
@Composable
internal fun PlanFooter(state: OnboardingUiState, actions: OnboardingActions, soldInStore: Boolean) {
    val free = state.choice == PlanChoice.FREE
    if (state.choice != null) FormButton(
        stringResource(if (state.withCredit) Res.string.billing_add_checkout else if (free) Res.string.plan_start_free else Res.string.plan_subscribe),
        actions.confirmPlan, busy = state.busy, enabled = !state.withCredit || state.creditDollars != null, busyLabel = stringResource(Res.string.billing_buying).takeIf { soldInStore },
    )
    state.error?.let { ErrorLine(if (it is Nadi2Error.Unexpected && it.message.isBlank()) stringResource(Res.string.plan_failed) else it.userText()) }
    state.notice?.let { SmallPrint(stringResource(if (it == PlanNotice.WAITING_FOR_APPROVAL) Res.string.plan_approval else Res.string.plan_nothing_to_restore), live = true) }
    val price = state.offers.firstOrNull { it.choice == state.choice }?.price
    if (state.paying) {
        SmallPrint(stringResource(Res.string.plan_paying), live = true)
        FormLink(stringResource(Res.string.plan_check), actions.checkPayment, quiet = false, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
    } else if (price != null && state.freeDays > 0) {
        // The words under the plans say the rest.
        if (state.withCredit) SmallPrint(pluralStringResource(if (state.choice == PlanChoice.MONTHLY) Res.plurals.plan_later_month else Res.plurals.plan_later_year, state.freeDays, price, state.freeDays))
    } else if (price != null && state.withCredit) {
        SmallPrint(stringResource(if (state.choice == PlanChoice.MONTHLY) Res.string.plan_also_month else Res.string.plan_also_year, price))
    } else if (price != null) {
        val month = state.choice == PlanChoice.MONTHLY
        SmallPrint(
            stringResource(
                if (soldInStore) (if (month) Res.string.plan_store_terms_month else Res.string.plan_store_terms_year) else if (month) Res.string.plan_charged_month else Res.string.plan_charged_year,
                price,
            ),
        )
    }
    if (soldInStore) {
        val browser = LocalUriHandler.current
        FlowRow(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)) {
            LegalLink(stringResource(Res.string.plan_restore), actions.restore)
            LegalLink(stringResource(Res.string.plan_terms)) { browser.openUri(TERMS_URL) }
            LegalLink(stringResource(Res.string.plan_privacy)) { browser.openUri(PRIVACY_URL) }
        }
    }
}

@Composable
internal fun SmallPrint(text: String, live: Boolean = false) = Text(
    text,
    Modifier.fillMaxWidth().padding(top = 10.dp).then(if (live) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier),
    color = Nadi2Theme.colors.mutedForeground,
    style = if (Nadi2Theme.isDesktop) sized(12, 17) else sized(12, 16),
    textAlign = TextAlign.Center,
)

@Composable
private fun LegalLink(label: String, onClick: () -> Unit) =
    Box(Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onClick).heightIn(min = Nadi2Layout.touchTarget).padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
        Text(label, color = Nadi2Theme.colors.mutedForeground, style = sized(13, 18))
    }

// ---- AI ----

@Composable
private fun SetUpAi(state: OnboardingUiState, actions: OnboardingActions) {
    val desktop = Nadi2Theme.isDesktop
    StepTitle(stringResource(Res.string.ai_title))
    Text(stringResource(Res.string.ai_detail), Modifier.padding(top = 8.dp, bottom = if (desktop) 22.dp else 26.dp), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.body)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AiOption(Nadi2Icons.KeyRound, Nadi2Theme.colors.foreground, stringResource(Res.string.ai_own), stringResource(Res.string.ai_own_detail), actions.connectOwn)
        if (state.creditOffered) {
            AiOption(Nadi2Icons.CircleDollarSign, Nadi2Theme.colors.success, stringResource(Res.string.ai_credit, AppInfo.NAME), stringResource(Res.string.ai_credit_detail, AppInfo.NAME), actions.useCredit, busy = state.busy)
        }
    }
    state.error?.let { ErrorLine(it.userText()) }
    if (state.cannotRunMain) ErrorLine(stringResource(Res.string.ai_cannot_run))
}

@Composable
private fun AiOption(icon: ImageVector, tint: Color, title: String, detail: String, onClick: () -> Unit, busy: Boolean = false) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val shape = RoundedCornerShape(if (desktop) 12.dp else 18.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (desktop) colors.dialog else colors.card)
            .then(if (desktop) Modifier.hairline(colors.input, shape) else Modifier)
            .clickable(enabled = !busy, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = if (desktop) 16.dp else 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(if (desktop) colors.secondary else colors.dialog), contentAlignment = Alignment.Center) {
            if (busy) BusyIcon(19.dp, tint) else Nadi2Icon(icon, 19.dp, tint)
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = colors.foreground, style = (if (desktop) sized(15, 22) else sized(17, 22)).copy(fontWeight = FontWeight.Medium))
            Text(detail, Modifier.padding(top = 2.dp), color = colors.mutedForeground, style = if (desktop) sized(14, 20) else sized(15, 20))
        }
        Nadi2Icon(Nadi2Icons.ChevronRight, 16.dp, colors.mutedForeground)
    }
}

// ---- first bot ----

/** The first bot is made by the server, and its chat opens with a question. Only a failure needs a page. */
@Composable
private fun FirstBot(state: OnboardingUiState, actions: OnboardingActions, account: @Composable () -> Unit) {
    val error = state.error
    if (error == null) {
        val label = stringResource(Res.string.start_preparing)
        Box(Modifier.fillMaxSize().background(Nadi2Theme.colors.background).semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
            BusyIcon(24.dp, Nadi2Theme.colors.mutedForeground)
        }
        return
    }
    StepPage(account, progress = null, footer = {
        FormButton(stringResource(Res.string.start_try_again), actions.makeFirstBot, busy = state.busy)
        Spacer(Modifier.height(if (Nadi2Theme.isDesktop) 14.dp else 4.dp))
        FormLink(stringResource(Res.string.start_open_chats), actions.leaveFirstBot, quiet = true)
    }) {
        StepTitle(stringResource(Res.string.start_bot_failed))
        Text(error.userText(), Modifier.padding(top = 8.dp), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.body)
    }
}
