package com.nadi2.client.computer.live

import com.nadi2.client.computer.helper.HelperBackend
import com.nadi2.client.computer.host.HostFrame
import com.nadi2.client.computer.host.TestComputer
import com.nadi2.client.computer.host.error
import com.nadi2.client.computer.host.eventually
import com.nadi2.client.computer.host.value
import com.nadi2.client.data.live.LiveAnswer
import com.nadi2.client.data.live.LiveEnd
import com.nadi2.client.data.live.LiveGrant
import com.nadi2.client.data.live.LiveLook
import com.nadi2.client.data.live.LiveRefusal
import com.nadi2.client.data.live.LiveTarget
import com.nadi2.client.data.live.LiveYes
import com.nadi2.client.data.point.ScreenPlace
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.io.path.deleteIfExists
import kotlin.io.path.readLines
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The permission for one session, from the choice of a window to the answers the server gets. The helper is a stand-in that checks nothing. */
class LivePermissionsTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val log: Path = Files.createTempFile("live-permission", ".log")
    private val told = mutableSetOf<Path>()
    private val time = TestTimeSource()
    private val helpers = CopyOnWriteArrayList<HelperBackend>()
    private val ends = CopyOnWriteArrayList<LiveEnd>()

    @Volatile private var locked = false
    private val home = LiveHome("user-1", "d1")

    @Volatile private var from: LiveHome? = home
    private val listed = """{"window":11,"pid":100,"started_ms":5,"app":"Notes","title":"Plan","bounds":[100,100,400,300],"belongs_as":null}"""
    private val live = LivePermissions(scope, { LiveWindows(liveFake(log, listed).also { helpers += it }) }, { locked }, time, watchMillis = 20).also { it.home = home }
    private val computer = TestComputer(scope, live = live, liveHome = { from })

    init {
        scope.launch(Dispatchers.Unconfined) { live.ended.collect { ends += it } }
    }

    @AfterTest
    fun stop() = runBlocking {
        helpers.forEach { it.close() }
        computer.delete()
        scope.cancel()
        (told + log).forEach { it.deleteIfExists() }
    }

    /** Has the helper answer [method] with this from now on. */
    private fun tell(method: String, answer: String?) {
        val file = Path.of("$log.$method").also(told::add)
        if (answer == null) file.deleteIfExists() else file.writeText(answer)
    }

    private fun refuse(method: String, code: String) = tell(method, """"error":{"code":"$code","message":"why"}""")

    private fun methods() = log.readLines().map { it.substringAfter("\"method\":\"").substringBefore('"') }

    private suspend fun chosen(): LiveTarget {
        assertNull(live.begin())
        return assertIs<LiveLook.Seen>(live.at(ScreenPlace(103.0, 104.0), listOf(5))).target
    }

    private suspend fun allowed(switching: Boolean = false): LiveGrant =
        assertIs<LiveAnswer.Given>(live.allow(LiveYes(chosen(), "bot", "space", switching))).grant

    /** As the server asks for a session: `live-screen.ts` at 6f26f85d6d, with the call and Space its change has to add. */
    private suspend fun ask(method: String, grant: LiveGrant, call: String? = grant.callId, bot: String = "bot", space: String? = "space", secret: String = grant.secret, more: String = "", frames: MutableList<HostFrame> = CopyOnWriteArrayList()) =
        computer.ask("""{"method":"$method","botId":"$bot","app":"Notes","liveGrant":"$secret"${call?.let { ""","liveCall":{"callId":"$it"${space?.let { s -> ""","spaceId":"$s"""" }.orEmpty()}}""" }.orEmpty()}$more}""", frames)

    private suspend fun starts(grant: LiveGrant) = ask("screenSession", grant).value != JsonNull

    private suspend fun holds(grant: LiveGrant) = ask("screenCheck", grant).value.jsonPrimitive.boolean

    /** The four ways a session shows anything, all empty. */
    private suspend fun assertEmpty(grant: LiveGrant, call: String? = grant.callId, bot: String = "bot", space: String? = "space", secret: String = grant.secret) {
        assertEquals(JsonNull, ask("screenSession", grant, call, bot, space, secret).value)
        assertEquals(JsonPrimitive(false), ask("screenCheck", grant, call, bot, space, secret).value)
        assertEquals(listOf<HostFrame>(HostFrame.Done), ask("screenWatch", grant, call, bot, space, secret, ""","snapshot":"s""""))
        assertEquals("Select the app again to start live control.", ask("screenObserve", grant, call, bot, space, secret).error)
    }

    @Test
    fun untilAllowOnlyTheWindowsNameAndPlaceAreAskedFor() = runBlocking<Unit> {
        val target = chosen()
        assertEquals("Notes" to "Plan", target.app to target.title)
        assertEquals(ScreenPlace(3.0, 4.0), target.spot)
        assertIs<LiveLook.Seen>(live.again(target))
        assertEquals("In front", assertIs<LiveLook.Seen>(live.inFront()).target.title)
        val grant = assertIs<LiveAnswer.Given>(live.allow(LiveYes(target, "bot", "space", switching = false))).grant
        // Allowed, but the server has not started it.
        assertFalse(holds(grant))
        assertEquals(setOf("status", "window_at", "window_again", "front_window"), methods().toSet())
    }

    @Test
    fun theServerStartsOnceAndIsToldTheModeAndTheBox() = runBlocking<Unit> {
        for (switching in listOf(false, true)) {
            val grant = allowed(switching)
            assertTrue(grant.secret.length in 40..64)
            assertEquals(MessageDigest.getInstance("SHA-256").digest(grant.secret.toByteArray()).joinToString("") { "%02x".format(it) }, grant.hash)
            val answer = ask("screenSession", grant).value.jsonObject
            assertEquals(mapOf("app" to JsonPrimitive("Notes"), "name" to JsonPrimitive("Notes"), "permission" to JsonPrimitive("session"), "switching" to JsonPrimitive(switching)), answer.toMap(), "and nothing of hands-free")
            assertTrue(holds(grant))
            assertFalse(starts(grant), "a second start with the same one")
            assertTrue(holds(grant), "which takes nothing from the session")
        }
    }

    @Test
    fun ofTwoStartsAtOneMomentOnlyOneWorks() = runBlocking<Unit> {
        val grant = allowed()
        assertEquals(1, List(8) { async(Dispatchers.Default) { starts(grant) } }.awaitAll().count { it })
        assertEquals(1, methods().count { it == "open" })
    }

    @Test
    fun aCopiedOneIsOfNoUseToAnybodyElse() = runBlocking<Unit> {
        val grant = allowed()
        suspend fun others() {
            assertEmpty(grant, call = "another-call")
            assertEmpty(grant, call = null)
            assertEmpty(grant, bot = "another-bot")
            assertEmpty(grant, space = "another-space")
            assertEmpty(grant, space = null)
            assertEmpty(grant, secret = grant.secret.dropLast(1) + "_")
            for (other in listOf(LiveHome("user-2", "d1"), LiveHome("user-1", "d2"), null)) {
                from = other
                assertEmpty(grant)
            }
            from = home
        }
        others()
        assertFalse("open" in methods())
        assertTrue(starts(grant), "none of them used it up")
        others()
        assertTrue(holds(grant), "and none of them ended it")
    }

    @Test
    fun onceItEndedItNeverWorksAgain() = runBlocking<Unit> {
        val ways = mapOf<String, suspend () -> Unit>(
            "Stop" to { live.end() },
            "the lost line, sign out and off" to {
                live.home = null
                live.home = home
            },
            "another person" to {
                live.home = LiveHome("user-2", "d1")
                live.home = home
            },
            "the lock" to {
                locked = true
                eventually("it ended") { ends.isNotEmpty() }
                locked = false
            },
            "the window closed" to {
                refuse("window_again", "window_gone")
                eventually("it ended") { ends.isNotEmpty() }
                tell("window_again", null)
            },
            "a new permission" to { allowed() },
        )
        for ((way, end) in ways) {
            for (began in listOf(true, false)) {
                ends.clear()
                val grant = allowed()
                if (began) assertTrue(starts(grant), way)
                end()
                assertEmpty(grant)
                assertTrue(ends.all { it.began == began }, way)
            }
        }
        live.end()
        eventually("every helper ended") { runBlocking { helpers.all { runCatching { it.permissions() }.isFailure } } }
    }

    @Test
    fun withoutAStartItEndsAfterAMinute() = runBlocking<Unit> {
        val grant = allowed()
        time += 59.seconds
        kotlinx.coroutines.delay(200)
        assertEquals(emptyList(), ends.toList())
        time += 1.seconds
        eventually("it ended") { ends.isNotEmpty() }
        assertEquals(LiveEnd(LiveRefusal.Failed, began = false), ends.single())
        assertEmpty(grant)
    }

    @Test
    fun aSessionThatBeganGoesOnAfterTheMinute() = runBlocking<Unit> {
        val grant = allowed()
        assertTrue(starts(grant))
        time += 3600.seconds
        kotlinx.coroutines.delay(200)
        assertTrue(holds(grant))
    }

    @Test
    fun aWindowThatClosedOrChangedIsNeverAllowed() = runBlocking<Unit> {
        val target = chosen()
        val codes = mapOf(
            "window_gone" to LiveRefusal.Closed, "window_changed" to LiveRefusal.Restarted, "private" to LiveRefusal.Private,
            "locked" to LiveRefusal.Locked, "ambiguous" to LiveRefusal.Unclear, "failed" to LiveRefusal.Failed,
        )
        for ((code, why) in codes) {
            refuse("window_again", code)
            assertEquals(LiveLook.Refused(why), live.again(target))
            assertEquals(why, assertIs<LiveAnswer.Refused>(live.allow(LiveYes(target, "bot", "space", false))).why)
        }
        // Not what the person read.
        tell("window_again", """"ok":{"title":"Another page","bounds":[100,100,400,300],"hidden":false}""")
        val changed = assertIs<LiveAnswer.Changed>(live.allow(LiveYes(target, "bot", "space", false))).target
        assertEquals("Another page" to target.window, changed.title to changed.window)
        assertIs<LiveAnswer.Given>(live.allow(LiveYes(changed, "bot", "space", false)))
    }

    @Test
    fun aWindowThatClosesAfterAllowStartsNothingAndIsTold() = runBlocking<Unit> {
        for ((method, code, why) in listOf(Triple("open", "window_gone", LiveRefusal.Closed), Triple("open", "window_changed", LiveRefusal.Restarted), Triple("forward", "private", LiveRefusal.Private))) {
            ends.clear()
            val grant = allowed()
            refuse(method, code)
            assertFalse(starts(grant))
            assertEquals(LiveEnd(why, began = false), ends.single())
            tell(method, null)
            assertEmpty(grant)
        }
    }

    @Test
    fun aHiddenWindowIsStillTheSameOneAndItsPlaceGoesWithTheSize() = runBlocking<Unit> {
        val target = chosen()
        tell("window_again", """"ok":{"title":"Plan","bounds":[900,20,400,300],"hidden":true}""")
        val moved = assertIs<LiveLook.Seen>(live.again(target)).target
        assertEquals(Triple(true, 900, ScreenPlace(3.0, 4.0)), Triple(moved.hidden, moved.box.x, moved.spot))
        tell("window_again", """"ok":{"title":"Plan","bounds":[900,20,400,2],"hidden":false}""")
        assertNull(assertIs<LiveLook.Seen>(live.again(target)).target.spot)
    }

    @Test
    fun nothingBeginsWithoutTheLineOrOnALockedMac() = runBlocking<Unit> {
        live.home = null
        assertEquals(LiveRefusal.NotConnected, live.begin())
        live.home = home
        locked = true
        assertEquals(LiveRefusal.Locked, live.begin())
        locked = false
        tell("status", """"ok":{"protocol":1,"screen_recording":true,"accessibility":false}""")
        assertEquals(LiveRefusal.NoPermission, live.begin())
        assertEquals(LiveLook.Refused(LiveRefusal.Stopped), live.inFront())
        tell("status", null)
        // Left while it was open.
        val target = chosen()
        live.leave()
        assertEquals(LiveRefusal.Stopped, assertIs<LiveAnswer.Refused>(live.allow(LiveYes(target, "bot", "space", false))).why)
    }

    @Test
    fun theServerReadsAndWatchesOnlyTheNewestView() = runBlocking<Unit> {
        tell("controls", """"ok":{"revision":1,"full":true,"controls":[{"id":"11/1","role":"AXButton","name":"Pay","bounds":[0,0,9,9]},{"id":"11/2","role":"AXButton","name":"Back","bounds":[0,0,9,9]}]}""")
        tell("screenshot", """"ok":{"frame":3,"unchanged":false,"width":200,"height":150,"jpeg":"/9j/AAAA"}""")
        val grant = allowed()
        assertTrue(starts(grant))
        val all = ask("screenObserve", grant).value.jsonObject
        assertEquals("- [0] AXButton \"Pay\"\n- [1] AXButton \"Back\"", all.getValue("tree").jsonPrimitive.content)
        assertTrue(all.getValue("treeComplete").jsonPrimitive.boolean)
        val some = ask("screenObserve", grant, more = ""","query":"back"""").value.jsonObject
        assertEquals("- [1] AXButton \"Back\"", some.getValue("tree").jsonPrimitive.content)
        assertFalse(some.getValue("treeComplete").jsonPrimitive.boolean)
        val (old, new) = listOf(all, some).map { it.getValue("snapshot").jsonPrimitive.content }
        assertNotEquals(old, new)
        assertEquals(listOf<HostFrame>(HostFrame.Done), ask("screenWatch", grant, more = ""","snapshot":"$old""""))
        val frames = CopyOnWriteArrayList<HostFrame>()
        val watching = launch(Dispatchers.Default) { ask("screenWatch", grant, more = ""","snapshot":"$new"""", frames = frames) }
        eventually("a picture came") { frames.isNotEmpty() }
        live.end()
        watching.join()
        assertEquals(listOf(HostFrame.Value(JsonPrimitive("/9j/AAAA")), HostFrame.Done), frames.toList(), "one picture, as the window did not change")
    }

    @Test
    fun aPasswordFieldGivesNoPictureAndPrivateNoText() = runBlocking<Unit> {
        tell("controls", """"ok":{"revision":1,"full":true,"controls":[]}""")
        refuse("screenshot", "protected")
        val grant = allowed()
        assertTrue(starts(grant))
        val snapshot = ask("screenObserve", grant).value.jsonObject.getValue("snapshot").jsonPrimitive.content
        val frames = CopyOnWriteArrayList<HostFrame>()
        val watching = launch(Dispatchers.Default) { ask("screenWatch", grant, more = ""","snapshot":"$snapshot"""", frames = frames) }
        eventually("a picture was asked for") { methods().count { it == "screenshot" } > 1 }
        refuse("controls", "private")
        assertEquals("Private window.", ask("screenObserve", grant).error)
        assertTrue(holds(grant), "which ends nothing")
        live.end()
        watching.join()
        assertEquals(listOf<HostFrame>(HostFrame.Done), frames.toList())
    }

    /** They come with the bar, the switching and the buying check. */
    @Test
    fun actingAndSwitchingAreStillRefused() = runBlocking<Unit> {
        val grant = allowed(switching = true)
        assertEquals(JsonNull, ask("screenSession", grant, more = ""","switchTo":"Mail"""").value)
        assertTrue(starts(grant))
        assertEquals(JsonNull, ask("screenSession", grant, more = ""","switchTo":"Mail"""").value)
        val act = computer.ask("""{"method":"screenAct","botId":"bot","app":"Notes","liveGrant":"${grant.secret}","snapshot":"s","actions":[{"kind":"click","element":0}]}""")
        assertEquals("Select the app again to start live control.", act.error)
        assertEquals(emptyList(), computer.screen.asked.toList())
    }
}
