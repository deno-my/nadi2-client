package com.nadi2.client.data.bots

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BotEmailTest {
    @Test
    fun aNameIsClaimableAsTheServerTakesIt() {
        for (name in listOf("ai", "research-helper", " Writer ", "a.b_c-d", "teamwork", "hired")) assertNull(emailNameProblem(name), name)
        for (name in listOf("", "a", "x".repeat(65))) assertEquals(EmailNameProblem.LENGTH, emailNameProblem(name), name)
        for (name in listOf("-ab", "ab-", "a..b", "a b", "naïve", "a@b")) assertEquals(EmailNameProblem.CHARACTERS, emailNameProblem(name), name)
        for (name in listOf("support", "Support-team", "admin.bot", "nadi2x", "hi")) assertEquals(EmailNameProblem.TAKEN, emailNameProblem(name), name)
    }

    @Test
    fun theFirstNameComesFromTheBotsOwn() {
        assertEquals("research-helper", suggestedEmailName("Research  Helper!"))
        assertEquals("cafe-ecole", suggestedEmailName("Café École"))
        assertEquals("", suggestedEmailName("Support"))
        assertEquals("", suggestedEmailName("小助手"))
        assertEquals("x".repeat(63), suggestedEmailName("x".repeat(63) + " yz"))
    }
}
