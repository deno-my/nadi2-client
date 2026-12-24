package com.nadi2.client.data.vault

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VaultRulesTest {
    @Test
    fun aVariableIsNamedAsCommandsSeeItAndNeverTakesOverAShell() {
        assertEquals("DEPLOY_TOKEN", VaultRules.variableName("deploy-token"))
        assertNull(VaultRules.variableProblem("DEPLOY_TOKEN"))
        for (name in listOf("PATH", "ld_preload", "npm_config_x", "Nadi2_Key")) assertEquals(VaultRules.VariableProblem.RESERVED, VaultRules.variableProblem(name), name)
        for (name in listOf("", "1abc", "a b", "é", "a".repeat(65))) assertEquals(VaultRules.VariableProblem.INVALID, VaultRules.variableProblem(name), name)
    }

    @Test
    fun aSiteShowsItsHostAndItsOwnLetter() {
        assertEquals("example.com", VaultRules.host("https://www.example.com"))
        assertEquals("api.example.com:8443", VaultRules.host("https://api.example.com:8443/"))
        assertEquals("E", VaultRules.letter("https://app.example.com", "Mine"))
        assertEquals("B", VaultRules.letter("https://www.bakery.com.my", ""))
        assertEquals("M", VaultRules.letter("", "mine"))
    }

    @Test
    fun otherSitesAreHttpsAddressesAndNotTooMany() {
        assertEquals(listOf("https://a.example", "https://b.example/x"), VaultRules.otherSites("https://a.example, https://b.example/x").sites)
        assertEquals(emptyList(), VaultRules.otherSites("  ").sites)
        for (typed in listOf("http://a.example", "a.example", "https://*.example.com", "https://me:pw@a.example", "https://a..b")) assertNull(VaultRules.otherSites(typed).sites, typed)
        assertTrue(VaultRules.otherSites(List(11) { "https://a$it.example" }.joinToString(" ")).tooMany)
    }

    @Test
    fun anAuthenticatorKeyIsWholeBytes() {
        for (key in listOf("JBSWY3DPEHPK3PXP", "jbsw y3dp-ehpk 3pxp", "otpauth://totp/Site:me?secret=JBSWY3DPEHPK3PXP&digits=6", "otpauth://totp/x?SECRET=JBSWY3DPEHPK3PXP&algorithm=SHA256")) {
            assertTrue(VaultRules.isAuthenticatorKey(key), key)
        }
        for (key in listOf("JBSWY3DPEHPK3PX1", "JBSWY3DPEHPK3PXPA", "short", "otpauth://hotp/x?secret=JBSWY3DPEHPK3PXP", "otpauth://totp/x?secret=JBSWY3DPEHPK3PXP&digits=7", "otpauth://totp/x")) {
            assertFalse(VaultRules.isAuthenticatorKey(key), key)
        }
    }

    @Test
    fun aLoginIsSavedWithNamedFilledDifferentFields() {
        fun login(vararg fields: Pair<String, String>, key: String? = null) = VaultRules.loginValue(fields.map { LoginField(it.first, it.second, hidden = it.first == "Password") }, key)
        assertEquals(
            """{"fields":[{"label":"Email","value":"me@example.com","hidden":false},{"label":"Password","value":" p ","hidden":true}]}""",
            login(" Email " to " me@example.com ", "Password" to " p "),
        )
        assertNull(login("Email" to " "))
        assertNull(login("" to "x"))
        assertNull(login("Email" to "x", "email" to "y"))
        assertNull(login("Email" to "x", key = "nope"))
        // An emptied key takes the saved one away.
        assertTrue(login("Email" to "x", key = "")!!.endsWith(""""otp":""}"""))
    }

    @Test
    fun aCardIsChecked() {
        assertEquals("""{"number":"4242424242424242","expMonth":8,"expYear":2028,"cvc":"123","name":"Aina"}""", VaultRules.cardValue("4242424242424242", "8/28", "123", " Aina ", null))
        assertNull(VaultRules.cardValue("4242424242424241", "08/28", "", "", null))
        assertNull(VaultRules.cardValue("4242424242424242", "13/28", "", "", null))
        assertNull(VaultRules.cardValue("4242424242424242", "08/28", "12", "", null))
        assertEquals(8 to 2028, VaultRules.expiry("0828"))
        assertEquals(listOf("Visa", "Mastercard", "Amex", null), listOf("42", "55", "34", "99").map(VaultRules::cardBrand))
    }

    @Test
    fun aContactNeedsOnePart() {
        assertNull(VaultRules.contactValue(mapOf("name" to " ")))
        assertEquals("""{"city":"Ipoh"}""", VaultRules.contactValue(mapOf("name" to "", "city" to " Ipoh ")))
        assertNull(VaultRules.contactValue(mapOf("postalCode" to "1".repeat(21))))
    }

    @Test
    fun whatAnOlderServerLeftOutIsSaid() {
        val sent = VaultSave(null, "https://a.example", VaultAuth("login"), policy = VaultItem.ASK, allBots = false, alsoOn = listOf("x"), hasKey = true)
        assertEquals(listOf(VaultDrop.ASK, VaultDrop.BOTS, VaultDrop.ALSO_ON, VaultDrop.KEY), sent.droppedBy(VaultItem("a", preview = VaultPreview())))
        assertEquals(emptyList(), sent.droppedBy(VaultItem("a", preview = VaultPreview(otp = true), policy = "ask", allBots = false, alsoOn = listOf("x"))))
        assertNotNull(VaultItem("a", auth = VaultAuth("bearer")).kind)
        assertNull(VaultItem("Old Name", auth = VaultAuth("bearer")).kind)
    }
}
