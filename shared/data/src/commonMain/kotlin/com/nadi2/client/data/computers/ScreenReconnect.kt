package com.nadi2.client.data.computers

/** What a live screen's page says about itself. */
enum class ScreenPageState {
    LOADING, CONNECTING, CONNECTED, FAILED, DISCONNECTED;

    companion object {
        fun of(word: String): ScreenPageState? = entries.firstOrNull { it.name.lowercase() == word }
    }
}

/**
 * Whether a screen that went away is loaded again by itself, as the web app does it. A connection
 * that stayed up starts over; one that only flashes up, or never comes, uses up its tries and then
 * the person is told.
 */
class ScreenReconnect(private val control: Boolean) {
    private var connected = false
    private var connectedAt = 0L
    private var reconnecting = false
    private var fresh = false
    private var tries = 0
    private var starts = 0

    /** How long the page may stay silent before it is loaded again. A control screen's server may still be starting. */
    val watchdogMillis: Long get() = if (control) 8_000 else 4_000

    /** The wait before the next load: longer with each try. */
    val delayMillis: Long get() = 1_000L shl (tries - 1).coerceIn(0, 5)

    fun loaded() {
        connected = false
        fresh = true
    }

    /** The page said [state] at [now]: true to load it again, false to tell the person, null when there is nothing to do. */
    fun report(state: ScreenPageState, now: Long): Boolean? {
        when (state) {
            ScreenPageState.LOADING, ScreenPageState.CONNECTING -> return null
            ScreenPageState.CONNECTED -> {
                if (!connected) connectedAt = now
                connected = true
                reconnecting = false
                fresh = false
                starts = 0
                return null
            }
            ScreenPageState.FAILED, ScreenPageState.DISCONNECTED -> Unit
        }
        if (connected) {
            connected = false
            reconnecting = true
            fresh = false
            tries = if (now - connectedAt >= STABLE_MS) 1 else tries + 1
            return tries <= maxTries
        }
        if (!reconnecting) {
            if (fresh || starts == 0) starts++
            fresh = false
            return starts <= maxStarts
        }
        // A page on its way out may say it more than once; only the first counts.
        if (fresh) tries++
        fresh = false
        return tries <= maxTries
    }

    /** The page never got as far as connecting. */
    fun stalled(now: Long): Boolean {
        fresh = true
        return report(ScreenPageState.FAILED, now) == true
    }

    private val maxTries get() = if (control) 5 else 3
    private val maxStarts get() = if (control) 3 else 2

    private companion object {
        const val STABLE_MS = 5_000L
    }
}
