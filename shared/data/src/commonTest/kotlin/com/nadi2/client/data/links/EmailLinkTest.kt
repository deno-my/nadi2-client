package com.nadi2.client.data.links

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class EmailLinkTest {
    private val server = "https://nadi.bot"

    @Test
    fun theEmailedLinkGivesItsTokenAndNothingElse() {
        assertEquals("a.b-c_d", EmailLink.of("https://nadi.bot/api/auth/verify-email?token=a.b-c_d&callbackURL=https%3A%2F%2Felsewhere.test", server)?.token)
        assertEquals("t", EmailLink.of("HTTPS://NADI.BOT:443/api/auth/verify-email/?token=t#x", "$server/")?.token)
        val without = assertNotNull(EmailLink.of("https://nadi.bot/api/auth/verify-email?token=", server))
        assertNull(without.token)
        assertFalse("secret" in EmailLink("secret").toString())
    }

    @Test
    fun aTokenNeverGoesToAnotherServerAndOtherPagesStayInTheBrowser() {
        for (link in listOf(
            "http://nadi.bot/api/auth/verify-email?token=t", "https://nadi.bot.evil.test/api/auth/verify-email?token=t", "https://nadi.bot@evil.test/api/auth/verify-email?token=t",
            "https://me@nadi.bot/api/auth/verify-email?token=t", "https://nadi.bot:8443/api/auth/verify-email?token=t", "https://nadi.bot/api/auth/verify-email-now?token=t",
            "https://nadi.bot/x/api/auth/verify-email?token=t", "https://nadi.bot/join/abc", "https://nadi.bot/app/b1", "https://nadi.bot", "nadi2://api/auth/verify-email?token=t",
            "https://nadi.bot/api/auth/verify-email?token=a b", "https://nadi.bot/api/auth/verify-email?token=" + "a".repeat(5_000),
        )) assertNull(EmailLink.of(link, server), link)
        assertNull(EmailLink.of("https://nadi.bot/api/auth/verify-email?token=t", "https://other.example"))
    }
}
