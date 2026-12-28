package com.nadi2.client.ui.files

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.thread.ChatFileCache
import com.nadi2.client.data.thread.ChatTarget
import com.nadi2.client.data.thread.MemoryFileCacheDisk
import com.nadi2.client.ui.ChatScreen
import com.nadi2.client.ui.FakeChat
import com.nadi2.client.ui.components.LocalMenuHost
import com.nadi2.client.ui.components.MENU_TAG
import com.nadi2.client.ui.components.MenuHost
import com.nadi2.client.ui.components.MenuLayer
import com.nadi2.client.ui.header
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/** What Copy image, Download and Download all do, and what they say when the system does not do it. */
@OptIn(ExperimentalTestApi::class, InternalComposeUiApi::class)
class PictureActionsUiTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val row = ChatRow(FakeChat.BOT, ChatRow.Kind.BOT, "Trip planner", "", null, "#2A92FE", emptyList(), pinned = false, unread = false)
    private val bytes = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(600, 400, BufferedImage.TYPE_INT_RGB), "png", it) }.toByteArray()

    /** The ids of the pictures the server does not give, from now on. */
    private val gone = mutableSetOf<String>()

    @AfterTest
    fun stop() = scope.cancel()

    private fun fetch(id: String): Nadi2Result<ByteArray> = if (id in gone) Nadi2Result.Failure(Nadi2Error.Network("Not found")) else Nadi2Result.Success(bytes)

    private fun files() = ChatFiles(ChatFileCache(MemoryFileCacheDisk(), { id, _, onChunk -> fetch(id).also { if (it is Nadi2Result.Success) onChunk(bytes, bytes.size) } }))

    /** A chat with one message of [pictures]; without [keeps] the app keeps no files, as on Android and the web. */
    private fun chat(
        pictures: Int = 1, clipboard: PictureClipboard? = FakePictureClipboard(scope), actions: FileActions = FakeFileActions(SaveOutcome.SAVED),
        touch: Boolean = false, keeps: Boolean = true, test: SkikoComposeUiTest.() -> Unit,
    ) = runSkikoComposeUiTest(if (touch) Size(390f, 844f) else Size(1000f, 800f), Density(1f)) {
        val images = (1..pictures).joinToString(",") { """{"kind":"image","artifactId":"art_$it","name":"IMG_$it.png","mimeType":"image/png"}""" }
        val store = FakeChat(listOf("""{"id":"m1","threadId":"t","seq":1,"role":"bot","blocks":[$images],"createdAt":"2026-12-09T10:01:00.000Z"}""")).store(scope).also { it.start() }
        val menus = MenuHost()
        val files = if (keeps) files() else null
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = if (touch) Nadi2FormFactor.TOUCH else Nadi2FormFactor.DESKTOP) {
                CompositionLocalProvider(
                    LocalChatFiles provides files, LocalPictureReader provides PictureReader { id, _ -> fetch(id) }, LocalPictureClipboard provides { clipboard },
                    LocalFileActions provides actions, LocalMenuHost provides menus,
                ) {
                    Box(Modifier.fillMaxSize()) {
                        ChatScreen(store, row.header(), wide = !touch, onBack = {})
                        MenuLayer(menus)
                    }
                }
            }
        }
        waitFor(if (keeps) hasContentDescription("IMG_1.png") else hasText("IMG_1.png"))
        test()
    }

    private fun SkikoComposeUiTest.waitFor(shown: androidx.compose.ui.test.SemanticsMatcher) {
        waitUntil(timeoutMillis = 10_000) { onAllNodes(shown).fetchSemanticsNodes().isNotEmpty() }
        waitForIdle()
    }

    private fun SkikoComposeUiTest.says(notice: String) = waitFor(hasText(notice))

    private fun SkikoComposeUiTest.choose(item: String, of: String = "IMG_1.png") {
        onNodeWithContentDescription(of).performMouseInput { rightClick(center) }
        waitForIdle()
        onNodeWithText(item).performClick()
    }

    private fun SkikoComposeUiTest.downloadAll() {
        onNodeWithContentDescription("IMG_1.png").performMouseInput { moveTo(center) }
        waitForIdle()
        onNodeWithContentDescription("Message options").performClick()
        waitForIdle()
        onNodeWithText("Download all").performClick()
    }

    @Test
    fun copyImageCopiesTheWholeFileOfThatPicture() {
        val clipboard = FakePictureClipboard(scope)
        chat(pictures = 2, clipboard = clipboard) {
            choose("Copy image", of = "IMG_2.png")
            says("Copied")
            assertEquals("IMG_2.png", clipboard.copied?.name)
            assertContentEquals(bytes, clipboard.copied?.bytes)
        }
    }

    @Test
    fun aPhoneCopiesFromTheMenuOfALongPress() {
        val clipboard = FakePictureClipboard(scope)
        chat(clipboard = clipboard, touch = true) {
            onNodeWithContentDescription("IMG_1.png").performTouchInput { longClick(center) }
            waitForIdle()
            onNodeWithText("Copy image").performClick()
            says("Copied")
            assertContentEquals(bytes, clipboard.copied?.bytes)
        }
    }

    @Test
    fun aClipboardThatRefusesSaysSo() = chat(clipboard = FakePictureClipboard(scope, takes = false)) {
        choose("Copy image")
        says("Could not copy the picture.")
    }

    @Test
    fun aPlatformWithoutPicturesOnItsClipboardDoesNotOfferIt() = chat(clipboard = null) {
        onNodeWithContentDescription("IMG_1.png").performMouseInput { rightClick(center) }
        waitForIdle()
        onNodeWithText("Download").assertExists()
        onNodeWithText("Copy image").assertDoesNotExist()
    }

    /** Android and the web show a picture by its name, and read it when it is copied. */
    @Test
    fun aPictureThatIsNotKeptIsReadToBeCopied() {
        val clipboard = FakePictureClipboard(scope)
        chat(clipboard = clipboard, touch = true, keeps = false) {
            onNodeWithText("IMG_1.png").performTouchInput { longClick(center) }
            waitForIdle()
            onNodeWithText("Download").assertDoesNotExist()
            onNodeWithText("Copy image").performClick()
            says("Copied")
            assertContentEquals(bytes, clipboard.copied?.bytes)
        }
    }

    @Test
    fun aPictureThatCannotBeReadToBeCopiedSaysSo() {
        val clipboard = FakePictureClipboard(scope)
        gone += "art_1"
        chat(clipboard = clipboard, touch = true, keeps = false) {
            onNodeWithText("IMG_1.png").performTouchInput { longClick(center) }
            waitForIdle()
            onNodeWithText("Copy image").performClick()
            says("Could not copy the picture.")
            assertNull(clipboard.copied)
        }
    }

    @Test
    fun theViewerCopiesThePictureThatShows() {
        for ((touch, takes) in listOf(false to true, true to true, false to false, true to false)) {
            val clipboard = FakePictureClipboard(scope, takes)
            viewer(touch, clipboard) {
                if (touch) onNodeWithContentDescription("Copy image").performClick() else onNodeWithText("Copy image").performClick()
                says(if (takes) "Copied" else "Could not copy the picture.")
                assertEquals(if (takes) "p2.png" else null, clipboard.copied?.name)
            }
        }
    }

    @Test
    fun theViewerHidesCopyWhereItCannotBeDone() {
        for (touch in listOf(false, true)) viewer(touch, clipboard = null) {
            onNodeWithText("Copy image").assertDoesNotExist()
            onNodeWithContentDescription("Copy image").assertDoesNotExist()
        }
    }

    @Test
    fun theViewerSaysThatPhotosRefused() = viewer(touch = true, FakePictureClipboard(scope), FakeFileActions(SaveOutcome.PHOTOS_DENIED)) {
        onNodeWithContentDescription("Download").performClick()
        says("Allow Nadi Bot to add photos in Settings to save pictures.")
    }

    private fun viewer(touch: Boolean, clipboard: PictureClipboard?, actions: FileActions = FakeFileActions(SaveOutcome.SAVED), test: SkikoComposeUiTest.() -> Unit) =
        runSkikoComposeUiTest(if (touch) Size(390f, 844f) else Size(1200f, 800f), Density(1f)) {
            val files = files()
            val request = ViewerRequest((1..3).map { ViewerImage("art_$it", "p$it.png", "Aina") }, 1, ChatTarget(botId = "b1"))
            setContent {
                Nadi2Theme(darkTheme = false, formFactor = if (touch) Nadi2FormFactor.TOUCH else Nadi2FormFactor.DESKTOP, reduceMotion = true) {
                    CompositionLocalProvider(LocalChatFiles provides files, LocalPictureClipboard provides { clipboard }, LocalFileActions provides actions) {
                        ImageViewer(request, onClose = {})
                    }
                }
            }
            waitFor(hasContentDescription("p2.png"))
            test()
        }

    @Test
    fun downloadSaysHowItEnded() {
        for ((outcome, notice) in listOf(
            SaveOutcome.SAVED to "Saved IMG_1.png",
            SaveOutcome.SAVED_TO_PHOTOS to "Saved to Photos",
            SaveOutcome.PHOTOS_DENIED to "Allow Nadi Bot to add photos in Settings to save pictures.",
            SaveOutcome.FAILED to "Could not save IMG_1.png",
        )) chat(actions = FakeFileActions(outcome)) {
            choose("Download")
            waitFor(hasText(notice, substring = true))
        }
    }

    @Test
    fun downloadAllAsksOnceForAllOfThem() {
        val actions = FakeFileActions(SaveOutcome.SAVED, folder = SaveAllResult(SaveOutcome.SAVED, 3))
        chat(pictures = 3, actions = actions) {
            downloadAll()
            says("Saved 3 pictures")
            assertEquals(listOf(listOf("IMG_1.png", "IMG_2.png", "IMG_3.png")), actions.together)
            assertTrue(actions.saved.isEmpty(), "none is asked for alone")
        }
    }

    @Test
    fun downloadAllSaysNothingWhenNoFolderIsChosen() {
        val actions = FakeFileActions(SaveOutcome.SAVED, folder = SaveAllResult(SaveOutcome.CANCELLED, 0))
        chat(pictures = 3, actions = actions) {
            downloadAll()
            waitUntil(timeoutMillis = 5_000) { actions.together.isNotEmpty() }
            waitForIdle()
            onNodeWithTag(MENU_TAG).assertDoesNotExist()
            assertTrue(onAllNodes(hasText("Saved", substring = true)).fetchSemanticsNodes().isEmpty())
            assertTrue(onAllNodes(hasText("Could not", substring = true)).fetchSemanticsNodes().isEmpty())
        }
    }

    @Test
    fun downloadAllCountsAPictureTheServerNoLongerGives() {
        gone += "art_2"
        val actions = FakeFileActions(SaveOutcome.SAVED, folder = SaveAllResult(SaveOutcome.SAVED, 2))
        chat(pictures = 3, actions = actions) {
            downloadAll()
            says("Saved 2 of 3 pictures. The others could not be saved.")
            assertEquals(listOf(listOf("IMG_1.png", "IMG_3.png")), actions.together)
        }
    }

    @Test
    fun downloadAllOnAPhoneStopsWhenPhotosRefuses() {
        val actions = FakeFileActions(SaveOutcome.PHOTOS_DENIED)
        chat(pictures = 3, actions = actions) {
            downloadAll()
            says("Allow Nadi Bot to add photos in Settings to save pictures.")
            assertEquals(listOf("IMG_1.png"), actions.saved)
        }
    }
}
