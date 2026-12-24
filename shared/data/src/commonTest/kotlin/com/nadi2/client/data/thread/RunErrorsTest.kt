package com.nadi2.client.data.thread

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

class RunErrorsTest {
    private val now = Instant.parse("2026-10-01T00:00:00Z")

    private fun read(text: String) = runErrorOf(text, now)

    @Test
    fun aKeyAtItsLimitIsFixedByAnotherKey() {
        val error = read(
            """403: {"message":"Key limit exceeded (weekly limit). $20.05 of $20.00 used; resets 2026-10-12T00:00:00.000Z.","code":403,"metadata":{"limit_source":"openrouter_key_limit"}}""",
        )
        assertEquals(RunErrorSummary.KEY_LIMIT, error.summary)
        assertEquals(RunErrorProvider.OPENROUTER to RunErrorPeriod.WEEKLY, error.provider to error.period)
        assertEquals(Instant.parse("2026-10-12T00:00:00Z"), error.resetAt)
        assertEquals(RunErrorRecovery.CONNECTION, error.recovery)
        assertFalse(error.offersRetry)
    }

    @Test
    fun anAccountOutOfCreditOrQuotaIsFixedByAnotherModel() {
        for (text in listOf(
            """{"error":{"message":"Insufficient credits","code":402,"metadata":{"provider_name":"OpenAI"}}}""",
            """402: {"error":{"message":"Usage limit exceeded","limit":"weekly","reset_at":"2099-01-01"}}""",
            """429 {"error":{"message":"Rate limit exceeded: free-models-per-day","code":429,"metadata":{"headers":{"Retry-After":"7200"}}}}""",
        )) {
            val error = read(text)
            assertEquals(RunErrorRecovery.MODEL, error.recovery, text)
            assertTrue(error.summary == RunErrorSummary.CREDIT_LIMIT || error.summary == RunErrorSummary.SPENDING_LIMIT, text)
            assertFalse(error.offersRetry)
        }
    }

    @Test
    fun aShortRateLimitOnlyNeedsAnotherTry() {
        val error = read("""429: {"message":"Too many requests"}""")
        assertEquals(RunErrorSummary.RATE_LIMITED to null, error.summary to error.recovery)
        assertTrue(error.offersRetry)
    }

    @Test
    fun eachFailureNamesItsFix() {
        for ((text, summary, recovery) in listOf(
            Triple("""401: {"message":"Incorrect API key"}""", RunErrorSummary.API_KEY_REJECTED, RunErrorRecovery.CONNECTION),
            Triple("""404: {"message":"No such model"}""", RunErrorSummary.CANNOT_RUN_MODEL, RunErrorRecovery.MODEL),
            Triple("503 Service Unavailable", RunErrorSummary.OVERLOADED, RunErrorRecovery.MODEL),
            Triple("prompt is too long: 210000 tokens", RunErrorSummary.CONVERSATION_TOO_LONG, RunErrorRecovery.MODEL),
            Triple("Connection error.", RunErrorSummary.UNREACHABLE, null),
            Triple("Request timed out.", RunErrorSummary.TOO_SLOW, null),
            Triple("Not enough model credits. Add credits in Billing or connect your own API key.", RunErrorSummary.CREDITS_EXHAUSTED, RunErrorRecovery.CONNECTION),
            Triple("Your subscription has ended, so your bots are paused. Resubscribe to keep running bots.", RunErrorSummary.PLAN_ENDED, RunErrorRecovery.SUBSCRIPTION),
            Triple("Claude Opus isn't connected. Connect it in Settings or pick another model.", RunErrorSummary.MODEL_NOT_CONNECTED, RunErrorRecovery.CONNECTION),
            Triple("Internal server error", RunErrorSummary.SOMETHING_WRONG, null),
            Triple("The computer did not start. Try again.", RunErrorSummary.AS_SAID, null),
            Triple("Something nobody has seen before", RunErrorSummary.PROVIDER_ERROR, null),
        )) {
            val error = read(text)
            assertEquals(summary to recovery, error.summary to error.recovery, text)
        }
        assertTrue(read("503 Service Unavailable").offersRetry)
        assertEquals(listOf("\$0.03", "\$0.12"), read("Not enough credit to start the computer. You have \$0.03. Starting a computer needs at least \$0.12.").values)
    }

    @Test
    fun aFailureOfAConnectionOrOfTheBackupsIsReadThrough() {
        val rejected = read("""{"modelConnectionVersion":1,"connection":"Work key","error":"401: {\"message\":\"Incorrect API key\"}"}""")
        assertEquals(RunErrorSummary.KEY_REJECTED to listOf("Work key"), rejected.summary to rejected.values)

        val backups = read("""{"modelFallbackVersion":1,"primaryError":"429: Too many requests","backups":[{"provider":"openai","modelId":"m","status":"failed","reason":"Overloaded"}]}""")
        assertEquals(RunErrorSummary.RATE_LIMITED to RunErrorBackups.FAILED, backups.summary to backups.backups)
        assertEquals("429: Too many requests\nopenai m: Overloaded", backups.details)
    }

    @Test
    fun anErrorNestedTooDeepIsNotFollowed() {
        val deep = "[".repeat(12_000) + "0" + "]".repeat(12_000)
        assertEquals(RunErrorSummary.ENDPOINT_PAUSED, read("""409: {"error":{"message":"The endpoint is paused.","metadata":{"nested":$deep}}}""").summary)
    }
}
