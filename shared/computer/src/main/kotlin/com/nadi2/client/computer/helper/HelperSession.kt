package com.nadi2.client.computer.helper

import com.nadi2.client.computer.ComputerUseException
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.serialization.json.JsonObject

/**
 * What one part of the app has of the [SharedHelper]: a window, controls, pictures and rules of its own, which the
 * helper keeps apart from those of the others. Nothing it asks for stops or shows what another one does.
 */
internal class HelperSession(
    private val shared: SharedHelper,
    internal val process: HelperProcess,
    internal val number: Long,
    /** Whether the helper was started for it. Another may have been told less by the system than a new one would be. */
    val isNew: Boolean,
    /** Whether it may be ended for somebody who needs a new helper. */
    internal val isSpare: () -> Boolean,
) {
    private val ended = AtomicBoolean()

    /** What the person did at the mouse and keyboard, while the helper tells of it. The newest are kept, and it closes when the session ends. */
    val noticed = Channel<String>(16, BufferOverflow.DROP_OLDEST)

    /** Which process made each click and key meanwhile: 0 for the mouse or keyboard itself. As [noticed], and apart from it, so that movement does not push one out. */
    val presses = Channel<Long>(16, BufferOverflow.DROP_OLDEST)

    val pid: Long get() = process.pid
    val isAlive: Boolean get() = !ended.get() && process.isAlive

    /** Sends a request. The answer fails when the session or the helper ends first. */
    suspend fun send(method: String, params: JsonObject): Deferred<HelperAnswer> {
        if (!ended.get()) return process.send(number, method, params)
        return CompletableDeferred<HelperAnswer>().apply { completeExceptionally(ComputerUseException.NotRunning("The driver was closed")) }
    }

    /** Ends it, which also lets go of held keys, and the helper with the last one. */
    suspend fun stop() = shared.end(this, hangs = false)

    /** It answers nothing any more, so its helper is ended for everybody. */
    suspend fun giveUp() = shared.end(this, hangs = true)

    /** False when it was ended before. */
    internal fun close(): Boolean = ended.compareAndSet(false, true).also { over() }

    /** Nothing more is told. */
    internal fun over() {
        noticed.close()
        presses.close()
    }
}
