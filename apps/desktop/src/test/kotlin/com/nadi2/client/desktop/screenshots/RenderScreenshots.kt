@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)

package com.nadi2.client.desktop.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalPlatformWindowInsets
import androidx.compose.ui.platform.PlatformInsets
import androidx.compose.ui.platform.PlatformWindowInsets
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.nadi2.client.api.BytesUploadBody
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.AppApiAccountData
import com.nadi2.client.data.auth.AppApiAccountSettings
import com.nadi2.client.data.auth.DevicePasskeys
import com.nadi2.client.data.auth.PasskeyCreation
import com.nadi2.client.data.auth.PasskeyRequest
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.auth.SignInOptions
import com.nadi2.client.data.auth.SocialCredential
import com.nadi2.client.data.auth.SocialProvider
import com.nadi2.client.data.auth.SocialSignIn
import com.nadi2.client.data.auth.createdPasskey
import com.nadi2.client.data.bots.ModelChoice
import com.nadi2.client.data.chats.SnoozePreset
import com.nadi2.client.data.onboarding.OrganizationInvitation
import com.nadi2.client.data.onboarding.PlanInterval
import com.nadi2.client.data.onboarding.PlanStatus
import com.nadi2.client.data.onboarding.PlanStore
import com.nadi2.client.data.onboarding.PurchaseOutcome
import com.nadi2.client.data.onboarding.StoreCredit
import com.nadi2.client.data.onboarding.StorePlan
import com.nadi2.client.data.onboarding.StorePurchase
import com.nadi2.client.data.offline.OfflineDisk
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.data.settings.AppSettingsStore
import com.nadi2.client.data.settings.ListDensity
import com.nadi2.client.data.vault.AppApiVault
import com.nadi2.client.desktop.fake.FakeAccount
import com.nadi2.client.desktop.fake.FakeBots
import com.nadi2.client.desktop.fake.FakeChat
import com.nadi2.client.desktop.fake.FakeCredit
import com.nadi2.client.desktop.fake.FakeMemory
import com.nadi2.client.desktop.fake.FakeNadi2Server
import com.nadi2.client.desktop.fake.FakePeers
import com.nadi2.client.desktop.fake.Showcase
import com.nadi2.client.ui.Nadi2App
import com.nadi2.client.ui.AppCommand
import com.nadi2.client.ui.AppCommands
import com.nadi2.client.desktop.fake.FakeProviders
import com.nadi2.client.desktop.fake.FakeRecorder
import com.nadi2.client.desktop.fake.FakeSpace
import com.nadi2.client.desktop.fake.FakeVault
import com.nadi2.client.desktop.fake.OffscreenWebs
import com.nadi2.client.ui.AccountDataViewModel
import com.nadi2.client.ui.AccountViewModel
import com.nadi2.client.ui.AiConsentQuestion
import com.nadi2.client.ui.BotForm
import com.nadi2.client.ui.BotFormActions
import com.nadi2.client.ui.BotFormCard
import com.nadi2.client.ui.BotFormSheetContent
import com.nadi2.client.ui.NEW_BOT_LOOK
import com.nadi2.client.ui.ChatHeader
import com.nadi2.client.ui.CreditOffer
import com.nadi2.client.ui.Destination
import com.nadi2.client.ui.HomeScreen
import com.nadi2.client.ui.HomeStart
import com.nadi2.client.ui.OnboardingActions
import com.nadi2.client.ui.OnboardingContent
import com.nadi2.client.ui.OnboardingStep
import com.nadi2.client.ui.OnboardingUiState
import com.nadi2.client.ui.PlanChoice
import com.nadi2.client.ui.PlanOffer
import com.nadi2.client.ui.PlanSale
import com.nadi2.client.ui.ProvideAppLanguage
import com.nadi2.client.ui.SidebarViewModel
import com.nadi2.client.ui.SignInScreen
import com.nadi2.client.ui.TwoPlansContent
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.DialogScrim
import com.nadi2.client.ui.components.LocalAvatarClock
import com.nadi2.client.ui.components.LocalWindowChrome
import com.nadi2.client.ui.components.SheetSurface
import com.nadi2.client.ui.components.WindowChrome
import com.nadi2.client.ui.haptics.Haptics
import com.nadi2.client.ui.haptics.LocalHaptics
import com.nadi2.client.ui.pages.LocalHiddenWebs
import com.nadi2.client.ui.speech.HeardSpeech
import com.nadi2.client.ui.speech.LocalSystemSpeech
import com.nadi2.client.ui.speech.LocalVoiceRecorder
import com.nadi2.client.ui.speech.SpeechProblem
import com.nadi2.client.ui.speech.SystemSpeech
import com.nadi2.client.ui.pointask.LocalPointAsk
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.vault.VaultArea
import com.nadi2.client.ui.vault.VaultViewModel
import java.io.File
import kotlin.io.encoding.Base64
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlinx.datetime.TimeZone
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.Deferred
import java.util.Locale

/**
 * Renders the app's screens and the design-system components offscreen and writes PNGs, at the
 * design mockups' sizes (iPhone 390 by 844 points, Mac 1280 by 800, both at 2x), light and dark.
 * Everything runs against [FakeNadi2Server], an in-memory server on a Ktor MockEngine, so no
 * network and no real account is involved. Test scope only.
 *
 * Screens: c1-signin to c8-timezone (signing in, and a new account's first steps), chatlist, working (bots at work in the chat list), working-reduced (the same with
 * Reduce Motion on), hover (the pointer over a resting bot's row, Mac), settings, settings-billing,
 * settings-plans, settings-account, settings-general, settings-model, settings-models,
 * back-swipe (iPhone), signout, settings-menu (every section of Settings),
 * sidebar-collapsed and comingsoon (Mac), empty, offline (the real screens);
 * list-menu, list-snooze, list-shelf, list-shelf-open, list-archive, archived, archived-restored,
 * archived-empty, archived-chat, and on iPhone list-swipe-read and list-swipe (a chat's actions,
 * the snoozed and the archived chats); list-delete, list-delete-groups, list-deleted, and on Mac
 * archived-delete (deleting a bot);
 * boards-mac-1-first-visit to boards-mac-15-malay-item and boards-phone-1-menu to
 * boards-phone-16-malay (Boards, dark, and a Kanban of each in light); boards-mac-list-1-shown to
 * boards-mac-list-4-item-list-brought-back (the list of boards hides, and comes back beside an item);
 * group-6-everyone to group-8-search-opened (a group's "@" list, its bots at work, and a search that finds it);
 * r1-hover-own to r9-viewer-large (what a message that is a picture offers, and small pictures at their own size);
 * chat, chatting, composer, newbot (specimens built from the components, until those screens
 * exist); components (every component on one sheet).
 *
 * With `-Pnadi2.mockups=<folder>` (a folder holding `<screen>-<iphone|mac>-<light|dark>.png`),
 * it also writes `compare/<shot>.png`: the mockup on the left, this render on the right.
 *
 * Usage: `./gradlew :apps:desktop:renderScreenshots`, or run main with the output folder as argument.
 */
