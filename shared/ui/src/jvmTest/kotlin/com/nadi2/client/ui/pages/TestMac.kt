package com.nadi2.client.ui.pages

import com.nadi2.client.ui.files.MacSharePicker
import com.nadi2.client.ui.files.NSRect
import com.sun.jna.Memory
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/** The Mac's own objects, for the tests that need them. */
internal object TestMac {
    private const val BUFFERED = 2L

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

    /** A window that is never shown. Main thread only. */
    fun hiddenWindow(): Pointer? =
        send(send(cls("NSWindow"), "alloc"), "initWithContentRect:styleMask:backing:defer:", NSRect.ByValue(0.0, 0.0, 400.0, 300.0), 0L, BUFFERED, 0)
}
