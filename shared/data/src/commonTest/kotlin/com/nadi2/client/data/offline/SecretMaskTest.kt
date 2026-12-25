package com.nadi2.client.data.offline

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Every secret here is made up. */
class SecretMaskTest {
    private fun hides(secret: String, text: String) {
        val out = SecretMask().text(text)
        assertFalse(secret in out, "still there: $out")
        assertTrue('•' in out, out)
    }

    private fun leaves(text: String) = assertEquals(text, SecretMask().text(text))

    private fun json(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

    @Test
    fun namedSecretsInEnglish() {
        hides("hunter2x", "Password: hunter2x")
        hides("hunter2x", "the wifi password is hunter2x, ok?")
        hides("sunshine", "Your password is sunshine.")
        hides("correct horse battery staple", "**Passphrase:** `correct horse battery staple`")
        hides("4821", "PIN: 4821")
        hides("938201", "Your verification code is 938201")
        hides("abc123def", "API key = abc123def")
        hides("s3cr3t!", "DB_PASSWORD=s3cr3t!")
        hides("s3cr3t!", """{"clientSecret": "s3cr3t!", "id": 4}""")
        hides("hunter2x", "Password for the router: hunter2x")
        hides("hunter2x", "I changed the password to hunter2x")
        hides("hunter2x", "Password:\n```\nhunter2x\n```")
        hides("witch collapse practice feed", "Seed phrase: witch collapse practice feed shame open despair creek road again ice least")
    }

    @Test
    fun namedSecretsInMalay() {
        hides("rahsia99", "Kata laluan: rahsia99")
        hides("rahsia99", "kata laluan ialah rahsia99")
        hides("rahsia99", "Kata laluan baharu anda adalah rahsia99")
        hides("482913", "Kod pengesahan: 482913")
        hides("7731", "No. PIN: 7731")
        hides("abc123def", "kunci API ialah abc123def")
    }

    @Test
    fun secretsWithAFormOfTheirOwn() {
        hides("sk-proj-Ab12Cd34Ef56Gh78Ij90", "use sk-proj-Ab12Cd34Ef56Gh78Ij90 for it")
        hides("ghp_abcdefghijklmnopqrstuvwxyz0123456789", "ghp_abcdefghijklmnopqrstuvwxyz0123456789")
        hides("AKIAABCDEFGHIJKLMNOP", "key AKIAABCDEFGHIJKLMNOP here")
        hides("eyJhbGciOiJIUzI1NiJ9", "curl -H 'Authorization: Bearer eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxIn0.c2lnbmF0dXJl'")
        hides("p4ss", "postgres://admin:p4ss@db.example.test/app")
        hides("abcd1234", "https://example.test/file?id=3&token=abcd1234")
        hides("4111 1111 1111 1111", "Card 4111 1111 1111 1111 exp 12/29")
        hides("123456789:AAabcdefghijklmnopqrstuvwxyz0123456", "123456789:AAabcdefghijklmnopqrstuvwxyz0123456")
    }

    @Test
    fun privateKeysAlsoWithoutAnEnd() {
        val whole = "-----BEGIN OPENSSH PRIVATE KEY-----\nb3BlbnNza\nAAAAB3Nza\n-----END OPENSSH PRIVATE KEY-----\nDone."
        val out = SecretMask().text(whole)
        assertFalse("b3BlbnNza" in out || "AAAAB3Nza" in out)
        assertTrue(out.endsWith("Done."))
        assertEquals(whole.lines().size, out.lines().size, "as high as before")
        hides("b3BlbnNza", "-----BEGIN RSA PRIVATE KEY-----\nb3BlbnNza")
        leaves("-----BEGIN CERTIFICATE-----\nb3BlbnNza\n-----END CERTIFICATE-----")
    }

    @Test
    fun tables() {
        hides("hunter2x", "| Field | Value |\n|---|---|\n| User | aina |\n| Password | hunter2x |")
        val wide = SecretMask().text("| User | Password | City |\n| --- | --- | --- |\n| aina | hunter2x | Ipoh |\n| ben | letmein9 | Muar |")
        assertFalse("hunter2x" in wide || "letmein9" in wide)
        assertTrue("aina" in wide && "Ipoh" in wide && "Muar" in wide)
    }

    @Test
    fun cardsAndFields() {
        val card = json("""{"kind":"card","lines":[{"k":"Username","v":"aina"},{"k":"Password","v":"hunter2x"}]}""")
        val out = SecretMask().clean(card).toString()
        assertFalse("hunter2x" in out)
        assertTrue("aina" in out && "Password" in out)
        assertFalse("hunter2x" in SecretMask().clean(json("""{"args":{"user":"aina","password":"hunter2x"}}""")).toString())
        // What the app itself reads stays as it is.
        val request = json("""{"kind":"ask","input":"secret","purpose":"password","secret":true,"runId":"r1","artifactId":"a-1"}""")
        assertEquals(request, SecretMask().clean(request))
    }

    @Test
    fun whatIsFoundOnceIsHiddenEverywhere() {
        val mask = SecretMask()
        val out = mask.messages(
            listOf(
                json("""{"id":"1","role":"user","blocks":[{"kind":"text","text":"try Tr0ub4dor again"}]}"""),
                json("""{"id":"2","role":"user","blocks":[{"kind":"text","text":"the password is Tr0ub4dor"}]}"""),
            ),
        ).toString()
        assertFalse("Tr0ub4dor" in out)
        assertFalse("Tr0ub4dor" in mask.text("Saved Tr0ub4dor for you"))
    }

    @Test
    fun theAnswerToABotThatAskedForOne() {
        val asked = json("""{"id":"1","role":"bot","blocks":[{"kind":"text","text":"What is the router's password?"}]}""")
        val answer = json("""{"id":"2","role":"user","blocks":[{"kind":"text","text":"blue42fish"}]}""")
        assertFalse("blue42fish" in SecretMask().message(answer, before = asked).toString())
        assertTrue("blue42fish" in SecretMask().message(answer, before = null).toString())
    }

    @Test
    fun ordinaryTextStays() {
        leaves("The password is required to sign in.")
        leaves("I forgot my password. Can you reset it?")
        leaves("Kata laluan anda telah ditukar.")
        leaves("Meet at 10:30 by the compass: north side")
        leaves("The token is stored in your keychain and never shown.")
        leaves("https://example.test/reset-password?id=42")
        leaves("Order 1234 5678 9012 3456 has shipped")
        leaves("max_tokens = 4096")
        leaves("Basic internationalization is done")
        leaves("| Name | City |\n|---|---|\n| aina | Ipoh |")
        leaves("Shopping: milk, eggs\nTotal = 12.50")
        leaves("Add the API key to settings when you can")
    }

    @Test
    fun aLongSecretKeepsItsRoomAndAShortOneItsLengthToItself() {
        assertEquals("Password: ••••••••", SecretMask().text("Password: abc12"))
        assertEquals("Password: ••••••••", SecretMask().text("Password: abc12def34gh"))
        val key = "sk-" + "a1".repeat(20)
        assertEquals(key.length, SecretMask().text(key).length)
    }
}
