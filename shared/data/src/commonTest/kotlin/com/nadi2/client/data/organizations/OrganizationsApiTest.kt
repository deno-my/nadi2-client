package com.nadi2.client.data.organizations

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.getOrNull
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
import kotlinx.coroutines.test.runTest

class OrganizationsApiTest {
    private val sent = mutableListOf<String>()
    private var answer = """{"ok":true}"""
    private var status = HttpStatusCode.OK

    private val api = OrganizationsApi(
        AppApiTransport(
            Nadi2Config("https://example.test"), token = { "t" }, spaceId = { "s1" },
            engine = MockEngine { request ->
                val body = (request.body as? OutgoingContent.ByteArrayContent)?.bytes()?.decodeToString().orEmpty()
                sent += "${request.method.value} ${request.url.encodedPathAndQuery.removePrefix("/api/app/organizations")} $body".trim()
                respond(answer, status, headersOf(HttpHeaders.ContentType, "application/json"))
            },
        ),
    )

    @Test
    fun anOrganizationIsMadeRenamedAndDeleted() = runTest {
        answer = """{"id":"o2","name":"Bakery","defaultSpaceId":"s9","later":1}"""
        assertEquals("s9", api.create(" Bakery ").getOrNull())
        api.rename("o2", "Cafe")
        answer = """{"ok":true,"activeSpaceId":"s1"}"""
        assertEquals("s1", api.remove("o2").getOrNull())
        assertEquals(listOf("""POST  {"name":"Bakery"}""", """POST /o2 {"name":"Cafe"}""", "POST /o2/remove {}"), sent)
    }

    @Test
    fun theBudgetIsSentInCentsAndNoLimitIsSaid() = runTest {
        api.setBudget("o1", "u2", 3000)
        api.setBudget("o1", "u2", null)
        api.setAdmin("o1", "u2", true)
        api.removeMember("o1", "u/2")
        assertEquals(
            listOf("""POST /o1/members/u2/budget {"budgetCents":3000}""", """POST /o1/members/u2/budget {"budgetCents":null}""", """POST /o1/members/u2/role {"role":"admin"}""", "POST /o1/members/u%2F2/remove {}"),
            sent,
        )
    }

    @Test
    fun invitationsAndDomains() = runTest {
        answer = """{"failed":["a@b.co"],"manual":[{"email":"c@d.co","url":"https://example.test/join/1"}]}"""
        val done = api.invite("o1", listOf("a@b.co", "c@d.co")).getOrNull()!!
        assertEquals(listOf("a@b.co"), done.failed)
        assertEquals("https://example.test/join/1", done.manual.single().url)
        api.cancelInvitation("o1", "i1")
        answer = """{"allowedDomains":["example.com"]}"""
        assertEquals(listOf("example.com"), api.setDomain("o1", " Example.com", true).getOrNull())
        assertEquals(
            listOf("""POST /o1/invitations {"emails":["a@b.co","c@d.co"]}""", "POST /o1/invitations/i1/cancel {}", """POST /o1/domains {"domain":"example.com","allowed":true}"""),
            sent,
        )
    }

    @Test
    fun aServerWithoutSharedModelsHasNoneRatherThanAFailure() = runTest {
        status = HttpStatusCode.NotFound
        answer = """{"message":"Not found"}"""
        val none = assertIs<Nadi2Result.Success<OrganizationModels?>>(api.models("o1"))
        assertNull(none.value)
        status = HttpStatusCode.InternalServerError
        assertIs<Nadi2Result.Failure>(api.models("o1"))
    }

    @Test
    fun aRefusalNeverRepeatsAKeyOrAPassword() = runTest {
        status = HttpStatusCode.BadRequest
        answer = """{"message":"Key sk-secret-1 was refused","code":"BAD_REQUEST","status":400}"""
        val key = assertIs<Nadi2Result.Failure>(api.addModel("o1", NewOrganizationModel("openai", "m", "Ours", "sk-secret-1")))
        assertFalse("sk-secret-1" in key.error.message)
        assertEquals(400, assertIs<Nadi2Error.Http>(key.error).status)
        answer = """{"message":"No field for hunter22 on the page","code":"BAD_REQUEST","status":400}"""
        val form = WebsiteSignIn("https://shop.example.com/login", "Email", "aina@example.com", "Password", "hunter22", "Sign in", "Orders")
        val login = assertIs<Nadi2Result.Failure>(api.signIn("o1", "l1", form))
        assertFalse("hunter22" in login.error.message)
        assertFalse("hunter22" in form.toString() || "aina" in form.toString())
        answer = """{"message":"The page took too long","code":"BAD_REQUEST","status":400}"""
        assertEquals("The page took too long", assertIs<Nadi2Result.Failure>(api.signIn("o1", "l1", form)).error.message)
    }

