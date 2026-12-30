package com.nadi2.client.ui.calls

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import com.nadi2.client.ui.FakeHome
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.waitFor
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** Until calls are for everybody, no release and no TestFlight build shows or starts one. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class CallsHiddenTest {
    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private val sounds = mutableListOf<MadeUpCallAudio>()
    private val home = FakeHome()

    /** The whole app as a build makes it, on a server that has calls. */
    private fun build(development: Boolean, test: androidx.compose.ui.test.ComposeUiTest.(CallHost?) -> Unit) {
        var host: CallHost? = null
        // A person whose own voice can hold a live call.
        home.answer("/voice/settings", """{"included":true,"transcribe":true,"realtime":true,"provider":"openai","providers":[]}""")
        home.openApp(calls = { session -> callsOf(session, development) { MadeUpCallAudio().also { sounds += it } }.also { host = it } }) {
            onAllNodesWithText("Writer").onFirst().performClick()
            waitFor("Here is the plan")
            test(host)
        }
    }

    @Test
    fun aReleaseShowsNoButtonAndHasNothingThatCouldCall() {
        assertFalse(CALLS)
        build(development = false) { host ->
            // The box of a build with calls has the button in the place of Send.
            waitFor("Send")
            assertFalse(shows("Call"))
            assertNull(host)
        }
        assertEquals(0, sounds.size)
        assertEquals(0, home.lines.opened.size)
        assertEquals(emptyList(), home.asked.filter { it.startsWith("/calls") || it.startsWith("/api/voice") })
    }

    @Test
    fun aDevelopmentBuildHasTheButton() = build(development = true) { host ->
        waitFor("Call")
        assertNotNull(host)
        assertEquals(0, sounds.size, "nothing listens before it is pressed")
    }

    /** A call is started by the host, the host is made in one place, and only the build says that it is for developers. */
    @Test
    fun onlyTheBuildItselfTurnsThemOn() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
        val sources = listOf("shared", "apps").flatMap { File(root, it).listFiles().orEmpty().toList() }.map { File(it, "src") }.flatMap { src ->
            src.walk().filter { it.extension == "kt" && it.relativeTo(src).path.split(File.separator).first().let { set -> set == "main" || set == "devTools" || set.endsWith("Main") } }
        }
        assertTrue(sources.size > 200)
        fun lines(what: String) = sources.flatMap { file -> file.readLines().filter { Regex(what).containsMatchIn(it) && !it.startsWith("import ") }.map { file.name to it.trim() } }
        fun naming(what: String) = lines(what).map { it.first }.distinct().sorted()
        assertEquals(listOf("CallHost.kt", "CallsShown.kt"), naming("\\bCallHost\\("), "who makes the host")
        assertEquals(listOf("CallsShown.kt", "SessionCalls.kt"), naming("\\bSessionCalls\\("), "who makes the calls")
        assertEquals(listOf("CallsShown.kt", "MacComputer.kt", "MainViewController.kt"), naming("\\bcallsOf\\("), "who offers them")
        assertEquals(listOf("CallSession.kt", "SessionCalls.kt"), naming("\\bCallSession\\("), "who makes a call")
        assertEquals(listOf("LiveLine.kt", "SessionCalls.kt"), naming("\\bLiveLine\\("), "who makes the line of a live one")
        assertEquals(listOf("AppApiTransport.kt", "CallApi.kt"), naming("\\bopenSocket\\("), "who opens its connection")
        assertEquals(listOf("CallsShown.kt"), naming("\\bCALLS\\b.*="), "where the switch is")
        // An iPhone's Release build is no debug binary, and a Mac's holds nothing of src/devTools (DevToolsTest).
        assertTrue(lines("\\bcallsOf\\(").single { it.first == "MainViewController.kt" }.second.contains("development = Platform.isDebugBinary)"))
        assertEquals(listOf("DevMain.kt"), naming("\\bstart\\(development = true\\)"))
        assertTrue(sources.single { it.name == "DevMain.kt" }.path.contains("/src/devTools/"))
        assertTrue("fun main() = start(development = false)" in sources.single { it.name == "Main.kt" && "desktop" in it.path }.readText())
    }
}
