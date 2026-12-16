package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.settings.AppLanguage
import com.nadi2.client.data.settings.Appearance
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class DesktopSettingsUiTest {
    @Test
    fun generalChangesTheLanguageAndTheTimeZone() = runComposeUiTest {
        var state by mutableStateOf(SettingsUiState(Account("Aina Rahman", "aina@example.com", "nadi2.test", timeZone = "Asia/Tokyo"), Appearance.SYSTEM, AppLanguage.ENGLISH))
        val empty = SettingsPages("", Unit, null) {}
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                Box(Modifier.requiredSize(900.dp, 1000.dp)) {
                    SettingsContent(
                        state, onAppearanceChange = { state = state.copy(appearance = it) }, onLanguageChange = { state = state.copy(language = it) },
                        onTimeZoneChange = { state = state.copy(account = state.account.copy(timeZone = it), zoneFailed = true) }, onSignOut = {}, models = empty, billing = empty,
                    )
                }
            }
        }
        for (name in listOf("Account", "aina@example.com", "Preferences", "Appearance", "Language", "Security", "Password", "Data", "Sign out")) onNodeWithText(name).assertExists()
        // The name, the three ways to sign in, and deleting the account wait for the server.
        assertEquals(5, onAllNodesWithText("Coming soon").fetchSemanticsNodes().size)

        onNodeWithText("Asia/Tokyo").performClick()
        onNodeWithText("Search").assertExists()
        onNode(hasSetTextAction()).performTextInput("kuala")
        onNodeWithText("Asia/Kuala Lumpur").performClick()
        assertEquals("Asia/Kuala_Lumpur", state.account.timeZone)
        onNodeWithText("Could not", substring = true).assertExists()

        onNodeWithText("English").performClick()
        onNodeWithText("Bahasa Melayu").performClick()
        assertEquals(AppLanguage.MALAY, state.language)
    }
}
