package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.thread.LiveRun
import com.nadi2.client.data.thread.ToolStep
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.ChatRowItem
import com.nadi2.client.ui.components.LocalAvatarClock
import com.nadi2.client.ui.components.WorkingWord
import com.nadi2.client.ui.photo.BotPhotos
import com.nadi2.client.ui.photo.LocalBotPhotos
import com.nadi2.client.ui.theme.LocalReduceMotion
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image

@OptIn(ExperimentalTestApi::class)
class WorkingMarkerUiTest {
    @Test
    fun workingStandsInForTheLastMessageUntilTheBotIsDone() = runComposeUiTest {
        var working by mutableStateOf(true)
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                ChatRowItem("Nadi", "Your plan is ready", "09:40", unread = false, working = working) {}
            }
        }
        onNodeWithText("Working", useUnmergedTree = true).assertExists()
        onNodeWithText("Your plan is ready", useUnmergedTree = true).assertDoesNotExist()

        working = false
        onNodeWithText("Working", useUnmergedTree = true).assertDoesNotExist()
        onNodeWithText("Your plan is ready", useUnmergedTree = true).assertExists()
    }

    @Test
    fun aPinnedBotSaysItIsWorkingToScreenReaders() = runComposeUiTest {
        fun row(id: String, name: String, unread: Boolean, working: Boolean) =
            ChatRow(id, ChatRow.Kind.BOT, name, "", null, "#2A92FE", emptyList(), pinned = true, unread = unread, working = working)
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                Column { PinnedChats(listOf(row("a", "Nadi", unread = false, working = true), row("b", "Writer", unread = true, working = true), row("c", "Travel", unread = false, working = false)), selected = null, onOpenChat = {}) }
            }
        }
        fun says(state: String) = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, state)
        onNodeWithText("Nadi").assert(says("Pinned, working"))
        onNodeWithText("Writer").assert(says("Pinned, unread, working"))
        onNodeWithText("Travel").assert(says("Pinned"))
    }

    /** How many pixels of [content] have the green dot's colour. */
    private fun ComposeUiTest.green(content: @Composable () -> Unit): () -> Int {
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) { Box(Modifier.testTag("shown")) { content() } }
        }
        return {
            waitForIdle()
            val pixels = onNodeWithTag("shown").captureToImage().toPixelMap()
            (0 until pixels.height).sumOf { y -> (0 until pixels.width).count { x -> pixels[x, y] == Color(0xFF3FA266) } }
        }
    }

    @Test
    fun aDrawnBotHasTheDotWhileItWorks() = runComposeUiTest {
        var working by mutableStateOf(false)
        val green = green { BotAvatar("#FF781C", "bot-nadi-225", 36.dp, working = working) }
        assertEquals(0, green())
        working = true
        assertTrue(green() > 10)
        working = false
        assertEquals(0, green())
    }

    @Test
    fun aPhotoBotHasTheSameDot() = runComposeUiTest {
        var working by mutableStateOf(false)
        val (photos, photo) = redPhoto()
        val green = green {
            CompositionLocalProvider(LocalBotPhotos provides photos) { BotAvatar(photo, "bot-nadi-225", 36.dp, working = working) }
        }
        assertEquals(0, green())
        working = true
        assertTrue(green() > 10)
        val pixels = onNodeWithTag("shown").captureToImage().toPixelMap()
        assertEquals(Color.Red, pixels[pixels.width / 2, pixels.height / 2], "the photo is shown, not the drawn body")
    }

    @Test
    fun aPhotoMovesWhileItsBotWorks() = runComposeUiTest {
        var working by mutableStateOf(true)
        var still by mutableStateOf(false)
        var now by mutableLongStateOf(0L)
        val (photos, photo) = redPhoto()
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                CompositionLocalProvider(LocalBotPhotos provides photos, LocalReduceMotion provides still) {
                    key(now) {
                        CompositionLocalProvider(LocalAvatarClock provides { now }) {
                            Box(Modifier.size(48.dp).testTag("shown"), contentAlignment = Alignment.Center) { BotAvatar(photo, "bot-nadi-225", 36.dp, working = working) }
                        }
                    }
                }
            }
        }
        fun at(time: Long): List<Boolean> {
            now = time
            mainClock.advanceTimeBy(500)
            val pixels = onNodeWithTag("shown").captureToImage().toPixelMap()
            return (0 until pixels.height).flatMap { y -> (0 until pixels.width).map { x -> pixels[x, y] == Color.Red } }
        }
        mainClock.autoAdvance = false
        assertNotEquals(at(0), at(900), "half a loop apart")
        still = true
        assertEquals(at(0), at(900), "Reduce Motion holds it still")
        still = false
        working = false
        assertEquals(at(0), at(900), "a resting photo holds still")
    }

    @Test
    fun theDotIsBesideAReplyBeingWritten() = runComposeUiTest {
        var color by mutableStateOf("#FF781C")
        val (photos, photo) = redPhoto()
        val green = green {
            CompositionLocalProvider(LocalBotPhotos provides photos) {
                LiveReply(LiveRun(runId = "r1", botId = "bot-nadi-225"), ChatHeader(title = "Nadi", botColor = color, group = false, avatar = {}), members = emptyMap())
            }
        }
        assertTrue(green() > 10, "a drawn bot")
        color = photo
        assertTrue(green() > 10, "a photo bot")
    }

    @Test
    fun theStepsAreOverTheBotAndTheWordWorking() = runComposeUiTest {
        var text by mutableStateOf("")
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                val run = LiveRun(
                    runId = "r1", botId = "bot-nadi-225", text = text, activity = "Still working on it",
                )
                LiveReply(run, ChatHeader(title = "Nadi", botColor = "#FF781C", group = false, avatar = {}), members = emptyMap(), steps = listOf(ToolStep("Web search", 1, running = 1)))
            }
        }
        val steps = onNodeWithContentDescription("1 step, Web search, Running").getUnclippedBoundsInRoot()
        val word = onNodeWithText("Working").getUnclippedBoundsInRoot()
        assertTrue(steps.bottom <= word.top + 4.dp, "steps $steps over $word")
        assertTrue(steps.left < word.left, "the avatar is before the word, with the steps from the edge")
        onNodeWithText("Still working on it").assertDoesNotExist()

        text = "Here is the plan."
        val bubble = onNodeWithText("Here is the plan.").getUnclippedBoundsInRoot()
        assertTrue(bubble.bottom < onNodeWithText("Working").getUnclippedBoundsInRoot().top)
    }

    @Test
    fun aLightSweepsOverTheWordUnlessMotionIsReduced() = runComposeUiTest {
        var still by mutableStateOf(false)
        var now by mutableLongStateOf(0L)
        mainClock.autoAdvance = false
        setContent {
            Nadi2Theme(darkTheme = true, formFactor = Nadi2FormFactor.DESKTOP, reduceMotion = still) {
                key(now) { CompositionLocalProvider(LocalAvatarClock provides { now }) { Box(Modifier.testTag("shown")) { WorkingWord() } } }
            }
        }
        fun at(time: Long): List<Color> {
            now = time
            mainClock.advanceTimeBy(200)
            val pixels = onNodeWithTag("shown").captureToImage().toPixelMap()
            return (0 until pixels.height).flatMap { y -> (0 until pixels.width).map { x -> pixels[x, y] } }
        }
        assertNotEquals(at(600), at(1_000))
        assertEquals(at(600), at(2_600), "one sweep in two seconds")
        still = true
        assertEquals(at(600), at(1_000))
    }

    @Test
    fun theOpenChatsNameHasTheDotToo() = runComposeUiTest {
        var working by mutableStateOf(false)
        val green = green {
            val row = ChatRow("bot-nadi-225", ChatRow.Kind.BOT, "Nadi", "", null, "#FF781C", emptyList(), pinned = false, unread = false, working = working)
            row.header().avatar(28.dp)
        }
        assertEquals(0, green())
        working = true
        assertTrue(green() > 10)
    }

    /** A bot photo that is all red, already loaded, and the avatar value that names it. */
    private fun redPhoto(): Pair<BotPhotos, String> {
        val image = ImageBitmap(64, 64)
        Canvas(image).drawRect(0f, 0f, 64f, 64f, Paint().apply { color = Color.Red })
        val value = "data:image/png;base64," + Base64.encode(Image.makeFromBitmap(image.asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes)
        val photos = BotPhotos { error("a data URL is not fetched") }
        runBlocking { photos.image(value) }
        return photos to value
    }
}
