package com.nadi2.client.data.thread

import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

/** What the row under a chat says while bots work there, from the server's events and from a load. */
class WorkingLineTest {
    private fun TestScope.store(server: FakeThreadServer = FakeThreadServer(this)) = ThreadStore(server.api, ChatTarget(botId = "b1"), backgroundScope)

    private suspend fun ThreadStore.on(seq: Long, type: String, payload: String = "{}", runId: String = "r1") =
        apply(FakeThreadServer.decode(FakeThreadServer.event(seq, type, payload, runId)))

    private suspend fun ThreadStore.activity(seq: Long, text: String, runId: String = "r1", more: String = "") =
        on(seq, "thread.progress", """{"text":"$text","activity":true$more}""", runId)

    private suspend fun ThreadStore.tool(seq: Long, name: String, runId: String = "r1") =
        on(seq, "agent.tool.called", """{"name":"$name","executionId":"x$seq"}""", runId)

    private val ThreadStore.line get() = workingLine(state.value.writing)

    private fun step(kind: StepKind) = WorkingLine.Step(kind)

    private fun activeRun(id: String, status: String = "running", trigger: String = "user", bot: String = "b1", routine: String? = null) =
        """{"id":"$id","userId":"u1","botId":"$bot","threadId":"t1","taskId":"k","status":"$status","trigger":"$trigger",${routine?.let { """"routineId":"q","routineName":"$it",""" }.orEmpty()}"createdAt":"2026-12-09T10:00:00.000Z"}"""

    private fun liveRow(runId: String, seq: Long, blocks: String) =
        """{"id":"progress:$runId","threadId":"t1","seq":$seq,"role":"bot","botId":"b1","runId":"$runId","createdAt":"2026-12-09T10:01:00.000Z","blocks":$blocks}"""

    @Test
    fun theWordsChangeWithTheRunAndGoWhenItEnds() = runTest {
        val store = store()
        store.on(1, "run.started")
        assertEquals(WorkingLine.Thinking, store.line)
        store.tool(2, "web_search")
        assertEquals(step(StepKind.WEB_SEARCH), store.line)
        store.activity(3, "Searching the web: injury news")
        assertEquals(WorkingLine.Activity("Searching the web: injury news"), store.line)
        // The server takes its words back with an empty text; the last step speaks again.
        store.activity(4, "")
        assertEquals(step(StepKind.WEB_SEARCH), store.line)
        store.on(5, "run.completed")
        assertEquals(emptyList(), store.state.value.writing)
        assertEquals(WorkingLine.Thinking, store.line)
        // The next reply starts from nothing.
        store.on(6, "run.started", runId = "r2")
        assertEquals(WorkingLine.Thinking, store.line)
    }

    @Test
    fun eachToolHasItsWords() {
        val kinds = mapOf(
            StepKind.WEB_SEARCH to listOf("web_search", "Web search", " Web  search "),
            StepKind.WEB_PAGE to listOf("web_fetch", "Web fetch"),
            StepKind.BROWSER to listOf("Browser navigate", "Browser snapshot", "Browser act"),
            StepKind.FILE_READ to listOf("Read file", "List files"),
            StepKind.FILE_WRITE to listOf("Write file"),
            StepKind.COMMAND to listOf("Shell", "User computer shell"),
            StepKind.OTHER to listOf("Gmail send email", "Save page", "Web"),
        )
        for ((kind, labels) in kinds) for (label in labels) assertEquals(kind, StepKind.of(label), label)
    }

    @Test
    fun theLastOfSeveralStepsIsNamed() = runTest {
        val store = store()
        store.on(1, "run.started")
        store.tool(2, "web_search")
        store.tool(3, "shell")
        store.tool(4, "shell")
        assertEquals(step(StepKind.COMMAND), store.line)
        store.tool(5, "gmail_send_email")
        assertEquals(step(StepKind.OTHER), store.line)
        // A question to the person is a card, not a step.
        store.tool(6, "ask_user")
        assertEquals(step(StepKind.OTHER), store.line)
    }

    @Test
    fun theBotsWordsAreOneLine() = runTest {
        val store = store()
        store.on(1, "run.started")
        store.activity(2, """ Checking the totals.\n\n  Then the dates. """)
        assertEquals(WorkingLine.Activity("Checking the totals. Then the dates."), store.line)
    }

