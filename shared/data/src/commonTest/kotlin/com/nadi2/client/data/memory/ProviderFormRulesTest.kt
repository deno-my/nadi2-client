package com.nadi2.client.data.memory

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProviderFormRulesTest {
    private val where = ProviderSetting("where", "Connection", "select", required = true, default = "cloud", scopesSecrets = true, options = listOf(ProviderSetting.Option("cloud", "Cloud"), ProviderSetting.Option("self", "Self-hosted")))
    private val url = ProviderSetting("url", "Base URL", "url", required = true, visibleWhen = ProviderSetting.Condition("where", "self"), scopesSecrets = true, requiredMessage = "Enter the address")
    private val key = ProviderSetting("key", "API key", "secret", required = true)
    private val name = ProviderSetting("name", "Workspace", "text", maxLength = 5, checks = listOf(ProviderSetting.Check("^[a-z]+$", "Letters only")))
    private val banks = ProviderSetting("banks", "Banks", "list")
    private val fields = listOf(where, url, key, name, banks)

    @Test
    fun aFormStartsWithItsDefaultsAndSendsWhatShows() {
        val rules = ProviderFormRules(fields)
        val start = rules.start()
        assertEquals("cloud", start["where"])
        assertEquals(listOf("where", "key", "name", "banks"), rules.visible(start).map { it.key })
        assertFalse(rules.ready(start))
        val filled = start + mapOf("key" to " k ", "url" to "https://a.test", "banks" to " b, a ,,")
        assertTrue(rules.ready(filled))
        // The address does not show, so it is not sent.
        assertEquals(ProviderSubmission(mapOf("where" to "cloud", "banks" to "b,a"), mapOf("key" to "k")), rules.submission(filled))
    }

    @Test
    fun aFieldSaysWhatIsWrongWithIt() {
        val rules = ProviderFormRules(fields)
        assertEquals("Letters only", assertIs<ProviderFormRules.Problem.Refused>(rules.problem(name, mapOf("name" to "a1"))).message)
        assertIs<ProviderFormRules.Problem.Unfit>(rules.problem(name, mapOf("name" to "abcdef")))
        assertNull(rules.problem(name, emptyMap()))
        // Its own words for being empty are said when the form is sent, so they do not hold it back.
        assertTrue(rules.ready(mapOf("where" to "self", "key" to "k")))
        assertEquals(ProviderFormRules.Problem.Missing("Enter the address"), rules.problem(url, mapOf("where" to "self")))
    }

    @Test
    fun aSavedSecretCountsUntilWhatItReachesChanges() {
        val rules = ProviderFormRules(fields, saved = mapOf("where" to "self", "url" to "https://a.test/", "name" to "shop"))
        val start = rules.start()
        assertEquals("https://a.test/", start["url"])
        assertTrue(rules.ready(start))
        // The same server with or without the last slash.
        assertTrue(rules.ready(start + ("url" to "https://a.test")))
        assertFalse(rules.ready(start + ("url" to "https://b.test")))
        assertTrue(rules.ready(start + mapOf("url" to "https://b.test", "key" to "new")))
        assertTrue(rules.ready(start + ("name" to "bake")))
    }
}
