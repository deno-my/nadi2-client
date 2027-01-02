package com.nadi2.client.data.organizations

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.putJsonArray

/** The longest name an organization can have. */
const val MAX_ORGANIZATION_NAME: Int = 60

/**
 * The person's organizations on the App API, under `/organizations`. Each part has a
 * [com.nadi2.client.data.ServerRoute] of its own; the server decides what the person may do.
 */
class OrganizationsApi(private val transport: AppApiTransport) {
    /** Makes an organization with a space of its own, and answers that space. */
    suspend fun create(name: String): Nadi2Result<String> = send("", Made.serializer(), "name" to JsonPrimitive(name.trim())).map { it.defaultSpaceId }

    suspend fun rename(id: String, name: String): Nadi2Result<Unit> = tell(path(id), "name" to JsonPrimitive(name.trim()))

    /** Deletes it with everything in it, and answers the space to open next. */
    suspend fun remove(id: String): Nadi2Result<String> = send(path(id, "remove"), Removed.serializer()).map { it.activeSpaceId }

    /** With [accepting], what the extra members cost is also said for when that many more have joined. */
    suspend fun people(id: String, accepting: Int? = null): Nadi2Result<OrganizationPeople> =
        read(path(id, "members"), OrganizationPeople.serializer(), listOfNotNull(accepting?.let { "accepting" to it.toString() }))

    suspend fun setAdmin(id: String, userId: String, admin: Boolean): Nadi2Result<Unit> =
        tell(path(id, "members", userId, "role"), "role" to JsonPrimitive(if (admin) "admin" else "member"))

    suspend fun removeMember(id: String, userId: String): Nadi2Result<Unit> = tell(path(id, "members", userId, "remove"))

    /** [cents] a month, or no limit with null. */
    suspend fun setBudget(id: String, userId: String, cents: Long?): Nadi2Result<Unit> =
        tell(path(id, "members", userId, "budget"), "budgetCents" to (cents?.let { JsonPrimitive(it) } ?: JsonNull))

    suspend fun invite(id: String, emails: List<String>): Nadi2Result<InvitationsSent> =
        send(path(id, "invitations"), InvitationsSent.serializer(), "emails" to strings(emails))

    suspend fun cancelInvitation(id: String, invitationId: String): Nadi2Result<Unit> = tell(path(id, "invitations", invitationId, "cancel"))

    /** Lets addresses on [domain] join, or no longer. Answers the domains that can. */
    suspend fun setDomain(id: String, domain: String, allowed: Boolean): Nadi2Result<List<String>> =
        send(path(id, "domains"), Domains.serializer(), "domain" to JsonPrimitive(domain.trim().lowercase()), "allowed" to JsonPrimitive(allowed)).map { it.allowedDomains }

    /** Null where the server has no models of an organization for an app. */
    suspend fun models(id: String): Nadi2Result<OrganizationModels?> {
        val answer = read(path(id, "models"), OrganizationModels.serializer())
        return if ((answer as? Nadi2Result.Failure)?.error.let { it is Nadi2Error.Http && it.status == 404 }) Nadi2Result.Success(null) else answer
    }

    suspend fun addModel(id: String, model: NewOrganizationModel): Nadi2Result<Unit> = tell(
        path(id, "models"),
        *listOfNotNull(
            "provider" to JsonPrimitive(model.provider), "modelId" to JsonPrimitive(model.modelId), "label" to JsonPrimitive(model.label), "apiKey" to JsonPrimitive(model.apiKey),
            model.baseUrl?.let { "baseUrl" to JsonPrimitive(it) },
        ).toTypedArray(),
    ).hiding(model.apiKey)

    suspend fun removeModel(id: String, connectionId: String): Nadi2Result<Unit> = tell(path(id, "models", connectionId, "remove"))

    suspend fun vault(id: String): Nadi2Result<OrganizationVault> = read(path(id, "vault"), OrganizationVault.serializer())

    /** Adds a login that nobody has signed in with yet. */
    suspend fun addLogin(id: String, origin: String, name: String, botIds: List<String>): Nadi2Result<OrganizationLogin> =
        send(path(id, "vault"), OrganizationLogin.serializer(), "origin" to JsonPrimitive(origin), "name" to JsonPrimitive(name.trim()), "botIds" to strings(botIds))

    /** Signs in to the login's website. What was typed is sent, and stays nowhere in the app. */
    suspend fun signIn(id: String, loginId: String, form: WebsiteSignIn): Nadi2Result<OrganizationLogin> = send(
        path(id, "vault", loginId, "sign-in"), OrganizationLogin.serializer(),
        "url" to JsonPrimitive(form.url), "usernameLabel" to JsonPrimitive(form.usernameLabel), "username" to JsonPrimitive(form.username),
        "passwordLabel" to JsonPrimitive(form.passwordLabel), "password" to JsonPrimitive(form.password),
        "submitLabel" to JsonPrimitive(form.submitLabel), "successHeading" to JsonPrimitive(form.successHeading),
    ).hiding(form.username, form.password)

    /** Signs out of the website and keeps the login. */
    suspend fun signOut(id: String, loginId: String): Nadi2Result<Unit> = tell(path(id, "vault", loginId, "sign-out"))

    /** Lets exactly [botIds] use the login. Fails with status 409 when they are no longer [expected]. */
    suspend fun setBots(id: String, loginId: String, botIds: List<String>, expected: List<String>): Nadi2Result<Unit> =
        tell(path(id, "vault", loginId, "bots"), "botIds" to strings(botIds), "expectedBotIds" to strings(expected))

    suspend fun removeLogin(id: String, loginId: String): Nadi2Result<Unit> = tell(path(id, "vault", loginId, "remove"))

    suspend fun apps(id: String): Nadi2Result<List<OrganizationApp>> = read(path(id, "apps"), ListSerializer(OrganizationApp.serializer()))

    private fun strings(all: List<String>): JsonElement = buildJsonObject { putJsonArray("all") { for (one in all) add(one) } }.getValue("all")

    private fun path(vararg parts: String) = parts.joinToString("") { "/" + it.encodeURLPathPart() }

    private suspend fun <T> read(path: String, answer: KSerializer<T>, query: List<Pair<String, String>> = emptyList()): Nadi2Result<T> =
        transport.get("/organizations$path", query, answer)

    private suspend fun <T> send(path: String, answer: KSerializer<T>, vararg fields: Pair<String, JsonElement>): Nadi2Result<T> =
        transport.send("POST", "/organizations$path", emptyList(), JsonObject(fields.toMap()), JsonObject.serializer(), answer)

    private suspend fun tell(path: String, vararg fields: Pair<String, JsonElement>): Nadi2Result<Unit> = send(path, JsonElement.serializer(), *fields).map { }

    @Serializable
    private class Made(val defaultSpaceId: String)

    @Serializable
    private class Removed(val activeSpaceId: String)

    @Serializable
    private class Domains(val allowedDomains: List<String> = emptyList())
}

/** A refusal in which none of [values] can be read, whatever the server repeats of a request. */
private fun <T> Nadi2Result<T>.hiding(vararg values: String): Nadi2Result<T> {
    val error = (this as? Nadi2Result.Failure)?.error ?: return this
    if (values.none { it.isNotEmpty() && it in error.message }) return this
    return Nadi2Result.Failure(if (error is Nadi2Error.Http) error.copy(message = HIDDEN, reason = null) else Nadi2Error.Unexpected(HIDDEN))
}

private const val HIDDEN = "The server did not accept this."