    @Test
    fun aResetTakesBackTheWordsAndKeepsTheSteps() = runTest {
        val store = store()
        store.on(1, "run.started")
        store.activity(2, "Looking around")
        store.on(3, "thread.progress", """{"reset":true}""")
        assertEquals(WorkingLine.Thinking, store.line)
        store.tool(4, "read_file")
        store.activity(5, "Retrying the model request…", more = ""","modelRetry":true""")
        store.on(6, "thread.progress", """{"reset":true}""")
        assertEquals(step(StepKind.FILE_READ), store.line)
        store.on(7, "thread.progress", """{"reset":true,"text":"Checking","activity":true}""")
        assertEquals(WorkingLine.Activity("Checking"), store.line)
    }

    @Test
    fun aRoutineIsNamedAfterTheBotsWordsAndBeforeItsSteps() = runTest {
        val store = store()
        store.on(1, "run.started", """{"trigger":"routine","routineId":"q","routineName":" Morning brief "}""")
        assertEquals(WorkingLine.Routine("Morning brief"), store.line)
        store.tool(2, "web_search")
        assertEquals(WorkingLine.Routine("Morning brief"), store.line)
        store.activity(3, "Searching the web: weather")
        assertEquals(WorkingLine.Activity("Searching the web: weather"), store.line)
        store.activity(4, "")
        assertEquals(WorkingLine.Routine("Morning brief"), store.line)
        // Two at work: neither name says what goes on.
        store.on(5, "run.started", """{"trigger":"user"}""", runId = "r2")
        assertEquals(step(StepKind.WEB_SEARCH), store.line)
    }

    @Test
    fun onlyARoutinesRunHasARoutinesName() = runTest {
        val store = store()
        store.on(1, "run.started", """{"trigger":"user","routineName":"Morning brief"}""")
        assertEquals(WorkingLine.Thinking, store.line)
        store.on(2, "run.completed")
        store.on(3, "run.started", """{"trigger":"routine","routineName":"  "}""", runId = "r2")
        assertEquals(WorkingLine.Thinking, store.line)
    }

    @Test
    fun aLoadTellsOfTheRoutineAndWhoIsStillQueued() = runTest {
        val server = FakeThreadServer(this)
        val store = store(server)
        val routine = activeRun("r1", trigger = "routine", routine = "Morning brief")
        suspend fun lineWith(vararg runs: String): WorkingLine? {
            server.json("/api/app/thread", FakeThreadServer.thread(emptyList(), extra = ""","activeRuns":[${runs.joinToString(",")}]"""))
            store.load()
            return store.line
        }
        assertEquals(WorkingLine.Routine("Morning brief"), lineWith(routine))
        assertEquals(WorkingLine.Routine("Morning brief"), lineWith(routine, activeRun("r2", status = "queued")))
        assertEquals(WorkingLine.Thinking, lineWith(routine, activeRun("r3", status = "queued", bot = "b2")))
        assertEquals(WorkingLine.Routine("Morning brief"), lineWith(routine, activeRun("r4", status = "waiting_input", bot = "b2")))
        assertEquals(WorkingLine.Thinking, lineWith(activeRun("r5", status = "leased", trigger = "routine", routine = "Morning brief")))
    }

    @Test
    fun ofSeveralRunsTheOneHeardFromLastSpeaks() = runTest {
        val store = store()
        store.on(1, "run.started")
        store.on(2, "run.started", runId = "r2")
        store.activity(3, "Reading the brief", runId = "r2")
        assertEquals(WorkingLine.Activity("Reading the brief"), store.line)
        store.activity(4, "Searching the web: ferries")
        assertEquals(WorkingLine.Activity("Searching the web: ferries"), store.line)
        // It has no words of its own, so its step is told, not the other's words.
        store.tool(5, "write_file", runId = "r3")
        assertEquals(step(StepKind.FILE_WRITE), store.line)
        store.on(6, "thread.progress", """{"thinkingDelta":"Hmm"}""", runId = "r4")
        assertEquals(WorkingLine.Thinking, store.line)
        for ((seq, id) in listOf(7L to "r4", 8L to "r3", 9L to "r1")) store.on(seq, "run.completed", runId = id)
        assertEquals(WorkingLine.Activity("Reading the brief"), store.line)
    }

