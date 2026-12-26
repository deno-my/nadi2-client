package com.nadi2.client.ui.computers

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.computers.CloudComputer
import com.nadi2.client.data.computers.ComputersState
import com.nadi2.client.data.computers.DeviceKind
import com.nadi2.client.data.computers.PairedDevice
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.waitFor
import kotlin.test.Test
import kotlin.test.assertEquals

/** The star beside a computer in Settings, Computers: filled on the default, an outline that makes another the default. */
@OptIn(ExperimentalTestApi::class)
class DefaultStarUiTest {
    private val devices = listOf(
        PairedDevice("d1", "Studio MacBook Pro", connected = true, isDefault = true),
        PairedDevice("d2", "Old Mac mini", connected = false),
        PairedDevice("d3", "Office iMac", connected = true),
        PairedDevice("w1", "Chrome on MacBook Pro", DeviceKind.BROWSER),
        PairedDevice("p1", "Aina's iPhone", DeviceKind.PHONE),
    )
    private val cloud = listOf(CloudComputer(computerId = "t1", scope = "team", state = "running", canManage = true))
    private val made = mutableListOf<String>()
    private val opened = mutableListOf<String>()

    private fun lists(form: Nadi2FormFactor, busy: Boolean = false, test: ComposeUiTest.() -> Unit) = runComposeUiTest {
        val actions = DevicesActions(
            canSetBots = true, onRetry = {}, onOpen = { opened += it.id }, onDefault = { made += it.id }, onRemove = {},
            onAccess = { _, _ -> }, onSave = {}, onOpenCloud = { opened += it.key }, onCloud = {},
        )
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = form, reduceMotion = true) {
                Box(Modifier.requiredWidth(if (form == Nadi2FormFactor.DESKTOP) 700.dp else 390.dp)) {
                    Column { DeviceLists(ComputersState(devices, cloud, busy = busy), showsDevices = true, showsCloud = true, actions) }
                }
            }
        }
        test()
    }

    private fun ComposeUiTest.outlineStars() = onAllNodesWithContentDescription("Make default", substring = true)

    @Test
    fun onlyTheDefaultHasAFilledStarWhichIsNoButton() = lists(Nadi2FormFactor.DESKTOP) {
        onAllNodesWithContentDescription("Default for bots").assertCountEquals(1)
        val star = onNodeWithContentDescription("Default for bots")
        star.assertHasNoClickAction()
        // The tooltip's box merges the star into itself, and an image's role stays on the star.
        onNodeWithContentDescription("Default for bots", useUnmergedTree = true).assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Image))
        val row = onNodeWithText("Studio MacBook Pro").getBoundsInRoot()
        val at = star.getBoundsInRoot()
        assertEquals(true, at.top < row.bottom && at.bottom > row.top, "the star is in the row of the default")
        onAllNodesWithContentDescription("Make default Studio MacBook Pro").assertCountEquals(0)
    }

    /** Two: none for the default, the browser, the phone and the hosted computer. */
    @Test
    fun onlyOtherComputersHaveAnOutlineStar() = lists(Nadi2FormFactor.DESKTOP) {
        outlineStars().assertCountEquals(2)
        for (name in listOf("Old Mac mini", "Office iMac")) {
            onNodeWithContentDescription("Make default $name").assertIsEnabled().assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        }
    }

    @Test
    fun theStarsStandInOneColumnBeforeTheMenu() = lists(Nadi2FormFactor.DESKTOP) {
        val filled = onNodeWithContentDescription("Default for bots").getBoundsInRoot()
        val menu = onNodeWithContentDescription("More for Studio MacBook Pro").getBoundsInRoot()
        assertEquals(true, filled.right <= menu.left)
        for (name in listOf("Old Mac mini", "Office iMac")) {
            val outline = onNodeWithContentDescription("Make default $name").getBoundsInRoot()
            assertEquals(filled.left to filled.right, outline.left to outline.right)
        }
    }

    @Test
    fun aPressMakesThatOneTheDefaultOnceAndOpensNothing() = lists(Nadi2FormFactor.DESKTOP) {
        onNodeWithContentDescription("Make default Office iMac").performClick()
        waitForIdle()
        assertEquals(listOf("d3"), made)
        assertEquals(emptyList(), opened)
    }

    @Test
    fun theStarsWaitWhileAChangeIsOnItsWay() = lists(Nadi2FormFactor.DESKTOP, busy = true) {
        for (name in listOf("Old Mac mini", "Office iMac")) onNodeWithContentDescription("Make default $name").assertIsNotEnabled().performClick()
        waitForIdle()
        assertEquals(emptyList(), made)
    }

    @Test
    fun aRestingPointerNamesEachStar() = lists(Nadi2FormFactor.DESKTOP) {
        onNodeWithContentDescription("Make default Office iMac").performMouseInput { moveTo(center) }
        waitFor("Make default")
        onNodeWithContentDescription("Default for bots").performMouseInput { moveTo(center) }
        waitFor("Default for bots")
    }

    @Test
    fun aPhoneShowsTheDefaultOnly() = lists(Nadi2FormFactor.TOUCH) {
        outlineStars().assertCountEquals(0)
        onAllNodesWithContentDescription("Default for bots").assertCountEquals(1)
        onNodeWithContentDescription("Default for bots", useUnmergedTree = true).assertHasNoClickAction().performClick()
        waitForIdle()
        assertEquals(emptyList(), made)
        assertEquals(listOf("d1"), opened)
    }
}
