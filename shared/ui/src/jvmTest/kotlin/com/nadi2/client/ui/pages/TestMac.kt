package com.nadi2.client.ui.pages

import com.nadi2.client.ui.files.MacSharePicker
import com.nadi2.client.ui.files.NSRect
import com.sun.jna.Memory
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.test.assertTrue
import org.junit.Assume.assumeTrue

/** The Mac's own objects, for the tests that need them. */
internal object TestMac {
    private const val BUFFERED = 2L

    /** The build server's Mac has WebKit and windows. A test skipped there would look as if it had passed. */
    private val mustRun = System.getenv("CI") != null && MacSharePicker.available

    /** Skips the test on other systems. */
    fun assumeWebKit() = need("this is no Mac with WebKit", MacWebView.available)

    private fun need(missing: String, there: Boolean) = if (mustRun) assertTrue(there, missing) else assumeTrue(missing, there)

    /** What [work] gives on the main thread. */
    fun <T> main(work: () -> T): T {
        val answer = CompletableFuture<T>()
        MacSharePicker.runOnMain { runCatching(work).onSuccess { answer.complete(it) }.onFailure { answer.completeExceptionally(it) } }
        return answer.get(20, TimeUnit.SECONDS)
    }

    fun objc(name: String, vararg arguments: Any?): Pointer? = NativeLibrary.getInstance("objc").getFunction(name).invokePointer(arrayOf(*arguments))

    fun selector(name: String) = objc("sel_registerName", name)

    fun cls(name: String) = objc("objc_getClass", name)

    fun send(receiver: Pointer?, selector: String, vararg arguments: Any?) = objc("objc_msgSend", receiver, selector(selector), *arguments)

    fun text(string: Pointer?): String? = send(string, "UTF8String")?.getString(0, "UTF-8")

    fun string(value: String): Pointer? = value.encodeToByteArray().let { send(cls("NSString"), "stringWithUTF8String:", Memory(it.size + 1L).apply { write(0, it, 0, it.size); setByte(it.size.toLong(), 0) }) }

    /**
     * A window that is never shown. Without a connection to the window server its number stays 0, as
     * can happen to the process of a whole test run. AppKit then ends that process once a page with an
     * http address is up, so the test is skipped. On the build server it fails.
     */
    fun hiddenWindow(): Pointer? {
        val window = main { send(send(cls("NSWindow"), "alloc"), "initWithContentRect:styleMask:backing:defer:", NSRect.ByValue(0.0, 0.0, 400.0, 300.0), 0L, BUFFERED, 0) }
        val number = main { Pointer.nativeValue(send(window, "windowNumber")) }
        if (number <= 0) main { send(window, "release") }
        need("this process has no window server", number > 0)
        return window
    }
}