    @Test
    fun aRequestThatWaitsIsToldOfOverAnyOtherRun() = runTest {
        val store = store()
        store.on(1, "run.started")
        store.on(2, "run.started", runId = "r2")
        store.activity(3, "Retrying the model request…", more = ""","modelRetry":true""")
        store.activity(4, "Searching the web: ferries", runId = "r2")
        assertEquals(WorkingLine.Waiting(ModelWait.Retry), store.line)
        // The model answers.
        store.on(5, "thread.progress", """{"delta":"Here","streaming":true}""")
        store.activity(6, "Searching the web: trains", runId = "r2")
        assertNull(store.line, "the other's reply is being written")

        store.activity(7, "Waiting for model usage limit", more = ""","quotaRetryAt":1798086600000""")
        store.activity(8, "Searching the web: buses", runId = "r2")
        assertEquals(WorkingLine.Waiting(ModelWait.Quota(Instant.fromEpochMilliseconds(1_798_086_600_000))), store.line)
        // It goes on where it was: in the middle of its reply.
        store.on(9, "run.started")
        assertNull(store.line)
        store.on(10, "run.completed")
        assertEquals(WorkingLine.Activity("Searching the web: buses"), store.line)
    }

    @Test
    fun aRunThatStopsForAnAnswerDoesNotGoOnWithItsOldWords() = runTest {
        val store = store()
        store.on(1, "run.started")
        store.activity(2, "Opening the shop")
        store.on(3, "run.waiting_input")
        assertEquals(emptyList(), store.state.value.writing)
        store.on(4, "run.started")
        assertEquals(WorkingLine.Thinking, store.line)
    }

    @Test
    fun aMessageSavedMidwayEndsTheWordsBeforeIt() = runTest {
        val store = store()
        store.on(1, "run.started")
        store.tool(2, "web_search")
        store.activity(3, "Searching the web: ferries")
        store.on(4, "thread.message.created", """{"role":"bot","messageId":"m1","blocks":[{"kind":"steps","steps":[{"label":"Web search","count":1}]},{"kind":"text","text":"Found two."}]}""")
        assertEquals(WorkingLine.Thinking, store.line)
    }

    @Test
    fun aChatOpenedMidwaySaysWhatTheServerHolds() = runTest {
        val server = FakeThreadServer(this)
        val rows = listOf(
            liveRow("r1", 9, """[{"kind":"steps","steps":[{"label":"Web fetch","count":2}]},{"kind":"progress","text":"Retrying the model request…","activity":true,"modelRetry":true}]"""),
            liveRow("r2", 12, """[{"kind":"progress","text":"Searching the web: ferries","activity":true}]"""),
        )
        server.json("/api/app/thread", FakeThreadServer.thread(rows, extra = ""","activeRuns":[${activeRun("r2")},${activeRun("r1")}]"""))
        val store = store(server)
        store.load()
        assertEquals(WorkingLine.Waiting(ModelWait.Retry), store.line)
        store.on(21, "run.completed")
        assertEquals(WorkingLine.Activity("Searching the web: ferries"), store.line)
    }

    private suspend fun ThreadStore.write(seq: Long, words: String, runId: String = "r1") =
        on(seq, "thread.progress", """{"delta":"$words","streaming":true}""", runId)

    private suspend fun ThreadStore.saved(seq: Long, words: String, runId: String = "r1") =
        on(seq, "thread.message.created", """{"role":"bot","messageId":"m$seq","blocks":[{"kind":"text","text":"$words"}]}""", runId)

    @Test
    fun theRowGoesWhileTheReplyIsWrittenAndComesBackForAStep() = runTest {
        val store = store()
        store.on(1, "run.started")
        store.tool(2, "web_search")
        assertEquals(step(StepKind.WEB_SEARCH), store.line)
        store.write(3, "  ")
        assertEquals(step(StepKind.WEB_SEARCH), store.line, "blank text says nothing yet")
        store.write(4, "Found")
        assertNull(store.line)
        store.write(5, " two ferries.")
        assertNull(store.line)
        // What it does next is told before its call is, and stays told after that.
        store.activity(6, "Reading a page: timetable")
        assertEquals(WorkingLine.Activity("Reading a page: timetable"), store.line)
        store.tool(7, "web_fetch")
        assertEquals(WorkingLine.Activity("Reading a page: timetable"), store.line)
        store.activity(8, "")
        assertEquals(step(StepKind.WEB_PAGE), store.line, "the text is older than the step")
        store.write(9, " The first is at 6.")
        assertNull(store.line)
        store.tool(10, "shell")
        assertEquals(step(StepKind.COMMAND), store.line)
    }

    @Test
    fun aReplyGoesOnWhereItWasWhenOnlyTheActivityEnds() = runTest {
        val store = store()
        store.on(1, "run.started")
        store.write(2, "Found two ferries.")
        store.on(3, "thread.progress", """{"thinkingDelta":"Hmm"}""")
        assertNull(store.line)
        store.activity(4, "Checking")
        store.activity(5, "")
        assertNull(store.line)
        // A question to the person is a card, not a step.
        store.tool(6, "ask_user")
        assertNull(store.line)
        store.on(7, "thread.progress", """{"reset":true}""")
        assertEquals(WorkingLine.Thinking, store.line)
    }

