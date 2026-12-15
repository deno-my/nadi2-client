package com.nadi2.client.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class SignInServerUiTest {
    private val config = Nadi2Config("https://example.test")
    private val session = SessionManager(SessionTokenStore(InMemorySecureStore()), browser = { null }, defaultConfig = config)

    @Test
    fun aDebugBuildCanChangeTheServer() = runComposeUiTest {
        setContent { Nadi2Theme(formFactor = Nadi2FormFactor.TOUCH) { SignInScreen(session, config, browserSignInAvailable = true, canChangeServer = true) } }
        onNodeWithText("Server: example.test").assertExists()
        onNodeWithText("Change").performClick()
        onNodeWithText("Save").assertExists()
    }

    @Test
    fun aReleaseBuildNamesTheServerWithoutChange() = runComposeUiTest {
        setContent { Nadi2Theme(formFactor = Nadi2FormFactor.TOUCH) { SignInScreen(session, config, browserSignInAvailable = true, canChangeServer = false) } }
        onNodeWithText("Server: example.test").assertExists()
        onNodeWithText("Change").assertDoesNotExist()
    }
}