fun main(args: Array<String>) {
    System.setProperty("java.awt.headless", "true")
    val out = File(args.firstOrNull() ?: "build/screenshots").also { it.mkdirs() }
    val mockups = System.getProperty("nadi2.mockups")?.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.isDirectory }
    val only = System.getProperty("nadi2.only")?.takeIf { it.isNotBlank() }

    val loaded = { server.live.get() > 0 && server.spacesServed.get() > 0 }
    val shots = buildList {
        for (device in Device.entries) for (dark in listOf(false, true)) {
            fun shot(screen: String, ready: () -> Boolean = { true }, setup: () -> Unit = {}, interact: (ImageComposeScene) -> Unit = {}, edgeToEdge: Boolean = false, content: @Composable () -> Unit) =
                add(Shot(screen, device, dark, ready, setup, interact, edgeToEdge = edgeToEdge, content = content))
            val phone = device == Device.IPHONE

            callShots(phone, dark) { one -> add(Shot(one.name, device, dark, one.ready, one.setup, one.interact, edgeToEdge = true, window = one.window, content = one.content)) }

            runningCallShots(phone) { one -> add(Shot(one.name, device, dark, one.ready, one.setup, one.interact, edgeToEdge = true, content = one.content)) }

            // Getting in, each named as its mockup.
            val signInPage: @Composable () -> Unit = {
                val session = remember { server.session(signedIn = false) }
                // A new page for each shot, not the one the shot before left.
                val owner = remember { object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() } }
                CompositionLocalProvider(LocalViewModelStoreOwner provides owner) { SignInScreen(session, Nadi2Config(), EveryWayIn, browserSignInAvailable = false, canChangeServer = false) }
            }
            fun signInShot(screen: String, interact: (ImageComposeScene) -> Unit = {}) = shot(screen, interact = { scene ->
                scene.settle(millis = 600)
                interact(scene)
            }, content = signInPage)
            signInShot("c1-signin")
            // The link of the email that verifies an address, opened with the app.
            shot("1b-email-link", interact = { it.settle(millis = 1_500) }) {
                val session = remember { server.session(signedIn = false) }
                val owner = remember { object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() } }
                val commands = remember { AppCommands().apply { openLink("https://example.test/api/auth/verify-email?token=t") } }
                CompositionLocalProvider(LocalViewModelStoreOwner provides owner) { Nadi2App(session, browserSignInAvailable = false, commands = commands) }
            }
            fun newWaysShot(screen: String, interact: (ImageComposeScene) -> Unit = {}) = shot(screen, setup = { server.account = FakeAccount(newWaysIn = true) }, interact = { scene ->
                scene.settle(millis = 600)
                interact(scene)
            }, content = signInPage)
            newWaysShot("1a-sign-in-passkey")
            newWaysShot("1b-sign-in-code") { scene ->
                scene.typeInto("Email", "aina@example.com")
                scene.press("Continue")
                scene.settle(millis = 600)
                scene.typeInto("Code", "418")
            }
            newWaysShot("1b-sign-in-code-wrong") { scene ->
                scene.typeInto("Email", "aina@example.com")
                scene.press("Continue")
                scene.settle(millis = 600)
                scene.typeInto("Code", "000000")
                scene.settle(millis = 600)
            }
            signInShot("1b-email-typo") { scene ->
                scene.press("Sign up")
                scene.typeInto("Email", "aina@gmial.com")
                scene.typeInto("Name", "Aina")
            }
            shot("1a-last-used", interact = { it.settle(millis = 600) }) {
                val session = remember { server.session(signedIn = false) }
                val owner = remember { object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() } }
                val kept = remember { InMemoryLocalPreferences().apply { setString("signin.last", "GOOGLE") } }
                CompositionLocalProvider(LocalViewModelStoreOwner provides owner) { SignInScreen(session, Nadi2Config(), EveryWayIn, browserSignInAvailable = false, canChangeServer = false, preferences = kept) }
            }
            signInShot("c1-signin-error") { scene ->
                scene.typeInto("Email", "aina@example.com")
                scene.typeInto("Password", "wrong")
                scene.press("Sign in")
            }
            signInShot("c2-create-account") { it.press("Sign up") }
            shot("affiliate-create-account", setup = { server.account = FakeAccount(referralCodeDays = 7) }, interact = { scene ->
                scene.settle(millis = 600)
                scene.press("Sign up")
                scene.settle(millis = 600)
                scene.typeInto("Referral code (optional)", "sample24")
                scene.settle(millis = 400)
            }, content = signInPage)
            signInShot("c3-forgot") { it.press("Forgot password?") }
            signInShot("c3-forgot-sent") { scene ->
                scene.press("Forgot password?")
                scene.typeInto("Email", "aina@example.com")
                scene.press("Send reset link")
            }
            fun homeNotice(screen: String, account: () -> FakeAccount, interact: (ImageComposeScene) -> Unit = {}) =
                shot(screen, ready = loaded, setup = { server.account = account() }, interact = interact) { Home(HomeStart(chatWithBot = if (phone) null else FakeBots.TRAVEL)) }
            homeNotice("c4-verify-banner", { FakeAccount(verified = false) })
            homeNotice("c4-verify-banner-sent", { FakeAccount(verified = false) }) { it.press("Resend email") }
            homeNotice("c8-timezone", { FakeAccount(timeZone = if (TimeZone.currentSystemDefault().id == "Asia/Tokyo") "Europe/London" else "Asia/Tokyo") })
            fun startShot(screen: String, state: OnboardingUiState) = shot(screen) { OnboardingContent(state, remember { OnboardingActions() }, soldInStore = phone) }
            val offers = listOf(PlanOffer(PlanChoice.FREE), PlanOffer(PlanChoice.MONTHLY, "$5"), PlanOffer(PlanChoice.YEARLY, "$50", monthsFree = 2))
            val steps = listOf(OnboardingStep.AI, OnboardingStep.MODEL, OnboardingStep.CREDIT, OnboardingStep.READY)
            val creditModels = listOf("anthropic" to "Claude Sonnet 5.5", "anthropic" to "Claude Opus 5.5", "openai" to "GPT-6 Luna", "google" to "Gemini 3 Pro", "deepseek" to "DeepSeek V4", "xai" to "Grok 5")
                .map { (provider, name) -> ModelChoice(provider, name, name, recommended = false, credit = true, creditOfferingId = name) }
            val begins = PlanStatus(false, "none", canManage = true, processingFeeBps = 500, freeDays = 7)
            startShot("1c-plan-credit", OnboardingUiState(OnboardingStep.PLAN, plan = begins, offers = offers.drop(1), choice = PlanChoice.MONTHLY, sellsCreditToo = !phone, addsCredit = true))
            startShot("1d-plan-invited", OnboardingUiState(OnboardingStep.PLAN, plan = begins.copy(freeDays = 0), offers = offers.drop(1), choice = PlanChoice.MONTHLY, invitations = listOf(OrganizationInvitation("i1", "Rahman Studio"))))
            startShot("1d-plan-ended", OnboardingUiState(OnboardingStep.PLAN, plan = PlanStatus(false, "unpaid", canManage = true, hasCustomer = true)))
            startShot("1d-plan-canceled", OnboardingUiState(OnboardingStep.PLAN, plan = PlanStatus(false, "canceled", canManage = true, hasCustomer = true), offers = offers.drop(1), choice = PlanChoice.MONTHLY))
            startShot("1e-owner-only", OnboardingUiState(OnboardingStep.PLAN, plan = PlanStatus(false, "none", canManage = false)))
            startShot("1f-main-model", OnboardingUiState(OnboardingStep.MODEL, parts = steps, models = creditModels, starter = creditModels[0], model = creditModels[0]))
            startShot("1g-add-credit", OnboardingUiState(OnboardingStep.CREDIT, parts = steps, credit = CreditOffer(1.0, 500, listOf(StoreCredit(10, "$12.99"), StoreCredit(20, "$24.99"), StoreCredit(50, "$59.99")))))
            startShot("1h-ready", OnboardingUiState(OnboardingStep.READY, parts = steps, welcomeCreditCents = 100))
            shot("1i-get-started", ready = loaded, setup = { server.account = FakeAccount(firstSteps = true) }) { Home(HomeStart(chatWithBot = if (phone) null else FakeBots.TRAVEL)) }
            startShot("c6-setup-ai", OnboardingUiState(OnboardingStep.AI, creditOffered = true))
            startShot("c6-first-bot-failed", OnboardingUiState(OnboardingStep.FIRST_BOT, error = Nadi2Error.Http(503, "Not now")))
            // A phone sells no Free.
            val sold = if (phone) listOf(PlanOffer(PlanChoice.MONTHLY, "RM 24.90"), PlanOffer(PlanChoice.YEARLY, "RM 249.90", monthsFree = 2)) else offers
            if (!phone) startShot("c7-plan-free", OnboardingUiState(OnboardingStep.PLAN, offers = sold, choice = PlanChoice.FREE))
            startShot("c7-plan-monthly", OnboardingUiState(OnboardingStep.PLAN, offers = sold, choice = PlanChoice.MONTHLY))
            startShot("c7-plan-yearly", OnboardingUiState(OnboardingStep.PLAN, offers = sold, choice = PlanChoice.YEARLY))
            if (!phone) startShot("c7-plan-paying", OnboardingUiState(OnboardingStep.PLAN, offers = offers, choice = PlanChoice.MONTHLY, paying = true))
            shot("c6-first-bot", ready = { loaded() && server.threadsServed.get() > 0 }, setup = { server.thread = FIRST_QUESTION.json() }) { Home(HomeStart(chatWithBot = FakeBots.NADI)) }
            shot("chatlist", ready = loaded) { Home() }
            // Writer has a photo; Travel planner rests, with a reply not read yet.
            val botsAtWork = {
                server.working = setOf(FakeBots.NADI, FakeBots.WRITER, FakeBots.RESEARCHER)
                server.bots.computeIfPresent(FakeBots.WRITER) { _, bot -> bot.copy(color = madeUpPhoto) }
                server.chats[FakeBots.TRAVEL] = FakeChat(unread = true)
            }
            shot("working", ready = loaded, setup = botsAtWork) {
                Home(HomeStart(chatWithBot = if (phone) null else FakeBots.RESEARCHER))
            }
            add(
                Shot(
                    screen = "working-reduced", device = device, dark = dark, ready = loaded, interact = {}, reduceMotion = true,
                    setup = botsAtWork,
                    content = { Home(HomeStart(chatWithBot = if (phone) null else FakeBots.RESEARCHER)) },
                ),
            )
            if (!phone) {
                shot("hover", ready = loaded, interact = { scene ->
                    // Over the end of Writer's row, so its bot looks to the right.
                    val row = scene.nodes().first { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "Writer" } }.boundsInRoot
                    scene.sendPointerEvent(PointerEventType.Move, Offset(row.left + 150 * DENSITY, row.center.y))
                    scene.settle(millis = 500)
                }) { Home(HomeStart(chatWithBot = FakeBots.NADI)) }
            }
            val inSettings = { server.spacesServed.get() > 0 }
            shot("settings-billing", ready = inSettings, setup = { server.providers = FakeProviders() }, interact = { it.press("Billing") }) { Home(Destination.SETTINGS) }
            shot("settings-plans", ready = inSettings, setup = { server.providers = FakeProviders() }, interact = { scene ->
                scene.press("Billing")
                scene.settle(millis = 800)
                scene.press("Upgrade")
            }) { Home(Destination.SETTINGS) }
            // An iPhone, whose store sells credit whatever the plan.
            if (phone) for (state in listOf("paid", "free", "ended")) shot("billing-add-credit-$state", ready = inSettings, setup = { server.account = FakeAccount(planWithCredit = FakeCredit.planIn(state)) }, interact = { scene ->
                scene.press("Billing")
                scene.settle(millis = 500)
                scene.reveal("Add credit")
            }) { Home(Destination.SETTINGS, sale = PlanSale.Store(MadeUpStore)) }
            // Round 2, group 1: the shots are named as their mockups.
            val withCredit = { more: String -> { server.account = FakeAccount(planWithCredit = FakeCredit.plan(more)) } }
            shot("2e-credit-usage", ready = inSettings, setup = withCredit(""), interact = { scene ->
                scene.settle(millis = 500)
                scene.press("Credit usage")
            }) { Home(Destination.USAGE) }
            shot("2e-credit-usage-calls", ready = inSettings, setup = withCredit(""), interact = { scene ->
                scene.settle(millis = 500)
                scene.press("Credit usage")
                scene.settle(millis = 500)
                scene.press("Models, Claude Sonnet 5.5, 14 calls")
            }) { Home(Destination.USAGE) }
            shot("account-photo", ready = inSettings, setup = { server.account = FakeAccount(image = madeUpPhoto) }) { Home(Destination.SETTINGS) }
            val inTokyo = { server.account = FakeAccount(timeZone = "Asia/Tokyo") }
            shot("3a-preferences", ready = inSettings, setup = inTokyo, interact = { scene ->
                scene.press("Keep")
                if (phone) scene.press("General")
            }) { Home(Destination.SETTINGS) }
            shot("3a-preferences-chat", ready = inSettings, setup = { server.account = FakeAccount() }, interact = { scene ->
                if (phone) scene.press("General")
            }) { Home(Destination.SETTINGS) }
            shot("3a-preferences-end", ready = inSettings, setup = { server.account = FakeAccount(unifiedInbox = true) }, interact = { scene ->
                if (phone) scene.press("General")
                scene.reveal("Notifications")
            }) { Home(Destination.SETTINGS) }
            shot("settings-licences", ready = inSettings, setup = { server.account = FakeAccount() }, interact = { scene ->
                if (phone) scene.press("General")
                scene.reveal("Licences")
                scene.press("Licences")
            }) { Home(Destination.SETTINGS) }
            shot("3d-access-and-data", ready = inSettings, setup = { server.account = FakeAccount() }, interact = { scene ->
                if (phone) scene.press("Aina Rahman")
                scene.settle(millis = 500)
                scene.reveal("Delete account")
            }) { Home(Destination.SETTINGS) }
            fun accountShot(screen: String, account: () -> FakeAccount = { FakeAccount() }, interact: (ImageComposeScene) -> Unit) = shot(screen, ready = inSettings, setup = { server.account = account() }, interact = { scene ->
                if (phone) scene.press("Aina Rahman")
                scene.settle(millis = 500)
                interact(scene)
            }) { Home(Destination.SETTINGS) }
            accountShot("3b-security") { if (!phone) it.reveal("MacBook Air") }
            accountShot("3c-delete-sign-in-again", { FakeAccount(sso = "Acme") }) { scene ->
                scene.reveal("Delete account")
                scene.press(if (phone) "Delete account" else "Delete")
            }
            accountShot("3e-confirm-you") { scene ->
                scene.reveal("Create key")
                scene.press("Create key")
                scene.typeInto("Key name", "Home server")
                scene.press("Create")
            }
            accountShot("3e-create-key") { scene ->
                scene.reveal("Create key")
                scene.press("Create key")
                scene.typeInto("Key name", "Home server")
            }
            accountShot("3e-key-created", { FakeAccount(known = true) }) { scene ->
                scene.reveal("Create key")
                scene.press("Create key")
                scene.typeInto("Key name", "Home server")
                scene.press("Create")
            }
            accountShot("3e-delete-key") { scene ->
                scene.reveal("Create key")
                scene.press("Delete Home server")
            }
            shot("1j-passkey-offer", ready = loaded, setup = { server.account = FakeAccount(offersPasskey = true) }, interact = { it.settle(millis = 500) }) { Home(HomeStart(chatWithBot = if (phone) null else FakeBots.TRAVEL)) }
            shot("3a-unified-inbox", ready = loaded, setup = { server.account = FakeAccount(unifiedInbox = true) }) { Home() }
            if (!phone) shot("3a-compact", ready = loaded, setup = botsAtWork) { Home(density = ListDensity.COMPACT) }
            val used = { interact: (ImageComposeScene) -> Unit -> { scene: ImageComposeScene ->
                scene.settle(millis = 800)
                interact(scene)
            } }
            shot("2f-usage-chart", ready = inSettings, setup = withCredit(""), interact = used { it.pressNamed("tokens") }) { Home(Destination.USAGE) }
            shot("2f-usage-runs", ready = inSettings, setup = withCredit(""), interact = used { it.press("Runs") }) { Home(Destination.USAGE) }
            shot("2f-usage-cost", ready = inSettings, setup = withCredit(""), interact = used { it.press("Cost") }) { Home(Destination.USAGE) }
            shot("2g-account-limits", ready = inSettings, setup = withCredit(""), interact = { if (!phone) it.press("Aina Rahman") }) { Home(if (phone) Destination.SETTINGS else Destination.CHATS) }
            shot("2g-invite", ready = inSettings, setup = withCredit(""), interact = { scene ->
                if (!phone) scene.press("Aina Rahman") else scene.reveal("Sign out")
                scene.press("Invite friends")
            }) { Home(if (phone) Destination.SETTINGS else Destination.CHATS) }
            // Redeeming a code is for computers: a phone's Billing goes without the row.
            if (phone) shot("2h-billing-no-redeem", ready = inSettings, setup = withCredit(""), interact = { scene ->
                scene.press("Billing")
                scene.settle(millis = 800)
                scene.reveal("Show all")
            }) { Home(Destination.SETTINGS) }
            if (!phone) {
                fun redeemShot(screen: String, verified: Boolean = true, interact: (ImageComposeScene) -> Unit) = shot(screen, ready = inSettings, setup = {
                    withCredit("")()
                    server.account.verified = verified
                }, interact = { scene ->
                    scene.press("Billing")
                    scene.settle(millis = 800)
                    scene.reveal("Redeem a code")
                    scene.press("Redeem a code")
                    scene.settle(millis = 400)
                    scene.typeInto("Code", "WELCOME-2026")
                    interact(scene)
                }) { Home(Destination.SETTINGS) }
                redeemShot("2h-redeem") {}
                redeemShot("2h-redeem-done") { it.press("Redeem") }
                redeemShot("2h-redeem-verify", verified = false) { scene ->
                    scene.press("Redeem")
                    scene.settle(millis = 500)
                    scene.typeInto("Code", "418")
                }
                shot("2h-billing-redeem-row", ready = inSettings, setup = withCredit(""), interact = { scene ->
                    scene.press("Billing")
                    scene.settle(millis = 800)
                    scene.reveal("Redeem a code")
                }) { Home(Destination.SETTINGS) }
            }
            if (!phone) shot("2h-cannot-switch", ready = inSettings, setup = withCredit(""","cancelAtPeriodEnd":true"""), interact = { scene ->
                scene.press("Billing")
                scene.settle(millis = 800)
                scene.press("Switch to yearly")
            }) { Home(Destination.SETTINGS) }
            shot("2h-ended", ready = inSettings, setup = withCredit(""","access":false,"state":"canceled","endedAt":"2026-12-16T04:00:00Z","currentPeriodEndsAt":null,"monthlyCredit":null"""), interact = { it.press("Billing") }) { Home(Destination.SETTINGS) }
            if (phone) shot("3a-timezone", ready = inSettings, setup = inTokyo, interact = { scene ->
                scene.press("Keep")
                scene.press("General")
                scene.press("Timezone")
            }) { Home(Destination.SETTINGS) }
            val billing = { scene: ImageComposeScene -> scene.press("Billing") }
            val inTrial = ""","state":"trialing","trialEndsAt":"${Clock.System.now() + 5.days}","canEndTrial":true,"trialHasBonusDays":true"""
            shot("2a-free-months", ready = inSettings, setup = withCredit(""","interval":"year","freeMonthsBanked":2"""), interact = billing) { Home(Destination.SETTINGS) }
            if (!phone) shot("2b-start-now", ready = inSettings, setup = withCredit(inTrial), interact = { scene ->
                scene.press("Billing")
                scene.settle(millis = 800)
                scene.press("Start subscription now")
            }) { Home(Destination.SETTINGS) }
            shot("2c-unpaid-web-plan", ready = inSettings, setup = withCredit(""","subscriptionStore":"app_store","stuckWebSubscription":{"cancelAtPeriodEnd":false}"""), interact = billing) { Home(Destination.SETTINGS) }
            shot("2a-trial", ready = inSettings, setup = withCredit(""","state":"trialing","trialEndsAt":"${Clock.System.now() + 5.days}","canEndTrial":true,"freeMonthsBanked":2"""), interact = billing) { Home(Destination.SETTINGS) }
            val toCredit = { scene: ImageComposeScene ->
                scene.press("Billing")
                scene.settle(millis = 800)
                scene.reveal("Credit")
            }
            val seller = if (phone) PlanSale.Store(MadeUpStore) else PlanSale.Browser
            shot("2d-credit-cards", ready = inSettings, setup = withCredit(FakeCredit.CARDS), interact = toCredit) { Home(Destination.SETTINGS, sale = seller) }
            // The credit is low, and the computers' allowance is used up.
            shot("2d-credit-cards-low", ready = inSettings, setup = {
                server.account = FakeAccount(planWithCredit = FakeCredit.plan(FakeCredit.CARDS + ""","monthlyCredit":{"usd":0.0,"expiresAt":"2027-01-16T04:00:00Z"},"bonusCredit":null,"purchasedCreditUsd":0.12,"allowances":{"computer":{"leftUsd":0,"limitUsd":2},"endsAt":"2027-01-16T04:00:00Z","oneTime":false}"""), balance = 0.12)
            }, interact = toCredit) { Home(Destination.SETTINGS, sale = seller) }
            // The banner over the chats, which stays away while computer allowance is left.
            for ((name, left) in listOf("2d-low-credit-banner" to 0.0, "2d-low-credit-banner-allowance-left" to 1.1)) {
                shot(name, ready = loaded, setup = {
                    server.account = FakeAccount(planWithCredit = FakeCredit.plan(""","allowances":{"computer":{"leftUsd":$left,"limitUsd":2},"endsAt":"2027-01-16T04:00:00Z","oneTime":false}"""), balance = 0.12)
                }) { Home() }
            }
            shot("2d-credit-cards-free", ready = inSettings, setup = withCredit(""","state":"none","freePlan":true,"interval":null,"monthlyCredit":null,"allowances":{"computer":{"leftUsd":0.4,"limitUsd":1},"endsAt":"2027-01-16T04:00:00Z","oneTime":true}"""), interact = toCredit) { Home(Destination.SETTINGS, sale = seller) }
            // Over the chats: a real dialog covers the Settings sheet, which here would cover it.
            if (phone) shot("2c-two-plans", ready = loaded) {
                Home()
                DialogScrim(onDismiss = {}) { TwoPlansContent({}, {}) }
            }
            val withRoles = { server.providers = FakeProviders(roles = true) }
            shot("4a-media-none", ready = inSettings, setup = withRoles, interact = { scene ->
                scene.press("Models")
                scene.settle(millis = 800)
                scene.reveal(if (phone) "Image model" else "Default models")
                if (phone) scene.press("None") else scene.pressNamed("Image model")
            }) { Home(Destination.SETTINGS) }
            shot("4b-thinking-default", ready = inSettings, setup = withRoles, interact = { scene ->
                scene.press("Models")
                scene.settle(millis = 800)
                scene.reveal("Default models")
                scene.pressNamed("Claude Sonnet 5.5 options")
                scene.press("Thinking")
            }) { Home(Destination.SETTINGS) }
            shot("4c-own-model-notice", ready = inSettings, setup = withRoles, interact = { scene ->
                scene.press("Models")
                scene.settle(millis = 800)
                scene.reveal("Default models")
                scene.pressNamed("Claude Sonnet 5.5 options")
                scene.press("Remove")
                scene.settle(millis = 800)
            }) { Home(Destination.SETTINGS) }
            shot("4d-fallbacks-of-ten", ready = inSettings, setup = withRoles, interact = { scene ->
                scene.press("Models")
                scene.settle(millis = 800)
                scene.reveal("Default models")
                scene.press("2 fallbacks")
            }) { Home(Destination.SETTINGS) }
            if (!phone) shot("settings-models", ready = inSettings, setup = { server.providers = FakeProviders() }, interact = { scene ->
                scene.press("Models")
                scene.settle(millis = 800)
                scene.pressNamed("Bots with their own model")
            }) { Home(Destination.SETTINGS) }
            // The Mac's command menu and shortcut list, opened as their keys do.
            fun commandShot(screen: String, vararg commands: AppCommand, then: (ImageComposeScene) -> Unit = {}) = shot(screen, ready = loaded, interact = { scene ->
                scene.settle(millis = 800)
                for (command in commands) {
                    linkCommands.send(command)
                    scene.settle(millis = 500)
                }
                then(scene)
            }) { Home(HomeStart(chatWithBot = FakeBots.TRAVEL), linkCommands) }
            if (!phone) {
                commandShot("9-command-menu", AppCommand.CommandMenu)
                commandShot("9-command-menu-search", AppCommand.CommandMenu) { it.typeOn("se"); it.settle(millis = 300) }
                commandShot("9-shortcuts", AppCommand.Shortcuts)
                commandShot("9-new-menu", AppCommand.New)
                commandShot("9-next-bot-back", AppCommand.NextBot, AppCommand.Settings, AppCommand.Back)
                commandShot("9-typed-outside", AppCommand.FocusMessage("H"))
                shot("9-window-narrow", ready = loaded, interact = { it.settle(millis = 800) }) {
                    Box(Modifier.size(390.dp, 700.dp)) { Home(HomeStart(chatWithBot = FakeBots.TRAVEL), linkCommands) }
                }
                shot("9-window-zoomed", ready = loaded, interact = { scene ->
                    scene.settle(millis = 800)
                    linkCommands.send(AppCommand.CommandMenu)
                    scene.settle(millis = 500)
                }) {
                    val density = LocalDensity.current
                    CompositionLocalProvider(LocalDensity provides Density(density.density * 1.2f, density.fontScale)) { Home(HomeStart(chatWithBot = FakeBots.TRAVEL), linkCommands) }
                }
            }
            // What a link from outside the app opens, each sent as the system hands it over.
            fun linkShot(screen: String, link: String, start: HomeStart = HomeStart()) = shot(screen, ready = loaded, interact = { scene ->
                scene.settle(millis = 800)
                linkCommands.openLink(link)
                scene.settle(millis = 1_500)
            }) { Home(start, linkCommands) }
            linkShot("9-link-chat", "nadi2://app/${FakeBots.WRITER}")
            linkShot("9-link-page", "nadi2://page?pageId=page-penang")
            linkShot("9-link-bot-page", "nadi2://app/${FakeBots.WRITER}?page=page-penang", HomeStart(chatWithBot = FakeBots.TRAVEL))
            linkShot("9-link-models", "nadi2:///models", HomeStart(chatWithBot = FakeBots.TRAVEL))
            linkShot("9-link-language", "nadi2://language")
            linkShot("9-link-routines", "nadi2://routines?botId=${FakeBots.WRITER}")
            linkShot("9-link-connect", "nadi2://connect")
            linkShot("9-link-unknown-bot", "nadi2://app/someone-elses", HomeStart(chatWithBot = FakeBots.TRAVEL))
            chatFilesShots(server, phone, dark, home = { start, destination -> Home(destination, start = start) }) { one ->
                shot(one.name, ready = loaded, setup = one.setup, interact = one.interact, edgeToEdge = phone) { if (one.malay) InMalay(one.content) else one.content() }
            }
            groupShots(server, phone, home = { start -> Home(start = start) }) { one ->
                shot(one.name, ready = loaded, setup = one.setup, interact = one.interact, edgeToEdge = phone) { if (one.malay) InMalay(one.content) else one.content() }
            }
            pictureShots(server, phone, home = { start, destination -> Home(destination, start = start) }) { one ->
                shot(one.name, ready = loaded, setup = one.setup, interact = one.interact, edgeToEdge = phone, content = one.content)
            }
            offlineShots(server, phone, dark, home = { start, destination, disk -> Home(destination, start = start, offlineDisk = disk) }) { one ->
                shot(one.name, ready = { server.spacesServed.get() > 0 }, interact = one.interact, edgeToEdge = phone) { if (one.malay) InMalay(one.content) else one.content() }
            }
            botComputerShots(server, phone, dark, home = { start, destination ->
                if (phone) Home(destination, start = start) else WithComputer(remember { readyComputer() }) { Home(destination, start = start) }
            }) { one ->
                shot(one.name, ready = { server.spacesServed.get() > 0 }, setup = one.setup, interact = one.interact, edgeToEdge = phone) { if (one.malay) InMalay(one.content) else one.content() }
            }
            if (!phone) computerPanelShots(server, dark, home = { start -> WithComputer(remember { readyComputer() }) { Home(start = start) } }) { one ->
                add(Shot(one.name, device, dark, { server.spacesServed.get() > 0 }, one.setup, one.interact, reduceMotion = true, window = one.window) { if (one.malay) InMalay(one.content) else one.content() })
            }
            syncShots(server, phone, dark, home = { start, destination ->
                if (phone) Home(destination, start = start) else WithComputer(remember { readyComputer() }) { Home(destination, start = start) }
            }) { one ->
                add(Shot(one.name, device, dark, { server.spacesServed.get() > 0 }, one.setup, one.interact, edgeToEdge = phone, reduceMotion = one.window != null, window = one.window) { if (one.malay) InMalay(one.content) else one.content() })
            }
            boardsShots(server, phone, dark, home = { destination -> Home(destination) }) { one ->
                add(Shot(one.name, device, dark, { server.spacesServed.get() > 0 }, one.setup, one.interact, edgeToEdge = phone, window = if (phone) null else one.window) { if (one.malay) InMalay(one.content) else one.content() })
            }
            if (!phone) for ((screen, chat) in listOf("full-list" to LIST_CHAT, "full-list-rich" to LIST_RICH_CHAT)) add(
                Shot(screen, device, dark, { loaded() && server.threadsServed.get() > 0 }, { server.fullList(); server.thread = chat.json() }, {}, window = LAPTOP_WINDOW) { Home(HomeStart(chatWithBot = FakeBots.TRAVEL)) },
            )
            add(
                Shot("model-logo", device, dark, { loaded() && server.threadsServed.get() > 0 }, {
                    server.fullList()
                    server.thread = LIST_CHAT.json()
                    server.bots.computeIfPresent(FakeBots.TRAVEL) { _, bot -> bot.copy(modelProvider = "deepseek", modelId = "deepseek-v4") }
                }, {}, edgeToEdge = phone, window = LAPTOP_WINDOW.takeUnless { phone }) { Home(HomeStart(chatWithBot = FakeBots.TRAVEL)) },
            )
            for ((screen, open) in listOf("credit-logo" to false, "credit-picker" to true)) add(
                Shot(screen, device, dark, { loaded() && server.threadsServed.get() > 0 }, {
                    server.fullList()
                    server.thread = LIST_CHAT.json()
                    server.bots.computeIfPresent(FakeBots.TRAVEL) { _, bot -> bot.copy(modelProvider = "anthropic", modelId = "claude-sonnet-5-5") }
                }, { if (open) it.pressNamed("Model: ") }, edgeToEdge = phone, window = LAPTOP_WINDOW.takeUnless { phone }) { Home(HomeStart(chatWithBot = FakeBots.TRAVEL)) },
            )
            add(
                Shot("two-bots", device, dark, { loaded() && server.threadsServed.get() > 0 }, {
                    server.fullList()
                    server.thread = TWO_BOTS_CHAT.json()
                    server.peerHistory = TWO_BOTS_HISTORY
                }, { it.pressNamed("Messaged Researcher") }, edgeToEdge = phone, window = LAPTOP_WINDOW.takeUnless { phone }) { Home(HomeStart(chatWithBot = FakeBots.TRAVEL)) },
            )
            // Longer than a page: as it opens, while the page before loads, and when that one does not.
            for ((screen, trouble) in listOf("two-bots-long" to null, "two-bots-older-loading" to "slow", "two-bots-older-failed" to "fail")) add(
                Shot(screen, device, dark, { loaded() && server.threadsServed.get() > 0 }, {
                    server.fullList()
                    server.thread = TWO_BOTS_CHAT.json()
                    server.peerHistory = FakePeers.long(FakeBots.RESEARCHER, "Researcher")
                    server.peerOlderOnly = true
                    server.peerHistorySlow = trouble == "slow"
                    server.peerHistoryFails = trouble == "fail"
                }, { scene ->
                    scene.pressNamed("Messaged Researcher")
                    if (trouble != null) scene.toTheOldest()
                }, edgeToEdge = phone, window = LAPTOP_WINDOW.takeUnless { phone }) { Home(HomeStart(chatWithBot = FakeBots.TRAVEL)) },
            )
            if (!phone) add(
                Shot("own-bubble-selected", device, dark, { loaded() && server.threadsServed.get() > 0 }, { server.fullList(); server.thread = LIST_CHAT.json() }, { it.selectIn("Yes please, for four.", points = 130f) }, window = LAPTOP_WINDOW) { Home(HomeStart(chatWithBot = FakeBots.TRAVEL)) },
            )
            for ((name, bot) in OWN_BUBBLE_BOTS) add(
                Shot("own-bubble-$name", device, dark, { loaded() && server.threadsServed.get() > 0 }, { server.fullList(); server.thread = ownBubbles(bot).json() }, {}, edgeToEdge = phone, window = LAPTOP_WINDOW.takeUnless { phone }) { Home(HomeStart(chatWithBot = bot)) },
            )
            spaceFrameShots(server, phone, dark, home = { start, destination -> Home(destination, start = start) }) { one ->
                shot(one.name, ready = { server.spacesServed.get() > 0 }, setup = one.setup, interact = one.interact, edgeToEdge = phone) { if (one.malay) InMalay(one.content) else one.content() }
            }
            spaceOrganizationShots(server, phone, dark, home = { start, destination ->
                if (phone) Home(destination, start = start) else WithComputer(remember { readyComputer() }) { Home(destination, start = start) }
            }) { one ->
                shot(one.name, ready = { server.spacesServed.get() > 0 }, setup = one.setup, interact = one.interact, edgeToEdge = phone) { if (one.malay) InMalay(one.content) else one.content() }
            }
            extraMemberShots(server, phone, home = { start, destination ->
                if (phone) Home(destination, start = start) else WithComputer(remember { readyComputer() }) { Home(destination, start = start) }
            }) { one ->
                shot(one.name, ready = { server.spacesServed.get() > 0 }, setup = one.setup, interact = one.interact, edgeToEdge = phone) { if (one.malay) InMalay(one.content) else one.content() }
            }
            meetingShots(server, phone, dark, home = { start, destination, disk -> Home(destination, start = start, offlineDisk = disk) }) { one ->
                shot(one.name, ready = loaded, setup = one.setup, interact = one.interact, edgeToEdge = phone) { if (one.malay) InMalay(one.content) else one.content() }
            }
            pageShots(server, phone, dark, home = { start, destination -> Home(destination, start = start) }) { one ->
                shot(one.name, ready = loaded, setup = one.setup, interact = one.interact, edgeToEdge = phone) { if (one.malay) InMalay(one.content) else one.content() }
            }
            if (phone) phonePagesShots(server, dark, home = { start, destination -> Home(destination, start = start) }) { one, width ->
                add(Shot(one.name, device, dark, { server.spacesServed.get() > 0 }, one.setup, one.interact, edgeToEdge = true, window = width to 852) { if (one.malay) InMalay(one.content) else one.content() })
            }
            if (!phone) pagesPlaceShots(server, dark, home = { start, destination -> Home(destination, start = start) }) { one ->
                shot(one.name, ready = { server.spacesServed.get() > 0 }, setup = one.setup, interact = one.interact) { if (one.malay) InMalay(one.content) else one.content() }
            }
            appCardShots(server, home = { start -> Home(start = start) }) { one ->
                shot(one.name, ready = { loaded() && server.threadsServed.get() > 0 }, setup = one.setup, interact = one.interact, edgeToEdge = phone) { if (one.malay) InMalay(one.content) else one.content() }
            }
            if (!phone) pageRoomShots(server, dark, home = { start -> Home(start = start) }) { one ->
                add(Shot(one.name, device, dark, loaded, one.setup, one.interact, reduceMotion = true, window = one.window, content = one.content))
            }
            if (!phone) computerShots { screen, malay, computer, interact ->
                shot(screen, ready = inSettings, interact = interact) { WithComputer(computer) { if (malay) InMalay { Home(Destination.SETTINGS) } else Home(Destination.SETTINGS) } }
            }
            if (!phone) pointAskShots { screen, malay, computer, pointAsk, interact ->
                shot(screen, ready = inSettings, interact = interact) {
                    CompositionLocalProvider(LocalPointAsk provides pointAsk) { WithComputer(computer) { if (malay) InMalay { Home(Destination.SETTINGS) } else Home(Destination.SETTINGS) } }
                }
            }
            if (!phone) pointSetupShots { screen, malay, computer, pointAsk, interact ->
                add(Shot(screen, device, dark, { loaded() && server.threadsServed.get() > 0 }, { server.fullList(); server.spaces = FakeSpace.OWN; server.thread = LIST_CHAT.json() }, interact, window = LAPTOP_WINDOW) {
                    CompositionLocalProvider(LocalPointAsk provides pointAsk) { WithComputer(computer) { HomeStart(chatWithBot = FakeBots.TRAVEL).let { if (malay) InMalay { Home(it) } else Home(it) } } }
                })
            }
            if (!phone) pointLayerShots { screen, malay, content ->
                add(Shot(screen, device, dark, { true }, {}, {}, window = 1280 to 800, heightOverride = 800) { if (malay) InMalay(content) else content() })
            }
            if (!phone) liveShots { screen, malay, size, content ->
                add(Shot(screen, device, dark, { true }, {}, {}, window = size, heightOverride = size.second) { if (malay) InMalay(content) else content() })
            }
            if (!phone) for (shots in listOf(::pointAnswerShots, ::pointAreaShots)) shots { screen, malay, interact, content ->
                add(Shot(screen, device, dark, { true }, {}, interact, window = 1280 to 800, heightOverride = 800) { if (malay) InMalay(content) else content() })
            }
            for (malay in listOf(false, true)) shot("point-chat${if (malay) "-malay" else ""}", ready = { loaded() && server.threadsServed.get() > 0 }, setup = { server.thread = pointedChat(malay) }, interact = {
                it.settle(millis = 600)
                it.press("Electricity")
            }) {
                val home: @Composable () -> Unit = { Home(HomeStart(chatWithBot = FakeBots.TRAVEL)) }
                if (malay) InMalay(home) else home()
            }
            if (!phone) macAppsShots { screen, malay, computer, interact ->
                shot(screen, ready = inSettings, setup = { server.computers.shown = true }, interact = interact) { WithComputer(computer) { if (malay) InMalay { Home(Destination.SETTINGS) } else Home(Destination.SETTINGS) } }
            }
            if (!phone) appQuestionShots { screen, malay, computer ->
                shot(screen, ready = { loaded() && server.threadsServed.get() > 0 }, setup = { server.thread = ASKING_CHAT.json() }, interact = { it.settle(millis = 1_200) }) {
                    val asked: @Composable () -> Unit = { WithComputer(computer) { Home(HomeStart(chatWithBot = FakeBots.TRAVEL)) } }
                    if (malay) InMalay(asked) else asked()
                }
            }
            if (!phone) botAsksShots { screen, name, malay, interact ->
                shot(screen, ready = { loaded() && server.threadsServed.get() > 0 }, setup = {
                    server.thread = ASKING_CHAT.json()
                    server.bots.computeIfPresent(FakeBots.TRAVEL) { _, bot -> bot.copy(name = name) }
                }, interact = interact) {
                    val asked: @Composable () -> Unit = { WithComputer(remember { askingComputer() }) { Home(HomeStart(chatWithBot = FakeBots.TRAVEL)) } }
                    if (malay) InMalay(asked) else asked()
                }
            }
            affiliateShots(server, phone) { screen, malay, setup, interact ->
                shot(screen, ready = inSettings, setup = setup, interact = interact) { if (malay) InMalay { Home(Destination.SETTINGS) } else Home(Destination.SETTINGS) }
            }
            if (!phone) settingsMenuShots(server, settings = { Home(Destination.SETTINGS) }) { screen, malay, setup, content ->
                shot(screen, ready = inSettings, setup = setup, interact = { it.settle(millis = 1_000) }) { if (malay) InMalay(content) else content() }
            }
            if (phone) phoneLimitRingShots(server) { screen, size, text, setup, interact ->
                add(Shot(screen, device, dark, loaded, setup, interact, edgeToEdge = true, window = size) {
                    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, text)) { Home(HomeStart()) }
                })
            }
            if (!phone) {
                limitRingShots(server) { screen, usagePage, window, setup, interact ->
                    add(Shot(screen, device, dark, loaded, setup, interact, window = window) {
                        val home: @Composable () -> Unit = { Home(if (usagePage) Destination.USAGE else Destination.CHATS, start = if (usagePage) HomeStart() else HomeStart(chatWithBot = FakeBots.TRAVEL)) }
                        if (screen.endsWith("-malay")) InMalay(home) else home()
                    })
                }
                add(Shot("ring-states", device, dark, { true }, {}, {}, heightOverride = 300) { LimitRingStates() })
            }
            if (!phone) updateShots { screen, updates, page, interact, over -> shot(screen, ready = inSettings, interact = interact) { WithUpdates(updates, over) { if (page) Home(Destination.SETTINGS) else Home(HomeStart(chatWithBot = FakeBots.TRAVEL)) } } }
            if (phone) {
                shot("settings-account", ready = inSettings, interact = { it.press("Aina Rahman") }) { Home(Destination.SETTINGS) }
                shot("settings-general", ready = inSettings, interact = { it.press("General") }) { Home(Destination.SETTINGS) }
                shot("settings-model", ready = inSettings, setup = { server.providers = FakeProviders() }, interact = { it.press("Models") }) { Home(Destination.SETTINGS) }
                // A chat part of the way back to the list, under a finger that came in from the left edge.
                shot("back-swipe", ready = { loaded() && server.threadsServed.get() > 0 }, interact = { it.dragFromEdge(170f) }) { Home(HomeStart(chatWithBot = FakeBots.NADI)) }
            }
            if (phone) phoneShots { screen, what, malay, interact, system ->
                shot(screen, ready = { server.spacesServed.get() > 0 && (what == null || server.threadsServed.get() > 0) }, setup = { what?.let(server.phone::ask) }, interact = interact) {
                    val asked: @Composable () -> Unit = { WithPhone(remember { system() }) { if (what == null) Home(Destination.SETTINGS) else Home(HomeStart(chatWithBot = FakeBots.TRAVEL)) } }
                    if (malay) InMalay(asked) else asked()
                }
            }
            // Spaces: more tabs than fit, or a phone's menu of as many, one space with nothing to choose, and what plus makes.
            val home: @Composable () -> Unit = { Home(HomeStart(chatWithBot = if (phone) null else FakeBots.TRAVEL)) }
            shot("spaces-two", ready = loaded, content = home)
            shot("spaces-six", ready = loaded, setup = { server.spaces = FakeSpace.SIX }, content = home)
            shot("spaces-one", ready = loaded, setup = { server.spaces = FakeSpace.ONE }, content = home)
            shot("spaces-new-menu", ready = loaded, interact = { scene -> scene.press("New") }, content = home)
            shot("spaces-new", ready = loaded, interact = { scene ->
                scene.press("New")
                scene.press("New Space")
            }, content = home)
            shot("spaces-work", ready = loaded, interact = { scene ->
                if (phone) scene.openSpaces()
                scene.press("Work, 4 unread")
            }, content = home)
            if (phone) shot("spaces-back", ready = loaded) { Home(HomeStart(chatWithBot = FakeBots.TRAVEL)) }
            shot("sections-menu", ready = loaded, interact = { scene -> scene.openRowMenu("Writer", touch = phone) }, content = home)
            shot("sections-move", ready = loaded, interact = { scene ->
                scene.openRowMenu("Writer", touch = phone)
                scene.press("Move to")
            }, content = home)
            shot("sections-new", ready = loaded, interact = { scene ->
                scene.openRowMenu("Travel planner", touch = phone)
                scene.press("Move to")
                scene.press("New section")
            }, content = home)
            shot("sections-delete", ready = loaded, interact = { scene ->
                scene.openRowMenu("Writer", touch = phone)
                scene.press("Delete")
            }, content = home)
            shot("settings", ready = { server.spacesServed.get() > 0 }) { Home(Destination.SETTINGS) }
            shot("signout", ready = { server.spacesServed.get() > 0 }) {
                Box {
                    Home(Destination.SETTINGS)
                    DialogScrim(onDismiss = {}) { SignOutConfirm() }
                }
            }
            // Researcher put away until tomorrow or later, Travel planner archived.
            val putAway = {
                server.chats[FakeBots.RESEARCHER] = FakeChat(snoozedUntil = SnoozePreset.TOMORROW.wakeTime(Clock.System.now(), TimeZone.currentSystemDefault()))
                server.chats[FakeBots.TRAVEL] = FakeChat(archived = true)
            }
            fun listShot(screen: String, interact: (ImageComposeScene) -> Unit = {}) =
                shot(screen, ready = loaded, setup = putAway, interact = interact) { Home(HomeStart(chatWithBot = if (phone) null else FakeBots.NADI)) }
            // A computer's window too narrow for two panes has the phone's list, with its top bar and row of places.
            if (!phone) add(Shot("chatlist-narrow", device, dark, loaded, {}, {}, window = 560 to 800) { Home() })
            listShot("list-menu") { scene -> scene.openRowMenu("Writer", touch = phone) }
            listShot("list-snooze") { scene ->
                scene.openRowMenu("Writer", touch = phone)
                scene.press("Snooze")
            }
            listShot("list-shelf")
            listShot("list-shelf-open") { scene ->
                scene.press("Snoozed")
                if (!phone) {
                    scene.sendPointerEvent(PointerEventType.Move, scene.row("Researcher").center)
                    scene.settle(millis = 300)
                }
            }
            if (phone) {
                listShot("list-swipe-read") { scene -> scene.drag("Writer", 88f) }
                listShot("list-swipe") { scene -> scene.drag("Writer", -240f, release = true) }
            }
            listShot("list-archive") { scene ->
                scene.openRowMenu("Writer", touch = phone)
                scene.press("Archive")
            }
            // Nadi is in no group, and Writer is in two.
            listShot("list-delete") { scene ->
                scene.openRowMenu("Nadi", touch = phone)
                scene.press("Delete")
            }
            listShot("list-delete-groups") { scene ->
                scene.openRowMenu("Writer", touch = phone)
                scene.press("Delete")
            }
            listShot("list-deleted") { scene ->
                scene.openRowMenu("Nadi", touch = phone)
                scene.press("Delete")
                scene.press("Delete")
            }
            listShot("archived") { scene -> scene.press("Archived") }
            // On a Mac, Restore is in the banner over the open chat.
            val restore = { scene: ImageComposeScene ->
                scene.press("Archived")
                if (!phone) scene.press("Travel planner")
                scene.press("Restore")
            }
            listShot("archived-restored", restore)
            shot("archived-empty", ready = loaded, setup = putAway, interact = { scene ->
                if (phone) {
                    restore(scene)
                    // Past the notice that says it was restored.
                    scene.settle(millis = 5_000)
                } else {
                    // Restoring on a Mac opens the chat, so here the last one was restored on another device.
                    server.chats.remove(FakeBots.TRAVEL)
                    scene.press("Archived")
                    scene.settle(millis = 1_000)
                }
            }) { Home(HomeStart(chatWithBot = if (phone) null else FakeBots.NADI)) }
            if (!phone) listShot("archived-chat") { scene ->
                scene.press("Archived")
                scene.press("Travel planner")
            }
            if (!phone) listShot("archived-delete") { scene ->
                scene.press("Archived")
                scene.press("Travel planner")
                scene.press("Delete")
            }
            if (!phone) shot("sidebar-collapsed", ready = loaded) { Home(listOpen = false, start = HomeStart(chatWithBot = FakeBots.WRITER)) }
            if (!phone) shot("comingsoon", ready = loaded) { Home(Destination.ARTIFACTS) }
            shot("empty", ready = loaded, setup = { server.empty = true }) { Home() }
            shot("offline", ready = { server.eventsAsked.get() > 0 && server.spacesServed.get() > 0 }, setup = { server.offline = true }, interact = { it.settle(millis = 4_500) }) { Home() }
            shot("offline-start", ready = { server.eventsAsked.get() > 0 }, setup = { server.offline = true; server.down = true }, interact = { it.settle(millis = 1_500) }) { Home() }
            shot("offline-malay", ready = { server.eventsAsked.get() > 0 && server.spacesServed.get() > 0 }, setup = { server.offline = true }, interact = { it.settle(millis = 4_500) }) { InMalay { Home() } }
            if (!phone) {
                shot("offline-chat", ready = { server.eventsAsked.get() > 0 && server.spacesServed.get() > 0 }, setup = { server.offline = true }, interact = { it.settle(millis = 4_500) }) { Home(HomeStart(chatWithBot = FakeBots.WRITER)) }
                shot("offline-list-collapsed", ready = { server.eventsAsked.get() > 0 && server.spacesServed.get() > 0 }, setup = { server.offline = true }, interact = { it.settle(millis = 4_500) }) { Home(listOpen = false, start = HomeStart(chatWithBot = FakeBots.WRITER)) }
            }

            shot("chat", ready = if (phone) ({ true }) else loaded) {
                ChatScreen(phone, alignBottom = false) { ChatHistory() }
            }
            // The chat runs on behind the message box: at its end, further up, under a tall box and over the keyboard.
            fun behindShot(screen: String, setup: () -> Unit = {}, interact: (ImageComposeScene) -> Unit = {}) =
                shot(screen, ready = { loaded() && server.threadsServed.get() > 0 }, setup = { server.thread = LONG_CHAT; setup() }, interact = interact, edgeToEdge = true) { Home(HomeStart(chatWithBot = FakeBots.TRAVEL)) }
            behindShot("chat-behind-end")
            behindShot("chat-behind-middle") { it.scrollBack(260f) }
            behindShot("chat-behind-tall") { it.typeInto("", TALL_DRAFT) }
            behindShot("chat-behind-tall-middle") { it.scrollBack(260f); it.typeInto("", TALL_DRAFT) }
            if (phone) behindShot("chat-behind-keyboard") { it.scrollBack(120f); keyboardOpen = true; it.settle(millis = 300) }
            // The newest message is in the same place with the bot at work and without.
            for ((screen, thread) in listOf("chat-idle" to LONG_CHAT, "chat-working" to LONG_CHAT_WORKING)) {
                shot(screen, ready = { loaded() && server.threadsServed.get() > 0 }, setup = { server.thread = thread }, interact = { it.settle(millis = 600) }) { Home(HomeStart(chatWithBot = FakeBots.TRAVEL)) }
            }
            shot("chat-behind-paused", ready = { loaded() && server.threadsServed.get() > 0 }, setup = { server.thread = MESSAGE_SCREENS.getValue("2i-bots-paused").json() }, edgeToEdge = true) { Home(HomeStart(chatWithBot = FakeBots.TRAVEL)) }

            shot("chatting", ready = if (phone) ({ true }) else loaded) {
                ChatScreen(phone, alignBottom = true, bot = Bot.TRAVEL, streaming = true) { ChattingHistory() }
            }
            shot("composer", ready = if (phone) ({ true }) else loaded) {
                ChatScreen(phone, alignBottom = true, bot = Bot.WRITER, composerText = "Use these for the trip summary", attachments = true) { GroupHistory() }
            }
            for ((screen, cards) in CARD_SCREENS) {
                val bot = if (cards.bot == FakeBots.NADI) Bot.NADI else Bot.TRAVEL
                shot(screen, ready = { loaded() && server.threadsServed.get() > 0 }, setup = { server.thread = cards.json() }) {
                    Home(HomeStart(chatWithBot = bot.id))
                }
            }
            for ((screen, cards) in SECRET_SCREENS) {
                val bot = if (cards.bot == FakeBots.NADI) Bot.NADI else Bot.TRAVEL
                shot(screen, ready = { loaded() && server.threadsServed.get() > 0 }, setup = { server.thread = cards.json() }, interact = { scene ->
                    when (screen) {
                        "login-form" -> {
                            scene.press("Continue")
                            scene.typeInto("Username", "aina@example.com")
                            scene.typeInto("Password", "x".repeat(12))
                        }
                        "payment-card-form", "contact-form" -> scene.press("Continue")
                        "apikey" -> scene.typeInto("API key", "x".repeat(if (phone) 24 else 32))
                        "code" -> scene.typeInto("Code", "x".repeat(6))
                        "command-lines" -> scene.typeInto("Value", "-----BEGIN KEY-----\nmade up\n-----END KEY-----\n")
                    }
                }) { Home(HomeStart(chatWithBot = bot.id)) }
            }
            // The transcript as the current app shows it: a routine's prompt hidden, reactions as chips,
            // answered permissions as quiet lines (one opened), and one still waiting with its card.
            val opsChat = { HomeStart(chatWithBot = FakeBots.TRAVEL) }
            for ((screen, open) in listOf("parity-routine" to null, "parity-approvals" to null, "parity-approval-open" to "Run on your computer", "parity-copy-open" to COPY_TITLE)) {
                shot(screen, ready = { loaded() && server.threadsServed.get() > 0 }, setup = { server.thread = Showcase.opsThread(routineOnly = screen == "parity-routine") }, interact = { scene ->
                    if (open != null) scene.press(open)
                }) { Home(opsChat()) }
            }
            for (one in callCardShots { scene, label -> scene.press(label) }) {
                shot(one.name, ready = { loaded() && server.threadsServed.get() > 0 }, setup = { server.thread = one.thread }, interact = one.interact) { if (one.malay) InMalay { Home(opsChat()) } else Home(opsChat()) }
            }
            // An approval that waits although the person has the rule for it.
            shot("6i-approval-rule", ready = { loaded() && server.threadsServed.get() > 0 }, setup = {
                server.thread = Showcase.opsThread(routineOnly = false).replace("\"status\":\"pending\"", "\"status\":\"pending\",\"existingRule\":\"ask_mode\"")
            }) { Home(opsChat()) }
            // Chat, round 2: the New line, tables, diagrams, the composer's menus and the cards.
            fun chatShot(screen: String, cards: CardScreen, setup: () -> Unit = {}, interact: (ImageComposeScene) -> Unit = {}) =
                shot(screen, ready = { loaded() && server.threadsServed.get() > 0 }, setup = { server.thread = cards.json(); setup() }, interact = interact) { Home(HomeStart(chatWithBot = cards.bot)) }
            for ((screen, cards) in QUESTION_SCREENS) chatShot(screen, cards) { scene ->
                if (screen.startsWith("1b") || screen.startsWith("1c")) listOf("A walk in the old town", "Lunch at the hawker centre").forEach(scene::press)
                if (screen.startsWith("1c") || screen.startsWith("1f") || screen.startsWith("1g")) scene.press("Something else")
                if (screen.startsWith("1c")) scene.typeInto("Your answer", "Kite flying by the beach")
                if (screen.startsWith("1g")) scene.typeInto("Something else", "The 3:00 PM one")
            }
            if (phone) behindShot("question-keyboard", setup = { server.thread = QUESTION_SCREENS.getValue("1c-several-something-else").json() }) { it.press("Something else"); keyboardOpen = true; it.settle(millis = 600) }
            val wideTable = MESSAGE_SCREENS.getValue("table-wide")
            chatShot("chat-table-expanded", wideTable) { it.press("Expand table") }
            for ((screen, cards) in DRAWING_SCREENS) chatShot(screen, cards, interact = { it.settle(millis = 4_000) })
            chatShot("chat-large-paste", wideTable) { it.typeInto("", PASTED) }
            val aside = {
                server.sideChats = """[{"id":"side-1","messageId":"c2","question":"Is breakfast worth it at Areca?"}]"""
                server.sideThread = SIDE_CHAT.json()
            }
            chatShot("side-chat-line", MESSAGE_SCREENS.getValue("table-narrow"), setup = aside)
            chatShot("side-chat", MESSAGE_SCREENS.getValue("table-narrow"), setup = aside) {
                it.press("Side chat")
                it.settle(millis = 1_500)
            }
            // The page itself is the platform's own view, so only its bar shows here.
            chatShot("7g-page", MESSAGE_SCREENS.getValue("page-card")) {
                it.press("Penang weekend")
                it.settle(millis = 1_000)
            }
            if (phone) chatShot("7g-page-menu", MESSAGE_SCREENS.getValue("page-card")) {
                it.press("Penang weekend")
                it.settle(millis = 1_000)
                it.pressNamed("More")
            }
            fun dictateShot(screen: String, allowed: Boolean = true, system: SystemSpeech? = null, transcribes: Boolean = true, interact: (ImageComposeScene) -> Unit = {}) =
                shot(screen, ready = { loaded() && server.threadsServed.get() > 0 }, setup = {
                    server.thread = wideTable.json()
                    server.voice.transcribes = transcribes
                }, interact = { scene ->
                    scene.typeInto("", "Tell Aina that")
                    scene.pressNamed("Dictate")
                    scene.settle(millis = 900)
                    interact(scene)
                }) { CompositionLocalProvider(LocalVoiceRecorder provides remember { FakeRecorder(allowed) }, LocalSystemSpeech provides system) { Home(HomeStart(chatWithBot = wideTable.bot)) } }
            dictateShot("6g-dictate")
            dictateShot("6g-dictate-writing") { it.pressNamed("Stop dictating") }
            dictateShot("6g-dictate-refused", allowed = false)
            if (!phone) dictateShot("6g-dictate-speech-refused", system = RefusedSpeech, transcribes = false)
            chatShot("6f-sharing-ask", wideTable, setup = { server.voice.asks = true }) { scene ->
                scene.typeInto("", "Is there an earlier ferry?")
                scene.pressNamed("Send")
                scene.settle(millis = 900)
                server.voice.reset()
            }
            chatShot("composer-slash", wideTable) { it.typeInto("", "/") }
            chatShot("composer-skill", wideTable) {
                it.typeInto("", "/trip")
                it.press("trip-planner")
                it.typeInto("", "Three days in Ipoh")
            }
            chatShot("composer-mention", wideTable) { it.typeInto("", "Find the hotel notes in @") }
            chatShot("tag-bot-menu", TAGGED_BOT) { it.typeInto("", "@") }
            chatShot("tag-bot-typed", TAGGED_BOT) { it.typeInto("", "Ask @wri") }
            chatShot("tag-bot-picked", TAGGED_BOT) {
                it.typeInto("", "Ask @wri")
                it.press("Writer")
                it.typeOn("to turn this into an invitation")
            }
            chatShot("tag-bot-sent", TAGGED_BOT)
            chatShot("chat-new-line", NEW_LINE, setup = { server.unreadAfterSeq = 2 })
            val quoteTwo = { scene: ImageComposeScene ->
                scene.quote("The 6:30 ferry", phone)
                scene.typeOn("Is there an earlier one?")
                scene.quote("The last one back", phone)
                scene.typeOn("Book it")
            }
            chatShot("chat-quotes", NEW_LINE, interact = quoteTwo)
            chatShot("chat-quotes-open", NEW_LINE) { quoteTwo(it); it.pressNamed("Quote: The 6:30 ferry") }
            chatShot("chat-quotes-sent", QUOTES_SENT) { it.pressNamed("Quote: The 6:30 ferry") }
            for ((screen, draft) in DRAFT_SCREENS) chatShot(screen, draft)
            chatShot("helper-card", HELPER)
            chatShot("helper-work", HELPER) {
                it.press("Hotel prices")
                it.settle(millis = 1_500)
            }
            chatShot("helper-reply", HELPER) {
                it.press("Hotel prices")
                it.settle(millis = 1_500)
                it.press("Reply")
                it.settle(millis = 1_500)
            }
            for ((screen, card) in DETAIL_CARDS) chatShot(screen, card) { it.settle(millis = 800) }
            chatShot("card-command-open", DETAIL_CARDS.getValue("card-command")) { it.press("Show command"); it.settle(millis = 400) }
            chatShot("card-purchase-menu", DETAIL_CARDS.getValue("card-purchase")) { it.pressNamed("More approval options"); it.settle(millis = 400) }
            chatShot("card-instructions-edit", DETAIL_CARDS.getValue("card-instructions")) { it.press("Edit"); it.settle(millis = 400) }
            for ((screen, card) in WORK_CARDS) chatShot(screen, card) {
                it.settle(millis = 800)
                if (screen == "card-computer-done") it.press("Computer")
            }
            chatShot("card-skill-edit", WORK_CARDS.getValue("card-skill")) { it.press("Edit"); it.settle(millis = 800) }
            chatShot("card-skill-routine", WORK_CARDS.getValue("card-skill")) { it.press("Add to routine"); it.settle(millis = 1_500) }
            for ((screen, failed) in LIMIT_SCREENS) chatShot(screen, failed, setup = { server.account = FakeAccount(planWithCredit = FakeCredit.plan()) })
            chatShot("chat-limit-picker", LIMIT_SCREENS.getValue("chat-limit-credit")) { it.press("Choose a model"); it.settle(millis = 800) }
            for ((screen, steps) in STEP_SCREENS) {
                shot(screen, ready = { loaded() && server.threadsServed.get() > 0 }, setup = { server.thread = steps.json() }, interact = { scene ->
                    if (steps.open) scene.press(steps.line)
                }) { Home(HomeStart(chatWithBot = FakeBots.TRAVEL)) }
            }
            // Travel planner, on a model of its own with two backups, on the default, or with no backups.
            val ownModel = {
                server.bots.computeIfPresent(FakeBots.TRAVEL) { _, bot ->
                    bot.copy(
                        modelProvider = "anthropic", modelId = "claude-opus-5-5",
                        backups = listOf("""{"provider":"openrouter","modelId":"google/gemini-3-pro","thinkingLevel":"low"}""", """{"provider":"anthropic","modelId":"claude-haiku-5-5","thinkingLevel":"off"}"""),
                    )
                }
                Unit
            }
            val noBackups = {
                server.bots.computeIfPresent(FakeBots.TRAVEL) { _, bot -> bot.copy(modelProvider = "anthropic", modelId = "claude-opus-5-5") }
                Unit
            }
            fun pickerShot(screen: String, setup: () -> Unit = {}, interact: (ImageComposeScene) -> Unit = {}) =
                shot(screen, ready = { loaded() && server.threadsServed.get() > 0 }, setup = setup, interact = { scene ->
                    scene.pressNamed("Model: ")
                    interact(scene)
                }) { Home(HomeStart(chatWithBot = FakeBots.TRAVEL)) }
            pickerShot("models-default")
            pickerShot("models-own", ownModel)
            pickerShot("models-other", ownModel) { if (phone) it.pressNamed("OpenRouter") else it.press("OpenRouter") }
            pickerShot("models-warning", ownModel) { it.press("Default (Claude Sonnet 5.5)") }
            pickerShot("models-search", ownModel) { scene -> scene.typeInto("", "claude") }
            pickerShot("models-provider", ownModel) { it.pressNamed("Add a provider") }
            fun profileShot(screen: String, setup: () -> Unit = {}, interact: (ImageComposeScene) -> Unit = {}) =
                shot(screen, ready = { loaded() && server.botsServed.get() > 0 }, setup = setup, interact = interact) {
                    Home(HomeStart(chatWithBot = if (phone) null else FakeBots.TRAVEL, profileOfBot = FakeBots.TRAVEL))
                }
            profileShot("models-section", ownModel)
            profileShot("models-section-none", noBackups)
            profileShot("models-section-pick", ownModel) { it.press("Model") }
            profileShot("models-backups", ownModel) { it.press("Backup models") }
            profileShot("models-backups-add", ownModel) { scene ->
                scene.press("Backup models")
                scene.press("Add model")
            }
            profileShot("models-backups-empty", noBackups) { it.press("Backup models") }
            profileShot("models-backups-default") { it.press("Backup models") }
            // Connecting providers, each named as its mockup.
            fun providerShot(screen: String, setup: FakeProviders.() -> Unit = {}, interact: (ImageComposeScene) -> Unit = {}) =
                shot(screen, ready = { server.spacesServed.get() > 0 }, setup = { server.providers = FakeProviders().apply(setup) }, interact = { scene ->
                    scene.press("Models")
                    interact(scene)
                }) { Home(Destination.SETTINGS) }
            providerShot("5i-own-models-row", interact = { it.reveal("Own models") })
            providerShot("5i-own-models", interact = { it.press("Own models") })
            providerShot("5i-own-models-open-bot", interact = { scene ->
                scene.press("Own models")
                scene.press("Researcher")
            })
            providerShot("5i-own-models-open-routine", interact = { scene ->
                scene.press("Own models")
                scene.press("Morning briefing")
            })
            fun connectShot(screen: String, name: String?, setup: FakeProviders.() -> Unit = {}, interact: (ImageComposeScene) -> Unit = {}) =
                providerShot(screen, setup) { scene ->
                    scene.press("Connect provider")
                    name?.let(scene::press)
                    interact(scene)
                }
            val fakeKey = "x".repeat(28)
            providerShot("1-providers")
            connectShot("2-choose-provider", null)
            connectShot("2b-choose-provider-search", null) { it.typeInto("", "open") }
            connectShot("3-api-key", "OpenRouter")
            connectShot("3b-api-key-checking", "OpenRouter", { checking = true }) { scene ->
                scene.typeInto("API key", fakeKey)
                scene.press("Connect")
            }
            connectShot("3c-api-key-error", "OpenRouter", { refuseKeys = true }) { scene ->
                scene.typeInto("API key", fakeKey)
                scene.press("Connect")
            }
            connectShot("3d-api-key-extra-fields", "Cloudflare AI Gateway")
            connectShot("4-sign-in-or-key", "Anthropic")
            connectShot("4b-sign-in-setup", "ChatGPT subscription")
            connectShot("4c-sign-in-waiting", "ChatGPT subscription") { it.press("Sign in with ChatGPT") }
            connectShot("4d-sign-in-paste-code", "Anthropic") { it.press("Sign in with Claude") }
            connectShot("4e-sign-in-done", "ChatGPT subscription", { signIn = FakeProviders.SignIn.READY }) { it.press("Sign in with ChatGPT") }
            connectShot("4f-sign-in-expired", "ChatGPT subscription", { signIn = FakeProviders.SignIn.EXPIRED }) { it.press("Sign in with ChatGPT") }
            connectShot("5-custom-server", "Custom server") { scene ->
                scene.typeInto("Server URL", "https://models.example.com/v1")
                scene.settle(millis = 1_500)
            }
            connectShot("5b-custom-server-advanced", "Custom server") { scene ->
                scene.typeInto("Server URL", "https://models.example.com/v1")
                scene.settle(millis = 1_500)
                scene.press("Advanced")
                scene.press("Add header")
                scene.typeInto("Name", "X-Team")
                scene.typeInto("Value", "x".repeat(10))
            }
            connectShot("5c-custom-server-error", "Custom server", { serverAnswers = false }) { scene ->
                scene.typeInto("Server URL", "https://models.example.com/v1")
                scene.settle(millis = 1_500)
            }
            providerShot("6-provider-detail") { it.press("OpenRouter") }
            providerShot("6b-rename") { scene ->
                scene.press("OpenRouter")
                scene.press("Name")
            }
            providerShot("6c-remove") { scene ->
                scene.press("OpenRouter")
                scene.press("Remove provider")
            }
            providerShot("6d-reconnect") { it.press("ChatGPT subscription") }
            providerShot("6e-replace-key") { scene ->
                scene.press("OpenRouter")
                scene.press("Replace API key")
            }
            providerShot("6f-model-settings") { scene ->
                scene.press("OpenAI-compatible")
                scene.settle(millis = 800)
                scene.press("qwen3-32b")
            }
            shot("7c-picker-second-account", ready = { loaded() && server.threadsServed.get() > 0 }, setup = {
                server.providers = FakeProviders().apply { addSecondAccount() }
            }, interact = { it.pressNamed("Model: ") }) { Home(HomeStart(chatWithBot = FakeBots.TRAVEL)) }
            if (phone) shot("7e-picker-add-provider-sheet", ready = { loaded() && server.threadsServed.get() > 0 }, setup = { server.providers = FakeProviders() }, interact = { scene ->
                scene.pressNamed("Model: ")
                scene.pressNamed("Add a provider")
            }) { Home(HomeStart(chatWithBot = FakeBots.TRAVEL)) }
            for ((screen, messages) in MESSAGE_SCREENS) {
                shot(screen, ready = { loaded() && server.threadsServed.get() > 0 }, setup = {
                    server.thread = messages.json()
                    if (messages.error != null) server.account = FakeAccount(planWithCredit = FakeCredit.plan())
                }, interact = { scene ->
                    when (screen) {
                        "message-menu" -> scene.openMessageMenu("Thank you for all", touch = phone)
                        // The poster is read on another thread. The page and the player are the Mac's own views: see runDemo for those.
                        "video-card" -> repeat(20) {
                            Thread.sleep(100)
                            scene.settle(millis = 100)
                        }
                        "message-menu-yours" -> scene.openMessageMenu("Draft a short", touch = phone)
                        "link-question" -> {
                            scene.pressLink("The hotel takes", "its own page")
                            scene.settle(millis = 800)
                        }
                        "7d-join-space", "7d-join-organization", "7d-join-gone" -> {
                            scene.pressLink("Mei sent", when (screen) { "7d-join-space" -> "the market"; "7d-join-gone" -> "an old one"; else -> "the bakery" })
                            scene.settle(millis = 800)
                        }
                        "message-read" -> {
                            scene.openMessageMenu("Thank you for all", touch = phone)
                            scene.press("Read aloud")
                            scene.settle(millis = 300)
                        }
                        "message-copied" -> {
                            scene.openMessageMenu("Thank you for all", touch = phone)
                            scene.press("Copy")
                        }
                    }
                }) { Home(HomeStart(chatWithBot = messages.bot)) }
            }
            if (!phone) {
                val note = MESSAGE_SCREENS.getValue("message-menu")
                chatShot("message-reply-button", note) { it.pointAt("Thank you for all") }
                chatShot("message-quote-button", note) { it.selectIn("Thank you for all", points = 260f) }
            }
            for ((screen, open) in listOf("newbot" to false, "newbot-colour" to true)) shot(screen, ready = loaded, interact = { scene ->
                if (open) {
                    scene.pressNamed("Custom colour")
                    scene.settle(millis = 800)
                }
            }) {
                val form = remember { BotForm(name = "Meal planner", color = NEW_BOT_LOOK) }
                Box(Modifier.fillMaxSize()) {
                    if (phone) {
                        Home()
                        Box(Modifier.fillMaxSize().background(Nadi2Theme.colors.overlay))
                        SheetSurface(Modifier.align(Alignment.BottomCenter).padding(top = (58 - STATUS_BAR).dp)) {
                            BotFormSheetContent("New bot", "Create", form, null, BotFormActions(), modifier = Modifier.fillMaxSize())
                        }
                    } else {
                        Home(HomeStart(chatWithBot = FakeBots.NADI))
                        DialogScrim(onDismiss = {}) { BotFormCard("New bot", "Create", form, null, BotFormActions()) }
                    }
                }
            }
            // Round 2, group 5: the bot's own settings.
            fun botShot(screen: String, bot: String = FakeBots.WRITER, setup: () -> Unit = {}, interact: (ImageComposeScene) -> Unit = {}) =
                shot(screen, ready = { loaded() && server.botsServed.get() > 0 }, setup = setup, interact = { scene ->
                    scene.settle(millis = 600)
                    interact(scene)
                }) { Home(HomeStart(chatWithBot = if (phone) null else bot, profileOfBot = bot)) }
            botShot("5a-bot-email") { it.reveal("Email address") }
            botShot("5a-bot-email-none", FakeBots.TRAVEL) { it.reveal("Routines") }
            for (malay in listOf(false, true)) {
                shot(if (malay) "5a-routine-email-none-malay" else "5a-routine-email-none", ready = { loaded() && server.botsServed.get() > 0 }, setup = { server.routines = listOf(FakeNadi2Server.EMAIL_ROUTINE) }, interact = { scene ->
                    scene.settle(millis = 600)
                    scene.press("Booking emails")
                    scene.settle(millis = 800)
                }) {
                    val profile: @Composable () -> Unit = { Home(HomeStart(chatWithBot = if (phone) null else FakeBots.TRAVEL, profileOfBot = FakeBots.TRAVEL)) }
                    if (malay) InMalay(profile) else profile()
                }
            }
            val toSwitches = { scene: ImageComposeScene -> scene.reveal("Notifications") }
            botShot("5b-bot-switches", interact = toSwitches)
            botShot("5b-bot-switches-changed", setup = {
                server.bots.computeIfPresent(FakeBots.WRITER) { _, bot ->
                    bot.copy(settings = bot.settings + mapOf("computerMode" to "\"dedicated\"", "replyMode" to "\"messages\"", "crossSpaceCommunication" to "false", "conversationMode" to "\"private\"", "meetingVoiceAvailable" to "true", "speakInInternalMeetings" to "true"))
                }
            }, interact = toSwitches)
            botShot("5b-bot-switches-private") { scene ->
                toSwitches(scene)
                scene.press("Make private")
            }
            val toMemory = { scene: ImageComposeScene -> scene.reveal("Memory") }
            botShot("5c-bot-memory", interact = toMemory)
            botShot("5c-bot-memory-note") { scene ->
                toMemory(scene)
                scene.press("tone-of-voice")
            }
            botShot("5c-bot-tools", setup = {
                server.bots.computeIfPresent(FakeBots.WRITER) { _, bot -> bot.copy(settings = bot.settings + ("disabledBuiltinTools" to """["web_search","skill:x","create_group"]""")) }
            }) { scene ->
                scene.reveal("Tools")
                scene.press("Tools")
            }
            botShot("5d-bot-edit") { it.press("Edit") }
            val toInstructions = { scene: ImageComposeScene -> scene.press("Write in a warm, plain voice. Keep emails under 150 words. Sign off with my first name, Aina.") }
            botShot("5d-bot-instructions", interact = toInstructions)
            botShot("5d-bot-history") { scene ->
                toInstructions(scene)
                scene.press("Instruction history")
            }
            botShot("5d-bot-instructions-changed-elsewhere") { scene ->
                toInstructions(scene)
                server.bots.computeIfPresent(FakeBots.WRITER) { _, bot -> bot.copy(instructions = "Write in a warm voice.") }
                scene.typeInto("Instructions", "Write in a warm, plain voice. Keep emails under 100 words.")
                scene.press("Save")
            }
            botShot("5d-bot-instructions-discard") { scene ->
                toInstructions(scene)
                scene.typeInto("Instructions", "Write in a warm, plain voice. Keep emails under 100 words.")
                scene.pressNamed("Back")
            }
            botShot("5d-bot-instructions-reading", setup = {
                server.bots.computeIfPresent(FakeBots.WRITER) { _, bot -> bot.copy(settings = bot.settings + ("canEdit" to "false")) }
            }, interact = toInstructions)
            for (malay in listOf(false, true)) {
                shot(if (malay) "5d-bot-instructions-none-malay" else "5d-bot-instructions-none", ready = { loaded() && server.botsServed.get() > 0 }) {
                    val profile: @Composable () -> Unit = { Home(HomeStart(chatWithBot = if (phone) null else FakeBots.TRAVEL, profileOfBot = FakeBots.TRAVEL)) }
                    if (malay) InMalay(profile) else profile()
                }
            }
            /** A section of Settings, and what is pressed in it. */
            fun sectionShot(screen: String, section: String, malay: Boolean = false, setup: () -> Unit = {}, interact: (ImageComposeScene) -> Unit = {}) =
                shot(screen, ready = inSettings, setup = {
                    server.memory.connected = null
                    server.approvals.reset()
                    server.vault.reset()
                    setup()
                }, interact = { scene ->
                    scene.press(section)
                    scene.settle(millis = 600)
                    interact(scene)
                }) { if (malay) InMalay { Home(Destination.SETTINGS) } else Home(Destination.SETTINGS) }
            // Two organizations: the switcher, and the second one after a switch.
            val twoOrganizations = { server.account = FakeAccount(twoOrganizations = true) }
            shot("7b-organizations", ready = if (phone) inSettings else loaded, setup = twoOrganizations, interact = { if (!phone) it.press("Aina Rahman") }) { Home(if (phone) Destination.SETTINGS else Destination.CHATS) }
            shot("7b-organization-other", ready = if (phone) inSettings else loaded, setup = twoOrganizations, interact = {
                if (!phone) it.press("Aina Rahman")
                it.press("Acme")
                it.settle(millis = 1_500)
            }) { Home(if (phone) Destination.SETTINGS else Destination.CHATS) }
            // What a search finds in every space, also those of a second organization.
            fun searchShot(name: String, text: String, organizations: Boolean = false, more: (ImageComposeScene) -> Unit = {}) =
                shot(name, ready = loaded, setup = { server.account = FakeAccount(twoOrganizations = organizations) }, interact = { scene ->
                    scene.typeInto("", text)
                    scene.settle(millis = 1_200)
                    more(scene)
                }) { Home() }
            searchShot("7f-search", "Penang")
            searchShot("7f-search-organizations", "Penang", organizations = true)
            searchShot("7f-search-nothing", "zebra")
            if (phone) searchShot("7f-search-links", "Penang") { it.press("Links") }
            // The settings of the Space Work, on the section [section] or, without one, as they open.
            fun spaceShot(screen: String, section: String? = null, interact: (ImageComposeScene) -> Unit = {}) =
                shot(screen, ready = loaded, setup = {
                    server.memory.connected = null
                    server.approvals.reset()
                    server.vault.reset()
                }, interact = { scene ->
                    scene.settle(millis = 600)
                    scene.pressNamed("Work, 4 unread")
                    section?.let(scene::press)
                    scene.settle(millis = 600)
                    interact(scene)
                }) { Home(Destination.SPACE_SETTINGS) }
            spaceShot("7a-space")
            spaceShot("7h-space-vault", "Vault") { it.press("Customize") }
            spaceShot("7h-space-vault-drop", "Vault") { scene ->
                scene.press("Customize")
                scene.press("Use account settings")
            }
            spaceShot("7h-space-memory", "Memory")
            spaceShot("7a-space-rename", "General") { it.press(if (phone) "Name" else "Rename") }
            spaceShot("7a-space-delete", "General") { it.press("Delete Space") }
            spaceShot("7c-invite", "Members") { it.press("Invite someone") }
            spaceShot("7c-invite-email", "Members") { scene ->
                scene.press("Invite someone")
                scene.press("Invite by email")
                scene.typeInto("Email", "sara@example.org")
            }
            spaceShot("7c-invite-sent", "Members") { scene ->
                scene.press("Invite someone")
                scene.press(if (phone) "Hakim Osman" else "Copy invite link")
                scene.settle(millis = 600)
            }
            shot("7a-space-uses", ready = loaded, interact = { scene ->
                scene.press("New")
                scene.press("New Space")
                scene.typeInto("Space name", "Shop")
                scene.press("Create")
                scene.settle(millis = 600)
            }) { Home() }
            sectionShot("6e-voice", "Voice")
            for (malay in listOf(false, true)) {
                val end = if (malay) "-malay" else ""
                val voice = if (malay) "Suara" else "Voice"
                sectionShot("6e-voice-free$end", voice, malay, setup = { server.voice.provider = null }) { server.voice.reset() }
                val list = if (malay) "Penyedia suara" else "Voice provider"
                sectionShot("6e-voice-list$end", voice, malay, setup = { server.voice.provider = "xai" }) { scene ->
                    scene.pressNamed(list)
                    server.voice.reset()
                }
                sectionShot("6e-voice-free-list$end", voice, malay, setup = { server.voice.provider = null; server.voice.saved = setOf("xai") }) { scene ->
                    scene.pressNamed(list)
                    server.voice.reset()
                }
                sectionShot("6e-voice-disconnect$end", voice, malay) { scene ->
                    val disconnect = if (malay) "Putuskan sambungan" else "Disconnect"
                    scene.reveal(disconnect)
                    scene.press(disconnect)
                }
            }
            sectionShot("6e-voice-connect", "Voice") { scene ->
                scene.pressNamed("Voice provider")
                scene.press("Gemini")
            }
            sectionShot("6e-voice-id", "Voice", setup = { server.voice.provider = "xai" }) { scene ->
                scene.press("Or use a voice ID")
                server.voice.reset()
            }
            accountShot("6f-sharing") { scene ->
                scene.reveal("AI data sharing")
                scene.press("AI data sharing")
                scene.settle(millis = 600)
            }
            // App Connect, with what each app asks for first.
            fun appsShot(screen: String, app: String?, interact: (ImageComposeScene) -> Unit = {}) =
                shot(screen, setup = { server.apps.shown = true }, interact = { scene ->
                    scene.settle(millis = 900)
                    if (app != null) scene.press(app)
                    interact(scene)
                    server.apps.reset()
                }) { Home(Destination.CONNECT) }
            appsShot("6a-apps", null)
            appsShot("6b-app-address", "T3 Code") { scene ->
                scene.press("Connect")
                scene.typeInto("MCP URL", "http://192.168.1.20/mcp")
            }
            appsShot("6b-app-cloud-agent", "Cursor") { it.press("Connect") }
            appsShot("6b-app-skills", "Canva")
            appsShot("6b-app-needs-client", "Figma")
            appsShot("6b-app-client", "Figma") { it.press("Sign in") }
            appsShot("6c-custom", null) { it.press("Connected  3") }
            appsShot("6c-custom-add", null) { scene ->
                scene.press("Add custom")
                scene.press("Custom MCP server")
                scene.typeInto("Name", "Company wiki")
                scene.typeInto("Server URL", "https://wiki.example.com/mcp")
                scene.press("Test connection")
            }
            appsShot("6c-custom-edit", null) { scene ->
                scene.press("Connected  3")
                scene.press("Company wiki")
                scene.pressNamed("More for Company wiki")
                scene.press("Edit")
                scene.press("Advanced")
            }
            appsShot("6c-custom-menu", null) { it.press("Add custom") }
            appsShot("6d-skills", "Skills")
            appsShot("6d-skill", "Skills") { it.press("weekly-report") }
            appsShot("6d-skill-ready", "Skills") { it.press("spreadsheets") }
            appsShot("6d-skill-write", null) { scene ->
                scene.press("Add custom")
                scene.press("Write a skill")
            }
            appsShot("6d-skill-import", null) { scene ->
                scene.press("Add custom")
                scene.press("Skill from GitHub")
                scene.typeInto("GitHub repo or folder", "github.com/example/bakery-skills")
                scene.press("Preview")
            }
            shot("5k-settings", ready = inSettings) { Home(Destination.SETTINGS) }
            sectionShot("5e-memory", "Memory")
            sectionShot("5e-memory-note", "Memory") { it.press("Personal") }
            sectionShot("5e-memory-connect", "Memory") { scene ->
                scene.press("Connect")
                scene.press("Self-hosted")
                scene.press("Advanced")
            }
            sectionShot("5e-memory-connected", "Memory", setup = { server.memory.connected = FakeMemory.CONNECTED })
            sectionShot("5f-approvals", "Approvals")
            sectionShot("5f-approvals-ask", "Approvals", setup = { server.approvals.mode = "ask" })
            sectionShot("5f-approvals-empty", "Approvals", setup = { server.approvals.rules.clear() })
            sectionShot("5f-approvals-rule", "Approvals") { scene ->
                scene.press("Always allow git pull in ~/codes/bakery-site")
                scene.settle(millis = 900)
            }
            sectionShot("5f-approvals-limit", "Approvals") { it.press("Spending limit") }
            sectionShot("5f-approvals-log", "Approvals") { it.press("Auto-approvals") }
            sectionShot("5g-vault", "Vault")
            sectionShot("5g-vault-empty", "Vault", setup = { server.vault.items.clear() })
            sectionShot("5g-vault-login", "Vault") { it.press("Flour & Co") }
            sectionShot("5g-vault-shown", "Vault") { scene ->
                scene.press("Flour & Co")
                scene.press("Show")
            }
            sectionShot("5g-vault-confirm", "Vault", setup = { server.vault.known = false }) { scene ->
                scene.press("Flour & Co")
                scene.press("Show")
            }
            sectionShot("5g-vault-card", "Vault") { it.press("Visa 4242") }
            sectionShot("5g-vault-edit", "Vault") { scene ->
                scene.press("Flour & Co")
                scene.press("Edit")
            }
            sectionShot("5g-vault-add", "Vault") { it.press("Add item") }
            for ((shot, kind) in listOf("5g-vault-new-login" to "Login", "5g-vault-new-card" to "Card", "5g-vault-new-contact" to "Contact", "5g-vault-new-key" to "API key", "5g-vault-new-variable" to "Variable")) {
                sectionShot(shot, "Vault") { scene ->
                    scene.press("Add item")
                    scene.press(kind)
                }
            }
            sectionShot("5g-vault-uses", "Vault") { scene ->
                scene.press("Flour & Co")
                scene.press("Used 10 Dec by Writer")
            }
            shot("5g-vault-import", ready = { true }, setup = server.vault::reset) { ImportReviewShot(phone) }
            sectionShot("5h-activity", "Activity log")
            sectionShot("5h-activity-event", "Activity log") { it.press("Called Gmail") }
            sectionShot("5h-activity-none", "Activity log") { scene ->
                scene.pressNamed("Action")
                scene.press("Paired a device")
            }
            shot("6h-bot-voice", ready = { loaded() && server.botsServed.get() > 0 }, interact = { scene ->
                scene.settle(millis = 600)
                scene.reveal("Account default")
            }) { Home(HomeStart(chatWithBot = if (phone) null else FakeBots.WRITER, profileOfBot = FakeBots.WRITER)) }
            shot("botprofile", ready = { loaded() && server.botsServed.get() > 0 }) {
                Home(HomeStart(chatWithBot = if (phone) null else FakeBots.WRITER, profileOfBot = FakeBots.WRITER))
            }
            shot("botedit", ready = { loaded() && server.botsServed.get() > 0 }) {
                val form = remember {
                    val writer = server.bots.getValue(FakeBots.WRITER)
                    BotForm(writer.name, writer.color)
                }
                Box(Modifier.fillMaxSize()) {
                    Home(HomeStart(chatWithBot = if (phone) null else FakeBots.WRITER, profileOfBot = FakeBots.WRITER))
                    if (phone) {
                        Box(Modifier.fillMaxSize().background(Nadi2Theme.colors.overlay))
                        SheetSurface(Modifier.align(Alignment.BottomCenter).padding(top = (58 - STATUS_BAR).dp)) {
                            BotFormSheetContent("Edit bot", "Save", form, FakeBots.WRITER, BotFormActions(onArchive = {}), modifier = Modifier.fillMaxSize())
                        }
                    } else {
                        DialogScrim(onDismiss = {}) { BotFormCard("Edit bot", "Save", form, FakeBots.WRITER, BotFormActions(onArchive = {})) }
                    }
                }
            }
            add(
                Shot(
                    screen = "components", device = device, dark = dark, ready = { true }, setup = {}, interact = {},
                    heightOverride = if (phone) 3400 else 1500,
                    content = { ComponentSheet() },
                ),
            )
        }
    }

    val failed = mutableListOf<String>()
    for (shot in shots) {
        if (only != null && only.split(',').none(shot.fileName::startsWith)) continue
        // One that fails leaves the others to be drawn, and fails the run at its end.
        val png = runCatching { render(out, shot) }.onFailure { it.printStackTrace(); failed += shot.fileName }.getOrNull()
        val reference = mockups?.let { File(it, "${if (shot.screen in CARD_SCREENS) "04-" else ""}${shot.screen.removePrefix("steps-")}-${shot.device.label}-${if (shot.dark) "dark" else "light"}.png") }
        if (png != null && reference != null && reference.isFile) {
            compare(reference, png, File(out, "compare/${shot.fileName}"))
        }
    }
    callOverviews(out)
    println("Wrote screenshots to ${out.absolutePath}")
    check(failed.isEmpty()) { "Not drawn: $failed" }
}