    @Test
    fun aToolCalledInTheMiddleOfASentenceWaitsForItsEnd() = runTest {
        val store = store()
        store.on(1, "run.started")
        store.write(2, "Let me check the")
        store.tool(3, "web_search")
        assertEquals(step(StepKind.WEB_SEARCH), store.line)
        store.write(4, " timetable")
        assertEquals(step(StepKind.WEB_SEARCH), store.line)
        store.write(5, " first.")
        assertEquals(step(StepKind.WEB_SEARCH), store.line)
        store.write(6, " It leaves at 6")
        assertNull(store.line)
    }

    @Test
    fun textSentWholeCountsFromTheLastStep() = runTest {
        val store = store()
        suspend fun whole(seq: Long, text: String) = store.on(seq, "thread.progress", """{"text":"$text","streaming":true}""")
        store.on(1, "run.started")
        whole(2, "Found two.")
        assertNull(store.line)
        store.tool(3, "web_search")
        whole(4, "Found two.")
        assertEquals(step(StepKind.WEB_SEARCH), store.line, "nothing new was written")
        whole(5, "Found two. The first")
        assertNull(store.line)
        store.tool(6, "web_search")
        whole(7, "No")
        store.write(8, " ferries")
        assertNull(store.line)
    }

    @Test
    fun oneOfTwoWritingHidesTheRowOfBoth() = runTest {
        val store = store()
        store.on(1, "run.started")
        store.on(2, "run.started", runId = "r2")
        store.write(3, "Found two ferries.")
        store.activity(4, "Searching the web: trains", runId = "r2")
        assertNull(store.line)
        store.tool(5, "write_file", runId = "r2")
        assertNull(store.line)
        // The one that writes goes on to a step, then ends.
        store.tool(6, "shell")
        assertEquals(step(StepKind.COMMAND), store.line)
        store.write(7, " The first is at 6.")
        assertNull(store.line)
        store.on(8, "run.completed")
        assertEquals(WorkingLine.Activity("Searching the web: trains"), store.line)
    }

    @Test
    fun aRequestThatWaitsIsToldOfWhileTextShows() = runTest {
        val store = store()
        store.on(1, "run.started")
        store.on(2, "run.started", runId = "r2")
        store.write(3, "Found two")
        store.activity(4, "Retrying the model request…", more = ""","modelRetry":true""")
        assertEquals(WorkingLine.Waiting(ModelWait.Retry), store.line)
        store.write(5, " ferries", runId = "r2")
        assertEquals(WorkingLine.Waiting(ModelWait.Retry), store.line, "also while another writes")
        store.activity(6, "Waiting for model usage limit", more = ""","quotaRetryAt":1798086600000""")
        assertEquals(WorkingLine.Waiting(ModelWait.Quota(Instant.fromEpochMilliseconds(1_798_086_600_000))), store.line)
        store.write(7, " ferries")
        assertNull(store.line)
    }

    @Test
    fun nothingShowsBetweenTheLastWordsAndTheFinishedMessage() = runTest {
        val store = store()
        store.on(1, "run.started")
        store.tool(2, "web_search")
        store.write(3, "Found two.")
        store.saved(4, "Found two.")
        assertNull(store.line)
        assertEquals(1, store.state.value.writing.size)
        advanceTimeBy(500)
        assertNull(store.line)
        store.on(5, "run.completed")
        assertEquals(emptyList(), store.state.value.writing)
    }

    @Test
    fun aMessageOnTheWayIsFollowedByTheRowAgain() = runTest {
        val store = store()
        store.on(1, "run.started")
        store.write(2, "I will look.")
        store.saved(3, "I will look.")
        assertNull(store.line)
        store.tool(4, "web_search")
        assertEquals(step(StepKind.WEB_SEARCH), store.line)
        // Also when nothing more is heard of it.
        store.write(5, "One more.")
        store.saved(6, "One more.")
        assertNull(store.line)
        advanceTimeBy(1_001)
        runCurrent()
        assertEquals(step(StepKind.WEB_SEARCH), store.line)
    }

    @Test
    fun aReplyThatStoppedForAnAnswerIsNotBeingWrittenWhenItGoesOn() = runTest {
        val store = store()
        store.on(1, "run.started")
        store.write(2, "Which one")
        store.on(3, "run.waiting_input")
        store.on(4, "run.started")
        assertEquals(WorkingLine.Thinking, store.line)
        store.write(5, "The early one")
        assertNull(store.line)
    }

