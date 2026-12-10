package com.nadi2.client.data

import com.nadi2.client.data.auth.LoopbackBrowserAuthLauncher
import kotlinx.coroutines.runBlocking
import java.net.HttpURLConnection
import java.net.URI
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LoopbackBrowserAuthLauncherTest {
    private fun get(url: String): Pair<Int, String> {
        val connection = URI(url).toURL().openConnection() as HttpURLConnection
        val status = connection.responseCode
        val body = (if (status < 400) connection.inputStream else connection.errorStream).bufferedReader().readText()
        return status to body
    }

    @Test
    fun returnsTheCallbackTheBrowserLoads() = runBlocking {
        var stray: Int? = null
        val launcher = LoopbackBrowserAuthLauncher { url ->
            val redirect = url.substringAfter("redirect=")
            thread {
                // A stray request first (a favicon), then the real return.
                stray = get(redirect.replace("/callback", "/favicon.ico")).first
                val (status, body) = get("$redirect?code=abc&state=s1")
                assertEquals(200, status)
                assertTrue("go back to Nadi2" in body)
            }
            true
        }
        val callback = launcher.authenticate { "https://example.test/authorize?redirect=$it" }!!
        assertTrue(Regex("http://127\\.0\\.0\\.1:\\d+/callback").matches(callback.redirectUri), callback.redirectUri)
        assertEquals("${callback.redirectUri}?code=abc&state=s1", callback.url)
        assertEquals(404, stray)
    }

    @Test
    fun returnsNullWhenTheBrowserCannotOpen() = runBlocking {
        assertNull(LoopbackBrowserAuthLauncher { false }.authenticate { "https://example.test/$it" })
    }

    @Test
    fun givesUpAfterTheTimeout() = runBlocking {
        assertNull(LoopbackBrowserAuthLauncher(timeoutMillis = 600) { true }.authenticate { "https://example.test/$it" })
    }
}
