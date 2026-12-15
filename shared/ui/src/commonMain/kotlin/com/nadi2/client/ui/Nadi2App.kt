package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.notify.AppNotifications
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.app_loading
import com.nadi2.client.ui.components.BrandMark
import org.jetbrains.compose.resources.stringResource
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.auth.BrowserAuthLauncher
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.data.prefs.LocalPreferences
import com.nadi2.client.data.settings.AppSettingsStore
import com.nadi2.client.ui.theme.Nadi2Theme

/**
 * What a platform shell gives the shared app: where secrets are kept, how the browser opens for
 * sign-in, and which server to start with.
 */
class Nadi2Environment(
    secureStore: SecureStore,
    browser: BrowserAuthLauncher,
    defaultConfig: Nadi2Config = Nadi2Config(),
    /** False where the platform cannot run browser sign-in yet (the web build); the sign-in screen then says so. */
    val browserSignInAvailable: Boolean = true,
    /** Small choices kept between launches, such as whether the Mac chat list is open. */
    val preferences: LocalPreferences = InMemoryLocalPreferences(),
    /** System notifications for chat news while the app is in the background. */
    val notifications: AppNotifications = AppNotifications.None,
    /** Menu commands, shortcuts and clicked notifications from the platform shell. */
    val commands: AppCommands = AppCommands(),
    /** Whether sign-in offers another server. Phone shells turn it off in release builds. */
    val canChangeServer: Boolean = true,
) {
    val session: SessionManager = SessionManager(SessionTokenStore(secureStore), browser, defaultConfig)

    /** The theme and language chosen in Settings, kept in [preferences]. */
    val settings: AppSettingsStore = AppSettingsStore(preferences, systemLanguageTag())

    companion object {
        /** Keeps the session in memory only and has no browser sign-in. For the web build and previews. */
        fun inMemory(config: Nadi2Config = Nadi2Config()) = Nadi2Environment(
            secureStore = InMemorySecureStore(),
            browser = { null },
            defaultConfig = config,
            browserSignInAvailable = false,
        )
    }
}

/** The whole app as one composable, so each platform shell stays a few lines long. */
@Composable
fun Nadi2App(
    environment: Nadi2Environment = remember { Nadi2Environment.inMemory() },
    /** Where a desktop shell draws its menu bar, in the app's language. */
    menu: @Composable (AppMenuLabels) -> Unit = {},
) {
    Nadi2App(
        environment.session,
        environment.browserSignInAvailable,
        environment.preferences,
        environment.settings,
        environment.notifications,
        environment.commands,
        environment.canChangeServer,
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
    canChangeServer: Boolean = true,
    menu: @Composable (AppMenuLabels) -> Unit = {},
) {
    LaunchedEffect(session) { session.restore() }
    val chosen by settings.settings.collectAsStateWithLifecycle()
    ProvideAppLanguage(chosen.language.tag) {
        menu(appMenuLabels())
        Nadi2Theme(darkTheme = chosen.appearance.isDark(isSystemInDarkTheme())) {
            val state by session.state.collectAsStateWithLifecycle()
            Box(Modifier.fillMaxSize().background(Nadi2Theme.colors.background)) {
                when (val s = state) {
                    SessionState.Loading -> StartingUp()
                    is SessionState.SignedOut -> SignInScreen(session, s.config, browserSignInAvailable, canChangeServer)
                    is SessionState.SignedIn -> HomeScreen(session, s, settings, preferences = preferences, notifications = notifications, commands = commands)
                }
            }
        }
    }
}

/**
 * While the saved sign-in is read at start-up: the brand mark in the middle, named for screen
 * readers, so the app never opens on an empty screen. On the iPhone it continues the launch
 * screen, which shows the same mark on the same background.
 */
@Composable
private fun StartingUp(modifier: Modifier = Modifier) {
    val label = stringResource(Res.string.app_loading)
    // Centred in the safe area, as the iPhone launch screen centres the same mark, so the hand-over does not move it.
    Box(modifier.fillMaxSize().safeDrawingPadding().semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        BrandMark(if (Nadi2Theme.isDesktop) 52.dp else 72.dp)
    }
}
