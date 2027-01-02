package com.nadi2.client.data.affiliate

import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.getOrNull
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.data.onboarding.AppApiOnboarding
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest

class AffiliateApiTest {
    private val sent = mutableListOf<String>()

    private suspend fun TestScope.transport(answer: String, status: Int = 200) = run {
        val config = Nadi2Config("https://example.test")
        val tokens = SessionTokenStore(InMemorySecureStore())
        tokens.saveToken(config, "token")
        val engine = MockEngine.create {
            dispatcher = StandardTestDispatcher(testScheduler)
            addHandler { request ->
                val body = (request.body as? OutgoingContent.ByteArrayContent)?.bytes()?.decodeToString().orEmpty()
                sent += "${request.method.value} ${request.url.encodedPathAndQuery.removePrefix("/api/app")} $body".trim()
                respond(answer, HttpStatusCode.fromValue(status), headersOf(HttpHeaders.ContentType, "application/json"))
            }
        }
        SessionManager(tokens, { null }, config, engine).also { it.restore() }.appTransport()
    }

    private suspend fun TestScope.api(answer: String, status: Int = 200) = AppApiAffiliate(transport(answer, status))

    @Test
    fun readsTheWholeOverview() = runTest {
        val overview = api(
            """{"code":"aina24","url":"https://nadi.example/?ref=aina24","codeChangeAt":"2027-01-20T00:00:00.000Z","availableCents":4250,"onHoldCents":1200,
                "nextRelease":{"at":"2027-01-10T00:00:00.000Z","amountCents":300},"open":true,"terms":{"planRateBps":1500,"topupRateBps":500,"earningMonths":12},"holdDays":30,
                "credit":{"minimumCents":500,"bonusBps":1000},"cashOut":{"minimumCents":2500,"banks":[{"id":"maybank","name":"Maybank"}]},"addCodeUntil":"2027-02-01T00:00:00.000Z"}""",
        ).overview().getOrNull()!!
        assertEquals(Instant.parse("2027-01-20T00:00:00Z"), overview.codeChangeAt)
        assertEquals(AffiliateOverview.Release(Instant.parse("2027-01-10T00:00:00Z"), 300), overview.nextRelease)
        assertEquals(AffiliateTerms(1500, 500, 12), overview.terms)
        assertEquals(listOf(AffiliateOverview.Bank("maybank", "Maybank")), overview.cashOut?.banks)
        assertEquals(Instant.parse("2027-02-01T00:00:00Z"), overview.addCodeUntil)
        assertTrue(overview.canConvert && overview.canCashOut)
        assertEquals(listOf("GET /affiliate"), sent)
    }

    @Test
    fun whatAServerDoesNotSayIsNotOffered() = runTest {
        val overview = api("""{"code":"aina24","url":"https://nadi.example/?ref=aina24","availableCents":-500,"onHoldCents":0,"credit":{"minimumCents":500}}""").overview().getOrNull()!!
        assertNull(overview.cashOut)
        assertNull(overview.addCodeUntil)
        assertNull(overview.nextRelease)
        assertFalse(overview.canCashOut || overview.canConvert)
        assertEquals(0, overview.credit.bonusBps)
    }

    @Test
    fun aPlanSaysWhetherThereIsAProgramAndAnOlderServersDoesNot() = runTest {
        assertTrue(AppApiOnboarding(transport("""{"access":true,"affiliate":true}""")).plan().getOrNull()!!.affiliate)
        assertFalse(AppApiOnboarding(transport("""{"access":true}""")).plan().getOrNull()!!.affiliate)
    }

