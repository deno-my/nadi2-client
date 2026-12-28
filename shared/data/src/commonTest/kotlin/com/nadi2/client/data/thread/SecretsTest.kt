package com.nadi2.client.data.thread

import com.nadi2.client.api.Nadi2Json
import com.nadi2.client.data.thread.FakeThreadServer.Companion.thread
import com.nadi2.client.data.vault.VaultRules
import io.ktor.http.HttpStatusCode
import io.ktor.utils.io.errors.IOException
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class SecretsTest {
    private val typed = "typed-secret-1"
    private val login = """{"kind":"ask","text":"Sign in to Penang Hotels","input":"secret","purpose":"password",""" +
        """"credential":{"name":"hotel","origin":"https://www.penanghotels.example","auth":{"type":"login"}}"""
    private val key = """{"kind":"ask","text":"API key for Weather Data","input":"secret","purpose":"api_key",""" +
        """"credential":{"name":"weather","origin":"https://api.weatherdata.example","auth":{"type":"bearer"}}"""
    private val code = """{"kind":"ask","text":"Code for penanghotels.example","input":"secret","purpose":"otp","detail":"Sent by text",""" +
        """"oneTimeCode":{"origin":"https://penanghotels.example"}"""

    private fun secret(json: String) = assertIs<MessagePart.Secret>(ChatMessage.partOf(Nadi2Json.parseToJsonElement(json)))

    private fun TestScope.waiting(block: String): Pair<FakeThreadServer, ThreadStore> {
        val server = FakeThreadServer(this)
        val message = """{"id":"m1","threadId":"t1","seq":1,"role":"bot","blocks":[$block],"botId":"b1","runId":"r1","createdAt":"2026-12-09T10:00:00.000Z"}"""
        val run = ""","activeRuns":[{"id":"r1","userId":"u1","botId":"b1","threadId":"t1","taskId":"k","status":"waiting_input","trigger":"user","createdAt":"2026-12-09T10:00:00.000Z"}]"""
        server.json("/api/app/thread", thread(listOf(message), extra = run))
        server.json("/api/app/thread/answer", """{"ok":true}""")
        server.json(
            "/api/app/me",
            """{"ticketBoardEnabled":false,"userId":"u1","email":"a@example.test","name":"A","spaceId":"s","needsModel":false,""" +
                """"canChooseHostComputer":false,"sandboxProvider":"x","avatarStyle":"organic","billingEnabled":false}""",
        )
        return server to ThreadStore(server.api, ChatTarget(botId = "b1"), backgroundScope)
    }

    private fun FakeThreadServer.answer() = bodies.single { "answer" in it }

    @Test
    fun readsALogin() {
        val card = secret("$login}")
        assertEquals(SecretKind.LOGIN, card.kind)
        assertEquals("penanghotels.example", card.site)
        assertEquals(listOf(LoginField("Username", hidden = false), LoginField("Password", hidden = true)), card.fields)
        assertFalse(card.answered)

        val named = secret("""$login,"loginFields":["Phone number","Staff PIN"],"replaces":{"id":"1","origin":"https://old.example"},"sharedBrowser":true}""")
        assertEquals(listOf(LoginField("Phone number", hidden = false), LoginField("Staff PIN", hidden = true)), named.fields)
        assertEquals("https://old.example", named.replaces)
        assertTrue(named.sharedBrowser)
    }

    @Test
    fun readsAKeyACodeAndHowTheyEnded() {
        assertEquals(SecretKind.API_KEY, secret("$key}").kind)
        assertEquals("https://api.weatherdata.example", secret("$key}").origin)
        val asked = secret("$code}")
        assertEquals(SecretKind.CODE, asked.kind)
        assertEquals("penanghotels.example", asked.site)
        assertEquals("Sent by text", asked.detail)
        assertTrue(secret("""$key,"status":"answered","answer":"","dismissed":true}""").dismissed)
        assertFalse(secret("""$login,"status":"answered","answer":"","remembered":false}""").remembered)
    }

    /** Every kind the server sends, and one it may send later. */
    @Test
    fun howEachKindOfRequestShows() {
        fun credential(auth: String, origin: String = "", purpose: String = "api_key") =
            """{"kind":"ask","text":"Asked","input":"secret","purpose":"$purpose","credential":{"name":"x","origin":"$origin","auth":$auth}}"""
        val site = "https://api.example.com"
        val kinds = listOf(
            credential("""{"type":"login"}""", site, "password") to SecretKind.LOGIN,
            credential("""{"type":"bearer"}""", site) to SecretKind.API_KEY,
            credential("""{"type":"header","name":"X-Api-Key"}""", site) to SecretKind.API_KEY,
            credential("""{"type":"basic","username":"aina"}""", site, "password") to SecretKind.PASSWORD,
            """{"kind":"ask","text":"Asked","input":"secret","purpose":"password"}""" to SecretKind.PASSWORD,
            """{"kind":"ask","text":"Asked","input":"secret","purpose":"otp"}""" to SecretKind.CODE,
            "$code}" to SecretKind.CODE,
            credential("""{"type":"command"}""") to SecretKind.COMMAND,
            credential("""{"type":"command"}""", purpose = "password") to SecretKind.COMMAND,
            credential("""{"type":"card"}""", purpose = "password") to SecretKind.CARD,
            credential("""{"type":"contact"}""", site, "otp") to SecretKind.CONTACT,
            // A type newer than this app goes by its purpose.
            credential("""{"type":"passport"}""", site) to SecretKind.API_KEY,
            credential("""{"type":"passport"}""", site, "password") to SecretKind.PASSWORD,
            credential("""{"type":"passport"}""", site, "otp") to SecretKind.CODE,
        )
        for ((json, kind) in kinds) {
            val part = ChatMessage.partOf(Nadi2Json.parseToJsonElement(json))
            assertEquals(kind, assertIs<MessagePart.Secret>(part, json).kind, json)
        }
        assertEquals(SecretKind.entries.toSet(), kinds.map { it.second }.toSet())
        for (type in listOf("command", "card", "contact")) assertEquals(null, secret(credential("""{"type":"$type"}""", site)).site)
        // Without a type it stays a plain line with the title.
        assertEquals(MessagePart.Notice("Asked"), ChatMessage.partOf(Nadi2Json.parseToJsonElement("""{"kind":"ask","text":"Asked","input":"secret","credential":{"name":"x"}}""")))
    }

    @Test
    fun aValueForCommandsKeepsItsLines() = runTest {
        val (server, store) = waiting("""{"kind":"ask","text":"Deploy key","input":"secret","purpose":"api_key","credential":{"name":"deploy-key","origin":"","auth":{"type":"command"}}}""")
        store.load()
        assertTrue(store.state.value.needingYou.isNotEmpty())
        assertTrue(store.answerSecret("m1", "$typed\nline 2\n"))
        assertEquals("""{"botId":"b1","runId":"r1","messageId":"m1","answer":"$typed\nline 2\n"}""", server.answer())
        assertFalse(typed in store.state.value.toString())
    }

    @Test
    fun aCardAndAContactAreSentAsTheVaultsValue() = runTest {
        val number = "4242424242424242"
        val values = mapOf("card" to VaultRules.cardValue(number, "08/30", "123", "Aina Rahman", null)!!, "contact" to VaultRules.contactValue(mapOf("name" to "Aina Rahman"))!!)
        for ((type, value) in values) {
            val asked = """{"kind":"ask","text":"Asked","input":"secret","purpose":"password","credential":{"name":"x","origin":"","auth":{"type":"$type"}}"""
            val (server, store) = waiting("$asked}")
            store.load()
            assertTrue(store.state.value.needingYou.isNotEmpty())
            assertTrue(store.answerSecret("m1", value))
            assertEquals("""{"botId":"b1","runId":"r1","messageId":"m1","answer":${JsonPrimitive(value)}}""", server.answer())
            assertFalse("Aina" in store.state.value.toString() || number in store.state.value.toString())
            val ended = secret("""$asked,"status":"answered","answer":"","dismissed":true}""")
            assertTrue(ended.answered && ended.dismissed)
        }
    }

    @Test
    fun onlyLabelsThatNameAPersonShowTheirValue() {
        for (label in listOf("Username", "Email address", "E-mail", "Phone number", "Teléfono", "Nama pengguna", "Last 4 digits of your ID")) assertTrue(isIdentifierLabel(label), label)
        for (label in listOf("Password", "PIN", "Security code", "Account key", "Company", "Email 🔑", "Number", "Kata laluan", "")) assertFalse(isIdentifierLabel(label), label)
    }

    @Test
    fun aCodeIsFourToTwelveLettersOrDigits() {
        for (good in listOf("1234", "123 456", "AB-12cd", "123456789012")) assertTrue(isOneTimeCode(good), good)
        for (bad in listOf("", "123", "12-3", "1234567890123", "12--34", "-1234", "12.34")) assertFalse(isOneTimeCode(bad), bad)
    }

    @Test
    fun aKeyGoesOnlyToTheAnswerRoute() = runTest {
        val (server, store) = waiting("$key}")
        store.load()
        assertTrue(store.state.value.needingYou.isNotEmpty())
        assertTrue(store.answerSecret("m1", typed))
        assertEquals("""{"botId":"b1","runId":"r1","messageId":"m1","answer":"$typed"}""", server.answer())
        assertFalse(typed in store.state.value.toString())
    }

    @Test
    fun aLoginSendsItsFieldsAndWhetherToSaveIt() = runTest {
        val values = listOf(LoginValue("Username", "aina", hidden = false), LoginValue("Password", typed, hidden = true))
        assertFalse(typed in values.toString())
        val fields = """"fields":[{"label":"Username","value":"aina","hidden":false},{"label":"Password","value":"$typed","hidden":true}]"""
        for ((remember, end) in listOf(true to "}", false to ""","remember":false}""")) {
            val (server, store) = waiting("$login}")
            store.load()
            assertTrue(store.answerLogin("m1", values, remember))
            assertEquals("""{"botId":"b1","runId":"r1","messageId":"m1","answer":"",$fields$end""", server.answer())
            assertFalse(typed in store.state.value.toString())
        }
    }

    @Test
    fun aRefusalNeverRepeatsWhatWasTyped() = runTest {
        val (server, store) = waiting("$key}")
        store.load()
        fun refuse(message: String, status: HttpStatusCode = HttpStatusCode.BadRequest) =
            server.json("/api/app/thread/answer", """{"code":"X","status":${status.value},"message":"$message"}""", status)

        refuse("Rejected $typed")
        assertFalse(store.answerSecret("m1", typed))
        assertEquals(CardSend("", CardError.Refused("")), store.state.value.answers["m1"])
        refuse("Credential limit reached", HttpStatusCode.Conflict)
        store.answerSecret("m1", typed)
        assertEquals(CardError.VaultFull, store.state.value.answers["m1"]?.error)
        server.routes["/api/app/thread/answer"] = { throw IOException("offline $typed") }
        store.answerSecret("m1", typed)
        assertEquals(CardError.Offline, store.state.value.answers["m1"]?.error)
        assertFalse(typed in store.state.value.toString())
    }
}
