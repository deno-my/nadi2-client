package com.nadi2.client.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ClientBuildTest {
    @Test
    fun headerNamesPlatformVersionAndBuild() {
        assertEquals("ios/1.2.3+20261209120000", ClientBuild.headerValue("ios", "1.2.3", "20261209120000"))
    }

    @Test
    fun defaultHeaderUsesTheGeneratedBuildId() {
        val value = ClientBuild.headerValue()
        assertTrue(Regex("[a-z]+/${Regex.escape(AppInfo.VERSION)}\\+\\d{14}").matches(value), value)
    }

    @Test
    fun appApiAndAuthUrlsHangOffTheBaseUrl() {
        val config = Nadi2Config(Nadi2Config.DEV_BASE_URL)
        assertEquals("http://127.0.0.1:3100/api/app", config.appApiUrl)
        assertEquals("http://127.0.0.1:3100/api/auth", config.authUrl)
    }
}