/** Both buttons, neither of which leads anywhere. */
private object EveryWayIn : SocialSignIn {
    override val providers = SocialProvider.entries.toSet()
    override val passkeys = object : DevicePasskeys {
        override suspend fun create(options: PasskeyCreation) = Nadi2Result.Success(createdPasskey(byteArrayOf(1), byteArrayOf(1), byteArrayOf(1)))
        override suspend fun sign(options: PasskeyRequest) = Nadi2Result.Success(null)
    }
    override suspend fun credential(provider: SocialProvider, options: SignInOptions) = Nadi2Result.Success<SocialCredential?>(null)
}

/** The two frames the mockups use. */
enum class Device(val label: String, val width: Int, val height: Int, val formFactor: Nadi2FormFactor) {
    IPHONE("iphone", 390, 844, Nadi2FormFactor.TOUCH),
    MAC("mac", 1280, 800, Nadi2FormFactor.DESKTOP),
}

class Shot(
    val screen: String,
    val device: Device,
    val dark: Boolean,
    val ready: () -> Boolean,
    val setup: () -> Unit,
    val interact: (ImageComposeScene) -> Unit,
    val heightOverride: Int? = null,
    val reduceMotion: Boolean = false,
    /** The phone's app fills the screen and is told its insets, as on a real phone. */
    val edgeToEdge: Boolean = false,
    /** The window's width and height in points, where it is not the device's. */
    val window: Pair<Int, Int>? = null,
    val content: @Composable () -> Unit,
) {
    val fileName: String get() = "$screen-${device.label}-${if (dark) "dark" else "light"}.png"
}

