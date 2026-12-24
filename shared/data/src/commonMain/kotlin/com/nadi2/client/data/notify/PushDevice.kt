package com.nadi2.client.data.notify

import com.nadi2.client.api.app.Nadi2AppApi
import com.nadi2.client.api.app.NotificationsRegisterPushRequest
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import kotlin.concurrent.Volatile
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull

/**
 * This device as the server's notifications reach it. The platform hands over the device's token
 * with [received]. [transport] is how its messages travel (`apns` or `fcm`), and [stopListening]
 * tells the platform to take no more of them.
 */
class PushDevice(private val transport: String, private val stopListening: () -> Unit = {}) {
    private val mutableToken = MutableStateFlow<String?>(null)

    /** The device's token; null until the platform gave one. */
    val token: StateFlow<String?> = mutableToken.asStateFlow()

    /** The server has this device's token, so it sends the news itself. */
    @Volatile
    var delivers: Boolean = false
        private set

    /** The platform gave the device [token]. It may give another one at any time. */
    fun received(token: String) {
        mutableToken.value = token.takeIf { it.isNotBlank() }
    }

    /**
     * Tells the server where to send the news of the session [api] acts for, again whenever the
     * token changes, until cancelled. A server that is out of reach is tried a few times; one that
     * refuses leaves the app with the news it reads itself.
     */
    suspend fun register(api: Nadi2AppApi) {
        delivers = false
        token.filterNotNull().collectLatest { token ->
            repeat(ATTEMPTS) { attempt ->
                when (val answer = api.notificationsRegisterPush(NotificationsRegisterPushRequest(token = token, transport = transport))) {
                    is Nadi2Result.Success -> {
                        delivers = true
                        return@collectLatest
                    }
                    is Nadi2Result.Failure -> if (answer.error !is Nadi2Error.Network) return@collectLatest
                }
                delay((1 shl attempt).seconds)
            }
        }
    }

    /**
     * Nobody is signed in. The server forgets the token as it ends the session; the device stops
     * listening as well, as the server may not have been reached.
     */
    internal fun stop() {
        delivers = false
        mutableToken.value = null
        stopListening()
    }

    private companion object {
        const val ATTEMPTS = 6
    }
}
