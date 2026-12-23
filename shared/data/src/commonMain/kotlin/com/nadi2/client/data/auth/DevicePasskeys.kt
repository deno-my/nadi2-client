package com.nadi2.client.data.auth

import com.nadi2.client.core.Nadi2Result
import kotlin.io.encoding.Base64
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * The system's own sheet for passkeys. It takes the server's WebAuthn options and answers what the
 * server checks, both as the JSON a browser would use. Only an app that Apple ties to the server's
 * domain can use its passkeys.
 */
interface DevicePasskeys {
    /** Makes a passkey on this device; null when the person changed their mind. */
    suspend fun create(options: PasskeyCreation): Nadi2Result<JsonObject?>

    /** Signs with a passkey the person chooses; null when they changed their mind. */
    suspend fun sign(options: PasskeyRequest): Nadi2Result<JsonObject?>
}

/** A server's challenge to answer with a passkey. [ceremony] names it when the answer is sent. */
class PasskeyChallenge<T>(val ceremony: String, val options: T)

/** What the system needs from WebAuthn's options to make a passkey. */
class PasskeyCreation(val domain: String, val challenge: ByteArray, val userId: ByteArray, val userName: String, val existing: List<ByteArray>) {
    companion object {
        /** Null when [options] lack something the system asks for. */
        fun of(options: JsonObject): PasskeyCreation? {
            val user = options["user"] as? JsonObject ?: return null
            return PasskeyCreation(
                (options["rp"] as? JsonObject)?.text("id") ?: return null, options.bytes("challenge") ?: return null, user.bytes("id") ?: return null, user.text("name") ?: return null,
                (options["excludeCredentials"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.bytes("id") },
            )
        }
    }
}

/** What the system needs from WebAuthn's options to sign in with a passkey. */
class PasskeyRequest(val domain: String, val challenge: ByteArray) {
    companion object {
        fun of(options: JsonObject): PasskeyRequest? = PasskeyRequest(options.text("rpId") ?: return null, options.bytes("challenge") ?: return null)
    }
}

/** The browser's JSON for a passkey the system made. */
fun createdPasskey(id: ByteArray, clientData: ByteArray, attestation: ByteArray): JsonObject = passkeyAnswer(id) {
    put("clientDataJSON", url64(clientData))
    put("attestationObject", url64(attestation))
    putJsonArray("transports") {
        add(JsonPrimitive("internal"))
        add(JsonPrimitive("hybrid"))
    }
}

/** The browser's JSON for a challenge the system signed. */
fun signedPasskey(id: ByteArray, clientData: ByteArray, authenticatorData: ByteArray, signature: ByteArray, userId: ByteArray?): JsonObject = passkeyAnswer(id) {
    put("clientDataJSON", url64(clientData))
    put("authenticatorData", url64(authenticatorData))
    put("signature", url64(signature))
    if (userId != null && userId.isNotEmpty()) put("userHandle", url64(userId))
}

private fun passkeyAnswer(id: ByteArray, response: JsonObjectBuilder.() -> Unit) = buildJsonObject {
    put("id", url64(id))
    put("rawId", url64(id))
    put("type", "public-key")
    put("authenticatorAttachment", "platform")
    putJsonObject("clientExtensionResults") {}
    putJsonObject("response", response)
}

private val Url64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL)

private fun url64(bytes: ByteArray): String = Url64.encode(bytes).trimEnd('=')

private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

private fun JsonObject.bytes(key: String): ByteArray? = text(key)?.let { runCatching { Url64.decode(it) }.getOrNull() }