internal const val DENSITY = 2f

/** A bot photo as the server stores one: a sun over a hill. */
private val madeUpPhoto: String by lazy {
    val surface = Surface.makeRasterN32Premul(96, 96)
    fun paint(color: Long) = Paint().apply { this.color = color.toInt() }
    surface.canvas.drawRect(Rect.makeWH(96f, 96f), paint(0xFF9CCBEB))
    surface.canvas.drawCircle(62f, 34f, 13f, paint(0xFFFFD166))
    surface.canvas.drawCircle(34f, 104f, 46f, paint(0xFF4E8F5B))
    surface.canvas.drawCircle(84f, 110f, 40f, paint(0xFF37724A))
    "data:image/png;base64," + Base64.encode(surface.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)!!.bytes)
}

/** The moment working bots are drawn at, so a shot comes out the same each time. */
private const val AVATAR_TIME = 1_000L

/** The iPhone status bar and home indicator the mockups draw, in points. */
private const val STATUS_BAR = 47
private const val HOME_INDICATOR = 34

/** An iPhone's keyboard with its home indicator, in points. */
private const val KEYBOARD = 336

internal var keyboardOpen by mutableStateOf(false)

private val phoneInsets = object : PlatformWindowInsets {
    override val statusBars = PlatformInsets(getTop = { (STATUS_BAR * DENSITY).toInt() })
    override val systemBars = PlatformInsets(getTop = { (STATUS_BAR * DENSITY).toInt() }, getBottom = { (HOME_INDICATOR * DENSITY).toInt() })
    override val navigationBars = PlatformInsets(getBottom = { (HOME_INDICATOR * DENSITY).toInt() })
    override val ime = PlatformInsets(getBottom = { if (keyboardOpen) (KEYBOARD * DENSITY).toInt() else 0 })
}

