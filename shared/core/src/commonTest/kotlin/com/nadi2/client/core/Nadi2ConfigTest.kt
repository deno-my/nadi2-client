package com.nadi2.client.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class Nadi2ConfigTest {
    @Test
    fun defaultsToPublicServer() {
        val config = Nadi2Config()
        assertEquals("https://nadi2.com", config.baseUrl)
        assertEquals("https://nadi2.com/api/v1", config.restApiUrl)
        assertEquals("https://nadi2.com/api/v1/openapi.json", config.openApiSpecUrl)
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
    fun resultMapKeepsFailures() {
        val failure: Nadi2Result<Int> = Nadi2Result.Failure(Nadi2Error.Network("offline"))
        assertNull(failure.map { it + 1 }.getOrNull())
        assertEquals(2, Nadi2Result.Success(1).map { it + 1 }.getOrNull())
    }
}
