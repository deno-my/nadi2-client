package com.nadi2.client.computer.host

import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first

/**
 * Keeps the bots' commands and their work on the screen off this Mac while the person answers something that only they
 * may answer. A command could press the buttons for them.
 *
 * What is new waits. A command that runs stands still with everything in its process group, and goes on afterwards.
 * Its time goes on too, as the server counts it. A step on the screen that already runs ends first. What left its
 * group, such as a program that was started through `launchd`, is not reached.
 */
class BotHold {
    private val holders = MutableStateFlow(0)
    private val followers = mutableSetOf<(Boolean) -> Unit>()

    internal val held: Boolean get() = holders.value > 0

    /** Holds until the answer is closed, and until every other one is. The commands stand still when this returns. */
    fun take(): AutoCloseable {
        change(1)
        val closed = AtomicBoolean()
        return AutoCloseable { if (closed.compareAndSet(false, true)) change(-1) }
    }

    /** Waits while it is held. */
    internal suspend fun free() {
        holders.first { it == 0 }
    }

    /** Tells [follower] when it begins and ends, and right away when it is held now. */
    internal fun follow(follower: (Boolean) -> Unit): Unit = synchronized(followers) {
        followers += follower
        if (held) follower(true)
    }

    internal fun leave(follower: (Boolean) -> Unit): Unit = synchronized(followers) { followers -= follower }

    private fun change(by: Int) = synchronized(followers) {
        val before = held
        // First, as a command that starts now looks at it.
        holders.value += by
        if (held != before) followers.forEach { it(held) }
    }
}