/** An iPad's clock and home bar, in points. */
private val padInsets = object : PlatformWindowInsets {
    override val statusBars = PlatformInsets(getTop = { (PAD_STATUS_BAR * DENSITY).toInt() })
    override val systemBars = PlatformInsets(getTop = { (PAD_STATUS_BAR * DENSITY).toInt() }, getBottom = { (PAD_HOME * DENSITY).toInt() })
    override val navigationBars = PlatformInsets(getBottom = { (PAD_HOME * DENSITY).toInt() })
}

internal const val PAD_STATUS_BAR = 32
private const val PAD_HOME = 20

@Composable
private fun PadStatusBar() = Row(Modifier.fillMaxWidth().height(PAD_STATUS_BAR.dp).padding(horizontal = 25.dp), verticalAlignment = Alignment.CenterVertically) {
    Text("9:41 AM", Modifier.weight(1f), color = Nadi2Theme.colors.foreground, fontSize = 13.6.sp, fontWeight = FontWeight.Medium)
    Box(Modifier.size(25.dp, 12.dp).clip(RoundedCornerShape(4.dp)).background(Nadi2Theme.colors.foreground.copy(alpha = 0.85f)))
}

/** An app store with made-up prices, where nothing can be bought. */
private object MadeUpStore : PlanStore {
    override suspend fun plans() = listOf(StorePlan(PlanInterval.MONTH, "RM 24.90", 24.9), StorePlan(PlanInterval.YEAR, "RM 249.90", 249.9))
    override suspend fun buy(interval: PlanInterval, accountToken: String) = PurchaseOutcome.Cancelled
    override suspend fun credits() = listOf(StoreCredit(10, "RM 59.90"), StoreCredit(20, "RM 119.90"), StoreCredit(50, "RM 299.90"))
    override suspend fun buyCredit(dollars: Int, accountToken: String) = PurchaseOutcome.Cancelled
    override suspend fun restore() = emptyList<StorePurchase>()
    override suspend fun finish(id: String) = Unit
    override val updates = emptyFlow<StorePurchase>()
}

