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
}

/** Makes this computer known to the server for the person signed in, and keeps what it answers in the Keychain. */
internal class Pairing(private val store: SecureStore, private val mac: ThisMac) {
    /** The same one until an answer arrived, so that an answer that was lost makes no second computer. */
    private var key: String? = null

    suspend fun saved(config: Nadi2Config, userId: String): Paired? = guarded {
        store.read(name(config))?.let { hostJson.decodeFromString(Paired.serializer(), it) }?.takeIf { it.userId == userId }
    }

    suspend fun forget(config: Nadi2Config) {
        guarded { store.delete(name(config)) }
    }

    suspend fun pair(transport: AppApiTransport, userId: String): PairAnswer {
        val key = key ?: ByteArray(32).also(SecureRandom()::nextBytes).hex().also { key = it }
        val ask = PairRequest(mac.name, "darwin", key, mac.idHash)
        val paired = when (val answer = transport.send("POST", "/devices/pair", emptyList(), ask, PairRequest.serializer(), Paired.serializer())) {
            is Nadi2Result.Success -> answer.value
            is Nadi2Result.Failure -> return PairAnswer.Refused(problem(answer.error))
        }
        this.key = null
        val saved = paired.userId == userId && guarded { store.write(name(transport.config), hostJson.encodeToString(Paired.serializer(), paired)) } != null
        if (saved) return PairAnswer.Ok(paired)
        // One that cannot be kept would be another new computer at each start.
        giveBack(transport.config, paired)
        return PairAnswer.Refused(ComputerProblem.OFFLINE)
    }

    private suspend fun giveBack(config: Nadi2Config, paired: Paired) {
        val request = HttpRequest.newBuilder(URI("${config.baseUrl.trimEnd('/')}/api/devices/self")).header("Authorization", "Bearer ${paired.token}").timeout(Duration.ofSeconds(10)).DELETE().build()
        guarded { HttpClient.newHttpClient().sendAsync(request, HttpResponse.BodyHandlers.discarding()).await() }
    }

    private fun problem(error: Nadi2Error): ComputerProblem = when ((error as? Nadi2Error.Http)?.takeIf { it.status == 409 }?.code) {
        null -> ComputerProblem.OFFLINE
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
