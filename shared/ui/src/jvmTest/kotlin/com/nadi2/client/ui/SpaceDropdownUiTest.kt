package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.chats.ChatSpace
import com.nadi2.client.ui.components.LocalMenuHost
import com.nadi2.client.ui.components.MENU_LAYER_TAG
import com.nadi2.client.ui.components.MENU_TAG
import com.nadi2.client.ui.components.MenuHost
import com.nadi2.client.ui.components.MenuLayer
import com.nadi2.client.ui.needsyou.NEEDS_YOU_NAME_DOT_TAG
import com.nadi2.client.ui.spaces.saidOfSpaces
import com.nadi2.client.ui.spaces.spaceSwitcher
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

/** The shown Space in the strip of a wide window, and the menu of all of them. */
@OptIn(ExperimentalTestApi::class)
class SpaceDropdownUiTest {
    private val chosen = mutableListOf<String?>()

    private fun space(name: String, unread: Int = 0) = ChatSpace(
        name.lowercase(), name, isCurrent = false,
        rows = List(unread) { ChatRow("$name-$it", ChatRow.Kind.BOT, "Bot", "", null, null, emptyList(), pinned = false, unread = true) },
    )

    private fun ComposeUiTest.show(vararg spaces: ChatSpace, form: Nadi2FormFactor = Nadi2FormFactor.DESKTOP, needing: Set<String> = emptySet(), origins: Map<String, String> = emptyMap()) = setContent {
        Nadi2Theme(darkTheme = false, formFactor = form, reduceMotion = true) {
            val menus = remember { MenuHost() }
            var selected by remember { mutableStateOf(spaces[0].spaceId.takeIf { origins.isEmpty() }) }
            CompositionLocalProvider(LocalMenuHost provides menus) {
                Box(Modifier.size(600.dp, 400.dp)) {
                    SpaceSwitcher(spaces.toList(), selected, Instant.DISTANT_FUTURE, onSelect = { chosen += it; selected = it }, origins = origins, needsYou = { it.spaceId in needing }, inStrip = true)
                    MenuLayer(menus)
                }
            }
        }
    }

    private fun ComposeUiTest.open() {
        onNode(spaceSwitcher).performClick()
        waitForIdle()
    }

    /** What each row says, with a check on the one that is on. */
    private fun ComposeUiTest.rows() = onAllNodes(hasClickAction() and hasAnyAncestor(hasTestTag(MENU_TAG))).fetchSemanticsNodes().map {
        it.config[SemanticsProperties.ContentDescription].single() + if (it.config.getOrNull(SemanticsProperties.Selected) == true) " ✓" else ""
    }

    private fun ComposeUiTest.key(key: Key) {
        onNodeWithTag(MENU_LAYER_TAG).performKeyInput { pressKey(key) }
        waitForIdle()
    }

    private fun ComposeUiTest.blueDots() = onAllNodesWithTag(UNREAD_ELSEWHERE_TAG, useUnmergedTree = true).fetchSemanticsNodes().size

    private fun ComposeUiTest.redDots() = onAllNodesWithTag(NEEDS_YOU_NAME_DOT_TAG, useUnmergedTree = true).fetchSemanticsNodes().size

    @Test
    fun theMenuHasEverySpaceAndShowsTheChosenOne() {
        for (form in Nadi2FormFactor.entries) runComposeUiTest {
            show(space("Personal", 2), space("Work", 4), space("School"), form = form)
            open()
            assertEquals(listOf("Personal, 2 unread ✓", "Work, 4 unread", "School"), rows())
            onNodeWithContentDescription("Work, 4 unread").performClick()
            waitForIdle()
            assertEquals("work", chosen.last())
            assertEquals(emptyList(), rows())
            open()
            assertEquals(listOf("Personal, 2 unread", "Work, 4 unread ✓", "School"), rows())
        }
    }

    @Test
    fun theDotTellsOfOtherSpacesOnly() {
        fun dots(vararg spaces: ChatSpace, needing: Set<String> = emptySet(), said: String): Pair<Int, Int> {
            var found = 0 to 0
            runComposeUiTest {
                show(*spaces, needing = needing)
                assertEquals(said, saidOfSpaces())
                found = blueDots() to redDots()
            }
            return found
        }
        assertEquals(0 to 0, dots(space("Personal", 3), space("Work"), said = "Personal, opens the Spaces menu"))
        assertEquals(1 to 0, dots(space("Personal"), space("Work", 4), said = "Personal, opens the Spaces menu, 4 unread in other Spaces"))
        assertEquals(0 to 0, dots(space("Personal"), space("Work"), needing = setOf("personal"), said = "Personal, opens the Spaces menu"))
        assertEquals(0 to 1, dots(space("Personal"), space("Work", 4), needing = setOf("work"), said = "Personal, opens the Spaces menu, another Space needs you, 4 unread in other Spaces"))
    }

    @Test
    fun aRowSaysThatItsSpaceNeedsYou() = runComposeUiTest {
        show(space("Personal", 2), space("Work"), needing = setOf("personal", "work"))
        open()
        assertEquals(listOf("Personal, needs you, 2 unread ✓", "Work, needs you"), rows())
    }

    @Test
    fun allIsFirstForSeveralOrganizations() = runComposeUiTest {
        show(space("Home", 1), space("Work"), needing = setOf("work"), origins = mapOf("home" to "One", "work" to "Two"))
        assertEquals("All, opens the Spaces menu", saidOfSpaces())
        open()
        assertEquals(listOf("All, needs you, 1 unread ✓", "One, 1 unread", "Two, needs you"), rows())
        onNodeWithContentDescription("Two, needs you").performClick()
        waitForIdle()
        open()
        onNodeWithContentDescription("All, needs you, 1 unread").performClick()
        assertEquals(listOf("work", null), chosen)
    }

    @Test
    fun theKeysChooseAndEscapeCloses() = runComposeUiTest {
        show(space("Personal"), space("Work"), space("School"))
        open()
        key(Key.Escape)
        assertEquals(emptyList(), rows())
        open()
        repeat(2) { key(Key.DirectionDown) }
        key(Key.Enter)
        assertEquals(listOf<String?>("work"), chosen)
        assertEquals(emptyList(), rows())
    }

    @Test
    fun manySpacesScrollAndTheKeysBringEachIntoView() = runComposeUiTest {
        show(*Array(30) { space("Space ${it + 1}") })
        open()
        val menu = onNodeWithTag(MENU_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue(menu.top >= 0f && menu.bottom <= 400f, "$menu")
        assertTrue(runCatching { onNodeWithContentDescription("Space 30").assertIsDisplayed() }.isFailure)
        key(Key.DirectionUp)
        onNodeWithContentDescription("Space 30").assertIsDisplayed()
        key(Key.DirectionDown)
        onNodeWithContentDescription("Space 1").assertIsDisplayed()
    }
}