/** The fake server of the run. Each shot resets it before it renders. */
internal val server = FakeNadi2Server()

private enum class Bot(val id: String, val title: String, val color: String) {
    NADI(FakeBots.NADI, "Nadi", FakeBots.NADI_COLOR),
    WRITER(FakeBots.WRITER, "Writer", FakeBots.WRITER_COLOR),
    TRAVEL(FakeBots.TRAVEL, "Travel planner", FakeBots.TRAVEL_COLOR),
}

@Composable
internal fun Home(start: HomeStart, commands: AppCommands = AppCommands()) = Home(Destination.CHATS, start = start, commands = commands)

private val linkCommands = AppCommands()

/** [content] in Malay; the pictures after it are in English again. */
/** A Mac whose person does not let the app use speech recognition. */
private object RefusedSpeech : SystemSpeech {
    override val settings = "settings:speech"
    override suspend fun listen(language: String, stop: Deferred<Unit>, onLevel: (Float) -> Unit) = HeardSpeech("", SpeechProblem.SPEECH_REFUSED)
}

@Composable
internal fun InMalay(content: @Composable () -> Unit) {
    val before = remember { Locale.getDefault() }
    DisposableEffect(Unit) { onDispose { Locale.setDefault(before) } }
    ProvideAppLanguage("ms", content)
}

