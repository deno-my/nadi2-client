package com.nadi2.client.data.auth

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import kotlin.time.Instant
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonObject

/** How the account signs in. */
@Serializable
data class AccountSecurity(
    /** Deleting the account takes the password where there is one, and else an emailed code. */
    val hasPassword: Boolean,
    val passwordChangeEnabled: Boolean = false,
    /** The ways linked, such as `google` and `apple`. */
    val linkedProviderIds: List<String> = emptyList(),
    /** The server can email the code that deletes an account without a password. */
    val emailDeletion: Boolean = false,
    /** The server offers passkeys. */
    val passkeys: Boolean = false,
    /** The organization's own sign-in, where the server has one. */
    val sso: SingleSignOn? = null,
    val ssoLinked: Boolean = false,
    /** The web page that links [sso]. */
    val ssoLinkUrl: String? = null,
    /** This kind of app can add a passkey. */
    val addPasskeys: Boolean = false,
    /** A passkey is worth suggesting: this is the first sign-in of a new account. */
    val offerPasskey: Boolean = false,
) {
    val appleLinked: Boolean get() = SocialProvider.APPLE.id in linkedProviderIds

    /** The account proves who is there with its organization's sign-in, as it has no password. */
    val confirmsWithSso: Boolean get() = !hasPassword && ssoLinked

    val googleLinked: Boolean get() = SocialProvider.GOOGLE.id in linkedProviderIds
}

@Serializable
data class SingleSignOn(val name: String)

@Serializable
data class Passkey(val id: String, val name: String? = null, val createdAt: Instant? = null)

/** The app store whose subscription goes on after the account is deleted. */
enum class SubscriptionStore(val wire: String) { APP_STORE("app_store"), GOOGLE_PLAY("google_play") }

/** What proves that the person may delete the account. Kept out of [toString]. */
sealed interface DeletionProof {
    class Password(val password: String) : DeletionProof
    class Code(val code: String) : DeletionProof

    /** The person just signed in again with their organization, which the server remembers for a few minutes. */
    data object SignedInAgain : DeletionProof
}

/** Why the server refused a change to the account, where the app has its own words for it. */
enum class AccountProblem { WRONG_PASSWORD, PASSWORD_LENGTH, WRONG_CODE, OTHER_EMAIL, LINK_TAKEN, OLD_SIGN_IN, OTHER_ACCOUNT }

fun accountProblem(error: Nadi2Error): AccountProblem? = when ((error as? Nadi2Error.Http)?.code) {
    "INVALID_PASSWORD" -> AccountProblem.WRONG_PASSWORD
    "PASSWORD_TOO_SHORT", "PASSWORD_TOO_LONG" -> AccountProblem.PASSWORD_LENGTH
    "INVALID_TOKEN", "INVALID_CODE", "INVALID_OTP", "OTP_EXPIRED", "TOO_MANY_ATTEMPTS" -> AccountProblem.WRONG_CODE
    "SESSION_NOT_FRESH" -> AccountProblem.OLD_SIGN_IN
    "DIFFERENT_ACCOUNT" -> AccountProblem.OTHER_ACCOUNT
    "email_does_not_match", "unable_to_link_account" -> AccountProblem.OTHER_EMAIL
    "account_already_linked_to_different_user" -> AccountProblem.LINK_TAKEN
    else -> null
}

/** The signed-in person's own account: its name, how it signs in, and deleting it. */
interface AccountSettingsApi {
    suspend fun security(): Nadi2Result<AccountSecurity>
    suspend fun rename(name: String): Nadi2Result<Unit>

    /** Ends every sign-in of the account, this one too, and answers the token to go on with. */
    suspend fun changePassword(current: String, new: String): Nadi2Result<String>
    suspend fun link(credential: SocialCredential): Nadi2Result<Unit>
    suspend fun passkeyChallenge(): Nadi2Result<PasskeyChallenge<PasskeyCreation>>
    suspend fun addPasskey(ceremony: String, response: JsonObject): Nadi2Result<Passkey>
    suspend fun passkeys(): Nadi2Result<List<Passkey>>
    suspend fun renamePasskey(id: String, name: String): Nadi2Result<Unit>
    suspend fun removePasskey(id: String): Nadi2Result<Unit>

