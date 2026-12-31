@file:OptIn(BetaInteropApi::class, ExperimentalForeignApi::class, NativeRuntimeApi::class)

package com.nadi2.client.ui.computers

import kotlin.native.runtime.GC
import kotlin.native.runtime.NativeRuntimeApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.TimeSource
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.CFunction
import kotlinx.cinterop.COpaque
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.LongVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.autoreleasepool
import kotlinx.cinterop.interpretCPointer
import kotlinx.cinterop.invoke
import kotlinx.cinterop.nativeHeap
import kotlinx.cinterop.objcPtr
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.value
import platform.Foundation.NSBundle
import platform.Foundation.NSDate
import platform.Foundation.NSRunLoop
import platform.Foundation.NSURL
import platform.Foundation.NSURLRequest
import platform.Foundation.dateWithTimeIntervalSinceNow
import platform.Foundation.runUntilDate
import platform.WebKit.WKWebView
import platform.posix.RTLD_DEFAULT
import platform.posix.dlsym

/**
 * Closing a live screen in the iPhone's own WebKit, with a page of a server in this process. WebKit
 * runs only inside an app, so this does nothing as the bare program Gradle starts: put `test.kexe`
 * in one that may load from its own network to run it.
 */
class ScreenCloseIosTest {
    private val inApp = NSBundle.mainBundle.bundleIdentifier != null
    private val said = mutableListOf<String>()

    /** Opens the page of [server], closes it once it is [ready], and gives its view without holding it. */
    private fun closed(server: IosScreenServer, heldMs: Long, ready: () -> Boolean): Weak = autoreleasepool {
        val page = ScreenPage({ "another" !in it }, onMessage = { said += it }, onFailed = { said += "failed" })
        val web = screenWebView(page, ownKeys = false)
        val screen = MagnifiedScreen(web)
        web.loadRequest(NSURLRequest.requestWithURL(NSURL.URLWithString("http://127.0.0.1:${server.port}/")!!))
        assertTrue(comes { ready() }, "the page never connected")
        said.clear()
        screen.close(heldMs)
        assertEquals(null, web.superview, "it is still in its place")
        Weak(web)
    }

    private fun comes(seconds: Int = 20, what: () -> Boolean): Boolean {
        val since = TimeSource.Monotonic.markNow()
        while (!what()) {
            if (since.elapsedNow().inWholeSeconds >= seconds) return false
            pass(0.02)
        }
        return true
    }

    private fun pass(seconds: Double) = NSRunLoop.currentRunLoop.runUntilDate(NSDate.dateWithTimeIntervalSinceNow(seconds))

    /** Whether a view is still there. Kotlin's own weak reference holds what it is asked for until the next clean-up, so asking again and again would keep it. */
    private class Weak(view: WKWebView) {
        private val slot = nativeHeap.alloc<LongVar>().apply { value = 0 }

        init {
            val store = dlsym(RTLD_DEFAULT, "objc_storeWeak")!!.reinterpret<CFunction<(COpaquePointer?, COpaquePointer?) -> Unit>>()
            store(slot.ptr, interpretCPointer<COpaque>(view.objcPtr()))
        }

        fun lives(): Boolean {
            GC.collect()
            return slot.value != 0L
        }
    }

    @Test
    fun theConnectionEndsAtOnceAndTheViewGoesLater() {
        if (!inApp) return
        val server = IosScreenServer()
        val view = closed(server, heldMs = 3_000) { server.talks.any { it.heard > 2 } }
        val since = TimeSource.Monotonic.markNow()
        assertTrue(comes(2) { server.talks.single().ended != null }, "the page is still connected")
        assertTrue(view.lives(), "it was let go of at once")
        assertTrue(comes { !view.lives() }, "it was never let go of")
        val held = since.elapsedNow().inWholeMilliseconds
        assertTrue(held >= 2_900, "it was let go of after $held ms")
        assertEquals(emptyList(), said, "the closed page still talks to the app")
        server.stop()
    }

    /** The page tries to leave all the time. That is refused while it is open, and has to be after. */
    @Test
    fun aPageCannotLeaveForAnotherAsItCloses() {
        if (!inApp) return
        val server = IosScreenServer(script = "setInterval(() => { location.href = '/another' }, 1);")
        closed(server, heldMs = 60_000) { server.talks.isNotEmpty() }
        assertTrue(comes(2) { server.talks.all { it.ended != null } }, "the page is still connected")
        pass(0.5)
        assertEquals(1, server.loads, "another page came")
        server.stop()
    }

    /** Some close before their page is there, and some when it is at work. */
    @Test
    fun screensOpenAndCloseQuicklyManyTimes() {
        if (!inApp) return
        val server = IosScreenServer()
        val views = List(20) { round ->
            val before = server.talks.size
            closed(server, heldMs = 1_000) { round % 2 == 0 || server.talks.size > before }
        }
        assertTrue(comes { views.none { it.lives() } }, "${views.count { it.lives() }} were never let go of")
        assertTrue(comes(2) { server.talks.all { it.ended != null } }, "a page is still connected")
        server.stop()
    }
}
