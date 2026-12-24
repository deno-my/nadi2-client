package com.nadi2.client.data.bots

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.map
import kotlinx.serialization.Serializable

/** The bot that draws matching pictures for the others. */
class AvatarDesigner(private val transport: AppApiTransport) {
    /** Whether the person can have one: a model makes images here, and they may add a bot. */
    suspend fun available() = transport.get("/bots/avatar-designer", emptyList(), Offer.serializer()).map { it.available && it.canCreateDesigner }

    /** Makes the bot and answers its id. The same [requestId] answers the same bot. */
    suspend fun create(requestId: String) =
        transport.send("POST", "/bots/avatar-designer", emptyList(), Request(requestId), Request.serializer(), Made.serializer()).map { it.id }

    @Serializable
    private class Offer(val available: Boolean, val canCreateDesigner: Boolean = true)

    @Serializable
    private class Request(val requestId: String)

    @Serializable
    private class Made(val id: String)
}
