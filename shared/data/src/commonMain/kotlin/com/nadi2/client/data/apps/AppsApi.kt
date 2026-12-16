package com.nadi2.client.data.apps

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/** A sign-in the server began for an app: the [url] to open, and the [sessionId] its answer must name. */
class AppSignIn(val sessionId: String, val url: String) {
    override fun toString(): String = "AppSignIn"
}

/** Connects the apps a bot suggests, such as Notion. */
interface AppsApi {
    /** The ids of the apps the bot can use now. */
    suspend fun connected(botId: String): Nadi2Result<Set<String>>

    /** Connects [appId] for the bot. Answers the sign-in to open, or null when the app needs none. */
    suspend fun connect(botId: String, appId: String): Nadi2Result<AppSignIn?>

    /** Finishes a sign-in with what its page came back with. A code works once. */
    suspend fun complete(sessionId: String, code: String): Nadi2Result<Unit>
}

/** [AppsApi] on the App API. A server older than these routes answers 404. */
class AppApiApps(private val transport: AppApiTransport) : AppsApi {
    override suspend fun connected(botId: String) =
        transport.get("/bots/$botId/apps", emptyList(), ConnectedAnswer.serializer()).map { it.connected.toSet() }

    override suspend fun connect(botId: String, appId: String) =
        transport.send("POST", "/apps/connect", emptyList(), ConnectBody(botId, appId), ConnectBody.serializer(), ConnectAnswer.serializer()).map { answer ->
            if (answer.sessionId != null && answer.authorizationUrl != null) AppSignIn(answer.sessionId, answer.authorizationUrl) else null
        }

    override suspend fun complete(sessionId: String, code: String) =
        transport.send("POST", "/apps/connect/complete", emptyList(), CompleteBody(sessionId, code, sessionId), CompleteBody.serializer(), JsonObject.serializer()).map { }

    @Serializable
    private class ConnectedAnswer(val connected: List<String>)

    @Serializable
    private class ConnectBody(val botId: String, val appId: String)

    @Serializable
    private class ConnectAnswer(val status: String, val sessionId: String? = null, val authorizationUrl: String? = null)

    @Serializable
    private class CompleteBody(val sessionId: String, val code: String, val state: String)
}
