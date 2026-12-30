package com.nadi2.client.data.calls

import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.newFixedThreadPoolContext
import kotlinx.coroutines.runBlocking

class JvmTestPort : TestPort {
    private val server = ServerSocket(0, 8, InetAddress.getLoopbackAddress())
    override val number: Int = server.localPort

    override fun accept(): TestPipe? = runCatching { server.accept() }.getOrNull()?.let(::JvmTestPipe)

    override fun close() = server.close()
}

private class JvmTestPipe(private val socket: Socket) : TestPipe {
    override fun read(buffer: ByteArray): Int = socket.getInputStream().read(buffer)

    override fun write(bytes: ByteArray) = socket.getOutputStream().run {
        write(bytes)
        flush()
    }

    override fun close() = socket.close()
}

class SignInHeaderJvmTest : SignInHeaderTests() {
    override val threads: ExecutorCoroutineDispatcher = newFixedThreadPoolContext(8, "fake server")

    override fun listen(): TestPort = JvmTestPort()

    override fun block(test: suspend CoroutineScope.() -> Unit) = runBlocking { test() }

    override fun closeThreads() = threads.close()
}
