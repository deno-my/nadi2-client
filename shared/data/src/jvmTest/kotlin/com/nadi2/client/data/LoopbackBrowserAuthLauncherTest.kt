package com.nadi2.client.data

import com.nadi2.client.data.apps.LoopbackPage
import com.nadi2.client.data.auth.LoopbackBrowserAuthLauncher
import com.nadi2.client.data.auth.LoopbackInstallReturn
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
        var page: String? = null
        var browser: Thread? = null
        val launcher = LoopbackBrowserAuthLauncher { url ->
            val redirect = url.substringAfter("redirect=")
            thread {
                // A stray request first (a favicon), then the real return.
                stray = get(redirect.replace("/callback", "/favicon.ico")).first
                page = get("$redirect?code=abc&state=s1").second
            }.also { browser = it }
            true
        }
        val callback = launcher.authenticate { "https://example.test/authorize?redirect=$it" }!!
        assertTrue(Regex("http://127\\.0\\.0\\.1:\\d+/callback").matches(callback.redirectUri), callback.redirectUri)
        assertEquals("${callback.redirectUri}?code=abc&state=s1", callback.url)
        browser!!.join()
        assertEquals(404, stray)
        assertTrue("go back to Nadi Bot" in page!!)
    }

    @Test
    fun aWorkspacesReturnIsTheOneWithItsOwnState() = runBlocking {
        var port = 0
        var stray: Int? = null
        var browser: Thread? = null
        val waits = LoopbackInstallReturn { url ->
            assertEquals("https://slack.example/install", url)
            browser = thread {
                val callback = "http://127.0.0.1:$port/messaging-install/callback"
                // Another page of the browser guesses at the port: the wait goes on.
                stray = get("$callback?state=other&code=bad").first
                get("$callback?state=s1&code=abc")
            }
            true
        }
        val link = waits.receive {
            port = it
            LoopbackPage("https://slack.example/install", "s1")
        }
        browser!!.join()
        assertEquals("http://127.0.0.1:$port/messaging-install/callback?state=s1&code=abc", link)
        assertEquals(404, stray)
        assertTrue(port in 49_152..65_535)
        assertNull(waits.receive { null })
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
