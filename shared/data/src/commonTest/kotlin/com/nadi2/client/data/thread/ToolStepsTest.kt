package com.nadi2.client.data.thread

import com.nadi2.client.api.Nadi2Json
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The tool steps of a reply: as the saved message holds them, and as they arrive while it is written. */
class ToolStepsTest {
    private fun called(seq: Long, name: String, runId: String = "r1") =
        FakeThreadServer.decode(FakeThreadServer.event(seq, "agent.tool.called", """{"name":"$name","executionId":"x$seq"}""", runId))

    private fun progress(seq: Long, payload: String) = FakeThreadServer.decode(FakeThreadServer.event(seq, "thread.progress", payload))

    private fun run(status: String = "running") =
        ""","activeRuns":[{"id":"r1","userId":"u1","botId":"b1","threadId":"t1","taskId":"k","status":"$status","trigger":"user","createdAt":"2026-12-09T10:00:00.000Z"}]"""

    private fun liveRow(blocks: String) =
        """{"id":"progress:r1","threadId":"t1","seq":9,"role":"bot","botId":"b1","runId":"r1","createdAt":"2026-12-09T10:01:00.000Z","blocks":$blocks}"""

    private fun TestScope.store(server: FakeThreadServer = FakeThreadServer(this)) = ThreadStore(server.api, ChatTarget(botId = "b1"), backgroundScope)

    private val ThreadStore.liveSteps get() = state.value.runs.single().steps

    @Test
    fun aSavedReplyKeepsItsStepsWithTheirResultsAndTime() {
        val part = ChatMessage.partOf(
            Nadi2Json.parseToJsonElement(
                """{"kind":"steps","durationMs":12040,"steps":[
                  {"label":"Web search","count":1,"outcomes":{"succeeded":1}},
                  {"label":"Web fetch","count":3,"note":"Reading","outcomes":{"succeeded":1,"failed":1,"stopped":1}},
                  {"label":"Save page","count":1}
                ]}""",
            ),
        )
        assertEquals(
            MessagePart.Steps(
                listOf(
                    ToolStep("Web search", 1, succeeded = 1),
                    ToolStep("Web fetch", 3, succeeded = 1, failed = 1, stopped = 1),
                    ToolStep("Save page", 1),
                ),
                durationMillis = 12_040,
            ),
            part,
        )
    }

    @Test
    fun stepsWithoutANameAreLeftOut() {
        val part = ChatMessage.partOf(Nadi2Json.parseToJsonElement("""{"kind":"steps","steps":[{"label":" ","count":1},{"count":2},{"label":"Web search"}]}"""))
        assertEquals(MessagePart.Steps(listOf(ToolStep("Web search", 1)), null), part)
        assertEquals(null, ChatMessage.partOf(Nadi2Json.parseToJsonElement("""{"kind":"steps","steps":[]}""")))
    }

    @Test
    fun toolCallsAddStepsAndTheSameToolInARowIsCounted() = runTest {
        val store = store()
        store.apply(called(1, "web_search"))
        store.apply(called(2, "web_fetch"))
        store.apply(called(3, "web_fetch"))
        store.apply(called(4, "GMAIL_SEND_EMAIL"))
        store.apply(called(5, "web_fetch"))
        assertEquals(
            listOf(ToolStep("Web search", 1), ToolStep("Web fetch", 2), ToolStep("Gmail send email", 1), ToolStep("Web fetch", 1)),
            store.liveSteps,
        )
    }

    @Test
    fun aQuestionToThePersonIsNotAStep() = runTest {
        val store = store()
        store.apply(called(1, "web_search"))
        store.apply(called(2, "ask_user"))
        assertEquals(listOf(ToolStep("Web search", 1)), store.liveSteps)
    }

    @Test
    fun stepsStayWhenTheTextSoFarIsDropped() = runTest {
        val store = store()
        store.apply(called(1, "web_search"))
        store.apply(progress(2, """{"text":"Looking","streaming":true}"""))
        store.apply(progress(3, """{"reset":true,"text":"Checking a page","activity":true}"""))
        assertEquals(listOf(ToolStep("Web search", 1)), store.liveSteps)
    }

    @Test
    fun anInterimMessageKeepsTheStepsAndTheReplyWithItsOwnStepsTakesOver() = runTest {
        val store = store()
        store.apply(called(1, "web_search"))
        store.apply(FakeThreadServer.decode(FakeThreadServer.event(2, "thread.message.created", """{"messageId":"m1","role":"bot","blocks":[{"kind":"text","text":"Still looking"}]}""")))
        assertEquals(listOf(ToolStep("Web search", 1)), store.liveSteps)

        store.apply(
            FakeThreadServer.decode(
                FakeThreadServer.event(
                    3, "thread.message.created",
                    """{"messageId":"m2","role":"bot","blocks":[{"kind":"steps","steps":[{"label":"Web search","count":1,"outcomes":{"succeeded":1}}]},{"kind":"text","text":"Found it"}]}""",
                ),
            ),
        )
        assertEquals(emptyList(), store.liveSteps)
        assertEquals(MessagePart.Steps(listOf(ToolStep("Web search", 1, succeeded = 1)), null), store.state.value.messages.last().parts.first())
    }

    @Test
    fun openingAChatMidReplyShowsTheStepsAndTextSoFarOnce() = runTest {
        val server = FakeThreadServer(this)
        val row = liveRow("""[{"kind":"steps","steps":[{"label":"Web search","count":1},{"label":"Web fetch","count":2}]},{"kind":"progress","text":"Two places so far","shown":true}]""")
        server.json("/api/app/thread", FakeThreadServer.thread(listOf(FakeThreadServer.message("m1", 0, "user", "Hi"), row), extra = run()))
        val store = store(server)
        store.load()

        assertEquals(listOf("m1"), store.state.value.messages.map { it.id })
        assertEquals(listOf(ToolStep("Web search", 1), ToolStep("Web fetch", 2)), store.liveSteps)
        assertEquals("Two places so far", store.state.value.runs.single().text)
        // The connection can replay what the load already counted.
        store.apply(called(10, "web_fetch"))
        assertEquals(2, store.liveSteps.last().count)
        store.apply(called(11, "web_fetch"))
        assertEquals(3, store.liveSteps.last().count)
    }

    @Test
    fun openingAChatMidReplyShowsWhatTheBotIsDoing() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/thread", FakeThreadServer.thread(listOf(liveRow("""[{"kind":"progress","text":"Searching the web","activity":true}]""")), extra = run()))
        val store = store(server)
        store.load()
        assertEquals("Searching the web", store.state.value.runs.single().activity)
        assertEquals("", store.state.value.runs.single().text)
    }

    @Test
    fun loadingAgainNeverLosesStepsAlreadyShown() = runTest {
        val server = FakeThreadServer(this)
        server.json("/api/app/thread", FakeThreadServer.thread(listOf(liveRow("""[{"kind":"steps","steps":[{"label":"Web search","count":1}]}]""")), cursor = 5, extra = run()))
        val store = store(server)
        store.load()
        store.apply(called(6, "web_fetch"))
        store.load()
        assertEquals(listOf("Web search", "Web fetch"), store.liveSteps.map { it.label })

        server.json("/api/app/thread", FakeThreadServer.thread(listOf(liveRow("""[{"kind":"steps","steps":[{"label":"Web search","count":1},{"label":"Web fetch","count":2}]}]""")), cursor = 8, extra = run()))
        store.load()
        assertEquals(listOf(1, 2), store.liveSteps.map { it.count })
    }
}
