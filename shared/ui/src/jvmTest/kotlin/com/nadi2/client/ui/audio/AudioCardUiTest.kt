package com.nadi2.client.ui.audio

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.thread.ChatFileCache
import com.nadi2.client.data.thread.ChatTarget
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.voice.MicrophoneTurn
import com.nadi2.client.data.voice.MicrophoneUser
import com.nadi2.client.ui.FileOrVideoCard
import com.nadi2.client.ui.chatSwipes
import com.nadi2.client.ui.components.onLongPress
import com.nadi2.client.ui.files.ChatFileHost
import com.nadi2.client.ui.files.ChatFiles
import com.nadi2.client.ui.files.JvmFileCacheDisk
import com.nadi2.client.ui.files.LocalChatFileHost
import com.nadi2.client.ui.files.LocalChatFiles
import com.nadi2.client.ui.rememberChatSwipe
import com.nadi2.client.ui.speech.LocalSpeechSpeed
import com.nadi2.client.ui.speech.SpeechSpeed
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.video.LocalVideoHost
import com.nadi2.client.ui.video.MacVideo
import com.nadi2.client.ui.video.VideoHost
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class AudioCardUiTest {
    private val target = ChatTarget(botId = "b1")
    private val mp3 = MessagePart.File("art_voice", "launch-voiceover.mp3", "audio/mpeg", 1_363_149)

    private fun ComposeUiTest.view(
        status: ClipStatus,
        started: Boolean = false,
        dark: Boolean = true,
        onToggle: () -> Unit = {},
        onSeek: (Long) -> Unit = {},
        form: Nadi2FormFactor = Nadi2FormFactor.DESKTOP,
    ) = setContent {
        Nadi2Theme(darkTheme = dark, formFactor = form) {
            Box(Modifier.padding(16.dp)) {
                AudioCardView(
                    "launch-voiceover.mp3", "MP3, 1.3 MB", status, started, positionMillis = 32_000, durationMillis = 84_000, saving = false,
                    onToggle = onToggle, onSeek = onSeek, onDownload = {},
                )
            }
        }
    }

    @Test
    fun beforeItPlaysItHasAPlayButtonTheNameTheKindAndSizeAndDownload() = runComposeUiTest {
        var toggled = 0
        view(ClipStatus.READY, onToggle = { toggled++ })
        onNodeWithText("launch-voiceover.mp3").assertExists()
        onNodeWithText("MP3, 1.3 MB").assertExists()
        onNodeWithContentDescription("Download launch-voiceover.mp3").assertExists()
        onNodeWithTag(AUDIO_BAR_TAG).assertDoesNotExist()
        onNodeWithContentDescription("Play launch-voiceover.mp3").performClick()
        assertEquals(1, toggled)
    }

    @Test
    fun playingItHasPauseTheBarAndTheTimes() = runComposeUiTest {
        view(ClipStatus.PLAYING, started = true)
        onNodeWithContentDescription("Pause launch-voiceover.mp3").assertExists()
        onNodeWithText("0:32").assertExists()
        onNodeWithText("1:24").assertExists()
        onNodeWithText("MP3, 1.3 MB").assertDoesNotExist()
        onNodeWithContentDescription("Position").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "0:32 of 1:24"))
    }

    @Test
    fun pausedItShowsPlayAndKeepsTheBar() = runComposeUiTest {
        view(ClipStatus.PAUSED, started = true)
        onNodeWithContentDescription("Play launch-voiceover.mp3").assertExists()
        onNodeWithTag(AUDIO_BAR_TAG).assertExists()
    }

    /** The bar ends where the download begins, with the card's usual gap and nothing between. */
    @Test
    fun theBarHasTheRoomUpToTheDownload() {
        for (form in Nadi2FormFactor.entries) runComposeUiTest {
            view(ClipStatus.PLAYING, started = true, form = form)
            val play = onNodeWithTag(AUDIO_PLAY_TAG).getUnclippedBoundsInRoot()
            val bar = onNodeWithTag(AUDIO_BAR_TAG).getUnclippedBoundsInRoot()
            val download = onNodeWithContentDescription("Download launch-voiceover.mp3").getUnclippedBoundsInRoot()
            assertEquals(12f, (bar.left - play.right).value, 0.6f, "$form")
            assertEquals(12f, (download.left - bar.right).value, 0.6f, "$form")
        }
    }

    @Test
    fun loadingShowsASpinnerInThePlayButton() = runComposeUiTest {
        view(ClipStatus.LOADING)
        onNodeWithContentDescription("Loading launch-voiceover.mp3").assertExists()
    }

    @Test
    fun aFailureSaysSoInRedAndLeavesPlayAndDownload() = runComposeUiTest {
        view(ClipStatus.FAILED)
        val line = onNodeWithText("Could not play this file.", useUnmergedTree = true)
        line.assertExists()
        onNodeWithContentDescription("Play launch-voiceover.mp3").assertExists()
        onNodeWithContentDescription("Download launch-voiceover.mp3").assertExists()
        val pixels = line.captureToImage().toPixelMap()
        val red = (0 until pixels.width).flatMap { x -> (0 until pixels.height).map { y -> pixels[x, y] } }.any { it.red > 0.8f && it.green < 0.5f && it.blue < 0.5f }
        assertTrue(red, "the line is red")
    }

    @Test
    fun aClickOnTheBarJumpsAndADragJumpsOnceWhereItIsLetGo() = runComposeUiTest {
        val seeks = mutableListOf<Long>()
        view(ClipStatus.PLAYING, started = true, onSeek = { seeks += it })
        val bar = onNodeWithTag(AUDIO_BAR_TAG)
        bar.performMouseInput { click(centerLeft.copy(x = width * 0.75f)) }
        assertEquals(63_000.0, seeks.single().toDouble(), 900.0)
        seeks.clear()
        bar.performTouchInput { swipeRight(startX = width * 0.1f, endX = width * 0.5f, durationMillis = 300) }
        assertEquals(42_000.0, seeks.single().toDouble(), 900.0)
        seeks.clear()
        // A screen reader sets it too.
        bar.performSemanticsAction(SemanticsActions.SetProgress) { it(0.25f) }
        assertEquals(listOf(21_000L), seeks)
    }

    /** The card is in a chat's list, whose messages swipe to a reply and open their menu on a long press. */
    @Composable
    private fun InChat(replies: MutableList<String>, menus: MutableList<String>, content: @Composable () -> Unit) {
        val swipe = rememberChatSwipe()
        val list = rememberLazyListState()
        LazyColumn(Modifier.fillMaxSize().chatSwipes(swipe, list) { key -> { replies += key } }, state = list, reverseLayout = true) {
            item(key = "m1") {
                Box(Modifier.padding(start = 60.dp, top = 8.dp, bottom = 8.dp).onLongPress { menus += "m1" }) { content() }
            }
        }
    }

    @Test
    fun draggingTheBarIsNoSwipeToAReplyAndTheCardKeepsItsMessageActions() = runComposeUiTest {
        val replies = mutableListOf<String>()
        val menus = mutableListOf<String>()
        val seeks = mutableListOf<Long>()
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.TOUCH) {
                InChat(replies, menus) {
                    AudioCardView("launch-voiceover.mp3", "MP3, 1.3 MB", ClipStatus.PLAYING, true, 32_000, 84_000, false, {}, { seeks += it }, {})
                }
            }
        }
        onNodeWithTag(AUDIO_BAR_TAG).performTouchInput { swipeRight(startX = width * 0.1f, endX = width * 0.9f, durationMillis = 300) }
        assertEquals(emptyList(), replies, "the bar took the drag")
        assertEquals(1, seeks.size)
        // Elsewhere on the card the message still swipes to a reply, and a long press opens its menu. The bar takes what starts
        // within its touch target, 48 points high on a touch screen.
        onNodeWithContentDescription("Pause launch-voiceover.mp3").performTouchInput { swipeRight(startX = centerX, endX = centerX + 200f, durationMillis = 300) }
        assertEquals(listOf("m1"), replies, "from the play button")
        waitForIdle()
        assertEquals(1, seeks.size)
        onNodeWithText("launch-voiceover.mp3").performTouchInput { longClick() }
        onNodeWithContentDescription("Pause launch-voiceover.mp3").performTouchInput { longClick() }
        assertEquals(listOf("m1", "m1"), menus)
        assertEquals(listOf("m1"), replies, "a long press is no swipe")
    }

    @Test
    fun theTextHasNoLongDashesOrMiddleDots() {
        for (folder in listOf("values", "values-ms")) {
            val text = javaClass.classLoader.getResource("composeResources/com.nadi2.client.ui.resources/$folder/strings_audio.xml")?.readText()
                ?: java.io.File("src/commonMain/composeResources/$folder/strings_audio.xml").readText()
            assertTrue('\u2014' !in text && '\u00B7' !in text && '\u2013' !in text, folder)
        }
    }

    // With the Mac's own player, silent.

    private val files by lazy {
        val clip = javaClass.getResourceAsStream("/audio/clip.mp3")!!.readBytes()
        val m4a = javaClass.getResourceAsStream("/audio/clip.m4a")!!.readBytes()
        val folder = Files.createTempDirectory("audio-cards").toFile().apply { deleteOnExit() }
        ChatFiles(
            ChatFileCache(JvmFileCacheDisk(folder), { id, _, onChunk ->
                val bytes = if (id.endsWith("m4a")) m4a else clip
                onChunk(bytes, bytes.size)
                Nadi2Result.Success("audio/mpeg")
            }),
        )
    }

    private val silent: suspend (String, AudioKind) -> AudioPlayer? = { path, kind -> openAudio(path, kind)?.also { (it as? MacAudioPlayer)?.mute() } }

    @Composable
    private fun Chat(notices: MutableList<String> = mutableListOf(), videos: VideoHost? = null, speech: SpeechSpeed = SpeechSpeed(), opener: suspend (String, AudioKind) -> AudioPlayer? = silent, content: @Composable () -> Unit) {
        Nadi2Theme(darkTheme = true, formFactor = Nadi2FormFactor.DESKTOP) {
            CompositionLocalProvider(
                LocalChatFiles provides files,
                LocalChatFileHost provides ChatFileHost(target, onOpenImage = {}, onNotice = { notices += it }),
                LocalAudioOpener provides opener,
                LocalSpeechSpeed provides speech,
                LocalVideoHost provides videos,
                content = content,
            )
        }
    }

    private fun ComposeUiTest.waitForLabel(label: String) = try {
        waitUntil(timeoutMillis = 10_000) { onAllNodesWithContentDescription(label).fetchSemanticsNodes().isNotEmpty() }
    } catch (e: Throwable) {
        println("TREE " + onRoot().printToString())
        throw e
    }

    @Test
    fun aRealMp3PlaysSeeksAndIsLetGoWhenTheCardLeaves() = runComposeUiTest {
        if (!MacVideo.available) return@runComposeUiTest
        val before = MacAudioPlayer.live.get()
        var shown by mutableStateOf(true)
        setContent { Chat { if (shown) FileOrVideoCard(mp3, target) else Text("Another chat") } }
        onNodeWithText("MP3, 1.3 MB").assertExists()
        onNodeWithContentDescription("Play launch-voiceover.mp3").performClick()
        waitForLabel("Pause launch-voiceover.mp3")
        onNodeWithText("0:05").assertExists()
        assertEquals(before + 1, MacAudioPlayer.live.get())
        onNodeWithTag(AUDIO_BAR_TAG).performMouseInput { click(centerLeft.copy(x = width * 0.6f)) }
        waitUntil(timeoutMillis = 3_000) { onAllNodesWithText("0:03").fetchSemanticsNodes().isNotEmpty() }
        // The chat changes: the player goes with the card.
        shown = false
        waitForIdle()
        assertEquals(before, MacAudioPlayer.live.get())
    }

    /** The speed of spoken replies, set before it plays and changed while it does, is not for sound files. */
    @Test
    fun aChangedSpeechSpeedDoesNotChangeASoundFile() = runComposeUiTest {
        if (!MacVideo.available) return@runComposeUiTest
        val speech = SpeechSpeed().apply { set(2f) }
        var player: AudioPlayer? = null
        setContent { Chat(speech = speech, opener = { path, kind -> silent(path, kind).also { player = it } }) { FileOrVideoCard(mp3, target) } }
        onNodeWithContentDescription("Play launch-voiceover.mp3").performClick()
        waitForLabel("Pause launch-voiceover.mp3")
        assertEquals(0, onAllNodesWithContentDescription("Playback speed", substring = true).fetchSemanticsNodes().size)
        for (next in listOf(2f, 1.5f)) {
            speech.set(next)
            // Longer than the card looks at its player.
            mainClock.advanceTimeBy(CLIP_TICK_MS * 2)
            waitUntil(timeoutMillis = 3_000) { player!!.positionMillis > 50 }
            val from = player!!.positionMillis
            val since = System.nanoTime()
            Thread.sleep(1_000)
            val played = (player!!.positionMillis - from) / ((System.nanoTime() - since) / 1e6)
            assertEquals(1.0, played, 0.15, "with replies at ${next}x")
        }
    }

    @Test
    fun aRealClipPlayedToItsEndLetsGoOfItsPlayer() = runComposeUiTest {
        if (!MacVideo.available) return@runComposeUiTest
        val before = MacAudioPlayer.live.get()
        setContent { Chat { FileOrVideoCard(mp3, target) } }
        onNodeWithContentDescription("Play launch-voiceover.mp3").performClick()
        waitForLabel("Pause launch-voiceover.mp3")
        onNodeWithTag(AUDIO_BAR_TAG).performSemanticsAction(SemanticsActions.SetProgress) { it(0.95f) }
        waitForLabel("Play launch-voiceover.mp3")
        onNodeWithText("MP3, 1.3 MB").assertExists()
        assertEquals(before, MacAudioPlayer.live.get())
    }

    @Test
    fun oneSoundAtATimeAndACallWins() = runComposeUiTest {
        if (!MacVideo.available) return@runComposeUiTest
        val notices = mutableListOf<String>()
        val videos = VideoHost()
        val m4a = MessagePart.File("art_memo_m4a", "memo.m4a", "audio/mp4", 21_999)
        setContent { Chat(notices, videos) { Column { FileOrVideoCard(mp3, target); FileOrVideoCard(m4a, target) } } }
        onNodeWithContentDescription("Play launch-voiceover.mp3").performClick()
        waitForLabel("Pause launch-voiceover.mp3")
        onNodeWithContentDescription("Play memo.m4a").performClick()
        waitForLabel("Pause memo.m4a")
        onNodeWithContentDescription("Play launch-voiceover.mp3").assertExists()
        assertEquals(1, MacAudioPlayer.live.get(), "one player at a time")
        // A video that opens pauses it.
        videos.open(mp3, target)
        waitForLabel("Play memo.m4a")
        videos.close()
        onNodeWithContentDescription("Play memo.m4a").performClick()
        waitForLabel("Pause memo.m4a")
        // A call pauses it, and it does not start during one.
        assertTrue(MicrophoneTurn.device.take(MicrophoneUser.CALL))
        try {
            waitForLabel("Play memo.m4a")
            onNodeWithContentDescription("Play launch-voiceover.mp3").performClick()
            waitForIdle()
            onNodeWithContentDescription("Play launch-voiceover.mp3").assertExists()
            assertEquals(listOf("You are in a call. Hang up first."), notices)
        } finally {
            MicrophoneTurn.device.giveBack(MicrophoneUser.CALL)
        }
    }

    /** Play, seek and close 50 clips: no player is left, and the app is no larger for it. */
    @Test
    fun fiftyRealClipsLeaveNothingBehind() = runComposeUiTest {
        if (!MacVideo.available) return@runComposeUiTest
        val before = MacAudioPlayer.live.get()
        var round by mutableStateOf(0)
        var shown by mutableStateOf(true)
        setContent { Chat { if (shown) androidx.compose.runtime.key(round) { FileOrVideoCard(mp3.copy(artifactId = "art_voice_${round % 5}"), target) } } }
        var startMb = 0L
        repeat(50) { i ->
            if (i == 5) {
                System.gc()
                startMb = residentMegabytes()
            }
            round = i
            shown = true
            waitForIdle()
            onNodeWithContentDescription("Play launch-voiceover.mp3").performClick()
            waitForLabel("Pause launch-voiceover.mp3")
            onNodeWithTag(AUDIO_BAR_TAG).performMouseInput { click(centerLeft.copy(x = width * 0.5f)) }
            waitForIdle()
            shown = false
            waitForIdle()
            assertEquals(before, MacAudioPlayer.live.get(), "round $i")
        }
        System.gc()
        val endMb = residentMegabytes()
        println("50 clips: players left ${MacAudioPlayer.live.get() - before}, resident memory after 5 clips $startMb MB, after 50 $endMb MB")
        assertTrue(endMb - startMb < 40, "grew by ${endMb - startMb} MB")
    }
}
