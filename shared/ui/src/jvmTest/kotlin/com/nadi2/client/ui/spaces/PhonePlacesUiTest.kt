package com.nadi2.client.ui.spaces

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.Destination
import com.nadi2.client.ui.PagePlaces
import com.nadi2.client.ui.PhonePlaces
import com.nadi2.client.ui.PhonePlacesInOrder
import com.nadi2.client.ui.PhonePlacesRow
import com.nadi2.client.ui.PlacesWithoutPhoneScreen
import com.nadi2.client.ui.phonePlacesOn
import com.nadi2.client.ui.ProvideAppLanguage
import com.nadi2.client.ui.RailItem
import com.nadi2.client.ui.RailTopItems
import com.nadi2.client.ui.placeWidths
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.Nadi2Type
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A phone's row of places: six, or five with a server that does not list pages. */
@OptIn(ExperimentalTestApi::class)
class PhonePlacesUiTest {
    /** [ProvideAppLanguage] sets the language of the whole process. */
    private val locale = Locale.getDefault()

    @AfterTest
    fun restoreLanguage() = Locale.setDefault(locale)

    private val six = mapOf(
        "en" to listOf("Bots", "Pages", "Boards", "Plugins", "Artifacts", "Settings"),
        "ms" to listOf("Bot", "Halaman", "Papan", "Plugin", "Artifak", "Tetapan"),
    )

    private var chosen by mutableStateOf(Destination.CHATS)
    private val pressed = mutableListOf<Destination>()

    private fun row(places: List<RailItem>, width: Int = 393, text: Float = 1f, language: String = "en", test: ComposeUiTest.(density: Float) -> Unit) = runDesktopComposeUiTest(1400, 500) {
        chosen = Destination.CHATS
        // The small iPhones have two pixels to a point, and the others three.
        val density = if (width <= 375) 2f else 3f
        setContent {
            ProvideAppLanguage(language) {
                CompositionLocalProvider(LocalDensity provides Density(density, text)) {
                    Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.TOUCH) {
                        Box(Modifier.requiredWidth(width.dp)) {
                            PhonePlacesRow(chosen, onSelect = { pressed += it; chosen = it }, places = places)
                        }
                    }
                }
            }
        }
        waitForIdle()
        test(density)
    }

    private val tabs = isSelectable() and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)

    private fun ComposeUiTest.tabs(): List<SemanticsNode> = onAllNodes(tabs).fetchSemanticsNodes()

    private fun SemanticsNode.name() = config[SemanticsProperties.Text].single().text

    /** How far the row can scroll, in pixels. */
    private fun ComposeUiTest.scrolls(): Float = onNode(hasScrollAction()).fetchSemanticsNode().config[SemanticsProperties.HorizontalScrollAxisRange].maxValue()

    /** The names drawn in less room than they need. */
    private fun ComposeUiTest.cut(): List<String> = onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes().mapNotNull { node ->
        val drawn = mutableListOf<TextLayoutResult>().also { node.config[SemanticsActions.GetTextLayoutResult].action!!(it) }.single()
        node.name().takeIf { drawn.lineCount != 1 || drawn.multiParagraph.maxIntrinsicWidth > drawn.size.width }
    }

    @Test
    fun theRowHasItsOwnOrderAndOnlyPlacesWithAScreen() {
        val order = listOf(Destination.CHATS, Destination.PAGES, Destination.BOARDS, Destination.CONNECT, Destination.ARTIFACTS, Destination.SPACE_SETTINGS)
        assertEquals(order, PhonePlacesInOrder.map { it.destination })
        assertEquals(emptySet(), PlacesWithoutPhoneScreen)
        assertEquals(order, phonePlacesOn(PagePlaces).map { it.destination })
        assertEquals(order - Destination.PAGES, phonePlacesOn(setOf(Destination.SHARED_PAGES)).map { it.destination })
        // A computer's icon bar keeps its own.
        assertEquals(
            listOf(Destination.CHATS, Destination.PAGES, Destination.ARTIFACTS, Destination.BOARDS, Destination.CONNECT, Destination.USAGE, Destination.SPACE_SETTINGS),
            RailTopItems.map { it.destination },
        )
    }

    @Test
    fun everyNameFitsOnEveryIPhone() {
        for ((language, names) in six) for (places in listOf(phonePlacesOn(emptySet()), PhonePlaces)) for (width in listOf(375, 393, 430)) for (text in listOf(1f, Nadi2Type.MAX_FONT_SCALE)) {
            val case = "$language, ${places.size} places, $width wide, text $text"
            row(places, width, text, language) { density ->
                val seen = places.map { place ->
                    chosen = place.destination
                    waitForIdle()
                    assertEquals(if (places.size == 6) names else names - names[1], tabs().map { it.name() }, case)
                    assertEquals(emptyList(), cut(), "$case, ${place.destination}")
                    assertEquals(0f, scrolls(), "$case, ${place.destination}")
                    tabs().map { it.boundsInRoot }
                }
                assertEquals(1, seen.toSet().size, "$case: choosing a place moves none: $seen")
                val row = seen[0]
                assertTrue(row.all { it.width >= 44 * density && it.height >= 44 * density }, "$case: $row")
                assertTrue(row.first().left >= 0f && row.last().right <= width * density, "$case: $row")
                assertTrue(row.zipWithNext().all { (one, next) -> one.right <= next.left }, "$case: $row")
                if (text == 1f) assertEquals(1, row.map { it.width }.toSet().size, "$case: equally wide: $row")
            }
        }
    }

    @Test
    fun aPressChoosesAPlaceAndAScreenReaderHearsItsName() = row(PhonePlacesInOrder) {
        for ((name, place) in six.getValue("en") zip PhonePlacesInOrder) {
            onNode(tabs and hasText(name)).performClick()
            waitForIdle()
            assertEquals(place.destination, pressed.last())
            for (other in six.getValue("en")) onNode(tabs and hasText(other)).run { if (other == name) assertIsSelected() else assertIsNotSelected() }
        }
        assertEquals(6, pressed.size)
    }

    @Test
    fun whereTheNamesDoNotFitTheRowScrollsToTheChosenPlace() = row(PhonePlacesInOrder, width = 320, text = 2f) { density ->
        assertTrue(scrolls() > 0f)
        assertEquals(emptyList(), cut())
        assertTrue(tabs().last().boundsInRoot.width < 44 * density, "Settings starts out of sight")
        chosen = Destination.SPACE_SETTINGS
        waitForIdle()
        val last = tabs().last()
        assertEquals(last.size.width.toFloat(), last.boundsInRoot.width, 1f, "Settings is in sight")
    }

    @Test
    fun placesAreEquallyWideUntilOneNeedsMore() {
        assertEquals(listOf(60, 60, 60), placeWidths(listOf(50, 60, 44), 180))
        assertEquals(listOf(55, 75, 50), placeWidths(listOf(50, 70, 45), 180))
        assertEquals(listOf(100, 70, 45), placeWidths(listOf(100, 70, 45), 180))
    }
}
