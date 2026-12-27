package com.nadi2.client.ui.files

import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The Mac's clipboard (NSPasteboard), called through the Objective-C runtime with JNA. Java's own
 * clipboard would give other apps a redrawn picture alone: here they get the file's own bytes, so an
 * animation still moves, and a PNG, which every app reads and which keeps what is see-through.
 */
internal object MacPasteboard {
    val available: Boolean by lazy {
        System.getProperty("os.name").orEmpty().lowercase().startsWith("mac") && runCatching { runtime.objc_getClass("NSPasteboard") != null }.getOrDefault(false)
    }

    /** Copies [picture] on the main thread, which AppKit runs on. */
    suspend fun copy(picture: CopiedPicture): Boolean {
        val kinds = kindsOf(picture).ifEmpty { return false }
        val done = CompletableDeferred<Boolean>()
        val queued = MacSharePicker.runOnMain { done.complete(runCatching { write(kinds) }.getOrDefault(false)) }
        return queued && withTimeoutOrNull(MAIN_THREAD_MS) { done.await() } == true
    }

    /** The types to offer for [picture], the file's own first; none when it is no picture. */
    internal fun kindsOf(picture: CopiedPicture): Map<String, ByteArray> {
        val png = pngOf(picture.bytes) ?: return emptyMap()
        return buildMap {
            APPLE_PICTURE_TYPES[picture.type]?.let { put(it, picture.bytes) }
            put(PNG, png)
        }
    }

    /** Puts [kinds] on the clipboard, or on the one called [board], as one thing with several types. */
    internal fun write(kinds: Map<String, ByteArray>, board: String? = null): Boolean = pooled { o ->
        val pasteboard = pasteboard(o, board) ?: return@pooled false
        o.objc_msgSend(pasteboard, sel("clearContents"))
        kinds.all { (type, bytes) ->
            val memory = Memory(bytes.size.toLong()).apply { write(0, bytes, 0, bytes.size) }
            val data = o.objc_msgSend(o.objc_getClass("NSData"), sel("dataWithBytes:length:"), memory, bytes.size.toLong())
            data != null && o.objc_msgSend(pasteboard, sel("setData:forType:"), data, string(o, type)).toInt() != 0
        }
    }

    /** What the clipboard called [board] holds as [type]. */
    internal fun read(type: String, board: String): ByteArray? = pooled { o ->
        val data = o.objc_msgSend(pasteboard(o, board), sel("dataForType:"), string(o, type)) ?: return@pooled null
        val length = Pointer.nativeValue(o.objc_msgSend(data, sel("length")))
        o.objc_msgSend(data, sel("bytes"))?.getByteArray(0, length.toInt())
    }

    private fun pasteboard(o: ObjC, board: String?): Pointer? {
        val all = o.objc_getClass("NSPasteboard")
        return if (board == null) o.objc_msgSend(all, sel("generalPasteboard")) else o.objc_msgSend(all, sel("pasteboardWithName:"), string(o, board))
    }

    private fun string(o: ObjC, text: String): Pointer? {
        val utf8 = text.encodeToByteArray()
        val chars = Memory(utf8.size + 1L).apply {
            write(0, utf8, 0, utf8.size)
            setByte(utf8.size.toLong(), 0)
        }
        return o.objc_msgSend(o.objc_getClass("NSString"), sel("stringWithUTF8String:"), chars)
    }

    private fun <T> pooled(block: (ObjC) -> T): T {
        val o = runtime
        val pool = o.objc_autoreleasePoolPush()
        try {
            return block(o)
        } finally {
            o.objc_autoreleasePoolPop(pool)
        }
    }

    private fun sel(name: String): Pointer = runtime.sel_registerName(name)

    private val runtime: ObjC by lazy {
        // NSPasteboard is AppKit's, which an app that has drawn nothing yet has not loaded.
        NativeLibrary.getInstance("AppKit")
        Native.load("objc", ObjC::class.java)
    }

    internal const val PNG = "public.png"

    private const val MAIN_THREAD_MS = 5_000L

    /** objc_msgSend, declared once per shape used here, as in [MacSharePicker]. */
    @Suppress("FunctionName")
    internal interface ObjC : Library {
        fun objc_getClass(name: String): Pointer?

        fun sel_registerName(name: String): Pointer

        fun objc_autoreleasePoolPush(): Pointer?

        fun objc_autoreleasePoolPop(pool: Pointer?)

        fun objc_msgSend(receiver: Pointer?, selector: Pointer): Pointer?

        fun objc_msgSend(receiver: Pointer?, selector: Pointer, argument: Pointer?): Pointer?

        fun objc_msgSend(receiver: Pointer?, selector: Pointer, bytes: Pointer?, length: Long): Pointer?

        fun objc_msgSend(receiver: Pointer?, selector: Pointer, data: Pointer?, type: Pointer?): Byte
    }
}