    @Test
    fun readsTheListsInParts() = runTest {
        val referrals = api("""{"items":[{"id":"K7","name":"Mei L.","signedUpAt":"2026-12-28T00:00:00.000Z","plan":"pro","pastPlan":null},{"id":"Q2","name":"Jo","signedUpAt":"2026-12-20T00:00:00.000Z"}],"nextCursor":"c2"}""").referrals().getOrNull()!!
        assertEquals("c2", referrals.nextCursor)
        assertEquals(listOf("pro", null), referrals.items.map { it.plan })

        val earning = api(
            """{"items":[{"id":"e1","paidAt":"2026-12-28T00:00:00.000Z","person":{"id":"K7","name":"Mei L."},"kind":"plan","plan":"pro","interval":"month","status":"used","releasesAt":null,"paymentCents":2000,"amountCents":300,"unusedCents":0,"payouts":["P-1001"]},
                {"id":"e2","paidAt":"2026-12-28T00:00:00.000Z","person":{"id":"K7","name":"Mei L."},"kind":"topup","status":"available","amountCents":100}],"nextCursor":null}""",
        ).earnings("c2").getOrNull()!!
        assertNull(earning.nextCursor)
        assertEquals(listOf("P-1001"), earning.items[0].payouts)
        // Without more said, all of it is left.
        assertEquals(100, earning.items[1].unusedCents)

        val payout = api("""{"items":[{"id":"p1","number":"P-1002","createdAt":"2026-12-30T00:00:00.000Z","type":"bank","amountCents":2500,"bonusCents":0,"totalCents":2500,"status":"rejected","rejectReason":"Wrong name","bank":{"name":"Maybank","last4":"0042"}}]}""").payouts().getOrNull()!!
        assertEquals(AffiliatePayout.Destination("Maybank", "0042"), payout.items.single().bank)
        assertEquals("Wrong name", payout.items.single().rejectReason)
        assertEquals(listOf("GET /affiliate/referrals", "GET /affiliate/earnings?cursor=c2", "GET /affiliate/payouts"), sent)
    }

    @Test
    fun sendsTheAccountNumberAsTextWithItsZeros() = runTest {
        val api = api("""{"id":"p1","number":"P-1002","createdAt":"2026-12-30T00:00:00.000Z","type":"bank","amountCents":2500,"totalCents":2500,"status":"processing"}""")
        assertEquals("P-1002", api.cashOut(2500, "r1", BankAccount("maybank", "Aina", "0012345678")).getOrNull()?.number)
        api.convert(500, "r2")
        assertEquals(
            listOf(
                """POST /affiliate/cash-out {"amountCents":2500,"requestId":"r1","bank":{"bankId":"maybank","accountName":"Aina","accountNumber":"0012345678"}}""",
                """POST /affiliate/convert {"amountCents":500,"requestId":"r2"}""",
            ),
            sent,
        )
    }

    @Test
    fun aRefusalIsFinalAndAnythingUnclearIsNot() = runTest {
        val refused = assertIs<Nadi2Result.Failure>(api("""{"code":"AFFILIATE_BALANCE_TOO_LOW","status":409,"message":"Low"}""", 409).convert(500, "r")).error
        assertEquals(AffiliateRefusal.BALANCE_TOO_LOW, refused.refusal)
        assertFalse(refused.mayHaveGoneThrough)
        // An answer that cannot be read came after the money moved, or might have.
        assertTrue(assertIs<Nadi2Result.Failure>(api("<html>", 200).convert(500, "r")).error.mayHaveGoneThrough)
        assertTrue(assertIs<Nadi2Result.Failure>(api("", 502).convert(500, "r")).error.mayHaveGoneThrough)
        assertFalse(assertIs<Nadi2Result.Failure>(api("", 401).convert(500, "r")).error.mayHaveGoneThrough)
    }

    @Test
    fun aBankAccountStaysOutOfToString() = assertFalse("0012345678" in BankAccount("maybank", "Aina", "0012345678").toString())

    @Test
    fun anAccountNumberIsCheckedAsTheServerDoes() {
        assertEquals("0012345678", accountNumber("maybank", " 0012345678 "))
        assertNull(accountNumber("maybank", "1234567"))
        assertNull(accountNumber("maybank", "1234 5678 90"))
        assertEquals("900101145678", accountNumber(DUITNOW, "900101-14-5678"))
        assertEquals("+60123456789", accountNumber(DUITNOW, "+60 12 345 6789"))
        assertEquals("A1234567", accountNumber(DUITNOW, "a1234567"))
        assertNull(accountNumber(DUITNOW, "a@b.co"))
    }

    @Test
    fun aCodeIsFourToTwentyLettersAndNumbers() {
        assertEquals("aina24", affiliateCode(" AINA24 "))
        for (wrong in listOf("abc", "a".repeat(21), "aina-24", "aïna", "")) assertNull(affiliateCode(wrong), wrong)
    }

    @Test
    fun aBonusIsRoundedDown() {
        assertEquals(425, bonusCents(4250, 1000))
        assertEquals(50, bonusCents(509, 1000))
        assertEquals(0, bonusCents(509, 0))
    }
}