    @Test
    fun aLoginIsAddedAndItsBotsAreChosen() = runTest {
        answer = """{"id":"l1","origin":"https://shop.example.com","name":"Shop","botIds":["b1"],"hasSession":false}"""
        val made = api.addLogin("o1", "https://shop.example.com", " Shop ", listOf("b1")).getOrNull()!!
        assertEquals("shop.example.com", made.site)
        answer = """{"ok":true}"""
        api.setBots("o1", "l1", listOf("b1", "b2"), expected = listOf("b1"))
        api.signOut("o1", "l1")
        api.removeLogin("o1", "l1")
        assertEquals(
            listOf(
                """POST /o1/vault {"origin":"https://shop.example.com","name":"Shop","botIds":["b1"]}""", """POST /o1/vault/l1/bots {"botIds":["b1","b2"],"expectedBotIds":["b1"]}""",
                "POST /o1/vault/l1/sign-out {}", "POST /o1/vault/l1/remove {}",
            ),
            sent,
        )
    }

    @Test
    fun aBudgetThatIsNotAnAmountIsNeverNoLimit() {
        assertEquals(TypedBudget.None, TypedBudget.of("  "))
        assertEquals(TypedBudget.Cents(3000), TypedBudget.of("30"))
        assertEquals(TypedBudget.Cents(3050), TypedBudget.of("$30,5"))
        assertEquals(TypedBudget.Cents(5), TypedBudget.of("0.05"))
        assertEquals(TypedBudget.Cents(0), TypedBudget.of("0"))
        for (wrong in listOf("abc", "-5", "1.234", "1,000.00", "$", ".5", "30 dollars", "99999999999")) assertEquals(TypedBudget.Unreadable, TypedBudget.of(wrong), wrong)
    }

    @Test
    fun theShareOfABudgetCountsWhatIsSetAside() {
        assertEquals(0.5f, MonthlyUsage(settledUsd = 10.0, reservedUsd = 5.0, budgetCents = 3000).share)
        assertEquals(1f, MonthlyUsage(settledUsd = 50.0, budgetCents = 3000).share)
        assertEquals(1f, MonthlyUsage(budgetCents = 0).share)
        assertNull(MonthlyUsage(settledUsd = 50.0).share)
    }

    @Test
    fun peopleAreFoundByNameAddressAndRole() {
        val people = OrganizationPeople(
            listOf(OrganizationMember("u1", "Aina", "aina@example.com", role = "owner"), OrganizationMember("u2", "Daniel", "dan@example.com", role = "admin"), OrganizationMember("u3", "", "guest@else.org", guest = true)),
            listOf(OrganizationInvitation("i1", "jo@example.com")), canManage = true,
        )
        assertEquals(listOf("u1", "u2"), people.members(PeopleFilter.EVERYONE, "EXAMPLE").map { it.userId })
        assertEquals(listOf("u3"), people.members(PeopleFilter.GUEST, "").map { it.userId })
        assertEquals(emptyList(), people.members(PeopleFilter.MEMBER, ""))
        assertEquals(1, people.invited(PeopleFilter.INVITED, "jo").size)
        assertEquals(emptyList(), people.invited(PeopleFilter.ADMIN, ""))
        assertEquals("guest@else.org", people.members[2].label)
        assertEquals(listOf(PeopleFilter.EVERYONE, PeopleFilter.OWNER, PeopleFilter.ADMIN, PeopleFilter.MEMBER), people.copy(canManage = false).filters)
    }

    @Test
    fun typedAddressesDomainsAndWebsites() {
        assertEquals(listOf("a@b.co", "c@d.co"), typedAddresses(" a@b.co, C@d.co ,, a@b.co"))
        assertNull(typedAddresses("a@b.co, nobody"))
        assertNull(typedAddresses(" , "))
        assertNull(typedAddresses((1..51).joinToString(",") { "p$it@b.co" }))
        assertTrue(isDomain("example.com"))
        for (wrong in listOf("example", ".com", "example.", "a b.co", "a@b.co", "https://b.co", "a..co")) assertFalse(isDomain(wrong), wrong)
        assertEquals("https://shop.example.com", websiteOrigin(" https://Shop.example.com/login?x=1 "))
        assertEquals("https://shop.example.com", websiteOrigin("shop.example.com"))
        for (wrong in listOf("http://shop.example.com", "shop", "", "ftp://a.co")) assertNull(websiteOrigin(wrong), wrong)
    }
}
