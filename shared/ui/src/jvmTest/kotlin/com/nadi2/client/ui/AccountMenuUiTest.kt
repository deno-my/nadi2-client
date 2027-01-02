package com.nadi2.client.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import com.nadi2.client.ui.theme.Nadi2FormFactor
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** The menu at the picture on a computer. Settings is not in it: the gear over it and the app's own menu open that. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class AccountMenuUiTest {
    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private fun server() = FakeHome().apply {
        answer("/me", """{"ticketBoardEnabled":false,"userId":"u","email":"aina@example.com","name":"Aina Rahman","spaceId":"home","needsModel":false,"canChooseHostComputer":false,"sandboxProvider":"","avatarStyle":"robot","billingEnabled":true}""")
    }

    @Test
    fun theMenuHasWhoIsSignedInAndSignOut() = server().open(Nadi2FormFactor.DESKTOP, chat = null) {
        waitFor("Aina Rahman")
        onNodeWithContentDescription("Aina Rahman").performClick()
        waitFor("Sign out")
        waitFor("aina@example.com")
        assertEquals(0, onAllNodesWithText("Settings").fetchSemanticsNodes().size)
        assertEquals(0, onAllNodesWithText("Invite friends").fetchSemanticsNodes().size)
    }

    @Test
    fun theGearAndTheAppsMenuOpenSettings() {
        server().open(Nadi2FormFactor.DESKTOP, chat = null) {
            onNodeWithContentDescription("Settings").performClick()
            waitFor("General")
        }
        val commands = AppCommands()
        server().open(Nadi2FormFactor.DESKTOP, chat = null, commands = commands) {
            commands.send(AppCommand.Settings)
            waitFor("General")
        }
    }
}
