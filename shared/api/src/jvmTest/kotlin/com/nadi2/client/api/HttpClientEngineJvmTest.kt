package com.nadi2.client.api

import io.ktor.client.engine.okhttp.OkHttpConfig
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertNull
import okhttp3.OkHttpClient

class HttpClientEngineJvmTest {
    /** On a computer nothing that is sent, such as a typed card number, is written to a cache: OkHttp has none unless it is given one. */
    @Test
    fun theEngineHasNoCache() = defaultHttpClientEngine().use { engine ->
        assertNull(assertIs<OkHttpConfig>(engine.config).preconfigured)
        assertNull(OkHttpClient().cache)
    }
}
