package com.nadi2.client.computer.host

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.SecureStore
import com.nadi2.client.data.computer.ComputerProblem
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.security.SecureRandom
import java.time.Duration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.future.await
import kotlinx.serialization.Serializable

/** This computer as the server knows it. The token is its own, and opens nothing but its line to the server. */
@Serializable
internal class Paired(val deviceId: String, val userId: String, val token: String) {
    override fun toString() = "Paired($deviceId)"
}

@Serializable
internal class PairRequest(val name: String, val platform: String, val pairingKey: String, val machineIdHash: String? = null)

internal sealed interface PairAnswer {
    class Ok(val paired: Paired) : PairAnswer
    class Refused(val problem: ComputerProblem) : PairAnswer

    /** The server does not take the app's own sign-in, which may have ended elsewhere. */
    data object SignInRefused : PairAnswer
}

/** Makes this computer known to the server for the person signed in, and keeps what it answers in the Keychain. */
internal class Pairing(private val store: SecureStore, private val mac: ThisMac) {
    /** The same one until an answer arrived, so that an answer that was lost makes no second computer. */
    @Volatile
    private var key: String? = null

    /** Whether a taken key was already followed by a new one at once, since the last time that went well. */
    @Volatile
    private var renewed = false

    /** The computer of the pairing last read or made here; null once it is forgotten. */
    @Volatile
    var deviceId: String? = null
        private set

    suspend fun saved(config: Nadi2Config, userId: String): Paired? = guarded {
        store.read(name(config))?.let { hostJson.decodeFromString(Paired.serializer(), it) }?.takeIf { it.userId == userId }
    }.also { deviceId = it?.deviceId }

    /** Also the key: it belongs to the sign-in it was first sent with, and the server refuses it for the next one. */
    suspend fun forget(config: Nadi2Config) {
        key = null
        renewed = false
        deviceId = null
        guarded { store.delete(name(config)) }
    }

    /**
     * Asks once, and once more with a new key when the server says that this one is taken. Should the new one be
     * taken as well, it is refused like any other pairing: the next try waits its turn and has a key of its own.
     */
    suspend fun pair(transport: AppApiTransport, userId: String): PairAnswer {
        var answer = ask(transport)
        if (answer.keyTaken && !renewed) {
            renewed = true
            answer = ask(transport)
        }
        val paired = when (answer) {
            is Nadi2Result.Success -> answer.value
            is Nadi2Result.Failure -> return if (answer.error is Nadi2Error.Unauthorized) PairAnswer.SignInRefused else PairAnswer.Refused(problem(answer.error))
        }
        key = null
        renewed = false
        val saved = paired.userId == userId && guarded { store.write(name(transport.config), hostJson.encodeToString(Paired.serializer(), paired)) } != null
        if (saved) return PairAnswer.Ok(paired).also { deviceId = paired.deviceId }
        // One that cannot be kept would be another new computer at each start.
        giveBack(transport.config, paired)
        return PairAnswer.Refused(ComputerProblem.OFFLINE)
    }

    /** Ends this computer's pairing on the server, as the person did not want it, and forgets it here. */
    suspend fun giveBack(config: Nadi2Config, userId: String) {
        saved(config, userId)?.let { giveBack(config, it) }
        forget(config)
    }

    private suspend fun ask(transport: AppApiTransport): Nadi2Result<Paired> {
        val key = key ?: ByteArray(32).also(SecureRandom()::nextBytes).hex().also { key = it }
        val answer = transport.send("POST", "/devices/pair", emptyList(), PairRequest(mac.name, "darwin", key, mac.idHash), PairRequest.serializer(), Paired.serializer())
        // Its pairing ended, or it belongs to another sign-in. It never works again.
        if (answer.keyTaken) this.key = null
        return answer
    }

    private val Nadi2Result<Paired>.keyTaken: Boolean get() = this is Nadi2Result.Failure && refusal(error) == "PAIRING_KEY_TAKEN"

    private suspend fun giveBack(config: Nadi2Config, paired: Paired) {
        val request = HttpRequest.newBuilder(URI("${config.baseUrl.trimEnd('/')}/api/devices/self")).header("Authorization", "Bearer ${paired.token}").timeout(Duration.ofSeconds(10)).DELETE().build()
        // HTTP/1.1 alone: a server may refuse a request that offers to switch to HTTP/2 on a plain connection.
        val client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build()
        guarded { client.sendAsync(request, HttpResponse.BodyHandlers.discarding()).await() }
    }

    private fun refusal(error: Nadi2Error): String? = (error as? Nadi2Error.Http)?.takeIf { it.status == 409 }?.code

    private fun problem(error: Nadi2Error): ComputerProblem = when (refusal(error)) {
        "UNVERIFIED_USER_DEVICE_LIMIT" -> ComputerProblem.VERIFY_EMAIL
        "USER_DEVICE_LIMIT" -> ComputerProblem.TOO_MANY
        else -> ComputerProblem.OFFLINE
    }

    /** Null also when the Keychain refused. */
    private suspend fun <T> guarded(work: suspend () -> T): T? = try {
        work()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private companion object {
        fun name(config: Nadi2Config) = "computer:${config.baseUrl.trimEnd('/').lowercase()}"
    }
}
