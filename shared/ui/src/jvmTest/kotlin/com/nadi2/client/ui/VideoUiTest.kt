package com.nadi2.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.video.VideoPlayer
import com.nadi2.client.ui.video.VideoStage
import com.nadi2.client.ui.video.clock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private class FakeVideo(override var failed: Boolean = false) : VideoPlayer {
    override val durationMillis = 42_000L
    override var positionMillis = 15_000L
    override var playing = true
    override val aspect = 16f / 9f
    var silent = false
    var rate = 1f

    override fun play() { playing = true }
    override fun pause() { playing = false }
    override fun seek(millis: Long) { positionMillis = millis }
    override fun setMuted(muted: Boolean) { silent = muted }
    override fun setSpeed(speed: Float) { rate = speed }
    override fun close() = Unit

    @Composable
    override fun Picture(modifier: Modifier) = Box(modifier)
}

@OptIn(ExperimentalTestApi::class)
class VideoUiTest {
    private var closed = 0

    private fun ComposeUiTest.show(video: VideoPlayer, form: Nadi2FormFactor = Nadi2FormFactor.DESKTOP) {
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = form, reduceMotion = true) {
                Box(Modifier.fillMaxSize()) { VideoStage("Walk.mp4", video, null, null, onSave = {}, onShare = null, onClose = { closed++ }) }
            }
        }
        mainClock.advanceTimeBy(300)
    }

    @Test
    fun writesTimeAsAPlayerDoes() {
        assertEquals(listOf("0:00", "0:42", "12:05", "1:02:03"), listOf(0L, 42_900L, 725_000L, 3_723_000L).map(::clock))
    }

    @Test
    fun theControlsWorkThePlayer() = runComposeUiTest {
        val video = FakeVideo()
        show(video)
        onNodeWithText("0:15").assertExists()
        onNodeWithText("Download").assertExists()
        onNodeWithText("0:42").assertExists()
        onNodeWithContentDescription("Pause").performClick()
        mainClock.advanceTimeBy(300)
        assertEquals(false, video.playing)
        onNodeWithContentDescription("Play").performClick()
        assertTrue(video.playing)
        onNodeWithContentDescription("Turn sound off").performClick()
        assertTrue(video.silent)
        onNodeWithContentDescription("Speed 1x").performClick()
        assertEquals(1.25f, video.rate)
        onNodeWithContentDescription("Video position").performTouchInput { click(center) }
        assertTrue(video.positionMillis in 20_500..21_500, "${video.positionMillis}")
        onNodeWithContentDescription("Video position").performSemanticsAction(SemanticsActions.SetProgress) { it(1f) }
        assertEquals(42_000L, video.positionMillis)
    }

    @Test
    fun theKeysWorkThePlayer() = runComposeUiTest {
        val video = FakeVideo()
        show(video)
        fun press(key: Key) = onRoot().performKeyInput { pressKey(key) }
        press(Key.Spacebar)
        assertEquals(false, video.playing)
        press(Key.DirectionLeft)
        assertEquals(10_000L, video.positionMillis)
        onNodeWithContentDescription("Full screen").performClick()
        press(Key.Escape)
        onNodeWithContentDescription("Full screen").assertExists()
        assertEquals(0, closed)
        press(Key.Escape)
        assertEquals(1, closed)
    }

    @Test
    fun playAtTheEndStartsAgain() = runComposeUiTest {
        val video = FakeVideo().apply { positionMillis = 42_000; playing = false }
        show(video, Nadi2FormFactor.TOUCH)
        onNodeWithContentDescription("Play").performClick()
        assertEquals(0L, video.positionMillis)
        assertTrue(video.playing)
    }

    @Test
    fun aVideoThatCannotPlaySaysSo() = runComposeUiTest {
        show(FakeVideo(failed = true))
        onNodeWithText("This video cannot be played here.").assertExists()
    }
}
