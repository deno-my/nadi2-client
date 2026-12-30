package com.nadi2.client.data.calls

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.LiveSocket
import com.nadi2.client.api.SocketAnswer
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Lets one connection join one call, once and within a minute. Its [secret] is in no text and is never kept. */
class LineTicket internal constructor(internal val secret: String) {
    override fun toString() = "LineTicket"
}

@Serializable
private class TicketAnswer(val ticket: String)

/** The App API's calls. Everything of one call carries its id, which the app chooses with [newCallId]. */
class CallApi(private val transport: AppApiTransport) {
    /** Lets a connection join the call [callId] with [botId], whose space is [spaceId]. */
    suspend fun ticket(botId: String, spaceId: String, callId: String): Nadi2Result<LineTicket> {
        if (!isCallId(callId)) return Nadi2Result.Failure(Nadi2Error.Unexpected("This call has no valid id."))
        return transport.send("POST", "/calls/ticket", emptyList(), json("botId" to botId, "spaceId" to spaceId, "callId" to callId), JsonObject.serializer(), TicketAnswer.serializer())
            .map { LineTicket(it.ticket) }
    }

    /**
     * Opens the connections of the live call [callId], each with a ticket of its own. [language] is the one to
     * expect, such as `ms`, and [player] names a player that reports the gaps it leaves with [LiveLine.gap].
     */
    fun door(botId: String, spaceId: String, callId: String, language: String? = null, player: String? = null) = LineDoor { returning ->
        when (val ticket = ticket(botId, spaceId, callId)) {
            is Nadi2Result.Failure -> ticket
            is Nadi2Result.Success -> connect(
                ticket.value,
                listOf("botId" to botId, "spaceId" to spaceId, "callId" to callId, "resume" to if (returning) "return" else "offer", "language" to language, "player" to player),
            )
        }
    }

    private suspend fun connect(ticket: LineTicket, query: List<Pair<String, String?>>): Nadi2Result<LiveSocket> =
        when (val answer = transport.openSocket("/api/voice/live", query, ticket.secret)) {
            is SocketAnswer.Open -> Nadi2Result.Success(answer.socket)
            SocketAnswer.Refused -> Nadi2Result.Failure(Nadi2Error.Http(401, LiveLine.NOT_STARTED, LiveLine.TICKET_REFUSED))
            SocketAnswer.Unreached -> Nadi2Result.Failure(Nadi2Error.Network(LiveLine.NOT_STARTED))
        }

    private fun json(vararg fields: Pair<String, String>) = JsonObject(fields.associate { (name, value) -> name to JsonPrimitive(value) as JsonElement })

    companion object {
        private val CALL_ID = Regex("[A-Za-z0-9_-]{8,64}")

        /** An id for a new call. */
        @OptIn(ExperimentalUuidApi::class)
        fun newCallId(): String = Uuid.random().toString()

        /** Whether the server takes [id] as the id of a call. */
        fun isCallId(id: String): Boolean = CALL_ID.matches(id)
    }
}
