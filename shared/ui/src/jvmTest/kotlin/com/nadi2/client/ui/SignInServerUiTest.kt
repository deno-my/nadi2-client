package com.nadi2.client.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.data.auth.SocialSignIn
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class SignInServerUiTest {
    @BeforeTest
    fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun noMain() = Dispatchers.resetMain()

    private val config = Nadi2Config("https://example.test")
    private val session = SessionManager(SessionTokenStore(InMemorySecureStore()), browser = { null }, defaultConfig = config)

    @Test
    fun aDebugBuildCanChangeTheServer() = runComposeUiTest {
        setContent { Nadi2Theme(formFactor = Nadi2FormFactor.TOUCH) { SignInScreen(session, config, SocialSignIn.None, browserSignInAvailable = true, canChangeServer = true) } }
        onNodeWithText("Server: example.test").assertExists()
        onNodeWithText("Change").performClick()
        onNodeWithText("Save").assertExists()
    }

    @Test
    fun aReleaseBuildNamesAnotherServerWithoutChange() = runComposeUiTest {
        setContent { Nadi2Theme(formFactor = Nadi2FormFactor.TOUCH) { SignInScreen(session, config, SocialSignIn.None, browserSignInAvailable = true, canChangeServer = false) } }
        onNodeWithText("Server: example.test").assertExists()
        onNodeWithText("Change").assertDoesNotExist()
    }
}
