package com.nadi2.client.ui.chat

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.rightClick
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.ui.FakeHome
import com.nadi2.client.ui.files.blackScreens
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.waitFor
import com.nadi2.client.ui.waitGone
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** Leaving a picture out of later turns, and marking one that is in the chat. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class PictureUiTest {
    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private fun png() = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(400, 300, BufferedImage.TYPE_INT_RGB), "png", it) }.toByteArray()

    private fun picture(id: String, type: String = "image/png") = """{"kind":"image","artifactId":"$id","mimeType":"$type","name":"$id.png"}"""

    private fun server(mine: String = picture("beach"), theirs: String = picture("map"), without: Set<ServerRoute> = emptySet()) = FakeHome(without).apply {
        answer("/thread", FakeHome.thread("""{"kind":"text","text":"Here is the plan"},$theirs""", FakeHome.message("m2", 2, "user", mine)))
        for (id in listOf("beach", "map")) files[id] = png()
        answer("/thread/skip-image", """{"ok":true}""")
        answer("/artifacts/beach/mark-up", """{"id":"marked","name":"beach-marked.png","mimeType":"image/png","sizeBytes":3}""")
        answer("/artifacts/marked/remove", """{"ok":true}""")
        answer("/thread/send", """{"taskId":"k","runId":"r2","seq":9}""")
    }

    @Test
    fun aPictureOfTheirOwnIsSkippedFromItsMenu() {
        val server = server()
        server.open(Nadi2FormFactor.DESKTOP) {
            waitFor("beach.png")
            onNodeWithContentDescription("beach.png").performMouseInput { rightClick() }
            waitFor("Skip for the model")
            onNodeWithText("Skip for the model").performClick()
            waitFor("beach.png will be skipped in future turns")
            assertEquals(1, server.sentTo("/thread/skip-image").size)
            assertContains(server.sentTo("/thread/skip-image").single(), """"artifactId":"beach"""")
            onNodeWithContentDescription("beach.png").performMouseInput { rightClick() }
            waitFor("Mark picture")
            assertFalse(shows("Skip for the model"), "it is skipped already")
        }
    }

    @Test
    fun aPictureThatCouldNotBeSkippedIsBack() {
        val server = server().apply { answer("/thread/skip-image", """{"code":"CONFLICT","status":409,"message":"It is being read now."}""", 409) }
        server.open(Nadi2FormFactor.TOUCH) {
            waitFor("beach.png")
            onNodeWithContentDescription("beach.png").performTouchInput { longClick() }
            waitFor("Skip for the model")
            onNodeWithText("Skip for the model").performClick()
            waitFor("Could not skip the picture. It is being read now.")
            assertFalse(shows("beach.png will be skipped in future turns"))
        }
    }

    @Test
    fun ofTwoPicturesEachIsSkippedFromItsOwnMenuOnly() = server(mine = """${picture("beach")},${picture("map")},{"kind":"text","text":"Which of these?"}""", theirs = """{"kind":"text","text":"Yes"}""").open(Nadi2FormFactor.DESKTOP) {
        waitFor("Which of these?")
        onNodeWithText("Which of these?").performMouseInput { rightClick() }
        waitFor("Download all")
        assertFalse(shows("Skip for the model"))
        // The first click closes the menu.
        onNodeWithContentDescription("map.png").performClick()
        waitForIdle()
        onNodeWithContentDescription("map.png").performMouseInput { rightClick() }
        waitFor("Skip for the model")
    }

    @Test
    fun aBotsPictureIsMarkedButNotSkipped() = server().open(Nadi2FormFactor.DESKTOP) {
        waitFor("map.png")
        onNodeWithContentDescription("map.png").performMouseInput { rightClick() }
        waitFor("Mark picture")
        assertFalse(shows("Skip for the model"))
    }

    @Test
    fun aServerWithoutTheRoutesOffersNeither() = server(without = setOf(ServerRoute.SKIP_IMAGE, ServerRoute.MARK_UP_IMAGE)).open(Nadi2FormFactor.DESKTOP) {
        waitFor("beach.png")
        onNodeWithContentDescription("beach.png").performMouseInput { rightClick() }
        // The menu is still there, for what needs neither.
        waitFor("Download")
        assertFalse(shows("Mark picture") || shows("Skip for the model"))
        // The first click closes the menu.
        onNodeWithContentDescription("beach.png").performClick()
        waitForIdle()
        assertFalse(shows("Download"))
        onNodeWithContentDescription("beach.png").performClick()
        waitFor("Zoom in")
        assertFalse(shows("Mark picture"))
    }

    @Test
    fun aMovingPictureTakesNoMarks() = server(mine = picture("beach", "image/gif")).open(Nadi2FormFactor.DESKTOP) {
        waitFor("beach.png")
        onNodeWithContentDescription("beach.png").performMouseInput { rightClick() }
        waitFor("Skip for the model")
        assertFalse(shows("Mark picture"))
    }

    private fun ComposeUiTest.mark() {
        waitFor("beach.png")
        onNodeWithContentDescription("beach.png").performClick()
        waitFor("Mark picture")
        (if (onAllText("Mark picture")) onNodeWithText("Mark picture") else onNodeWithContentDescription("Mark picture")).performClick()
        waitFor("Undo")
        waitUntil(timeoutMillis = 10_000) { onAllTag(MARK_CANVAS_TAG) }
    }

    private fun ComposeUiTest.onAllText(text: String) = onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

    private fun ComposeUiTest.onAllTag(tag: String) = onAllNodes(androidx.compose.ui.test.hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()

    private fun ComposeUiTest.drawLine() = onNodeWithTag(MARK_CANVAS_TAG).performMouseInput {
        moveTo(Offset(width * 0.2f, height * 0.2f))
        press()
        moveTo(Offset(width * 0.4f, height * 0.4f))
        moveTo(Offset(width * 0.6f, height * 0.3f))
        release()
    }

    @Test
    fun marksWithANoteAreSentWithThePictureAndItsCopy() {
        val server = server()
        server.open(Nadi2FormFactor.DESKTOP) {
            mark()
            assertTrue(shows("Writer gets the picture, your marks and your notes."))
            drawLine()
            waitFor("Note 1, What should change?")
            onNodeWithText("Send").assertIsNotEnabled()
            onNodeWithContentDescription("Note 1, What should change?").performTextInput("Make this darker")
            onNodeWithText("Send").assertIsEnabled().performClick()
            waitGone("Undo")
            assertTrue(blackScreens.open, "the viewer it was opened from is still there")
            onNodeWithContentDescription("Close").performClick()
            waitUntil(timeoutMillis = 10_000) { !blackScreens.open }
            assertContains(server.sentTo("/artifacts/beach/mark-up").single(), """"kind":"stroke"""")
            val sent = server.sentTo("/thread/send").single()
            assertContains(sent, """"artifactIds":["beach","marked"]""")
            assertContains(sent, "Make this darker")
            assertContains(sent, """"replyToMessageId":"m2"""")
        }
    }

    @Test
    fun aRefusedMessageKeepsTheMarksAndLeavingTakesTheCopyBack() {
        val server = server().apply { answer("/thread/send", """{"code":"BAD_REQUEST","status":400,"message":"No"}""", 400) }
        server.open(Nadi2FormFactor.TOUCH) {
            mark()
            onNodeWithText("Box").performClick()
            onNodeWithTag(MARK_CANVAS_TAG).performTouchInput {
                down(Offset(width * 0.2f, height * 0.2f))
                moveTo(Offset(width * 0.6f, height * 0.6f))
                up()
            }
            waitFor("Note 1, What should change?")
            onNodeWithContentDescription("Note 1, What should change?").performTextInput("Crop to here")
            onNodeWithText("Send").performClick()
            waitFor("Could not send")
            onNodeWithText("Crop to here").assertExists()
            onNodeWithText("Cancel").performClick()
            waitGone("Undo")
            waitUntil(timeoutMillis = 5_000) { server.sentTo("/artifacts/marked/remove").isNotEmpty() }
        }
    }

    @Test
    fun theKeyboardPinsAndUndoTakesTheLastMarkAway() = server().open(Nadi2FormFactor.DESKTOP) {
        mark()
        onNodeWithTag(MARK_CANVAS_TAG).performKeyInput {
            pressKey(Key.DirectionRight)
            pressKey(Key.DirectionRight)
            pressKey(Key.Enter)
        }
        waitFor("Note 1, What should change?")
        drawLine()
        waitFor("Note 2, What should change?")
        onNodeWithContentDescription("Undo").performClick()
        waitGone("Note 2, What should change?")
        assertTrue(shows("Note 1, What should change?"))
        onNodeWithText("Cancel").performClick()
        waitGone("Undo")
    }
}
