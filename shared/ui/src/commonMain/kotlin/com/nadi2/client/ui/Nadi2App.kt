package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.compose.foundation.layout.padding
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.BrowserAuthLauncher
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.data.auth.SocialSignIn
import com.nadi2.client.data.computer.BotComputer
import com.nadi2.client.data.notify.AppNotifications
import com.nadi2.client.data.onboarding.AppApiOnboarding
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.data.prefs.LocalPreferences
import com.nadi2.client.data.settings.AppSettingsStore
import com.nadi2.client.ui.affiliate.SignUpCodeNotice
import com.nadi2.client.ui.components.BrandMark
import com.nadi2.client.ui.components.ConfirmContent
import com.nadi2.client.ui.components.LocalServerHost
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.calls.CallHost
import com.nadi2.client.ui.calls.LocalCalls
import com.nadi2.client.ui.computers.LocalBotComputer
import com.nadi2.client.ui.files.isDeviceInDarkTheme
import com.nadi2.client.ui.haptics.LocalHaptics
import com.nadi2.client.ui.haptics.rememberHaptics
import com.nadi2.client.ui.meetings.LocalMeetings
import com.nadi2.client.ui.meetings.MeetingHost
import com.nadi2.client.ui.meetings.MeetingQuestions
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.app_loading
import com.nadi2.client.ui.resources.billing_two_plans_body
import com.nadi2.client.ui.resources.billing_two_plans_later
import com.nadi2.client.ui.resources.billing_two_plans_manage
import com.nadi2.client.ui.resources.billing_two_plans_title
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource
import com.nadi2.client.ui.updates.LocalAppUpdates
import com.nadi2.client.ui.updates.UpdateDialogs
import com.nadi2.client.ui.updates.UpdateMenuCheck
import com.nadi2.client.ui.updates.UpdateNote

/**
 * What a platform shell gives the shared app: where secrets are kept, how the browser opens for
 * sign-in, and which server to start with.
 */
class Nadi2Environment(
    secureStore: SecureStore,
    browser: BrowserAuthLauncher,
    defaultConfig: Nadi2Config = Nadi2Config(),
    /** Whether sign-in also offers "Continue in browser". Only development builds do. */
    val browserSignInAvailable: Boolean = false,
    /** Apple's and Google's sign-in on this device. */
    val social: SocialSignIn = SocialSignIn.None,
    /** Where this app sells a plan: in the browser, in the device's store, or nowhere. */
    val sale: PlanSale = PlanSale.None,
    /** Small choices kept between launches, such as whether the Mac chat list is open. */
    val preferences: LocalPreferences = InMemoryLocalPreferences(),
    /** System notifications for chat news while the app is in the background. */
    val notifications: AppNotifications = AppNotifications.None,
    /** Menu commands, shortcuts and clicked notifications from the platform shell. */
    val commands: AppCommands = AppCommands(),
    /** Whether sign-in offers another server. Only development builds do. */
    val canChangeServer: Boolean = false,
    /** What the home tells the platform shell. */
    val shell: AppShell = AppShell(),
    /** The app's own updater, with the menu's way to ask it; null where a store updates the app. */
    val updates: UpdateMenuCheck? = null,
    /** This computer for the bots of who is signed in; null where the app cannot offer one. */
    computer: (SessionManager) -> BotComputer? = { null },
    meetings: (SessionManager) -> MeetingHost? = { null },
    calls: (SessionManager) -> CallHost? = { null },
) {
    val session: SessionManager = SessionManager(SessionTokenStore(secureStore), browser, defaultConfig)

    val computer: BotComputer? = computer(session)

    /** Records in-person meetings for as long as the app runs, whatever is open; null where they are not recorded. */
    val meetings: MeetingHost? = meetings(session)

    /** The calls of the app, which go on whatever is open; null where it has none (see `callsOf`). */
    val calls: CallHost? = calls(session)

    /** The theme and language chosen in Settings, kept in [preferences]. */
    val settings: AppSettingsStore = AppSettingsStore(preferences, systemLanguageTag())

    companion object {
        /** Keeps the session in memory only. For the web build and previews. */
        fun inMemory(config: Nadi2Config = Nadi2Config(), notifications: AppNotifications = AppNotifications.None) = Nadi2Environment(
            secureStore = InMemorySecureStore(),
            browser = { null },
            defaultConfig = config,
            notifications = notifications,
        )
    }
}

