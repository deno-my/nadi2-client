@file:OptIn(ExperimentalForeignApi::class, ExperimentalEncodingApi::class)

package com.nadi2.client.ui.computers

import kotlin.concurrent.Volatile
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.time.TimeSource
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.CoreCrypto.CC_SHA1
import platform.CoreCrypto.CC_SHA1_DIGEST_LENGTH
import platform.Foundation.NSLock
import platform.Foundation.NSThread
import platform.posix.AF_INET
import platform.posix.INADDR_LOOPBACK
import platform.posix.SOCK_STREAM
import platform.posix.SOL_SOCKET
import platform.posix.SO_NOSIGPIPE
import platform.posix.accept
import platform.posix.bind
import platform.posix.close
import platform.posix.getsockname
import platform.posix.listen
import platform.posix.recv
import platform.posix.send
import platform.posix.setsockopt
import platform.posix.sockaddr_in
import platform.posix.socket
import platform.posix.socklen_tVar

/** Stands in for the server of a live screen: a page that keeps talking over a WebSocket. */
internal class IosScreenServer(private val script: String = "") {
    /** One page's connection. */
    class Talk {
        val since = TimeSource.Monotonic.markNow()

        @Volatile
        var ended: TimeSource.Monotonic.ValueTimeMark? = null

        /** How many times the page spoke. */
        @Volatile
        var heard = 0
    }

    private val lock = NSLock()
    private val all = mutableListOf<Talk>()
    private var loaded = 0
    private val listening = socket(AF_INET, SOCK_STREAM, 0)

    /** Every connection there was, the first one first. */
    val talks: List<Talk> get() = locked { all.toList() }

    /** How many times a page was asked for. */
    val loads: Int get() = locked { loaded }

    val port: Int = memScoped {
        val place = alloc<sockaddr_in>().apply {
            sin_family = AF_INET.convert()
            sin_addr.s_addr = swapped(INADDR_LOOPBACK)
        }
        check(bind(listening, place.ptr.reinterpret(), sizeOf<sockaddr_in>().convert()) == 0 && listen(listening, 50) == 0)
        getsockname(listening, place.ptr.reinterpret(), alloc<socklen_tVar>().apply { value = sizeOf<sockaddr_in>().convert() }.ptr)
        place.sin_port.toInt().let { (it and 0xff shl 8) or (it shr 8) }
    }

    init {
        NSThread.detachNewThreadWithBlock {
            while (true) {
                val connection = accept(listening, null, null)
                if (connection < 0) break
                NSThread.detachNewThreadWithBlock {
                    Connection(connection).serve()
                    close(connection)
                }
            }
        }
    }

    fun stop() {
        close(listening)
    }

    private fun <T> locked(work: () -> T): T {
        lock.lock()
        try {
            return work()
        } finally {
            lock.unlock()
        }
    }

    private inner class Connection(private val socket: Int) {
        init {
            memScoped { setsockopt(socket, SOL_SOCKET, SO_NOSIGPIPE, alloc<kotlinx.cinterop.IntVar>().apply { value = 1 }.ptr, sizeOf<kotlinx.cinterop.IntVar>().convert()) }
        }

        /** The next [count] bytes; null once the other side is gone. */
        private fun read(count: Int): ByteArray? {
            val bytes = ByteArray(count)
            var got = 0
            while (got < count) {
                val more = bytes.usePinned { recv(socket, it.addressOf(got), (count - got).convert(), 0) }
                if (more <= 0) return null
                got += more.toInt()
            }
            return bytes
        }

        private fun write(bytes: ByteArray) {
            var sent = 0
            while (sent < bytes.size) {
                val more = bytes.usePinned { send(socket, it.addressOf(sent), (bytes.size - sent).convert(), 0) }
                if (more <= 0) return
                sent += more.toInt()
            }
        }

        fun serve() {
            val head = StringBuilder()
            while (!head.endsWith("\r\n\r\n")) head.append((read(1) ?: return)[0].toInt().toChar())
            val key = head.lines().firstOrNull { it.startsWith("Sec-WebSocket-Key:", ignoreCase = true) }?.substringAfter(':')?.trim()
            if (key != null) return talk(key)
            locked { loaded++ }
            val page = """<!DOCTYPE html><canvas></canvas><script>$script
                const socket = new WebSocket("ws://" + location.host + "/socket");
                socket.onopen = () => setInterval(() => socket.send("here"), 50);
            </script>""".encodeToByteArray()
            write("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${page.size}\r\nConnection: close\r\n\r\n".encodeToByteArray() + page)
        }

        private fun talk(key: String) {
            write("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: ${Base64.encode(sha1("${key}258EAFA5-E914-47DA-95CA-C5AB0DC85B11"))}\r\n\r\n".encodeToByteArray())
            val talk = Talk()
            locked { all += talk }
            while (true) {
                val start = read(2) ?: break
                // Short messages from a browser: a length, four bytes of mask, and the text.
                read(4 + (start[1].toInt() and 0x7f)) ?: break
                if (start[0].toInt() and 0xf == CLOSE) break
                talk.heard++
            }
            talk.ended = TimeSource.Monotonic.markNow()
        }

        private fun sha1(text: String): ByteArray {
            val bytes = text.encodeToByteArray()
            return UByteArray(CC_SHA1_DIGEST_LENGTH).also { made ->
                bytes.usePinned { from -> made.usePinned { CC_SHA1(from.addressOf(0), bytes.size.convert(), it.addressOf(0)) } }
            }.toByteArray()
        }
    }

    private companion object {
        /** The WebSocket message that ends the connection. */
        const val CLOSE = 8

        fun swapped(value: UInt): UInt = (value shl 24) or (value and 0xff00u shl 8) or (value shr 8 and 0xff00u) or (value shr 24)
    }
}
