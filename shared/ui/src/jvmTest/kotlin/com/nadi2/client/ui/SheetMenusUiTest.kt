package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import com.nadi2.client.ui.components.LocalMenuHost
import com.nadi2.client.ui.components.MENU_LAYER_TAG
import com.nadi2.client.ui.components.MenuHost
import com.nadi2.client.ui.components.MenuItem
import com.nadi2.client.ui.components.MenuLayer
import com.nadi2.client.ui.components.MenuRequest
import com.nadi2.client.ui.components.Nadi2BottomSheet
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.organization.OrganizationHome
import com.nadi2.client.ui.organization.press
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/**
 * Menus opened from inside a phone's bottom sheet. Each item is pressed where it is on the screen, so
 * a menu that is under the sheet is not reached.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class, ExperimentalMaterial3Api::class)
class SheetMenusUiTest {
    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private val phone = Nadi2FormFactor.TOUCH

    private fun ComposeUiTest.more(name: String) {
        onNodeWithContentDescription("More for $name").performScrollTo().performClick()
        waitForIdle()
    }

    private fun ComposeUiTest.menuGone() = waitUntil("the menu closed", 5_000) { onAllNodesWithTag(MENU_LAYER_TAG).fetchSemanticsNodes().isEmpty() }

    @Test
    fun anInvitationsMenuInSettingsIsOverTheSheet() {
        val fake = OrganizationHome("owner")
        fake.home.answer("/organizations/o1/invitations/i1/cancel", OrganizationHome.OK)
        fake.section(phone) {
            press("Members")
            waitFor("mei@example.com")
            more("mei@example.com")
            onNodeWithText("Cancel invitation").performClick()
            waitUntil("the cancel is sent", 5_000) { fake.home.posted.any { "i1" in it.first && "cancel" in it.first } }
            menuGone()
        }
    }

    @Test
    fun aSharedModelsMenuInSettingsIsOverTheSheet() = OrganizationHome("owner").section(phone) {
        waitFor("1 shared connection")
        press("Models", last = true)
        waitFor("House model")
        more("House model")
        onNodeWithText("Remove").performClick()
        waitFor("Remove House model for everyone in the organization?")
    }

    @Test
    fun aSpaceMembersMenuInSettingsIsOverTheSheet() {
        val home = FakeHome()
        home.answer(
            "/spaces/home/members",
            """{"members":[{"userId":"u1","name":"Aina","email":"aina@example.com","role":"owner"},{"userId":"u2","name":"Daniel","email":"daniel@example.com","role":"member"}],"canManage":true,"openInvites":0,"addable":[],"spaceName":"Home"}""",
        )
        home.open(phone, chat = null, shown = "Spaces", destination = Destination.SETTINGS) {
            press("Spaces")
            press("Home", last = true)
            waitFor("Daniel")
            more("Daniel")
            onNodeWithText("Remove from Space").performClick()
            waitFor("Remove Daniel?")
        }
    }

    @Test
    fun aPressBesideAMenuInSettingsOrEscapeClosesTheMenuAlone() = OrganizationHome("owner").section(phone) {
        press("Members")
        waitFor("mei@example.com")
        for (close in listOf<ComposeUiTest.() -> Unit>(
            { onNodeWithTag(MENU_LAYER_TAG).performTouchInput { click(Offset(4f, 4f)) } },
            { onNodeWithTag(MENU_LAYER_TAG).performKeyInput { pressKey(Key.Escape) } },
        )) {
            more("mei@example.com")
            onNodeWithText("Cancel invitation").assertExists()
            close()
            menuGone()
            assertTrue(shows("mei@example.com") && shows("Allowed domains"), "Settings is still on Members")
        }
    }

    @Test
    fun anySheetHasMenusOverIt() = runComposeUiTest {
        var chosen = 0
        var closed = 0
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = phone) {
                val menus = remember { MenuHost() }
                var open by remember { mutableStateOf(true) }
                CompositionLocalProvider(LocalMenuHost provides menus) {
                    Box(Modifier.fillMaxSize()) {
                        if (open) Nadi2BottomSheet({
                            closed++
                            open = false
                        }) {
                            val here = LocalMenuHost.current
                            Text("In the sheet")
                            Nadi2Button("Open", { here.open(MenuRequest("Menu", listOf(MenuItem("Choose") { chosen++ }), Rect(0f, 300f, 100f, 340f))) })
                        }
                        MenuLayer(menus)
                    }
                }
            }
        }
        waitForIdle()
        onNodeWithText("Open").performClick()
        onNodeWithText("Choose").performClick()
        waitForIdle()
        assertEquals(1, chosen)
        onNodeWithText("Open").performClick()
        onNodeWithTag(MENU_LAYER_TAG).performKeyInput { pressKey(Key.Escape) }
        menuGone()
        onNodeWithText("Open").performClick()
        onNodeWithTag(MENU_LAYER_TAG).performTouchInput { click(Offset(4f, 4f)) }
        menuGone()
        assertEquals(0, closed, "the sheet stays")
        onNodeWithText("In the sheet").assertExists()
    }
}
