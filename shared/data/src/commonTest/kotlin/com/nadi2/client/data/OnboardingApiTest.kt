package com.nadi2.client.data

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.getOrNull
import com.nadi2.client.data.onboarding.AppApiOnboarding
import com.nadi2.client.data.onboarding.PlanInterval
import com.nadi2.client.data.onboarding.PlanPrices
import com.nadi2.client.data.onboarding.SurveyAnswers
import com.nadi2.client.data.onboarding.SurveyUse
import com.nadi2.client.data.onboarding.TeamSize
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OnboardingApiTest {
    private val sent = mutableListOf<Pair<String, String>>()

    private fun TestScope.api(vararg answers: Pair<String, String>) = AppApiOnboarding(
        AppApiTransport(
            Nadi2Config("https://example.test"),
            token = { "t" },
            engine = MockEngine.create {
                dispatcher = StandardTestDispatcher(testScheduler)
                addHandler { request ->
                    val path = request.url.encodedPath.removePrefix("/api/app")
                    sent += path to ((request.body as? OutgoingContent.ByteArrayContent)?.bytes()?.decodeToString() ?: "")
                    val body = answers.toMap()[path]
                    respond(body ?: "", if (body != null) HttpStatusCode.OK else HttpStatusCode.NotFound, headersOf(HttpHeaders.ContentType, "application/json"))
                }
            },
        ),
    )

    @Test
    fun theSurveySendsOnlyWhatWasAnswered() = runTest {
        val api = api("/onboarding/survey" to """{"ok":true}""")
        api.saveSurvey(SurveyAnswers())
        assertEquals("{}", sent.last().second)
        api.saveSurvey(SurveyAnswers(SurveyUse.WORK, TeamSize.UP_TO_10, " A friend ", "  "))
        assertEquals("""{"use":"work","teamSize":"2-10","source":"A friend"}""", sent.last().second)
        // A team size belongs to work only.
        api.saveSurvey(SurveyAnswers(SurveyUse.PERSONAL, TeamSize.UP_TO_10, "", "Trips"))
        assertEquals("""{"use":"personal","reason":"Trips"}""", sent.last().second)
    }

    @Test
    fun aPlanIsChosenWhileThereIsNone() = runTest {
        val api = api("/billing/plan" to """{"access":false,"state":"none","canManage":true,"freePlanOffered":true,"subscriptionPrices":{"month":500,"year":5000},"storePurchasesEnabled":true,"bonusCredit":{"usd":0.99,"expiresAt":"2026-12-31T04:00:00.000Z"}}""")
        val plan = api.plan().getOrNull()!!
        assertTrue(plan.choosing)
        assertEquals(PlanPrices(500, 5000), plan.subscriptionPrices)
        assertEquals(0.99, plan.bonusCredit?.usd)
        assertFalse(plan.copy(access = true).choosing)
        assertFalse(plan.copy(canManage = false).choosing)
        // A plan that ended is not a first choice.
        assertFalse(plan.copy(state = "canceled").choosing)
    }

    @Test
    fun payingOnAComputerOpensAPage() = runTest {
        val api = api("/billing/checkout" to """{"url":"https://pay.example.test/1"}""")
        assertEquals(Nadi2Result.Success("https://pay.example.test/1"), api.checkout(PlanInterval.YEAR))
        assertEquals("""{"client":"desktop","interval":"year"}""", sent.last().second)
    }

    @Test
    fun aStorePurchaseIsSentAsTheStoreSignedIt() = runTest {
        val api = api("/billing/store-purchase" to """{"access":true,"state":"active","canManage":true,"doubleSubscription":true}""", "/billing/store-account" to """{"appAccountToken":"0b8f"}""")
        assertEquals("0b8f", api.storeAccountToken().getOrNull())
        assertEquals(true, api.storePurchase("jws").getOrNull()?.doubleSubscription)
        assertEquals("""{"signedTransaction":"jws","store":"app_store"}""", sent.last().second)
    }

    @Test
    fun theFirstBotIsNamedOrThereIsNone() = runTest {
        assertEquals("b1", api("/onboarding/first-bot" to """{"botId":"b1"}""").firstBot().getOrNull())
        assertEquals(Nadi2Result.Success(null), api("/onboarding/first-bot" to """{"botId":null}""").firstBot())
    }
}
