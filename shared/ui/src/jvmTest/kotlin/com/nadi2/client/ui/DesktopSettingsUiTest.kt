package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.AccountSecurity
import com.nadi2.client.data.auth.SubscriptionStore
import com.nadi2.client.data.settings.AppLanguage
import com.nadi2.client.data.settings.Appearance
import com.nadi2.client.data.settings.ChatChoices
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class DesktopSettingsUiTest {
    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    @Test
    fun generalChangesTheTimeZone() = runComposeUiTest {
        var state by mutableStateOf(SettingsUiState(Account("Aina Rahman", "aina@example.com", "nadi2.test", timeZone = "Asia/Tokyo"), Appearance.SYSTEM, AppLanguage.ENGLISH, deviceZone = "Europe/Paris"))
        val empty = SettingsPages("", Unit, null) {}
        val account = account(FakeAccountSettings())
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                Box(Modifier.requiredSize(900.dp, 1000.dp)) {
                    SettingsContent(
                        state, account, onAppearanceChange = { state = state.copy(appearance = it) }, onLanguageChange = { state = state.copy(language = it) },
                        onTimeZoneChange = { state = state.copy(account = state.account.copy(timeZone = it), zoneFailed = true) }, onSignOut = {}, models = empty, billing = empty,
                    )
                }
            }
        }
        for (name in listOf("Account", "aina@example.com", "Preferences", "Security", "Password", "Data", "Sign out")) onNodeWithText(name).assertExists()
        // Only making a passkey waits.
        assertEquals(1, onAllNodesWithText("Coming soon", substring = true).fetchSemanticsNodes().size)

        onNodeWithText("Use Europe/Paris").performClick()
        assertEquals("Europe/Paris", state.account.timeZone)
        onNodeWithText("Use Europe/Paris").assertDoesNotExist()
        onNodeWithText("Europe/Paris").performClick()
        onNodeWithContentDescription("Search").assertExists()
        onNode(hasSetTextAction()).performTextInput("kuala")
        onNodeWithText("Asia/Kuala Lumpur").performClick()
        assertEquals("Asia/Kuala_Lumpur", state.account.timeZone)
        onNodeWithText("Could not", substring = true).assertExists()

        // How the app looks on this computer is on a page of its own.
        onNodeWithText("Language").assertDoesNotExist()
    }

    @Test
    fun appearanceAndLanguageHaveAPageOfTheirOwn() = runComposeUiTest {
        var state by mutableStateOf(SettingsUiState(Account("Aina Rahman", "aina@example.com", "nadi2.test"), Appearance.SYSTEM, AppLanguage.ENGLISH, openPage = SettingsPage.APPEARANCE))
        val empty = SettingsPages("", Unit, null) {}
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                SettingsContent(state, account(FakeAccountSettings()), { state = state.copy(appearance = it) }, { state = state.copy(language = it) }, {}, {}, models = empty, billing = empty)
            }
        }
        onNodeWithText("Dark").performClick()
        assertEquals(Appearance.DARK, state.appearance)
        onNodeWithText("English").performClick()
        onNodeWithText("Bahasa Melayu").performClick()
        assertEquals(AppLanguage.MALAY, state.language)
    }

    @Test
    fun theLicencesOpenUnderTheVersionAndGoBack() = runComposeUiTest {
        var state by mutableStateOf(SettingsUiState(Account("Aina Rahman", "aina@example.com", "nadi2.test")))
        val empty = SettingsPages("", Unit, null) {}
        val account = account(FakeAccountSettings())
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                Box(Modifier.requiredSize(900.dp, 768.dp)) {
                    SettingsContent(state, account, {}, {}, {}, {}, models = empty, billing = empty, onLicences = { state = state.copy(generalPage = if (it) GeneralPage.LICENCES else null) })
                }
            }
        }
        onNodeWithText("Licences").performScrollTo().performClick()
        for (part in listOf("Botijo", BOTIJO_COPYRIGHT) + MIT_LICENSE) onNodeWithText(part).assertExists()
        onNodeWithContentDescription("Back").performClick()
        onNodeWithText("Preferences").assertExists()
    }

    @Test
    fun theChatSwitchesChange() = runComposeUiTest {
        var state by mutableStateOf(SettingsUiState(Account("Aina Rahman", "aina@example.com", "nadi2.test")))
        val empty = SettingsPages("", Unit, null) {}
        val account = account(FakeAccountSettings())
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                Box(Modifier.requiredSize(900.dp, 1000.dp)) {
                    SettingsContent(state, account, {}, {}, {}, {}, models = empty, billing = empty, onChatChange = { state = state.copy(chat = it) })
                }
            }
        }
        for (name in listOf("Send with Enter", "Model picker in chat", "Stream replies", "Show tool activity and thinking", "Load web images automatically")) onNodeWithText(name).assertExists()
        for (i in 0 until 5) onAllNodes(isToggleable())[i].performScrollTo().performClick()
        assertEquals(ChatChoices(enterSends = false, modelPicker = false, streamReplies = false, toolActivity = false, webImages = false), state.chat)
    }

    @Test
    fun theAccountIsChangedAndDeletedInItsPlace() = runComposeUiTest {
        val api = FakeAccountSettings(store = SubscriptionStore.APP_STORE)
        val model = account(api)
        val empty = SettingsPages("", Unit, null) {}
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                Box(Modifier.requiredSize(900.dp, 768.dp)) {
                    SettingsContent(SettingsUiState(Account("Aina Rahman", "aina@example.com", "nadi2.test")), model, {}, {}, {}, {}, models = empty, billing = empty)
                }
            }
        }
        onNodeWithText("Edit").performClick()
        onNodeWithContentDescription("Name").performTextReplacement("Aina R.")
        onNodeWithText("Save").performClick()

        onNodeWithText("Change password").performScrollTo().performClick()
        onNodeWithContentDescription("Current password").performTextInput("old password")
        onNodeWithContentDescription("New password").performTextInput("new password")
        onNodeWithContentDescription("Confirm password").performTextInput("new passwort")
        onNodeWithText("Save").performScrollTo().performClick()
        onNodeWithText("Passwords do not match").assertExists()
        onNodeWithText("Cancel").performScrollTo().performClick()

        onNodeWithContentDescription("Delete Aina's iPhone").performScrollTo().performClick()
        onNodeWithText("Delete “Aina's iPhone”?").assertExists()
        onAllNodesWithText("Delete")[1].performClick()
        onNodeWithText("Aina's iPhone").assertDoesNotExist()

        onNodeWithText("Delete").performScrollTo().performClick()
        onNodeWithText("This permanently deletes your account, bots", substring = true).assertExists()
        onNodeWithText("Your App Store subscription keeps billing until you cancel it. Cancel it first in Settings › Apple Account › Subscriptions.").assertExists()
        onAllNodesWithText("Delete account")[1].assertIsNotEnabled()
        onNodeWithContentDescription("Current password").performTextInput("secret")
        onAllNodesWithText("Delete account")[1].performScrollTo().performClick()
        assertEquals(listOf("name Aina R.", "remove k1", "delete with password secret"), api.done)
    }

    @Test
    fun anAccountWithAPasswordAsksForNothingButThePassword() = runComposeUiTest {
        val api = FakeAccountSettings()
        showAccount(api)
        onNodeWithText("Delete").performScrollTo().performClick()
        onNodeWithContentDescription("Current password").assertExists()
        for (absent in listOf("Send deletion code", "Sign in again", "Send a new code")) onNodeWithText(absent).assertDoesNotExist()
        onNodeWithContentDescription("Deletion code").assertDoesNotExist()
    }

    @Test
    fun anAccountWithoutAPasswordSendsACodeBeforeItAsksForIt() = runComposeUiTest {
        val api = FakeAccountSettings(security = Nadi2Result.Success(AccountSecurity(hasPassword = false, linkedProviderIds = listOf("google", "apple"), emailDeletion = true)))
        showAccount(api)
        onNodeWithText("Delete").performScrollTo().performClick()
        onNodeWithText("Send deletion code").assertExists()
        // This app has no way to sign in again for the deletion, so no such button, and no field before the code is sent.
        onNodeWithText("Sign in again").assertDoesNotExist()
        onNodeWithContentDescription("Current password").assertDoesNotExist()
        onNodeWithContentDescription("Deletion code").assertDoesNotExist()
        onAllNodesWithText("Delete account")[1].assertIsNotEnabled()

        onNodeWithText("Send deletion code").performScrollTo().performClick()
        onNodeWithContentDescription("Deletion code").performTextInput(" 123456 ")
        // Same button and same words after it was sent, as on the web.
        onNodeWithText("Send deletion code").assertExists()
        onNodeWithText("Send a new code").assertDoesNotExist()
        onNodeWithText("Sent to", substring = true).assertDoesNotExist()
        onAllNodesWithText("Delete account")[1].performScrollTo().performClick()
        assertEquals(listOf("code", "delete with code 123456"), api.done)
    }

    @Test
    fun anAccountWithNoWayToEmailACodeOffersNoCodeButton() = runComposeUiTest {
        showAccount(FakeAccountSettings(security = Nadi2Result.Success(AccountSecurity(hasPassword = false, emailDeletion = false))))
        onNodeWithText("Delete").performScrollTo().performClick()
        onNodeWithText("Send deletion code").assertDoesNotExist()
        onNodeWithContentDescription("Deletion code").assertDoesNotExist()
        onAllNodesWithText("Delete account")[1].assertIsNotEnabled()
    }

    private fun ComposeUiTest.showAccount(api: FakeAccountSettings) {
        val model = account(api)
        val empty = SettingsPages("", Unit, null) {}
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                Box(Modifier.requiredSize(900.dp, 768.dp)) {
                    SettingsContent(SettingsUiState(Account("Aina Rahman", "aina@example.com", "nadi2.test")), model, {}, {}, {}, {}, models = empty, billing = empty)
                }
            }
        }
    }

    private fun account(api: FakeAccountSettings) =
        AccountViewModel(api, { emptySet() }, { Nadi2Result.Success(null) }, {}, {}, {}, scope = CoroutineScope(Dispatchers.Unconfined)).also { it.load() }
}
