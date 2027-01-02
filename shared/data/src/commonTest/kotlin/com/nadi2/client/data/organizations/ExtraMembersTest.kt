package com.nadi2.client.data.organizations

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.getOrNull
import com.nadi2.client.data.onboarding.PlanStatus
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class ExtraMembersTest {
    private val asked = mutableListOf<String>()

    private suspend fun people(extra: String?, members: String = "", invitations: String = "", canManage: Boolean = true, accepting: Int? = null): OrganizationPeople {
        val api = OrganizationsApi(
            AppApiTransport(
                Nadi2Config("https://example.test"), token = { "t" }, spaceId = { "s1" },
                engine = MockEngine { request ->
                    asked += request.url.encodedPathAndQuery.removePrefix("/api/app")
                    val more = extra?.let { ""","extraMembers":$it""" }.orEmpty()
                    respond("""{"members":[$members],"invitations":[$invitations],"canManage":$canManage,"allowedDomains":[]$more}""", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
                },
            ),
        )
        return assertNotNull(api.people("o1", accepting).getOrNull())
    }

    private val billing = """{"count":2,"priceCents":500,"currency":"usd","monthlyTotalCents":1000,"ifAccepted":{"invitations":2,"count":4,"monthlyTotalCents":2000}}"""

    private fun extra(canManage: Boolean = true, reason: String = "null", store: String = "null", billing: String = "null", more: String = "") =
        """{"enabled":true,"canManage":$canManage,"blockedReason":$reason,"store":$store,"planName":"Pro","billing":$billing$more}"""

    @Test
    fun theOwnerIsToldWhatMembersCost() = runTest {
        val people = people(
            extra(billing = billing),
            members = """{"userId":"u1","role":"owner","costKind":"included"},{"userId":"u2","costKind":"paid"},{"userId":"u4","guest":true,"costKind":"free"}""",
            invitations = """{"id":"i1","email":"e@example.test","costKind":"after_joining"}""",
            accepting = 2,
        )
        assertEquals(listOf("/organizations/o1/members?accepting=2"), asked)
        assertTrue(people.changesPeople)
        assertEquals(listOf<MemberCost?>(MemberCost.INCLUDED, MemberCost.PAID, MemberCost.FREE), people.members.map { it.cost })
        assertEquals(MemberCost.AFTER_JOINING, people.invitations.single().cost)
        val bill = assertNotNull(people.extra?.bill)
        assertEquals(ExtraMembersBill(2, 500, "usd", 1000, ExtraMembersBill.After(4, 2000)), bill)
        assertEquals(ExtraMembersBill.After(1, 500), bill.afterRemoval)
        assertEquals(ExtraMembersBill.After(0, 0), bill.copy(count = 0).afterRemoval)
    }

    @Test
    fun anAdminManagesAndIsToldNoAmounts() = runTest {
        val people = people(extra())
        assertTrue(people.changesPeople)
        assertNull(people.extra?.bill)
        assertNull(people.extra?.blocked)
    }

    @Test
    fun aPlanThatTakesNobodySaysWhy() = runTest {
        for ((reason, store, blocked) in listOf(
            Triple("\"store_billed\"", "\"app_store\"", MembersBlocked.APPLE),
            Triple("\"store_billed\"", "\"google_play\"", MembersBlocked.GOOGLE),
            Triple("\"store_billed\"", "\"another\"", MembersBlocked.STORE),
            Triple("\"plan_required\"", "null", MembersBlocked.PLAN),
            Triple("\"not_owner\"", "null", null),
            Triple("\"another\"", "null", null),
        )) {
            val people = people(extra(canManage = false, reason = reason, store = store, billing = billing))
            assertEquals(blocked, people.extra?.blocked, reason)
            // The older field still says owner or admin.
            assertTrue(people.canManage)
            assertFalse(people.changesPeople)
            assertNull(people.extra?.bill, "nothing is billed on a plan without them")
        }
    }

    @Test
    fun withoutItOrSwitchedOffTheOlderFieldDecides() = runTest {
        for (off in listOf(null, "null", "{}", """{"enabled":false,"canManage":false,"blockedReason":null,"store":null,"planName":null,"billing":null}""")) {
            val people = people(off)
            assertNull(people.extra, off)
            assertTrue(people.changesPeople, off)
            assertFalse(people(off, canManage = false).changesPeople, off)
        }
        assertEquals("/organizations/o1/members", asked.first())
    }

    @Test
    fun anythingMissingOrNewMakesNoAmountUp() = runTest {
        for (part in listOf("{}", """{"count":2,"priceCents":500,"monthlyTotalCents":1000}""", """{"count":2,"currency":"usd","monthlyTotalCents":1000}""")) assertNull(people(extra(billing = part)).extra?.bill, part)
        val without = assertNotNull(people(extra(billing = """{"count":2,"priceCents":500,"currency":"USD","monthlyTotalCents":1000,"later":1}""", more = ""","later":{}""")).extra?.bill)
        assertEquals("usd", without.currency)
        assertNull(without.ifAccepted)
        assertNull(people(extra(), members = """{"userId":"u2","costKind":"another"}""").members.single().cost)
    }

    @Test
    fun extraMembersDoNotMultiplyThePriceOfThePlan() {
        fun plan(name: String?, seats: Int) = PlanStatus(access = true, plan = name, seats = seats).pricedSeats
        assertEquals(listOf(1, 1, 1), listOf(plan("pro", 1), plan("pro", 3), plan("max", 2)))
        // A Team pays its price for each person, as an older server says without naming the plan.
        assertEquals(listOf(3, 3, 1), listOf(plan("standard", 3), plan(null, 3), plan(null, 0)))
    }
}