    @Test
    fun theRowStaysWhereRepliesAreNotShownAsTheyAreWritten() = runTest {
        val store = store()
        store.on(1, "run.started")
        store.write(2, "Found two.")
        assertEquals(WorkingLine.Thinking, workingLine(store.state.value.writing, streamed = false))
        store.saved(3, "Found two.")
        assertEquals(WorkingLine.Thinking, workingLine(store.state.value.writing, streamed = false))
    }

    @Test
    fun aChatOpenedMidwayKnowsWhetherTheReplyIsBeingWritten() = runTest {
        val steps = """{"kind":"steps","steps":[{"label":"Web search","count":1}]}"""
        suspend fun opened(blocks: String): ThreadStore {
            val server = FakeThreadServer(this)
            server.json("/api/app/thread", FakeThreadServer.thread(listOf(liveRow("r1", 9, "[$blocks]")), extra = ""","activeRuns":[${activeRun("r1")}]"""))
            return store(server).also { it.load() }
        }
        assertNull(opened("""$steps,{"kind":"progress","text":"Found two"}""").line)
        assertEquals(step(StepKind.WEB_SEARCH), opened("""{"kind":"text","text":"I will look."},$steps""").line)
        val waits = opened("""{"kind":"progress","text":"Let me","pendingToolNames":["web_search"]}""")
        assertEquals(step(StepKind.WEB_SEARCH), waits.line)
        waits.write(21, " look.")
        assertEquals(step(StepKind.WEB_SEARCH), waits.line)
        waits.write(22, " Found two")
        assertNull(waits.line)
        val busy = opened("""{"kind":"text","text":"I will look."},$steps,{"kind":"progress","text":"Found two"},{"kind":"progress","text":"Checking","activity":true}""")
        assertEquals(WorkingLine.Activity("Checking"), busy.line)
        busy.activity(21, "")
        assertNull(busy.line, "back at the text under it")
    }

    /** A load is ahead of the stream after a reconnect, which then tells of the same call. */
    @Test
    fun aStepALoadKnewOfFirstStillEndsTheText() = runTest {
        val server = FakeThreadServer(this)
        val store = store(server)
        store.on(1, "run.started")
        store.write(2, "I will look.")
        val row = liveRow("r1", 5, """[{"kind":"text","text":"I will look."},{"kind":"steps","steps":[{"label":"Web search","count":1}]}]""")
        server.json("/api/app/thread", FakeThreadServer.thread(listOf(row), extra = ""","activeRuns":[${activeRun("r1")}]"""))
        store.load()
        store.tool(3, "web_search")
        assertEquals(step(StepKind.WEB_SEARCH), store.line)
        assertEquals(1, store.state.value.runs.single().steps.single().count)
    }

    private suspend fun ThreadStore.of(bot: String, seq: Long, type: String, payload: String = "{}") =
        apply(FakeThreadServer.decode(FakeThreadServer.event(seq, type, payload, "run-$bot").replace("\"botId\":\"b1\"", "\"botId\":\"$bot\"")))

    private fun ThreadStore.lines(group: Boolean = true) = botsAtWork(state.value.writing, group).map { bot -> bot.runs.map { it.botId } to bot.line }

    /** In a group each bot has its own words; in a bot's own chat it shares them with its helper. */
    @Test
    fun eachBotOfAGroupHasItsOwnLine() = runTest {
        val store = ThreadStore(FakeThreadServer(this).api, ChatTarget(groupId = "g1"), backgroundScope)
        assertEquals(emptyList(), store.lines())
        store.of("writer", 1, "run.started")
        store.of("planner", 2, "run.started")
        store.of("writer", 3, "agent.tool.called", """{"name":"web_search","executionId":"x3"}""")
        assertEquals(listOf(listOf("writer") to step(StepKind.WEB_SEARCH), listOf("planner") to WorkingLine.Thinking), store.lines())
        assertEquals(listOf(listOf("writer", "planner") to step(StepKind.WEB_SEARCH)), store.lines(group = false))
        // The reply one of them writes stands in the chat, and the other is still at work.
        store.of("planner", 4, "thread.progress", """{"delta":"The ferry leaves","streaming":true}""")
        assertEquals(listOf(listOf("writer") to step(StepKind.WEB_SEARCH)), store.lines())
        assertEquals(emptyList(), store.lines(group = false))
        store.of("writer", 5, "run.completed")
        assertEquals(emptyList(), store.lines())
    }
}
