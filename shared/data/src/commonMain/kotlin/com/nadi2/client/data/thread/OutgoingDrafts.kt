package com.nadi2.client.data.thread

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull

enum class DraftKind { EMAIL, MESSAGE, POST }

/** Who else a draft reaches, or the message it answers: shown, never edited. */
data class DraftField(val role: Role, val text: String) {
    enum class Role { TO, CC, BCC, ORIGINAL }
}

/** What the person can change of a draft before it goes. */
data class DraftEdit(val to: String, val subject: String, val body: String)

/** An email, message or public post a bot wants to send. The person can change it, and what they saw goes back as the approval. */
data class OutgoingDraft(
    /** The app it goes out with, such as Gmail. */
    val source: String,
    val kind: DraftKind,
    val written: DraftEdit,
    /** The post it answers, as the app names it. */
    val replyTo: String? = null,
    /** Where that post can be read. */
    val replyLink: String? = null,
    /** Set where the recipients cannot be changed: what to show in their place. */
    val fixed: List<DraftField>? = null,
    /** The addresses, or the one chat or channel, that "Always allow" can be given for. */
    val allowChoices: List<String> = emptyList(),
    /** [allowChoices] is a chat or channel and not addresses. */
    val allowsDestination: Boolean = false,
    /** "Always allow" covers all posts in the channel. */
    val wholeChannel: Boolean = false,
    /** The fixed fields as the server sent them. It takes the answer only with these repeated. */
    internal val fixedAsSent: JsonArray? = null,
) {
    /** Whether the server would take [edit], by its own rules. */
    fun takes(edit: DraftEdit): Boolean = edit.body.length <= BODY_MAX && when (kind) {
        DraftKind.EMAIL -> edit.to.length <= ADDRESS_MAX && EMAIL.matches(edit.to) && edit.subject.length <= SUBJECT_MAX &&
            edit.subject.none { it == '\n' || it == '\r' } && (edit.subject.isNotBlank() || edit.body.isNotBlank())
        DraftKind.MESSAGE -> edit.to.length in 1..ADDRESS_MAX && edit.to.none { it.isWhitespace() } && edit.body.isNotBlank()
        DraftKind.POST -> edit.body.isNotBlank()
    }

    /** The answer that sends [edit], and always allows those [ticked] of [allowChoices]. */
    fun answer(edit: DraftEdit, ticked: Collection<String> = emptyList()): String = buildJsonObject {
        put("outgoingDraft", buildJsonObject {
            put("kind", JsonPrimitive(kind.name.lowercase()))
            if (kind == DraftKind.POST) replyTo?.let { put("replyTo", JsonPrimitive(it)) } else put("to", JsonPrimitive(edit.to))
            if (kind == DraftKind.EMAIL) put("subject", JsonPrimitive(edit.subject))
            put("body", JsonPrimitive(edit.body))
        })
        fixedAsSent?.let { put("fixed", it) }
        val chosen = allowChoices.filter { it in ticked }
        if (chosen.isNotEmpty()) {
            if (allowsDestination) put("alwaysAllowDestination", JsonPrimitive(true)) else put("alwaysAllow", JsonArray(chosen.map(::JsonPrimitive)))
        }
    }.toString()

    private companion object {
        const val BODY_MAX = 16_000
        const val ADDRESS_MAX = 254
        const val SUBJECT_MAX = 998
        val EMAIL = Regex("""(?!\.)(?!.*\.\.)[A-Za-z0-9_'+\-.]*[A-Za-z0-9_+\-]@(?:[A-Za-z0-9][A-Za-z0-9\-]*\.)+[A-Za-z]{2,}""")
    }
}

/** The draft of an approval, or null for a kind this app does not know. */
internal fun draftOf(o: JsonObject): OutgoingDraft? {
    val values = o["values"] as? JsonObject ?: return null
    val kind = when (values.str("kind")) {
        "email" -> DraftKind.EMAIL
        "message" -> DraftKind.MESSAGE
        "post" -> DraftKind.POST
        else -> return null
    }
    val fixed = o["fixed"] as? JsonArray
    val destination = o["allowDestination"] as? JsonObject
    return OutgoingDraft(
        source = o.str("source").orEmpty(),
        kind = kind,
        written = DraftEdit(values.str("to").orEmpty(), values.str("subject").orEmpty(), values.str("body").orEmpty()),
        replyTo = values.str("replyTo"),
        replyLink = o.str("replyLink")?.takeIf { it.startsWith("https://") },
        fixed = fixed?.mapNotNull { (it as? JsonObject)?.let(::fieldOf) },
        allowChoices = destination?.str("label")?.let(::listOf) ?: o.strings("allowable"),
        allowsDestination = destination != null,
        wholeChannel = destination?.bool("wholeChannel") == true,
        fixedAsSent = fixed,
    )
}

private fun fieldOf(o: JsonObject): DraftField? {
    val shown = o.str("shown")
    val role = when (o.str("role")) {
        "to" -> DraftField.Role.TO
        "cc" -> DraftField.Role.CC
        "bcc" -> DraftField.Role.BCC
        // An original nobody could read has only its id, which says nothing to a person.
        "original" -> if (shown == null) return null else DraftField.Role.ORIGINAL
        else -> return null
    }
    return DraftField(role, shown ?: o.strings("values").joinToString(", "))
}

private fun JsonObject.strings(key: String): List<String> = (this[key] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
