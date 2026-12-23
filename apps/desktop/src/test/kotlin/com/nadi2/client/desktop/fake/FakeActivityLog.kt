package com.nadi2.client.desktop.fake

/** A made-up activity log, below `/audit-events`. */
object FakeActivityLog {
    private fun event(id: String, at: String, action: String, target: String? = null, actor: String = "Aina Rahman", type: String = "user", outcome: String = "success", space: String? = null, more: String = "") =
        """{"id":"$id","createdAt":"$at","organizationId":"o1","spaceId":${space?.let { "\"personal\"" }},"spaceName":${space?.let { "\"$it\"" }},"actorType":"$type","actorId":"$type-1","actorLabel":"$actor","actorName":${if (type == "user") "\"$actor\"" else "null"},"targetName":null,"action":"$action","targetType":${target?.let { "\"item\"" }},"targetId":null,"targetLabel":${target?.let { "\"$it\"" }},"outcome":"$outcome","runId":${if (type == "bot") "\"run-20\"" else "null"},"threadId":null,"ip":${if (type == "user") "\"203.0.113.24\"" else "null"},"userAgent":${if (type == "user") "\"Nadi Bot 2.0 (iPhone)\"" else "null"},"metadata":{$more}}"""

    private val EVENTS = listOf(
        event("a1", "2026-12-10T01:20:00Z", "tool.call", "Gmail", "Writer", "bot", space = "Personal", more = """"mode":"auto""""),
        event("a2", "2026-12-10T01:05:00Z", "credential.used", "Flour & Co", "Writer", "bot", space = "Personal"),
        event("a3", "2026-12-10T00:40:00Z", "auth.sign_in"),
        event("a4", "2026-12-09T09:12:00Z", "tool.call", "Purchase", "Travel planner", "bot", "denied", "Personal"),
        event("a5", "2026-12-09T08:00:00Z", "space.created", "Bakery", space = "Bakery"),
        event("a6", "2026-12-09T03:30:00Z", "connection.used", "Google Calendar", "Travel planner", "bot", "failure", "Personal"),
        event("a7", "2026-12-08T02:00:00Z", "approval.policy.changed"),
    )

    private const val CHOICES = """{"actors":[{"type":"user","id":"user-1","name":"Aina Rahman"},{"type":"bot","id":"bot-1","name":"Writer"}],"actions":["tool.call","credential.used","auth.sign_in","space.created","connection.used","approval.policy.changed","device.paired"]}"""

    fun page(action: String?, cursor: String?): String {
        val shown = EVENTS.filter { action == null || "\"action\":\"$action\"" in it }
        return if (cursor != null) """{"events":[],"nextCursor":null,"choices":null}"""
        else """{"events":[${shown.joinToString(",")}],"nextCursor":${if (action == null) "\"next\"" else "null"},"choices":$CHOICES}"""
    }
}
