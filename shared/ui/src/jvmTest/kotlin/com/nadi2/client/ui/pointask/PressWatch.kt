package com.nadi2.client.ui.pointask

import com.sun.jna.Callback
import com.sun.jna.CallbackReference
import com.sun.jna.CallbackThreadInitializer
import com.sun.jna.Function
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import java.time.LocalTime
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

/**
 * Notes each press that AppKit hands to this process, also one that [MacPressGuard] drops. Monitors have no fixed order,
 * and one that drops an event hides it from the rest. So this stands before all of them, at the application's own
 * `sendEvent:`, and always hands the same event on. Of a key it notes only that one came.
 */
internal object PressWatch {
    private class Seen(val at: LocalTime, val type: String, val source: Long?, val maker: CompletableFuture<String>, val through: Boolean)

    private val seen = CopyOnWriteArrayList<Seen>()

    /** What went wrong while it looked at an event. Without it, that press would only seem to be missing. */
    val faults = CopyOnWriteArrayList<String>()
    private val makers = ConcurrentHashMap<Long, CompletableFuture<String>>()
    private val judged = MacPressGuard::class.java.getDeclaredField("let").apply { isAccessible = true }
    private var method: Pointer? = null
    private var original: Pointer? = null

    val arrivals: List<Arrival> get() = seen.map { Arrival(it.at, it.type, it.source, it.maker.get(20, TimeUnit.SECONDS), it.through) }

    /** AppKit's thread. */
    fun watch(on: Boolean) {
        if (on && original == null) {
            seen.clear()
            faults.clear()
            method = runtime.class_getInstanceMethod(runtime.object_getClass(send(cls("NSApplication"), "sharedApplication")), runtime.sel_registerName("sendEvent:"))
            original = runtime.method_getImplementation(checkNotNull(method))
            runtime.method_setImplementation(checkNotNull(method), CallbackReference.getFunctionPointer(onSend))
        } else if (!on) original?.let {
            runtime.method_setImplementation(checkNotNull(method), it)
            original = null
        }
    }

    internal interface OnSend : Callback {
        fun invoke(app: Pointer?, selector: Pointer?, event: Pointer?)
    }

    private val onSend = object : OnSend {
        override fun invoke(app: Pointer?, selector: Pointer?, event: Pointer?) {
            runCatching { look(app, selector, event) }.onFailure(::note).getOrThrow()
        }

        private fun note(fault: Throwable) {
            faults += "${LocalTime.now()} $fault"
        }

        private fun look(app: Pointer?, selector: Pointer?, event: Pointer?) {
            val at = LocalTime.now()
            val type = runCatching { TYPES[number(send(event, "type"))] }.onFailure(::note).getOrNull()
            val source = if (type == null) null else runCatching { send(event, "CGEvent")?.let { graphics.CGEventGetIntegerValueField(it, SOURCE_PROCESS) } }.onFailure(::note).getOrNull()
            val before = judged.get(MacPressGuard)
            next.invokeVoid(arrayOf(app, selector, event))
            if (type != null) {
                // The guard notes a new time for each press that it lets through.
                seen += Seen(at, type, source, makers.computeIfAbsent(source ?: -1) { CompletableFuture.supplyAsync { nameOf(source) } }, judged.get(MacPressGuard) !== before)
            }
        }
    }.also { Native.setCallbackThreadInitializer(it, CallbackThreadInitializer(true, false)) }

    /** Kept after [watch] is off, as the last event may still be on its way through. */
    private val next by lazy { Function.getFunction(checkNotNull(original)) }

    private fun nameOf(source: Long?): String = when (source) {
        null -> "not said"
        0L -> "no process"
        ProcessHandle.current().pid() -> "this test"
        // Not ProcessHandle, which does not name the processes of other users, such as those of macOS.
        else -> runCatching {
            ProcessBuilder("/bin/ps", "-p", "$source", "-o", "comm=").start().inputStream.bufferedReader().use { it.readText() }.trim().substringAfterLast('/')
        }.getOrNull().orEmpty().ifEmpty { "name not found" }
    }

    private val runtime by lazy { Native.load("objc", Runtime::class.java) }
    private val graphics by lazy { Native.load("CoreGraphics", Graphics::class.java) }

    @Suppress("FunctionName")
    private interface Runtime : Library {
        fun object_getClass(of: Pointer?): Pointer?
        fun sel_registerName(name: String): Pointer
        fun class_getInstanceMethod(type: Pointer?, selector: Pointer): Pointer?
        fun method_getImplementation(method: Pointer): Pointer
        fun method_setImplementation(method: Pointer, implementation: Pointer): Pointer
    }

    @Suppress("FunctionName")
    private interface Graphics : Library {
        fun CGEventGetIntegerValueField(event: Pointer, field: Int): Long
    }

    /** `NSEventType`. */
    private val TYPES = mapOf(
        1L to "mouse down", 2L to "mouse up", 3L to "mouse down", 4L to "mouse up", 25L to "mouse down", 26L to "mouse up", 10L to "key", 11L to "key",
    )
    private const val SOURCE_PROCESS = 41
}