/** The whole app as one composable, so each platform shell stays a few lines long. */
@Composable
fun Nadi2App(
    environment: Nadi2Environment = remember { Nadi2Environment.inMemory() },
    /** Where a desktop shell draws its menu bar, in the app's language. */
    menu: @Composable () -> Unit = {},
) {
    Nadi2App(
        environment.session,
        environment.browserSignInAvailable,
        environment.preferences,
        environment.settings,
        environment.notifications,
        environment.commands,
        environment.canChangeServer,
        environment.social,
        environment.sale,
        environment.shell,
        environment.updates,
        environment.computer,
        environment.meetings,
        environment.calls,
        menu,
    )
}

/** The whole app on a given session: sign-in while signed out, the home screen once signed in. */
@Composable
fun Nadi2App(
    session: SessionManager,
    browserSignInAvailable: Boolean,
    preferences: LocalPreferences = remember { InMemoryLocalPreferences() },
    settings: AppSettingsStore = remember(preferences) { AppSettingsStore(preferences, systemLanguageTag()) },
    notifications: AppNotifications = AppNotifications.None,
    commands: AppCommands = remember { AppCommands() },
    canChangeServer: Boolean = false,
    social: SocialSignIn = SocialSignIn.None,
    sale: PlanSale = PlanSale.None,
    shell: AppShell = remember { AppShell() },
    updates: UpdateMenuCheck? = null,
    computer: BotComputer? = null,
    meetings: MeetingHost? = null,
    calls: CallHost? = null,
    menu: @Composable () -> Unit = {},
) {
    val keeper = remember(session) { DraftsKeeper() }
    LaunchedEffect(session) { session.restore() }
    LaunchedEffect(session) {
        session.state.collect {
            commands.signedIn = it !is SessionState.SignedOut
            if (it !is SessionState.SignedOut) return@collect
            if (!it.refused) {
                keeper.drop()
                keeper.payouts.drop()
            }
            // The next person to sign in here may have a new account.
            preferences.setBoolean(ONBOARDED, false)
            preferences.setString(LAST_CHAT_KEY, "")
            notifications.signedOut()
        }
    }
    val chosen by settings.settings.collectAsStateWithLifecycle()
    ProvideAppLanguage(chosen.language.tag) {
        menu()
        Nadi2Theme(darkTheme = chosen.appearance.isDark(isDeviceInDarkTheme())) {
            CompositionLocalProvider(LocalHaptics provides rememberHaptics(chosen.haptics), LocalAppShell provides shell) {
                val state by session.state.collectAsStateWithLifecycle()
                Box(Modifier.fillMaxSize().background(Nadi2Theme.colors.background)) {
                    when (val s = state) {
                        SessionState.Loading -> StartingUp()
                        is SessionState.SignedOut -> OwnViewModels { SignInScreen(session, s.config, social, browserSignInAvailable, canChangeServer, preferences) }
                        is SessionState.SignedIn -> key(s) {
                            AiConsentQuestion(session.consent)
                            SignedInApp(session, sale, preferences) { start, purchases ->
                                CompositionLocalProvider(
                                    LocalAppShell provides shell,
                                    LocalAppUpdates provides updates?.updates,
                                    LocalBotComputer provides computer,
                                    LocalMeetings provides meetings,
                                    LocalCalls provides calls,
                                    LocalServerHost provides s.config.host.takeIf { s.config.baseUrl.trimEnd('/') != Nadi2Config.DEFAULT_BASE_URL },
                                ) {
                                    AfterDrafts(keeper, session, s) {
                                        HomeScreen(session, s, settings, preferences = preferences, start = start, notifications = notifications, commands = commands, sale = sale, purchases = purchases, social = social, keeper = keeper)
                                    }
                                }
                            }
                            SignUpCodeNotice(session, preferences, Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(bottom = 88.dp))
                        }
                    }
                    WebLinks(session, commands)
                    meetings?.let { MeetingQuestions(it) }
                    if (updates != null) {
                        // Under the window's strip, where it covers neither the message box nor what was written last.
                        UpdateNote(updates.updates, Modifier.align(Alignment.TopEnd).padding(top = Nadi2Layout.windowStripHeight + Nadi2Spacing.md, end = Nadi2Spacing.lg))
                        UpdateDialogs(updates)
                    }
                }
            }
        }
    }
}

