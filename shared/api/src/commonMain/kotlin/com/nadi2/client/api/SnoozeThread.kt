package com.nadi2.client.api

import com.nadi2.client.api.app.ThreadsSnoozeResponse
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * `POST /thread/snooze`: puts a chat away until [until] (ISO 8601), or brings it back with null.
 * The body is built by hand because the server requires `until` even when it is `null`, which the
 * generated client leaves out.
 */
suspend fun AppApiTransport.snoozeThread(botId: String?, groupId: String?, until: String?): Nadi2Result<Unit> {
    val body = buildJsonObject {
        botId?.let { put("botId", it) }
        groupId?.let { put("groupId", it) }
        put("until", until)
    }
    return send("POST", "/thread/snooze", emptyList(), body, JsonObject.serializer(), ThreadsSnoozeResponse.serializer()).map { }
}