@Composable
internal fun Home(
    destination: Destination = Destination.CHATS,
    density: ListDensity = ListDensity.COMFORTABLE,
    listOpen: Boolean = true,
    start: HomeStart = HomeStart(),
    chatPaneHeader: ChatHeader? = null,
    commands: AppCommands = remember { AppCommands() },
    sale: PlanSale = PlanSale.Browser,
    offlineDisk: OfflineDisk? = null,
    chatPane: (@Composable () -> Unit)? = null,
) {
    val session = remember { server.session(signedIn = true) }
    val signedIn = session.state.value as SessionState.SignedIn
    val preferences = remember { InMemoryLocalPreferences(mapOf(SidebarViewModel.KEY_EXPANDED to listOpen)).also { it.setString(AppSettingsStore.KEY_DENSITY, density.name) } }
    Box {
        HomeScreen(session, signedIn, social = EveryWayIn, settings = remember { AppSettingsStore(preferences, null) }, initialDestination = destination, chatPane = chatPane, chatPaneHeader = chatPaneHeader, preferences = preferences, start = start, sale = sale, commands = commands, offlineDisk = offlineDisk)
        AiConsentQuestion(session.consent)
    }
}

/** The review of an export. The file dialog before it is the system's, so the page is drawn on its own, in a plain frame. */
@Composable
private fun ImportReviewShot(phone: Boolean) {
    val session = remember { server.session(signedIn = true) }
    val area = remember {
        val transport = session.appTransport()
        val vault = VaultViewModel(AppApiVault(transport), { scope -> AccountDataViewModel(AppApiAccountData(transport), { Nadi2Result.Success(null) }, {}, scope) })
        vault.load()
        vault.chooseNew()
        vault.review(BytesUploadBody(FakeVault.EXPORT.encodeToByteArray())) { }
        VaultArea(vault, AccountViewModel(AppApiAccountSettings(transport), { emptySet() }, { Nadi2Result.Success(null) }, {}, {}, {}))
    }
    val page = area.pages().last()
    Column(Modifier.fillMaxSize().background(Nadi2Theme.colors.background).padding(horizontal = 16.dp, vertical = if (phone) 60.dp else 24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Text(page.title, color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.headline)
        page.content()
    }
}

/** A chat specimen: the whole phone screen, or the Mac home with the specimen in its chat pane. */
@Composable
private fun ChatScreen(
    phone: Boolean,
    alignBottom: Boolean,
    bot: Bot = Bot.NADI,
    composerText: String = "",
    attachments: Boolean = false,
    streaming: Boolean = false,
    transcript: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    if (phone) {
        PhoneChat(bot.title, bot.id, bot.color, alignBottom, composerText, attachments, streaming, transcript)
    } else {
        val header = ChatHeader(bot.title, bot.color, group = false, members = emptyList(), avatar = { size -> BotAvatar(bot.color, bot.id, size) })
        Home(chatPaneHeader = header) { MacChatPane(bot.title, bot.id, bot.color, alignBottom, composerText, attachments, streaming, transcript) }
    }
}

/** The iPhone frame: status bar on top, home indicator at the bottom, as in the mockups. */
@Composable
private fun PhoneFrame(edgeToEdge: Boolean, pad: Boolean, content: @Composable () -> Unit) {
    val colors = Nadi2Theme.colors
    Box(Modifier.fillMaxSize().background(colors.background)) {
        if (edgeToEdge) {
            CompositionLocalProvider(LocalPlatformWindowInsets provides (if (pad) padInsets else phoneInsets), content = content)
            if (keyboardOpen) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(KEYBOARD.dp).background(if (colors.background.luminance() > 0.5f) Color(0xFFD5D7DC) else Color(0xFF303032)))
        } else {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxWidth().height(STATUS_BAR.dp))
                Box(Modifier.weight(1f).fillMaxWidth()) { content() }
                Box(Modifier.fillMaxWidth().height(HOME_INDICATOR.dp))
            }
        }
        PhoneMarks(pad)
    }
}