/**
 * A new account's first steps, then [home]. Once an account is through them the app opens at once
 * ([ONBOARDED] on this device, until someone signs in again); until then every start asks the
 * server what is left to do.
 */
@Composable
private fun SignedInApp(session: SessionManager, sale: PlanSale, preferences: LocalPreferences, home: @Composable (HomeStart, purchases: Int) -> Unit) {
    var start by remember { mutableStateOf(HomeStart().takeIf { preferences.boolean(ONBOARDED) == true }) }
    var arrived by remember { mutableIntStateOf(0) }
    if (sale is PlanSale.Store) {
        // A purchase can arrive by itself: one a parent approved, or one the app closed on.
        LaunchedEffect(sale) {
            val api = AppApiOnboarding(session.appTransport())
            sale.store.updates.collect { if (deliverPurchase(api, sale, it) is Nadi2Result.Success) arrived++ }
        }
    }
    val begun = start
    if (begun != null) {
        home(begun, arrived)
    } else {
        OwnViewModels {
            OnboardingScreen(session, sale, arrived, onSpace = { preferences.setString(SPACE_KEY, it) }) { end ->
                if (end.finished) preferences.setBoolean(ONBOARDED, true)
                start = HomeStart(chatWithBot = end.botId)
            }
        }
    }
    if (sale is PlanSale.Store) TwoPlansQuestion(sale)
}

/** Opens [home] once it is known whether what an earlier session left unsent is this account's. That takes no time when nothing was. */
@Composable
private fun AfterDrafts(keeper: DraftsKeeper, session: SessionManager, signedIn: SessionState.SignedIn, home: @Composable () -> Unit) {
    var settled by remember { mutableStateOf(keeper.empty) }
    LaunchedEffect(keeper) {
        keeper.settle(session, signedIn)
        settled = true
    }
    // A new token for the same person is settled within a frame, with nothing to say meanwhile.
    if (settled) home() else if (signedIn.replaces == null) StartingUp()
}

/** After any purchase that left the workspace with two plans, wherever it was made. */
@Composable
private fun TwoPlansQuestion(sale: PlanSale.Store) {
    val asks by sale.twoPlans.collectAsStateWithLifecycle()
    if (!asks) return
    val browser = LocalUriHandler.current
    val close = { sale.twoPlans.value = false }
    Nadi2Dialog(close) {
        TwoPlansContent(
            onManage = {
                close()
                runCatching { browser.openUri(APPLE_SUBSCRIPTIONS) }
            },
            onDismiss = close,
        )
    }
}

/** [onManage] leads to where Apple's subscriptions are cancelled, as the new plan is one. */
@Composable
fun TwoPlansContent(onManage: () -> Unit, onDismiss: () -> Unit) = ConfirmContent(
    stringResource(Res.string.billing_two_plans_title), stringResource(Res.string.billing_two_plans_body), stringResource(Res.string.billing_two_plans_manage),
    onConfirm = onManage, onDismiss = onDismiss,
    dismissLabel = stringResource(Res.string.billing_two_plans_later),
)

/** View models that end with [content], so nothing typed or answered there is left for the next person. */
@Composable
private fun OwnViewModels(content: @Composable () -> Unit) {
    val owner = remember {
        object : ViewModelStoreOwner {
            override val viewModelStore = ViewModelStore()
        }
    }
    DisposableEffect(owner) { onDispose { owner.viewModelStore.clear() } }
    CompositionLocalProvider(LocalViewModelStoreOwner provides owner, content = content)
}

/** The preference that this device's account has been through its first steps. */
internal const val ONBOARDED = "onboarding.done"

/**
 * While the saved sign-in is read at start-up: the brand mark in the middle, named for screen
 * readers, so the app never opens on an empty screen. On the iPhone it continues the launch
 * screen, which shows the same mark on the same background.
 */
@Composable
internal fun StartingUp(modifier: Modifier = Modifier) {
    val label = stringResource(Res.string.app_loading)
    // Centred in the safe area, as the iPhone launch screen centres the same mark, so the hand-over does not move it.
    Box(modifier.fillMaxSize().safeDrawingPadding().semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        BrandMark(if (Nadi2Theme.isDesktop) 52.dp else 72.dp)
    }
}
