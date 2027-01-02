package com.nadi2.client.ui.spaces

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.pressKey
import com.nadi2.client.ui.FakeHome
import com.nadi2.client.ui.components.MENU_LAYER_TAG
import com.nadi2.client.ui.components.MENU_TAG
import java.awt.EventQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.coroutines.CoroutineContext
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Runnable

/**
 * The home of a person in the Spaces called [names], the first of them the one the server opens
 * when none is named. Each has one bot, called after it ("Work bot"), but for those in [empty]. The
 * bots of those in [unread] have something new, and those of [waiting] ask the person something.
 */
internal fun FakeHome.hasSpaces(vararg names: String, empty: Set<String> = emptySet(), unread: Set<String> = emptySet(), waiting: Set<String> = emptySet()) {
    fun bot(name: String) = FakeHome.bot("${idOf(name)}-bot", "$name bot").replace("\"spaceId\":\"home\"", "\"spaceId\":\"${idOf(name)}\"")
        .let { if (name in unread) it.replace("\"unread\":false", "\"unread\":true") else it }
        .let { if (name in waiting) it.replace("\"idle\"", "\"waiting_input\"") else it }
    val spaces = names.mapIndexed { at, name ->
        val bots = if (name in empty) "" else bot(name)
        """{"id":"${idOf(name)}","name":"$name","isDefault":${at == 0},"hasContent":${name !in empty},"hasGuests":false,"groups":[],"externalConversations":[],"botSections":[],"bots":[$bots]}"""
    }
    answer("/spaces", """{"current":{"id":"${idOf(names[0])}","name":"${names[0]}","bots":[],"groups":[],"externalConversations":[],"botSections":[]},"spaces":[${spaces.joinToString(",")}]}""")
}

/** The id [hasSpaces] gives the Space called [name]. */
internal fun idOf(name: String) = name.lowercase().replace(' ', '-')

/** An answer that waits until the test lets it go. */
internal class Held(private val body: String) : (String) -> Pair<Int, String> {
    private val gate = CountDownLatch(1)

    override fun invoke(sent: String): Pair<Int, String> {
        gate.await(20, TimeUnit.SECONDS)
        return 200 to body
    }

    fun letGo() = gate.countDown()
}

/** One main thread, as the app has: an answer that comes while the page is drawn waits for it. */
internal object OneMainThread : CoroutineDispatcher() {
    override fun dispatch(context: CoroutineContext, block: Runnable) = EventQueue.invokeLater(block)
}

/** What says the shown Space, and opens the menu of the others. */
internal val spaceSwitcher: SemanticsMatcher = hasContentDescription(", opens the Spaces menu", substring = true)

/** What the name on top says. */
internal fun ComposeUiTest.saidOfSpaces(): String = onNode(spaceSwitcher).fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single()

/** The shown Space is the one called [name]. */
internal fun ComposeUiTest.assertSpaceShown(name: String) = assertTrue(saidOfSpaces().startsWith("$name, opens the Spaces menu"), saidOfSpaces())

/** What the menu of the Spaces says of each, read by opening and closing it. */
internal fun ComposeUiTest.saidOfEachSpace(): List<String> {
    onNode(spaceSwitcher).performClick()
    waitForIdle()
    val rows = onAllNodes(hasClickAction() and hasAnyAncestor(hasTestTag(MENU_TAG))).fetchSemanticsNodes().map { it.config[SemanticsProperties.ContentDescription].single() }
    onNodeWithTag(MENU_LAYER_TAG).performKeyInput { pressKey(Key.Escape) }
    waitForIdle()
    return rows
}

/** Chooses the Space called [name], from the menu under the shown one's name. */
internal fun ComposeUiTest.chooseSpace(name: String) {
    onNode(spaceSwitcher).performClick()
    waitForIdle()
    onNode(hasContentDescription(name) and hasClickAction() and hasAnyAncestor(hasTestTag(MENU_TAG))).performScrollTo().performClick()
    waitForIdle()
}

/** Opens the search in a phone's top bar, whose button is called [words]. */
internal fun ComposeUiTest.openSearch(words: String) {
    onNode(hasContentDescription(words) and hasClickAction() and !hasSetTextAction()).performClick()
    waitForIdle()
}
