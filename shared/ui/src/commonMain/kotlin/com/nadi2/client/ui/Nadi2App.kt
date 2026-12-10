package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Modifier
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
fun Nadi2App(environment: Nadi2Environment = remember { Nadi2Environment.inMemory() }) {
    Nadi2App(environment.session, environment.browserSignInAvailable, environment.preferences, environment.settings)
}

/** The whole app on a given session: sign-in while signed out, the home screen once signed in. */
@Composable
fun Nadi2App(
    session: SessionManager,
    browserSignInAvailable: Boolean,
    preferences: LocalPreferences = remember { InMemoryLocalPreferences() },
    settings: AppSettingsStore = remember(preferences) { AppSettingsStore(preferences, systemLanguageTag()) },
) {
    LaunchedEffect(session) { session.restore() }
    val chosen by settings.settings.collectAsStateWithLifecycle()
    ProvideAppLanguage(chosen.language.tag) {
        Nadi2Theme(darkTheme = chosen.appearance.isDark(isSystemInDarkTheme())) {
            val state by session.state.collectAsStateWithLifecycle()
            Box(Modifier.fillMaxSize().background(Nadi2Theme.colors.background)) {
                when (val s = state) {
                    SessionState.Loading -> Unit
                    is SessionState.SignedOut -> SignInScreen(session, s.config, browserSignInAvailable)
                    is SessionState.SignedIn -> HomeScreen(session, s, settings, preferences = preferences)
                }
            }
        }
    }
}
