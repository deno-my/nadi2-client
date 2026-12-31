package com.nadi2.client.data.approvals

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.Nadi2Json
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.thread.ChatTarget
import com.nadi2.client.data.thread.RuleDraft
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ApprovalsApiTest {
    private val asked = mutableListOf<String>()

    private fun api(answer: String, ofSpace: Boolean = false) = AppApiApprovals(
        AppApiTransport(
            Nadi2Config("https://example.test"), { "t" },
            engine = MockEngine { request ->
                val body = (request.body as? OutgoingContent.ByteArrayContent)?.bytes()?.decodeToString().orEmpty()
                asked += "${request.method.value} ${request.url.encodedPathAndQuery.removePrefix("/api/app/approvals")} $body".trim()
                respond(answer, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            },
        ),
        ofSpace,
    )

    private fun use(id: String, chain: String? = null) = RuleUse(id, "r", "Always allow $id", id, "allow", chainId = chain, chainSummary = chain?.let { "a && b" }, createdAt = "2026-12-10T07:12:00Z")

    @Test
    fun rulesAreReadAndWrittenForTheAccount() = runTest {
        val row = """{"id":"r1","kind":"exact","sentence":"Block rm","interpretation":"","effect":"deny","broad":false,"exact":{"toolName":"x"},"spaceId":null,"createdAt":"2026-12-10T07:12:00Z","useCount":0,"appliesIn":["never","ask","auto"],"lastUsedAt":null}"""
        val rule = assertIs<Nadi2Result.Success<List<ApprovalRule>>>(api("""{"target":{"scope":"account","spaceId":null},"mode":"ask","rules":[$row]}""").rules()).value.single()
        assertTrue(rule.everyMode)
        assertFalse(rule.editable)
        assertTrue(assertIs<Nadi2Result.Success<Boolean>>(api("""{"id":"r2","alreadySaved":true}""").create("Always ask", "d1")).value)
        api("""{"ok":true}""").remove(rule)
        api("""{"limit":null,"spent":0,"shown":true}""").setSpendingLimit(SpendingLimit(1250, "eur", SpendingPeriod.WEEK))
        api("""{"limit":null,"spent":0,"shown":true}""").setSpendingLimit(null)
        assertEquals(
            listOf(
                "GET /rules?scope=account", """POST /rules {"scope":"account","sentence":"Always ask","deviceId":"d1"}""", """POST /rules/r1/remove {"scope":"account","kind":"exact"}""",
                """POST /spending-limit {"limit":{"amount":1250,"currency":"eur","period":"week"}}""", """POST /spending-limit {"limit":null}""",
            ),
            asked,
        )
    }

    @Test
    fun aSpacesOwnRulesAndModeAreReadAndWrittenThere() = runTest {
        val rule = ApprovalRule("r1", "exact", "Block rm", effect = "deny", createdAt = "2026-12-10T07:12:00Z")
        api("""{"mode":"ask"}""", ofSpace = true).run {
            review()
            setMode(ApprovalMode.AUTO)
        }
        api("""{"rules":[]}""", ofSpace = true).rules()
        api("""{"ok":true}""", ofSpace = true).run {
            create("Always ask")
            update("r1", "Never")
            remove(rule)
        }
        assertEquals(
            listOf(
                "GET /mode?scope=space", """POST /mode {"scope":"space","mode":"auto"}""", "GET /rules?scope=space", """POST /rules {"scope":"space","sentence":"Always ask"}""",
                """POST /rules/r1 {"sentence":"Never"}""", """POST /rules/r1/remove {"scope":"space","kind":"exact"}""",
            ),
            asked,
        )
    }

    @Test
    fun aRuleIsDraftedFromACardAndSavedWithItsAnswer() = runTest {
        val action = """{"toolName":"bash","command":"pnpm test","deviceId":"d1"}"""
        assertEquals("Always allow pnpm test", assertIs<Nadi2Result.Success<String>>(api("""{"sentence":"Always allow pnpm test"}""").draft(RuleDraft(Nadi2Json.parseToJsonElement(action) as JsonObject))).value)
        val saved = """{"ok":true,"rule":{"id":"r1","sentence":"Always allow pnpm test"}}"""
        assertFalse(assertIs<Nadi2Result.Success<Boolean>>(api(saved).saveAndAllow(ChatTarget(botId = "b1"), "run1", "m1", "Always allow pnpm test", "d1")).value)
        val already = """{"ok":true,"rule":{"id":"r1","sentence":"x","alreadySaved":true}}"""
        assertTrue(assertIs<Nadi2Result.Success<Boolean>>(api(already).saveAndAllow(ChatTarget(groupId = "g1"), "run1", "m1", "x")).value)
        assertEquals(
            listOf(
                "POST /rules/draft $action",
                """POST /rules/save-and-allow {"botId":"b1","runId":"run1","messageId":"m1","sentence":"Always allow pnpm test","deviceId":"d1"}""",
                """POST /rules/save-and-allow {"groupId":"g1","runId":"run1","messageId":"m1","sentence":"x"}""",
            ),
            asked,
        )
    }

    @Test
    fun amountsAreReadTheWayPeopleTypeThem() {
        val read = mapOf("200" to 20_000L, "1,000" to 100_000L, "12,50" to 1_250L, ".99" to 99L, "1.234,56" to 123_456L, "1 234" to 123_400L, "5." to 500L, "1000000" to 100_000_000L)
        for ((typed, cents) in read) assertEquals(cents, parseSpendingAmount(typed), typed)
        for (typed in listOf("", "0", ".", "abc", "-5", "1.2.3", "1,234,56", "1000001", "99999999999999999999")) assertNull(parseSpendingAmount(typed), typed)
    }

    @Test
    fun aChainedCommandIsOneEntryWithItsPartsInOrder() {
        val entries = listOf(use("b", "c"), use("a", "c"), use("z")).entries()
        assertEquals(listOf("a && b", null), entries.map { it.line })
        assertEquals(listOf("a", "b"), entries.first().parts.map { it.id })
    }

    @Test
    fun onlyAnAllowingRuleIsStoppedByWhatAlwaysAsks() {
        assertTrue(RuleReading(true, effect = ApprovalRule.ALLOW, alwaysAsks = listOf("sudo")).blocksSaving)
        assertFalse(RuleReading(true, effect = ApprovalRule.ASK, alwaysAsks = listOf("sudo")).blocksSaving)
        assertTrue(RuleReading(true, suggestedSentence = "Always allow ls").blocksSaving)
    }
}
