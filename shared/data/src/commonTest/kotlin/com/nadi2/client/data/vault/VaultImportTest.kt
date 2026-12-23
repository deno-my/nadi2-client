package com.nadi2.client.data.vault

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.asksWhoIsThere
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VaultImportTest {
    private fun file(text: String) = assertIs<VaultImport.Read.File>(VaultImport.read(text)).file

    private val asked = mutableListOf<String>()

    private fun api(status: HttpStatusCode = HttpStatusCode.OK, answer: (String) -> String) = AppApiVault(
        AppApiTransport(
            Nadi2Config("https://example.test"), { "t" },
            engine = MockEngine { request ->
                val body = (request.body as? OutgoingContent.ByteArrayContent)?.bytes()?.decodeToString().orEmpty()
                asked += "${request.method.value} ${request.url.encodedPathAndQuery.removePrefix("/api/app")} $body".trim()
                respond(answer(body), status, headersOf(HttpHeaders.ContentType, "application/json"))
            },
        ),
    )

    @Test
    fun rowsAreReadByTheNamesOfTheirColumns() {
        val read = file("\uFEFFName,Login URI,E-mail Address,Username,Password,Notes\r\nShop,shop.example,me@x.example,,\" p,1\",\"two\r\nlines\"\r\n\r\n,\"ftp://x, https://Bank.example/login\",,aina,\"a\"\"b\",\r\n")
        assertEquals(listOf("Shop", ""), read.rows.map { it.title })
        assertEquals(listOf("https://shop.example", "https://bank.example"), read.rows.map { it.origin })
        assertEquals(listOf("me@x.example", "aina"), read.rows.map { it.username })
        assertEquals(listOf(" p,1", "a\"b"), read.rows.map { it.password })
        // The note on two lines does not shift the row after it.
        assertEquals(listOf(2, 5), read.lines)
    }

    @Test
    fun aFileThatIsNoExportSaysWhy() {
        fun refused(text: String) = assertIs<VaultImport.Read.Refused>(VaultImport.read(text)).problem
        assertEquals(ImportFileProblem.NO_LOGINS, refused("a,b\n1,2"))
        assertEquals(ImportFileProblem.NO_LOGINS, refused(""))
        assertEquals(ImportFileProblem.UNREADABLE, refused("url,password\nx,\"open"))
        assertEquals(ImportFileProblem.UNREADABLE, refused("url,password\nx,a\"b"))
    }

    @Test
    fun rowsThatCannotBeSavedAreNamedByLineAndTitle() {
        val read = file("title,url,password\nHome router,http://192.168.1.1,x\nMail,https://mail.example,\nNumber,3.14,x\nx,https://a.example,b,c\n,https://b.example,${"x".repeat(5_000)}")
        assertEquals(
            listOf(
                ImportProblem(2, "Home router", ImportReason.NOT_HTTPS), ImportProblem(3, "Mail", ImportReason.NO_PASSWORD), ImportProblem(4, "Number", ImportReason.NOT_HTTPS),
                ImportProblem(5, "", ImportReason.INVALID), ImportProblem(6, "b.example", ImportReason.INVALID),
            ),
            read.problems,
        )
    }

    @Test
    fun whatIsSavedOrRepeatedIsNotSentAgain() {
        val read = file("title,url,username,password\nA,https://a.example,me,1\nA2,https://a.example,me,2\nB,https://b.example,me,1\nC,https://c.example,me,1")
        val plan = ImportPlan(read, listOf(VaultItem("b", "https://z.example", VaultAuth("login"), preview = VaultPreview(username = "me"), alsoOn = listOf("https://b.example"))))
        assertEquals(listOf("A", "C"), plan.rows.map { it.title })
        assertEquals(2, plan.adds(null))
        assertEquals(mapOf(ImportReason.DUPLICATE to 1, ImportReason.REPEAT to 1), plan.counts(null))
        // Once the server answered, the repeat has the answer of the row it repeats.
        val refused = ImportResult(1, listOf(ImportResult.Row(0, ImportReason.INVALID)))
        assertEquals(mapOf(ImportReason.DUPLICATE to 1, ImportReason.INVALID to 2), plan.counts(refused))
        assertEquals(mapOf(ImportReason.DUPLICATE to 2), plan.counts(ImportResult(2)))
    }

    @Test
    fun aLongFileGoesInBatchesAndStopsWhenTheVaultIsFull() = runTest {
        val rows = List(250) { ImportRow("t$it", "https://a$it.example", "", "p") }
        var calls = 0
        val api = api { calls++; if (calls == 1) """{"added":100,"skipped":{},"notSaved":[]}""" else """{"added":99,"skipped":{},"notSaved":[{"index":4,"reason":"limit"}]}""" }
        val result = assertIs<Nadi2Result.Success<ImportResult>>(api.importAll(rows)).value
        assertEquals(2, calls)
        assertEquals(199, result.added)
        assertEquals(listOf(104) + (200..249), result.notSaved.map { it.index })
    }

    @Test
    fun anItemIsReadSavedAndRemovedForTheAccount() = runTest {
        val row = """{"name":"shop","origin":"https://shop.example","auth":{"type":"login"},"title":"Shop","note":"","preview":{"username":"me","otp":true},"policy":"ask","allBots":true,"botIds":[],"alsoOn":[],"createdAt":"x","updatedAt":"x"}"""
        val item = assertIs<Nadi2Result.Success<List<VaultItem>>>(api { """[$row,{"name":"odd","origin":"","auth":null,"title":"odd","note":"","createdAt":"x","updatedAt":"x"}]""" }.items()).value
        assertEquals(VaultKind.LOGIN, item[0].kind)
        assertNull(item[1].kind)
        api { row }.save(VaultSave("shop", "https://shop.example", VaultAuth("login"), title = "Shop", allBots = false, botIds = listOf("b1")))
        api { """{"ok":true}""" }.remove("shop")
        assertEquals(
            listOf(
                "GET /vault?scope=account&everySpace=true",
                """POST /vault {"scope":"account","everySpace":true,"destination":{"name":"shop","origin":"https://shop.example","auth":{"type":"login"}},"title":"Shop","allBots":false,"botIds":["b1"]}""",
                """POST /vault/shop/remove {"scope":"account"}""",
            ),
            asked,
        )
    }

    @Test
    fun aValueIsShownOnlyOnceTheServerKnowsWhoIsThere() = runTest {
        val refused = api(HttpStatusCode.Forbidden) { """{"code":"IDENTITY_CONFIRMATION_REQUIRED","status":403,"message":"Confirm it's you"}""" }.reveal("shop")
        assertTrue(assertIs<Nadi2Result.Failure>(refused).error.asksWhoIsThere)
        val shown = assertIs<Nadi2Result.Success<VaultSecret>>(api { """{"fields":[{"label":"Password","value":"made-up","hidden":true}],"otp":"KEY"}""" }.reveal("shop")).value
        assertEquals("made-up", shown.fields!!.single().value)
        assertTrue("made-up" !in shown.toString())
    }
}
