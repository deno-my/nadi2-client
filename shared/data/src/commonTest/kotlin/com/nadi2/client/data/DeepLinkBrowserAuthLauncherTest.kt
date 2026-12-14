package com.nadi2.client.data

import com.nadi2.client.data.auth.BrowserCallback
import com.nadi2.client.data.auth.DeepLinkBrowserAuthLauncher
import com.nadi2.client.data.auth.DeepLinkInbox
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DeepLinkBrowserAuthLauncherTest {
    @Test
    fun returnsTheAppLinkDeliveredAfterOpening() = runTest {
        val inbox = DeepLinkInbox()
        val launcher = DeepLinkBrowserAuthLauncher(inbox) { url ->
            assertEquals("https://example.test/start?r=nadi2app://auth/callback", url)
            // The OS sends unrelated links first, then the return link, straight away.
            inbox.deliver("https://example.test/other")
            inbox.deliver("nadi2://sign-in?cookie=x")
            inbox.deliver("nadi2app://auth/callback?code=c&state=s")
            true
        }
        assertEquals(
            BrowserCallback("nadi2app://auth/callback", "nadi2app://auth/callback?code=c&state=s"),
            launcher.authenticate { "https://example.test/start?r=$it" },
        )
    }

    @Test
    fun returnsNullWhenTheBrowserCannotOpen() = runTest {
        val launcher = DeepLinkBrowserAuthLauncher(DeepLinkInbox()) { false }
        assertNull(launcher.authenticate { "https://example.test/start" })
    }

    @Test
    fun givesUpAfterTheTimeout() = runTest {
        val launcher = DeepLinkBrowserAuthLauncher(DeepLinkInbox(), timeoutMillis = 1_000) { true }
        assertNull(launcher.authenticate { "https://example.test/start" })
    }
}
