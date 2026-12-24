package com.nadi2.client.data.apps

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Result
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** How a custom server is spoken to. */
@Serializable
enum class ServerTransport {
    @SerialName("streamable_http") STREAMABLE_HTTP,

    @SerialName("sse") SSE,
}

/** Where a custom server is and what it is sent. [secret] is a bearer token. */
@Serializable
data class ServerAccess(val transport: ServerTransport, val endpoint: String, val headers: Map<String, String> = emptyMap(), val secret: String? = null)

/** What trying a server found. */
@Serializable
data class ServerTest(val status: String, val tools: List<String> = emptyList(), val message: String? = null) {
    val works: Boolean get() = status == "ok"

    /** It answers, and asks the person to sign in, which needs it saved first. */
    val needsSignIn: Boolean get() = status == "needs_sign_in"
}

/** A client the person registered with a service, for a server that signs people in. */
@Serializable
data class ServerClient(val clientId: String, val clientSecret: String? = null, val scope: String? = null)

@Serializable
private data class NewServer(
    val name: String,
    val transport: ServerTransport,
    val endpoint: String,
    val headers: Map<String, String> = emptyMap(),
    val secret: String? = null,
    val oauthClient: ServerClient? = null,
)

/** A custom server's settings, for its form. What is protected stays on the server. */
@Serializable
data class ServerSettings(
    val id: String,
    val name: String,
    val transport: ServerTransport = ServerTransport.STREAMABLE_HTTP,
    val endpoint: String,
    /** The server whose address this one follows, when it is another account of it. */
    val addressFrom: String? = null,
    val headerKeys: List<String> = emptyList(),
    val hasSecret: Boolean = false,
    val verbatimResults: Boolean = false,
    val client: ClientSetup = ClientSetup(),
    val revision: Int = 1,
)

/** A change to a custom server. A blank token, header value or client secret keeps the saved one; a blank client id removes the client. */
@Serializable
data class ServerEdit(
    val expectedRevision: Int,
    val name: String,
    val transport: ServerTransport,
    val endpoint: String,
    val token: String,
    val headerName: String,
    val headerValue: String,
    val oauthClientId: String,
    val oauthClientSecret: String,
    val oauthScope: String,
    val oauthParams: String,
    val verbatimResults: Boolean,
)

/** Custom servers of the App API, on a server whose accounts list has a redirect address ([AppAccounts.redirectUri]). */
class CustomServers(private val transport: AppApiTransport) {
    /** Connects once and saves nothing. */
    suspend fun test(access: ServerAccess): Nadi2Result<ServerTest> =
        transport.send("POST", "/apps/servers/test", emptyList(), access, ServerAccess.serializer(), ServerTest.serializer())

    /** Adds a server for every bot. One that signs people in is signed in to after it. */
    suspend fun add(name: String, access: ServerAccess, client: ServerClient?): Nadi2Result<AppAccount> = transport.send(
        "POST", "/apps/servers", emptyList(), NewServer(name, access.transport, access.endpoint, access.headers, access.secret, client), NewServer.serializer(), AppAccount.serializer(),
    )

    suspend fun settings(id: String): Nadi2Result<ServerSettings> = transport.get(path(id), emptyList(), ServerSettings.serializer())

    /** Answers 409 when the settings were changed elsewhere since they were read. */
    suspend fun save(id: String, edit: ServerEdit): Nadi2Result<AppAccount> = transport.send("POST", path(id), emptyList(), edit, ServerEdit.serializer(), AppAccount.serializer())

    private fun path(id: String) = "/apps/servers/${id.encodeURLPathPart()}"
}
