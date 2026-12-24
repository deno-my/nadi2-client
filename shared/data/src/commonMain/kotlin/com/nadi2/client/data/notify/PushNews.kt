package com.nadi2.client.data.notify

/** What a notification on the device is about: the [alert] and the message that brought it. */
data class PushNews(val alert: ChatAlert, val messageId: String? = null) {
    companion object {
        /**
         * Reads the data of a notification with the words [title] and [body]. One the server sent
         * holds it under `body`, one the app posted itself (see [fields]) holds it at the top. Null
         * when it names no chat.
         */
        fun of(info: Map<*, *>, title: String = "", body: String = ""): PushNews? {
            val data = info["body"] as? Map<*, *> ?: info
            fun field(name: String) = (data[name] as? String)?.trim()?.takeIf { it.isNotEmpty() }
            val groupId = field("groupId")
            val botId = field("botId") ?: if (groupId != null) "" else return null
            // A kind this app does not know still asks to be seen.
            val kind = field("kind")?.let(ChatAlert::kindOf) ?: ChatAlert.Kind.HELP
            return PushNews(ChatAlert(kind, title, body, botId, groupId, field("spaceId"), field("threadId")), field("messageId"))
        }

        /** What a notification the app posts for [alert] carries, for [of] to read when it is tapped. */
        fun fields(alert: ChatAlert): Map<String, String> = buildMap {
            put("kind", alert.kind.sent)
            put("botId", alert.botId)
            alert.groupId?.let { put("groupId", it) }
            alert.spaceId?.let { put("spaceId", it) }
            alert.threadId?.let { put("threadId", it) }
        }
    }
}
