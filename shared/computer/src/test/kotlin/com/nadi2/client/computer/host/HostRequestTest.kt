package com.nadi2.client.computer.host

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonPrimitive

class HostRequestTest {
    private val computer = TestComputer()

    @AfterTest
    fun tearDown() = computer.delete()

    @Test
    fun aRequestPastALimitIsRefusedWhole() {
        fun ok(text: String) = readRequest(json(text)) != null
        assertEquals(true, ok("""{"method":"listFiles","botId":"b","path":"","somethingNew":1}"""))
        val wrong = listOf(
            """{"method":"unknown","botId":"b"}""",
            """{"method":"listFiles","botId":"","path":""}""",
            """{"method":"listFiles","botId":"b"}""",
            """{"method":"execute","botId":"b","command":{"argv":[]}}""",
            """{"method":"execute","botId":"b","command":{"argv":["a"],"timeoutMs":0}}""",
            """{"method":"screenAct","botId":"b","app":"Notes","actions":[]}""",
            """{"method":"screenAct","botId":"b","app":"Notes","actions":[{"kind":"wait","ms":5001}]}""",
            """{"method":"screenAct","botId":"b","app":"Notes","actions":[{"kind":"key","key":"a","modifiers":["fn"]}]}""",
            """{"method":"writeUserFile","botId":"b","path":"a","transferId":"../../x","offset":0,"data":"","createParents":false,"maxBytes":1}""",
            """{"method":"workspaceDirectories","botId":"b","directories":{"action":"remove","parent":"..","names":[]}}""",
            """[]""",
        )
        wrong.forEach { assertNull(readRequest(json(it)), it) }
    }

    @Test
    fun aCommandsTimeIsHeldToTheMost() {
        fun time(ms: String) = assertIs<HostRequest.Execute>(readRequest(json("""{"method":"execute","botId":"b","command":{"argv":["a"]$ms}}"""))).command.allowedMillis
        assertEquals(300_000, time(""))
        assertEquals(3_600_000, time(""","timeoutMs":3600000"""))
        assertEquals(300_000, time(""","timeoutMs":3600001"""))
    }

    @Test
    fun theScreenIsAskedOnlyForWhatThisAppHas() = runBlocking<Unit> {
        val none = "Select the app again to start live control."
        assertEquals(none, computer.ask("""{"method":"screenObserve","botId":"b","app":"Notes","liveGrant":"x"}""").error)
        assertEquals(none, computer.ask("""{"method":"screenAct","botId":"b","app":"Notes","actions":[{"kind":"fill","label":"a","value":"b"}]}""").error)
        assertEquals("false", computer.ask("""{"method":"screenCheck","botId":"b","app":"Notes","liveGrant":"x"}""").value.jsonPrimitive.content)
        assertEquals(JsonNull, computer.ask("""{"method":"screenSession","botId":"b","liveGrant":"x"}""").value)
        assertEquals(listOf<HostFrame>(HostFrame.Done), computer.ask("""{"method":"screenWatch","botId":"b","liveGrant":"x","app":"Notes","snapshot":"y"}"""))
        assertEquals("actions.1: click needs an element or both x and y.", computer.ask("""{"method":"screenAct","botId":"b","app":"Notes","actions":[{"kind":"wait","ms":1},{"kind":"click","x":4}]}""").error)
        assertEquals(emptyList(), computer.screen.asked.toList())
        computer.ask("""{"method":"screenAct","botId":"b","app":"Notes","actions":[{"kind":"menu","path":["File"]}]}""")
        assertEquals(listOf("act Notes 1"), computer.screen.asked.toList())
    }

    @Test
    fun turningItOffStopsABotAtTheScreen() = runBlocking<Unit> {
        computer.screen.hold = true
        val looking = async(Dispatchers.Default) { computer.ask("""{"method":"screenObserve","botId":"b","app":"Notes"}""") }
        eventually("it looks") { computer.screen.asked.isNotEmpty() }
        computer.runner.close()
        assertEquals(STOPPED, looking.await().error)
    }

    @Test
    fun aQuietRequestSaysThatItStillRuns() = runBlocking<Unit> {
        val home = computer.home
        val runner = HostRunner(computer.root, home, Terminal(home, computer.shellPath, computer.environment), UserFiles(home), FolderFacts(home) { computer.environment }, computer.screen, aliveMillis = 50)
        val frames = mutableListOf<HostFrame>()
        runner.answer(json("""{"method":"provision","botId":"bot"}""")) { frames += it }
        runner.answer(json(execute("sleep 0.5"))) { frames += it }
        assertEquals(true, frames.count { it == HostFrame.Alive } >= 3)
        assertEquals(HostFrame.Done, frames.last())
    }
}