    /** Null when no store subscription goes on billing. */
    suspend fun storeSubscription(): Nadi2Result<SubscriptionStore?>
    suspend fun sendDeletionCode(): Nadi2Result<Unit>
    suspend fun delete(proof: DeletionProof): Nadi2Result<Unit>
}

class AppApiAccountSettings(private val transport: AppApiTransport) : AccountSettingsApi {
    override suspend fun security() = transport.get("/account/security", emptyList(), AccountSecurity.serializer())

    override suspend fun rename(name: String) = done("/account/name", Name(name), Name.serializer())

    override suspend fun changePassword(current: String, new: String) =
        post("/account/password", PasswordChange(current, new), PasswordChange.serializer(), NewToken.serializer()).map { it.token }

    override suspend fun link(credential: SocialCredential) = when (credential) {
        is SocialCredential.Apple -> done("/account/apple", AppleLink(credential.identityToken, credential.nonce), AppleLink.serializer())
        is SocialCredential.Google -> done("/account/google", GoogleLink(credential.code, credential.codeVerifier, credential.redirectUri, credential.clientId), GoogleLink.serializer())
    }

    override suspend fun passkeyChallenge(): Nadi2Result<PasskeyChallenge<PasskeyCreation>> =
        when (val answer = post("/account/passkeys/options", JsonObject(emptyMap()), JsonObject.serializer(), ChallengeAnswer.serializer())) {
            is Nadi2Result.Failure -> answer
            is Nadi2Result.Success -> PasskeyCreation.of(answer.value.options)?.let { Nadi2Result.Success(PasskeyChallenge(answer.value.ceremony, it)) } ?: Nadi2Result.Failure(Nadi2Error.Unexpected(""))
        }

    override suspend fun addPasskey(ceremony: String, response: JsonObject) = post("/account/passkeys", NewPasskey(ceremony, response), NewPasskey.serializer(), Passkey.serializer())

    override suspend fun passkeys() = transport.get("/account/passkeys", emptyList(), ListSerializer(Passkey.serializer()))

    override suspend fun renamePasskey(id: String, name: String) = done("/account/passkeys/$id", Name(name), Name.serializer())

    override suspend fun removePasskey(id: String) = done("/account/passkeys/$id/remove", JsonObject(emptyMap()), JsonObject.serializer())

    override suspend fun storeSubscription() =
        transport.get("/billing/store-subscription", emptyList(), Store.serializer()).map { answer -> SubscriptionStore.entries.firstOrNull { it.wire == answer.store } }

    override suspend fun sendDeletionCode() = done("/account/delete/code", JsonObject(emptyMap()), JsonObject.serializer())

    override suspend fun delete(proof: DeletionProof) = done(
        "/account/delete",
        when (proof) {
            is DeletionProof.Password -> Deletion(password = proof.password)
            is DeletionProof.Code -> Deletion(code = proof.code)
            DeletionProof.SignedInAgain -> Deletion()
        },
        Deletion.serializer(),
    )

    private suspend fun <B> done(path: String, body: B, serializer: KSerializer<B>) = post(path, body, serializer, JsonObject.serializer()).map { }

    private suspend fun <B, T> post(path: String, body: B, serializer: KSerializer<B>, answer: DeserializationStrategy<T>) =
        transport.send("POST", path, emptyList(), body, serializer, answer)

    @Serializable
    private class Name(val name: String)

    @Serializable
    private class PasswordChange(val currentPassword: String, val newPassword: String)

    @Serializable
    private class NewToken(val token: String)

    @Serializable
    private class AppleLink(val identityToken: String, val nonce: String)

    @Serializable
    private class NewPasskey(val ceremony: String, val response: JsonObject)

    @Serializable
    private class GoogleLink(val code: String, val codeVerifier: String, val redirectUri: String, val clientId: String)

    @Serializable
    private class Store(val store: String? = null)

    @Serializable
    private class Deletion(val password: String? = null, val code: String? = null)
}
