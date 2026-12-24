package com.nadi2.client.data.auth

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.UploadBody
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import io.ktor.http.ContentType
import io.ktor.http.URLBuilder
import kotlin.time.Instant
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonObject

/** A key for the public API. [start] is all the server still knows of the key itself. */
@Serializable
data class ApiKey(val id: String, val name: String, val start: String? = null, val lastUsedAt: Instant? = null)

/** What the browser brings back once the person signed in again there. Kept out of [toString], as it confirms them. */
class SignedInAgain(val code: String, val codeVerifier: String, val redirectUri: String)

/** What proves the person is there, for what the server asks it for. Kept out of [toString]. */
sealed interface IdentityProof {
    class Password(val password: String) : IdentityProof
    class Code(val code: String) : IdentityProof
    class Browser(val signedIn: SignedInAgain) : IdentityProof
}

/** The server wants to know that it is the person before it does this. */
val Nadi2Error.asksWhoIsThere: Boolean get() = (this as? Nadi2Error.Http)?.code == "IDENTITY_CONFIRMATION_REQUIRED"

/** The account's API keys, and all of its data out and in. */
interface AccountDataApi {
    /** Emails the code of [IdentityProof.Code]. */
    suspend fun sendIdentityCode(): Nadi2Result<Unit>

    /** What [asksWhoIsThere] goes through for some minutes after this. */
    suspend fun confirm(proof: IdentityProof): Nadi2Result<Unit>
    suspend fun keys(): Nadi2Result<List<ApiKey>>

    /** Answers the whole key, which the server tells only now. */
    suspend fun createKey(name: String): Nadi2Result<String>
    suspend fun removeKey(id: String): Nadi2Result<Unit>

    /** The address that downloads everything, once and within a minute. */
    suspend fun exportUrl(): Nadi2Result<String>

    /** Adds what the zip of an export holds. */
    suspend fun import(zip: UploadBody): Nadi2Result<Unit>
}

class AppApiAccountData(private val transport: AppApiTransport) : AccountDataApi {
    override suspend fun sendIdentityCode() = done("/account/confirm/code", JsonObject(emptyMap()), JsonObject.serializer())

    override suspend fun confirm(proof: IdentityProof) = when (proof) {
        is IdentityProof.Password -> done("/account/confirm", Proof(password = proof.password), Proof.serializer())
        is IdentityProof.Code -> done("/account/confirm", Proof(code = proof.code), Proof.serializer())
        is IdentityProof.Browser -> done("/account/confirm/sso", BrowserProof(proof.signedIn.code, proof.signedIn.codeVerifier, proof.signedIn.redirectUri), BrowserProof.serializer())
    }

    override suspend fun keys() = transport.get("/api-keys", emptyList(), ListSerializer(ApiKey.serializer()))

    override suspend fun createKey(name: String) = transport.send("POST", "/api-keys", emptyList(), Name(name), Name.serializer(), NewKey.serializer()).map { it.key }

    override suspend fun removeKey(id: String) = done("/api-keys/$id/remove", JsonObject(emptyMap()), JsonObject.serializer())

    override suspend fun exportUrl() = transport.send("POST", "/account/export", emptyList(), JsonObject(emptyMap()), JsonObject.serializer(), Export.serializer())
        .map { URLBuilder("${transport.config.baseUrl.trimEnd('/')}/api/account/export").apply { parameters.append("token", it.token) }.buildString() }

    override suspend fun import(zip: UploadBody) =
        transport.upload("/account/import", emptyList(), emptyList(), zip, JsonObject.serializer(), contentType = ContentType.Application.Zip).map { }

    private suspend fun <B> done(path: String, body: B, serializer: KSerializer<B>) = transport.send("POST", path, emptyList(), body, serializer, JsonObject.serializer()).map { }

    @Serializable
    private class Proof(val password: String? = null, val code: String? = null)

    @Serializable
    private class BrowserProof(val code: String, val codeVerifier: String, val redirectUri: String)

    @Serializable
    private class Name(val name: String)

    @Serializable
    private class NewKey(val key: String)

    @Serializable
    private class Export(val token: String)
}
