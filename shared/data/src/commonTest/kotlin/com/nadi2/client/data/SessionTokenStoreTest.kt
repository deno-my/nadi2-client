package com.nadi2.client.data

import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SessionTokenStore
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class SessionTokenStoreTest {
    private val public = Nadi2Config()
    private val dev = Nadi2Config(Nadi2Config.DEV_BASE_URL)

    @Test
    fun keepsOneTokenPerServer() = runTest {
        val store = SessionTokenStore(InMemorySecureStore())
        store.saveToken(public, "public-token")
        store.saveToken(dev, "dev-token")

        assertEquals("public-token", store.token(public))
        assertEquals("dev-token", store.token(dev))

        store.clearToken(dev)
        assertNull(store.token(dev))
        assertEquals("public-token", store.token(public))
    }

    @Test
    fun treatsTrailingSlashAndCaseAsTheSameServer() = runTest {
        val store = SessionTokenStore(InMemorySecureStore())
        store.saveToken(Nadi2Config("https://Example.test/"), "t")
        assertEquals("t", store.token(Nadi2Config("https://example.test")))
    }

    @Test
    fun remembersTheLastServer() = runTest {
        val store = SessionTokenStore(InMemorySecureStore())
        assertNull(store.lastServer())
        store.saveLastServer(dev)
        assertEquals("http://127.0.0.1:3100", store.lastServer())
    }

    @Test
    fun refusesABlankToken() = runTest {
        val store = SessionTokenStore(InMemorySecureStore())
        assertFailsWith<IllegalArgumentException> { store.saveToken(public, " ") }
    }

    @Test
    fun clearingAMissingTokenIsFine() = runTest {
        SessionTokenStore(InMemorySecureStore()).clearToken(public)
    }
}
