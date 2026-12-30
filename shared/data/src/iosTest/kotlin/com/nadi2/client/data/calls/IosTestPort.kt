package com.nadi2.client.data.calls

import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.CloseableCoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.newFixedThreadPoolContext
import kotlinx.coroutines.runBlocking
import platform.posix.AF_INET
import platform.posix.POLLIN
import platform.posix.SHUT_RDWR
import platform.posix.SOCK_STREAM
import platform.posix.SOL_SOCKET
import platform.posix.SO_NOSIGPIPE
import platform.posix.accept
import platform.posix.bind
import platform.posix.close
import platform.posix.getsockname
import platform.posix.listen
import platform.posix.poll
import platform.posix.pollfd
import platform.posix.recv
import platform.posix.send
import platform.posix.setsockopt
import platform.posix.shutdown
import platform.posix.sockaddr_in
import platform.posix.socket
import platform.posix.socklen_tVar

@OptIn(ExperimentalForeignApi::class, ExperimentalAtomicApi::class)
class IosTestPort : TestPort {
    private val server = socket(AF_INET, SOCK_STREAM, 0)
    private val closed = AtomicBoolean(false)

    override val number: Int = memScoped {
        val address = alloc<sockaddr_in>().apply {
            sin_family = AF_INET.convert()
            sin_addr.s_addr = 0x0100007fu // 127.0.0.1
        }
        check(bind(server, address.ptr.reinterpret(), sizeOf<sockaddr_in>().convert()) == 0 && listen(server, 8) == 0)
        val size = alloc<socklen_tVar>().apply { value = sizeOf<sockaddr_in>().convert() }
        getsockname(server, address.ptr.reinterpret(), size.ptr)
        (address.sin_port.toInt() and 0xff shl 8) or (address.sin_port.toInt() shr 8)
    }

    /** Closing a port does not wake a thread that waits in accept(), so this one looks up now and then. */
    override fun accept(): TestPipe? = memScoped {
        val waiting = alloc<pollfd>().apply {
            fd = server
            events = POLLIN.convert()
        }
        while (!closed.load()) {
            if (poll(waiting.ptr, 1u, LOOK_MILLIS) > 0 && !closed.load()) return accept(server, null, null).takeIf { it >= 0 }?.let(::IosTestPipe)
        }
        null
    }

    override fun close() {
        if (closed.compareAndSet(false, true)) close(server)
    }

    private companion object {
        const val LOOK_MILLIS = 50
    }
}

@OptIn(ExperimentalForeignApi::class, ExperimentalAtomicApi::class)
private class IosTestPipe(private val socket: Int) : TestPipe {
    private val closed = AtomicBoolean(false)

    init {
        memScoped {
            val on = alloc<IntVar>().apply { value = 1 }
            setsockopt(socket, SOL_SOCKET, SO_NOSIGPIPE, on.ptr, sizeOf<IntVar>().convert())
        }
    }

    override fun read(buffer: ByteArray): Int = buffer.usePinned { recv(socket, it.addressOf(0), buffer.size.convert(), 0) }.toInt()

    override fun write(bytes: ByteArray) {
        var sent = 0
        while (sent < bytes.size) {
            val more = bytes.usePinned { send(socket, it.addressOf(sent), (bytes.size - sent).convert(), 0) }.toInt()
            check(more > 0) { "The connection is closed." }
            sent += more
        }
    }

    override fun close() {
        // A number that was closed can belong to another connection at once.
        if (!closed.compareAndSet(false, true)) return
        shutdown(socket, SHUT_RDWR)
        close(socket)
    }
}

class SignInHeaderIosTest : SignInHeaderTests() {
    override val threads: CloseableCoroutineDispatcher = newFixedThreadPoolContext(8, "fake server")

    override fun listen(): TestPort = IosTestPort()

    override fun block(test: suspend CoroutineScope.() -> Unit) = runBlocking { test() }

    override fun closeThreads() = threads.close()
}
