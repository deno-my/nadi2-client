package com.nadi2.client.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class InMemorySettingsRepositoryTest {
    @Test
    fun startsWithPublicServerAndNoKey() {
        val repo = InMemorySettingsRepository()
        assertEquals("https://nadi2.com", repo.settings.value.config.baseUrl)
        assertNull(repo.settings.value.apiKey)
    }

    @Test
    fun updatesServerAndKey() {
        val repo = InMemorySettingsRepository()
        repo.setServerUrl("https://example.test/")
        repo.setApiKey("  key  ")
        assertEquals("https://example.test", repo.settings.value.config.baseUrl)
        assertEquals("key", repo.settings.value.apiKey)

        repo.setApiKey("   ")
        assertNull(repo.settings.value.apiKey)
    }
}
