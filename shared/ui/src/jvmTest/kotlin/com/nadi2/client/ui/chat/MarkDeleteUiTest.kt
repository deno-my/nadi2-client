package com.nadi2.client.ui.chat

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.thread.MarkPoint
import com.nadi2.client.data.thread.PictureMark
import com.nadi2.client.data.thread.PictureMarks
import com.nadi2.client.ui.files.Held
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.waitFor
import com.nadi2.client.ui.waitGone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred

/** The button beside each note, which deletes that mark. */
@OptIn(ExperimentalTestApi::class)
class MarkDeleteUiTest {
    private val host = MarkHost()
    private var sent: PictureMarks? = null

    private fun ComposeUiTest.open(marks: PictureMarks = PictureMarks(), form: Nadi2FormFactor = Nadi2FormFactor.TOUCH, answer: suspend () -> MarkProblem? = { null }) {
        setContent { Nadi2Theme(darkTheme = false, formFactor = form) { MarkPictureLayer(host) } }
        host.open(
            MarkRequest("one.png", gets = "Nadi", marks = marks, cached = { Held(ImageBitmap(400, 300)) {} }, load = { null }) { _, all, _ ->
                sent = all
                answer()
            },
        )
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag(MARK_CANVAS_TAG)).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun field(n: Int) = hasContentDescription("Note $n, What should change?") and hasSetTextAction()

    private fun ComposeUiTest.pin(n: Int, x: Float, note: String) {
        onNodeWithText("Pin").performClick()
        onNodeWithTag(MARK_CANVAS_TAG).performTouchInput { click(Offset(width * x, height * 0.5f)) }
        waitUntil(timeoutMillis = 10_000) { onAllNodes(field(n)).fetchSemanticsNodes().isNotEmpty() }
        write(n, note)
    }

    private fun ComposeUiTest.write(n: Int, text: String) {
        onNode(field(n)).performScrollTo().performTextInput(text)
        waitForIdle()
    }

    private fun ComposeUiTest.three() {
        pin(1, 0.2f, "One")
        pin(2, 0.5f, "Two")
        pin(3, 0.8f, "Three")
    }

    private fun ComposeUiTest.deleteButton(n: Int): SemanticsNodeInteraction = onNodeWithContentDescription("Delete mark $n")

    private fun ComposeUiTest.delete(n: Int) {
        deleteButton(n).performScrollTo().performClick()
        waitForIdle()
    }

    /** What the rows show, from the first. */
    private fun ComposeUiTest.rows(): List<String> = onAllNodes(hasSetTextAction()).fetchSemanticsNodes().mapIndexed { i, node ->
        assertEquals("Note ${i + 1}, What should change?", node.config[SemanticsProperties.ContentDescription].single())
        node.config.getOrNull(SemanticsProperties.EditableText)?.text.orEmpty()
    }

    private fun ComposeUiTest.send(): PictureMarks {
        onNodeWithText("Send").performClick()
        waitUntil(timeoutMillis = 10_000) { sent != null }
        return sent!!
    }

    private fun PictureMarks.places() = all.map { (it.mark.anchor.x * 10 + 0.5f).toInt() }

    private fun deleted(n: Int, notes: List<String>, message: String, places: List<Int>) = runComposeUiTest {
        open()
        three()
        delete(n)
        assertEquals(notes, rows())
        assertFalse(shows("Delete mark 3"))
        val marks = send()
        assertEquals(message, marks.message())
        assertEquals(places, marks.places())
    }

    @Test
    fun theFirstMark() = deleted(1, listOf("Two", "Three"), "1. Two\n2. Three", listOf(5, 8))

    @Test
    fun aMiddleMark() = deleted(2, listOf("One", "Three"), "1. One\n2. Three", listOf(2, 8))

    @Test
    fun theLastMark() = deleted(3, listOf("One", "Two"), "1. One\n2. Two", listOf(2, 5))

    @Test
    fun theOnlyMark() = runComposeUiTest {
        open()
        pin(1, 0.5f, "One")
        delete(1)
        assertTrue(shows("Draw on the picture, then write what you mean."))
        assertEquals(emptyList(), rows())
        onNodeWithText("Send").assertIsNotEnabled()
        onNodeWithContentDescription("Undo").assertIsNotEnabled()
    }