/** The clock and the home bar, which the system draws over every app. */
@Composable
internal fun PhoneMarks(pad: Boolean = false) = Box(Modifier.fillMaxSize()) {
    val colors = Nadi2Theme.colors
    if (pad) PadStatusBar()
    else Row(
        Modifier.fillMaxWidth().height(STATUS_BAR.dp).padding(start = 38.dp, end = 30.dp, bottom = 8.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Text("9:41", Modifier.weight(1f), color = colors.foreground, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Box(Modifier.size(27.dp, 13.dp).clip(RoundedCornerShape(3.5.dp)).background(colors.foreground.copy(alpha = 0.85f)))
    }
    Box(
        Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp).size(134.dp, 5.dp).clip(RoundedCornerShape(3.dp)).background(colors.foreground),
    )
}

/** The Mac frame: the app under a transparent title bar, with the traffic lights drawn where macOS puts them. */
@Composable
private fun MacFrame(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalWindowChrome provides WindowChrome(titleBarInset = 72.dp)) {
        Box(Modifier.fillMaxSize()) {
            content()
            Row(Modifier.offset(9.dp, 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (c in listOf(0xFFFF5F57, 0xFFFEBC2E, 0xFF28C840)) {
                    Box(Modifier.size(12.dp).clip(CircleShape).background(Color(c)))
                }
            }
        }
    }
}

private fun render(out: File, shot: Shot): File? {
    server.reset()
    server.empty = false
    server.working = emptySet()
    server.offline = false
    server.down = false
    keyboardOpen = false
    shot.setup()
    val width = shot.window?.first ?: shot.device.width
    val height = shot.window?.second ?: shot.heightOverride ?: shot.device.height
    val scene = ImageComposeScene(
        width = (width * DENSITY).toInt(),
        height = (height * DENSITY).toInt(),
        density = Density(DENSITY),
    ) {
        CompositionLocalProvider(LocalAvatarClock provides { AVATAR_TIME }, LocalHiddenWebs provides OffscreenWebs.shared, LocalLifecycleOwner provides remember { ShownLifecycle() }, LocalHaptics provides remember { if (shot.device == Device.IPHONE) Haptics { } else Haptics() }) {
            Nadi2Theme(darkTheme = shot.dark, formFactor = shot.device.formFactor, reduceMotion = shot.reduceMotion) {
                Box(Modifier.fillMaxSize().background(Nadi2Theme.colors.background)) {
                    when {
                        shot.heightOverride != null -> shot.content()
                        shot.device == Device.IPHONE -> PhoneFrame(shot.edgeToEdge, pad = width > 700, shot.content)
                        else -> MacFrame(shot.content)
                    }
                }
            }
        }
    }
    return try {
        // Wait for the fake server to answer, then give the UI a moment to settle.
        scene.settle(millis = 300)
        val deadline = System.currentTimeMillis() + 15_000
        while (!shot.ready()) {
            check(System.currentTimeMillis() < deadline) { "${shot.fileName}: the fake server was not asked in time" }
            scene.settle(millis = 50)
        }
        scene.settle(millis = 700)
        shot.interact(scene)
        val image = scene.render(scene.clock)
        val bytes = image.encodeToData(EncodedImageFormat.PNG)!!.bytes
        val file = File(out, shot.fileName)
        file.writeBytes(bytes)
        println("  ${shot.fileName}  ${image.width}x${image.height}px  ${bytes.size / 1024} KiB")
        file
    } catch (e: Throwable) {
        // Closing a scene that failed can throw too, which would hide why it failed.
        println("  ${shot.fileName}  failed: $e")
        throw e
    } finally {
        scene.close()
    }
}

/**
 * A screen that is always in front. The app's flows watch it from the main thread while the scene is
 * composed on this one, and the usual lifecycle, made for one thread, can then loop for ever.
 */
private class ShownLifecycle : LifecycleOwner {
    private val registry = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }

    override val lifecycle = object : Lifecycle() {
        override val currentState: State get() = synchronized(registry) { registry.currentState }

        override fun addObserver(observer: LifecycleObserver) = synchronized(registry) { registry.addObserver(observer) }

        override fun removeObserver(observer: LifecycleObserver) = synchronized(registry) { registry.removeObserver(observer) }
    }
}

internal fun ImageComposeScene.nodes(): List<SemanticsNode> {
    fun SemanticsNode.all(): List<SemanticsNode> = listOf(this) + children.flatMap { it.all() }
    return semanticsOwners.flatMap { it.rootSemanticsNode.all() }
}

/** The Ops chat's file copy, whose line opens in the parity-copy-open shot. */
private const val COPY_TITLE = "Copy “visibility-rules-and-every-case-the-transcript-tests-hold.md” to “Studio MacBook Pro”"

/** Presses the button that says [text]. */
internal fun ImageComposeScene.press(text: String) {
    val node = nodes().last { n -> SemanticsActions.OnClick in n.config && (text in n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() || n.children.any { text in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() } || (n.config.getOrNull(SemanticsProperties.Text).orEmpty() + n.children.flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }).any { it.text == text }) }
    node.config[SemanticsActions.OnClick].action?.invoke()
    settle(millis = 700)
}

/** The same for the last thing that says [text]. */
internal fun ImageComposeScene.pressLast(text: String) {
    click(nodes().last { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text } }.boundsInRoot.center)
}

/** Presses the link [words] in the text that starts with [text]. */
private fun ImageComposeScene.pressLink(text: String, words: String) {
    val node = nodes().last { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text.startsWith(text) } }
    val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
    node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
    val at = node.boundsInRoot.topLeft + layouts.first().getBoundingBox(layouts.first().layoutInput.text.text.indexOf(words) + 1).center
    sendPointerEvent(PointerEventType.Move, at)
    sendPointerEvent(PointerEventType.Press, at, buttons = PointerButtons(isPrimaryPressed = true))
    settle(millis = 50)
    sendPointerEvent(PointerEventType.Release, at)
}

/** Presses the last button whose words start with [text]. */
internal fun ImageComposeScene.pressStarting(text: String) {
    val node = nodes().last { n -> SemanticsActions.OnClick in n.config && (listOf(n) + n.children).any { one -> one.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text.startsWith(text) } } }
    node.config[SemanticsActions.OnClick].action?.invoke()
    settle(millis = 700)
}

/** Scrolls the list that shows to its end. */
internal fun ImageComposeScene.toTheEnd() {
    nodes().lastOrNull { n -> SemanticsActions.ScrollBy in n.config && n.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null }?.config?.get(SemanticsActions.ScrollBy)?.action?.invoke(0f, 10_000f)
    settle(millis = 700)
}

/** Scrolls the page until the last [text] on it is near its top, or as far as the page goes. */
internal fun ImageComposeScene.reveal(text: String) {
    val at = nodes().last { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text } }
    val page = generateSequence(at.parent) { it.parent }.first { n -> SemanticsActions.ScrollBy in n.config && n.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null }
    page.config[SemanticsActions.ScrollBy].action?.invoke(0f, at.positionInRoot.y - page.positionInRoot.y - 40f)
    settle(millis = 700)
}

/** Turns the switch in the row that says [text]. */
internal fun ImageComposeScene.switchBeside(text: String) {
    val y = nodes().last { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text } }.boundsInRoot.center.y
    click(nodes().first { SemanticsProperties.ToggleableState in it.config && y in it.boundsInRoot.top..it.boundsInRoot.bottom }.boundsInRoot.center)
}

/** Presses the button whose name for screen readers contains [name]. */
internal fun ImageComposeScene.pressNamed(name: String) {
    val node = nodes().last { n -> SemanticsActions.OnClick in n.config && n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { name in it } }
    node.config[SemanticsActions.OnClick].action?.invoke()
    settle(millis = 700)
}

/** Scrolls the chat [points] towards its older messages. */
private fun ImageComposeScene.scrollBack(points: Float) {
    nodes().last { n -> SemanticsActions.ScrollToIndex in n.config && SemanticsActions.ScrollBy in n.config }.config[SemanticsActions.ScrollBy].action?.invoke(0f, points * DENSITY)
    settle(millis = 900)
}

/** Goes to the last row of the list on top, the oldest one of a chat. More of a scroll than there is would pull a phone's sheet down. */
private fun ImageComposeScene.toTheOldest() {
    val list = nodes().last { n -> SemanticsActions.ScrollToIndex in n.config && SemanticsProperties.CollectionInfo in n.config }.config
    list[SemanticsActions.ScrollToIndex].action?.invoke(list[SemanticsProperties.CollectionInfo].rowCount - 1)
    settle(millis = 900)
}

/** Puts [text] in the field named [label], or the last one when it is empty, and the cursor with it. */
internal fun ImageComposeScene.typeInto(label: String, text: String) {
    val config = nodes().last { n -> SemanticsActions.SetText in n.config && (label.isEmpty() || label in n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()) }.config
    config[SemanticsActions.RequestFocus].action?.invoke()
    config[SemanticsActions.SetText].action?.invoke(AnnotatedString(text))
    settle(millis = 200)
}

/** Types [text] at the cursor of the last field. */
private fun ImageComposeScene.typeOn(text: String) {
    nodes().last { n -> SemanticsActions.InsertTextAtCursor in n.config }.config[SemanticsActions.InsertTextAtCursor].action?.invoke(AnnotatedString(text))
    settle(millis = 200)
}

/** Selects the text of the message that starts with [text] and quotes it. */
private fun ImageComposeScene.quote(text: String, touch: Boolean) {
    if (touch) {
        openMessageMenu(text, touch = true)
        press("Select text")
    } else {
        val at = nodes().last { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text.startsWith(text) } }.boundsInRoot
        val primary = PointerButtons(isPrimaryPressed = true)
        sendPointerEvent(PointerEventType.Move, at.centerLeft)
        sendPointerEvent(PointerEventType.Press, at.centerLeft + Offset(1f, 0f), buttons = primary)
        for (i in 1..10) {
            sendPointerEvent(PointerEventType.Move, at.centerLeft + Offset((at.width - 2f) * i / 10, 0f), buttons = primary)
            render(clock)
        }
        sendPointerEvent(PointerEventType.Release, at.centerRight - Offset(2f, 0f))
        settle(millis = 200)
    }
    press("Quote")
}

/** The mockup on the left, the render on the right, on a neutral grey, same scale. */
private fun compare(reference: File, render: File, target: File) {
    val left = Image.makeFromEncoded(reference.readBytes())
    val right = Image.makeFromEncoded(render.readBytes())
    val gap = 24
    val surface = Surface.makeRasterN32Premul(left.width + right.width + gap * 3, maxOf(left.height, right.height) + gap * 2)
    val canvas: Canvas = surface.canvas
    canvas.clear(0xFF2A2A2A.toInt())
    canvas.drawImage(left, gap.toFloat(), gap.toFloat())
    canvas.drawImageRect(right, Rect.makeXYWH((left.width + gap * 2).toFloat(), gap.toFloat(), right.width.toFloat(), right.height.toFloat()), Paint())
    target.parentFile.mkdirs()
    target.writeBytes(surface.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)!!.bytes)
}

// The scene is driven by hand: each render gets the current time, so animations advance in real time.
private val ImageComposeScene.clock: Long get() = System.nanoTime()

internal fun ImageComposeScene.settle(millis: Long) {
    val end = System.currentTimeMillis() + millis
    while (System.currentTimeMillis() < end) {
        render(clock)
        Thread.sleep(16)
    }
}

internal fun ImageComposeScene.click(at: Offset) {
    val primary = PointerButtons(isPrimaryPressed = true)
    sendPointerEvent(PointerEventType.Move, at)
    render(clock)
    sendPointerEvent(PointerEventType.Press, at, buttons = primary)
    render(clock)
    sendPointerEvent(PointerEventType.Release, at)
    render(clock)
}

/** Where the chat list shows the chat named [name], which a Mac's top strip can name too. */
internal fun ImageComposeScene.row(name: String) =
    nodes().first { n -> SemanticsActions.CustomActions in n.config && n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == name } }.boundsInRoot

/** Right-clicks a chat in the list, or with [touch] presses and holds it. */
internal fun ImageComposeScene.openRowMenu(name: String, touch: Boolean) = openMenuAt(row(name).center, touch)

/** Moves a finger [points] to the side over a chat in the list, and lifts it with [release]. */
internal fun ImageComposeScene.drag(name: String, points: Float, release: Boolean = false) {
    val from = row(name).center + Offset(if (points < 0) 150 * DENSITY else 0f, 0f)
    sendPointerEvent(PointerEventType.Press, from, type = PointerType.Touch)
    render(clock)
    val steps = 20
    for (i in 1..steps) {
        sendPointerEvent(PointerEventType.Move, from + Offset((points + if (points < 0) -18 else 18) * DENSITY * i / steps, 0f), type = PointerType.Touch)
        settle(millis = 16)
    }
    if (release) sendPointerEvent(PointerEventType.Release, from + Offset((points - 18) * DENSITY, 0f), type = PointerType.Touch)
    settle(millis = 700)
}

/** Moves a finger [points] to the right from the left edge, and keeps it down. */
private fun ImageComposeScene.dragFromEdge(points: Float) {
    val from = Offset(8f * DENSITY, 420f * DENSITY)
    sendPointerEvent(PointerEventType.Press, from, type = PointerType.Touch)
    render(clock)
    val steps = 20
    for (i in 1..steps) {
        sendPointerEvent(PointerEventType.Move, from + Offset(points * DENSITY * i / steps, 0f), type = PointerType.Touch)
        settle(millis = 16)
    }
    settle(millis = 200)
}

/** Right-clicks the message that starts with [text], or with [touch] presses and holds it. */
private fun ImageComposeScene.openMessageMenu(text: String, touch: Boolean) = openMenuAt(message(text).center, touch)

/** Rests the mouse on the message that starts with [text]. */
private fun ImageComposeScene.pointAt(text: String) {
    sendPointerEvent(PointerEventType.Move, message(text).center)
    settle(millis = 500)
}

/** Selects the first [points] of the line of a message that starts with [text], with the mouse. */
private fun ImageComposeScene.selectIn(text: String, points: Float) {
    val from = message(text).topLeft + Offset(2f, 10f) * DENSITY
    val held = PointerButtons(isPrimaryPressed = true)
    sendPointerEvent(PointerEventType.Move, from)
    render(clock)
    sendPointerEvent(PointerEventType.Press, from, buttons = held, button = PointerButton.Primary)
    render(clock)
    val steps = 10
    for (i in 1..steps) {
        sendPointerEvent(PointerEventType.Move, from + Offset(points * DENSITY * i / steps, 0f), buttons = held)
        settle(millis = 16)
    }
    sendPointerEvent(PointerEventType.Release, from + Offset(points * DENSITY, 0f), buttons = PointerButtons(), button = PointerButton.Primary)
    settle(millis = 500)
}

/** Where the message that starts with [text] is. The last one is in the chat; the list beside it can show the same words. */
private fun ImageComposeScene.message(text: String) =
    nodes().last { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text.startsWith(text) } }.boundsInRoot

internal fun ImageComposeScene.openMenuAt(at: Offset, touch: Boolean) {
    if (touch) {
        sendPointerEvent(PointerEventType.Press, at, type = PointerType.Touch)
        settle(millis = 900)
        sendPointerEvent(PointerEventType.Release, at, type = PointerType.Touch)
    } else {
        sendPointerEvent(PointerEventType.Move, at)
        render(clock)
        sendPointerEvent(PointerEventType.Press, at, buttons = PointerButtons(isSecondaryPressed = true), button = PointerButton.Secondary)
        render(clock)
        sendPointerEvent(PointerEventType.Release, at, button = PointerButton.Secondary)
    }
    settle(millis = 700)
}
