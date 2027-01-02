package com.nadi2.client.data.routines

import com.nadi2.client.api.Nadi2Json
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RoutineDraftTest {
    private fun routine(extra: String = "") = Nadi2Json.decodeFromString(
        Routine.serializer(),
        """{"id":"r1","botId":"b1","name":"Invoice emails","prompt":"Add it to the sheet.","crons":[],"timezone":"Asia/Kuala_Lumpur",
           "active":true,"notify":true,"webhookEnabled":true,"githubEnabled":false,"messageProvider":"slack","emailSenders":"owner",
           "eventFilters":{"email":{"contains":["invoice","past due"],"where":{"from":["billing@example.test"]}},"webhook":{"contains":["paid"]}},
           "modelProvider":null,"modelId":null,"thinkingLevel":null,"watch":null,"watchState":null,"lastRunAt":null,"nextRunAt":null,
           "createdAt":"2026-12-01T00:00:00.000Z","failurePaused":false$extra}""",
    )

    @Test
    fun anUntouchedDraftSendsNothing() {
        val original = RoutineDraft.from(routine())
        assertEquals(JsonObject(emptyMap()), original.updateBody(original))
        assertEquals("invoice, past due", original.contains[EventTrigger.EMAIL])
    }

    @Test
    fun anEditSendsOnlyWhatChanged() {
        val original = RoutineDraft.from(routine())
        val edited = original.copy(name = " Invoices ", crons = listOf("0 7 * * *"))
        assertEquals(
            """{"name":"Invoices","crons":["0 7 * * *"],"timezone":"Asia/Kuala_Lumpur"}""",
            edited.updateBody(original).toString(),
        )
    }

    @Test
    fun takingATriggerAwaySendsNullAndDropsItsConditions() {
        val original = RoutineDraft.from(routine())
        val body = original.copy(emailSenders = null).withoutChatTrigger().updateBody(original)
        assertEquals(
            """{"messageProvider":null,"emailSenders":null,"eventFilters":{"webhook":{"contains":["paid"]}}}""",
            body.toString(),
        )
    }

    @Test
    fun phrasesKeepTheChatsFieldConditions() {
        val original = RoutineDraft.from(routine())
        val edited = original.copy(contains = original.contains + (EventTrigger.EMAIL to "invoice,  , overdue"))
        assertEquals(
            """{"eventFilters":{"webhook":{"contains":["paid"]},"email":{"contains":["invoice","overdue"],"where":{"from":["billing@example.test"]}}}}""",
            edited.updateBody(original).toString(),
        )
        val removed = original.withoutWhere(EventTrigger.EMAIL, "from")
        assertEquals(emptyMap(), removed.where(EventTrigger.EMAIL))
        assertEquals(mapOf("from" to listOf("billing@example.test")), original.where(EventTrigger.EMAIL))
    }

    @Test
    fun aModelGoesWithItsProviderAndThinking() {
        val original = RoutineDraft.from(routine())
        val picked = original.copy(modelProvider = "anthropic", modelId = "claude-haiku-5-5", thinkingLevel = "low")
        assertEquals("""{"modelProvider":"anthropic","modelId":"claude-haiku-5-5","thinkingLevel":"low"}""", picked.updateBody(original).toString())
        assertEquals("""{"modelProvider":null,"modelId":null,"thinkingLevel":null}""", original.updateBody(picked).toString())
    }

    @Test
    fun aNewRoutineAsksForANameAnInstructionAndATrigger() {
        val draft = RoutineDraft.new("Asia/Kuala_Lumpur")
        assertEquals(listOf("0 9 * * *"), draft.crons)
        assertEquals(listOf(DraftProblem.NAME_MISSING, DraftProblem.PROMPT_MISSING), draft.problems())
        assertEquals(listOf(DraftProblem.TRIGGER_MISSING), draft.copy(name = "A", prompt = "B", crons = emptyList()).problems())
        assertEquals(listOf(DraftProblem.CRON_INVALID), draft.copy(name = "A", prompt = "B", crons = listOf("0 9 * *")).problems())
        val tooMany = draft.copy(name = "A", prompt = "B", webhookEnabled = true, contains = mapOf(EventTrigger.WEBHOOK to (1..11).joinToString(",")))
        assertEquals(listOf(DraftProblem.PHRASES), tooMany.problems())
        assertTrue(draft.copy(name = "A", prompt = "B").problems().isEmpty())
    }

    @Test
    fun aNewRoutineTellsItsOwnerAndSendsItsZone() {
        val body = RoutineDraft.new("Asia/Kuala_Lumpur").copy(name = "Morning briefing", prompt = "Summarise my day.").createBody()
        assertEquals(
            """{"name":"Morning briefing","prompt":"Summarise my day.","crons":["0 9 * * *"],"timezone":"Asia/Kuala_Lumpur","notify":true,""" +
                """"active":true,"inChat":false,"rememberItems":false,"webhookEnabled":false,"githubEnabled":false,"eventFilters":{}}""",
            body.toString(),
        )
    }

    @Test
    fun aCopyStartsOffWithoutTriggersThePersonMayNotAdd() {
        val theirs = routine(""","editable":false,"canUseInboundTriggers":false""")
        val copy = RoutineDraft.copyOf(theirs)
        assertEquals("Invoice emails (copy)", copy.name)
        assertEquals(false, copy.active)
        assertEquals(false, copy.webhookEnabled)
        assertNull(copy.emailSenders)
        assertEquals("slack", copy.messageProvider)
        assertEquals("{}", copy.eventFilters().toString())
        val mine = RoutineDraft.copyOf(routine())
        assertEquals(true, mine.webhookEnabled)
    }

    /** A routine with only what [triggers] adds to start it. */
    private fun startedBy(triggers: String, crons: String = "[]") = Nadi2Json.decodeFromString(
        Routine.serializer(),
        """{"id":"r2","botId":"b1","name":"CPU alerts","prompt":"Look into it.","crons":$crons,"timezone":"Asia/Kuala_Lumpur","active":true,
           "webhookEnabled":false,"githubEnabled":false,"messageProvider":null,"emailSenders":null,"eventFilters":{},"watch":null,
           "createdAt":"2026-12-01T00:00:00.000Z"$triggers}""",
    )

    private val spaceEvent = ""","subscriptions":[{"kind":"event","topic":"server.cpu.high","contains":["prod"],"where":{"region":["my"]}}]"""

    @Test
    fun aSpaceEventAloneIsATriggerAndASaveLeavesItAlone() {
        for (crons in listOf("[]", """["0 9 * * *"]""")) {
            val original = RoutineDraft.from(startedBy(spaceEvent, crons))
            assertEquals(emptyList(), original.problems(), crons)
            assertEquals(JsonObject(emptyMap()), original.updateBody(original))
            assertEquals("""{"name":"CPU news"}""", original.copy(name = "CPU news").updateBody(original).toString())
        }
        val both = RoutineDraft.from(startedBy(spaceEvent, """["0 9 * * *"]"""))
        val eventOnly = both.copy(crons = emptyList())
        assertEquals(emptyList(), eventOnly.problems(), "the Space event is left to start it")
        assertEquals("""{"crons":[],"timezone":"Asia/Kuala_Lumpur"}""", eventOnly.updateBody(both).toString())
    }

    @Test
    fun aConnectedAppsEventAloneIsATrigger() {
        val app = ""","subscriptions":[{"kind":"app","provider":"example","app":"crm","event":"deal.won","accountId":"a1"}]"""
        assertEquals(emptyList(), RoutineDraft.from(startedBy(app)).problems())
    }

    @Test
    fun withoutAnyTriggerItIsStillRefused() {
        for (none in listOf("", ""","subscriptions":[]""")) {
            assertEquals(listOf(DraftProblem.TRIGGER_MISSING), RoutineDraft.from(startedBy(none)).problems(), none)
        }
        // The server lists a webhook there too, so one taken away here must not count as left.
        val webhook = RoutineDraft.from(startedBy(""","subscriptions":[{"kind":"webhook"}]""").copy(webhookEnabled = true))
        assertEquals(emptyList(), webhook.problems())
        assertEquals(listOf(DraftProblem.TRIGGER_MISSING), webhook.copy(webhookEnabled = false).problems())
        // A copy is made without the Space event, so it needs a trigger of its own.
        assertEquals(listOf(DraftProblem.TRIGGER_MISSING), RoutineDraft.copyOf(startedBy(spaceEvent)).problems())
    }

    @Test
    fun theSummarySaysWhyItIsPaused() {
        assertEquals(RoutineSummary.Paused, routine().copy(active = false).summary())
        assertEquals(RoutineSummary.PausedAfterFailures, routine().copy(active = false, failurePaused = true).summary())
        assertEquals(RoutineSummary.NoTrigger, routine().copy(webhookEnabled = false, messageProvider = null, emailSenders = null).summary())
        val triggers = routine().summary() as RoutineSummary.Triggers
        assertEquals(listOf(RoutineSummary.Event.Kind.CHAT, RoutineSummary.Event.Kind.EMAIL, RoutineSummary.Event.Kind.WEBHOOK), triggers.events.map { it.kind })
        assertEquals(listOf("invoice", "past due"), triggers.events[1].words)
        assertEquals(TriggerIcon.CHAT, routine().triggerIcon())
    }

    @Test
    fun runsSayWhatBecameOfThem() {
        fun run(status: String, messageId: String? = null) = RoutineRun("x", "b1", status = status, createdAt = "2026-12-18T07:00:00.000Z", messageId = messageId)
        assertEquals(RunOutcome.REPLIED, run("completed", "m1").outcome())
        assertEquals(RunOutcome.NO_REPLY, run("completed").outcome())
        assertEquals(RunOutcome.FAILED, run("failed").outcome())
        assertEquals(RunOutcome.RUNNING, run("running").outcome())
        assertEquals(RunOutcome.WAITING, run("waiting_input").outcome())
    }
}