    @Test
    fun whatIsTypedAfterwardsGoesToItsOwnMark() = runComposeUiTest {
        open()
        three()
        delete(1)
        write(2, " more")
        assertEquals(listOf("Two", "Three more"), rows())
        assertEquals("1. Two\n2. Three more", send().message())
    }

    @Test
    fun aNewMarkAfterOneIsDeleted() = runComposeUiTest {
        open()
        three()
        delete(2)
        pin(3, 0.4f, "Four")
        assertEquals(listOf("One", "Three", "Four"), rows())
        val marks = send()
        assertEquals("1. One\n2. Three\n3. Four", marks.message())
        assertEquals(listOf(2, 8, 4), marks.places())
    }

    @Test
    fun aNewMarkInPlaceOfTheLastStartsEmpty() = runComposeUiTest {
        open()
        three()
        delete(3)
        pin(3, 0.8f, "")
        assertEquals(listOf("One", "Two", ""), rows())
    }

    @Test
    fun undoTakesTheNewestLeftAndBringsNothingBack() = runComposeUiTest {
        open()
        three()
        delete(2)
        onNodeWithContentDescription("Undo").performClick()
        waitForIdle()
        assertEquals(listOf("One"), rows())
        assertEquals("1. One", send().message())
    }

    @Test
    fun aFullPictureHasRoomAgain() = runComposeUiTest {
        var marks = PictureMarks()
        repeat(PictureMarks.MAX) { marks = marks.plus(PictureMark.Pin(MarkPoint(0.5f, 0.5f))).withNote(it, "n${it + 1}") }
        open(marks)
        onNodeWithTag(MARK_CANVAS_TAG).performTouchInput { swipeAcross() }
        waitFor("A picture can have 20 marks.")
        delete(2)
        waitGone("A picture can have 20 marks.")
        assertEquals((1..20).filter { it != 2 }.map { "n$it" }, rows())
        pin(20, 0.2f, "new")
        assertFalse(shows("A picture can have 20 marks."))
        assertEquals("n1" to "new", send().all.let { it.first().note to it.last().note })
    }

    private fun TouchInjectionScope.swipeAcross() {
        down(Offset(width * 0.2f, height * 0.2f))
        moveTo(Offset(width * 0.6f, height * 0.6f))
        up()
    }

    @Test
    fun notWhileItIsSent() = runComposeUiTest {
        val answer = CompletableDeferred<MarkProblem?>()
        open { answer.await() }
        three()
        send()
        deleteButton(2).assertIsNotEnabled()
        answer.complete(MarkProblem.NOT_SENT)
        waitFor("Could not send")
        delete(2)
        assertEquals(listOf("One", "Three"), rows())
    }

    @Test
    fun theButtonIsLargeEnoughAndTheRowNoTaller() {
        for ((form, button, row) in listOf(Triple(Nadi2FormFactor.TOUCH, 44.dp, 44.dp), Triple(Nadi2FormFactor.DESKTOP, 28.dp, 36.dp))) runComposeUiTest {
            open(PictureMarks().plus(PictureMark.Pin(MarkPoint(0.2f, 0.2f))).plus(PictureMark.Pin(MarkPoint(0.8f, 0.8f))), form)
            val (first, second) = (1..2).map { deleteButton(it).fetchSemanticsNode() }
            with(density) {
                assertTrue(first.size.width >= button.roundToPx() && first.size.height >= button.roundToPx(), "$form: ${first.size}")
                val gap = if (form == Nadi2FormFactor.TOUCH) 8.dp else 12.dp
                assertEquals((row + gap).toPx(), second.positionInRoot.y - first.positionInRoot.y, 1f, "$form")
            }
            assertTrue(SemanticsActions.OnClick in first.config)
        }
    }

    @Test
    fun theKeysStillWorkOnAComputer() = runComposeUiTest {
        open(form = Nadi2FormFactor.DESKTOP)
        three()
        deleteButton(2).performMouseInput { click() }
        waitForIdle()
        assertEquals(listOf("One", "Three"), rows())
        onRoot().performKeyInput { pressKey(Key.Escape) }
        waitForIdle()
        assertNull(host.request)
    }
}
