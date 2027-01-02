package com.nadi2.client.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.test.assertNull

class Nadi2ConfigTest {
    @Test
    fun defaultsToPublicServer() {
        val config = Nadi2Config()
        assertEquals("https://nadi.bot", config.baseUrl)
        assertEquals("https://nadi.bot/api/v1", config.restApiUrl)
        assertEquals("https://nadi.bot/api/v1/openapi.json", config.openApiSpecUrl)
        assertEquals("https://nadi.bot/app/bot1", config.webChatUrl("bot1"))
    }

    @Test
    fun trimsUserInput() {
        assertEquals("https://example.test", Nadi2Config.fromUserInput("  https://example.test/ ").baseUrl)
    }

    @Test
    fun rejectsUrlWithoutScheme() {
        assertFailsWith<IllegalArgumentException> { Nadi2Config("nadi2.com") }
    }

    @Test
    fun acceptsHttps() {
        assertEquals("https://example.test", Nadi2Config("https://example.test").baseUrl)
    }

    @Test
    fun trimsTrailingSlashFromUserInput() {
        assertEquals("https://example.test", Nadi2Config.fromUserInput("https://example.test/").baseUrl)
    }

    @Test
    fun rejectsPlainHttpToARemoteHost() {
        assertFailsWith<IllegalArgumentException> { Nadi2Config("http://example.com") }
        assertFailsWith<IllegalArgumentException> { Nadi2Config.fromUserInput("http://example.com/") }
        assertFailsWith<IllegalArgumentException> { Nadi2Config("http://localhost.example.com") }
        assertFailsWith<IllegalArgumentException> { Nadi2Config("http://localhost@example.com") }
    }

    @Test
    fun allowsPlainHttpForLocalDevelopment() {
        assertEquals("http://localhost:8787", Nadi2Config("http://localhost:8787").baseUrl)
        assertEquals("http://127.0.0.1", Nadi2Config("http://127.0.0.1").baseUrl)
        assertEquals("http://10.0.2.2:8787", Nadi2Config("http://10.0.2.2:8787").baseUrl)
    }

    @Test
    fun rejectsJunkInput() {
        assertFailsWith<IllegalArgumentException> { Nadi2Config("") }
        assertFailsWith<IllegalArgumentException> { Nadi2Config("not a url") }
        assertFailsWith<IllegalArgumentException> { Nadi2Config("ftp://example.com") }
        assertFailsWith<IllegalArgumentException> { Nadi2Config("https://") }
    }

    @Test
    fun resultMapKeepsFailures() {
        val failure: Nadi2Result<Int> = Nadi2Result.Failure(Nadi2Error.Network("offline"))
        assertNull(failure.map { it + 1 }.getOrNull())
        assertEquals(2, Nadi2Result.Success(1).map { it + 1 }.getOrNull())
    }

    @Test
    fun theFormerAddressGivesWayToTheNewOne() {
        for (former in listOf(
            "https://nadi2.com", "https://www.nadi2.com", "HTTPS://Nadi2.COM", " https://WWW.nadi2.com/ ", "https://nadi2.com//", "https://nadi2.com:443/",
            "https://nadi2.com./", "https://nadi2.com/app/b1", "https://me@nadi2.com", "http://nadi2.com", "nadi2.com", "www.nadi2.com/",
        )) assertEquals(Nadi2Config.DEFAULT_BASE_URL, Nadi2Config.fromUserInput(former).baseUrl, former)
        for (former in Nadi2Config.FORMER_BASE_URLS) assertTrue(Nadi2Config.isFormerAddress(former), former)
    }

    @Test
    fun anAddressThatOnlyLooksLikeTheFormerOneIsLeftAlone() {
        for (other in listOf(
            "https://notnadi2.com", "https://nadi2.com.evil.test", "https://app.nadi2.com", "https://www.www.nadi2.com", "https://nadi2.com@evil.test",
            "https://nadi2.com:443@evil.test", "https://evil.test/nadi2.com", "https://evil.test/@nadi2.com", "https://evil.test?https://nadi2.com", "https://nadi2xcom",
            "https://nadi.bot", "https://nadi.example.test:8443", "http://127.0.0.1:3100",
        )) assertEquals(other, Nadi2Config.fromUserInput(other).baseUrl)
    }
}
