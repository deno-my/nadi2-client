package com.nadi2.client.data

import com.nadi2.client.data.auth.DeepLinkBrowserAuthLauncher
import com.nadi2.client.data.auth.DeepLinkInbox
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DeepLinkBrowserAuthLauncherTest {
    @Test
    fun returnsTheCallbackDeliveredAfterOpening() = runTest {
        val inbox = DeepLinkInbox()
        val launcher = DeepLinkBrowserAuthLauncher(inbox) { url ->
            assertEquals("https://example.test/start", url)
            // The OS sends an unrelated link first, then the callback, straight away.
            inbox.deliver("https://example.test/other")
            inbox.deliver("nadi2://sign-in?cookie=x")
            true
        }
        assertEquals("nadi2://sign-in?cookie=x", launcher.authenticate("https://example.test/start", "nadi2"))
    }

    @Test
    fun returnsNullWhenTheBrowserCannotOpen() = runTest {
        val launcher = DeepLinkBrowserAuthLauncher(DeepLinkInbox()) { false }
        assertNull(launcher.authenticate("https://example.test/start", "nadi2"))
    }

    @Test
    fun givesUpAfterTheTimeout() = runTest {
        val launcher = DeepLinkBrowserAuthLauncher(DeepLinkInbox(), timeoutMillis = 1_000) { true }
        assertNull(launcher.authenticate("https://example.test/start", "nadi2"))
    }
}
