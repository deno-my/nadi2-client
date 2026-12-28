package com.nadi2.client.computer.apps

import com.nadi2.client.data.computer.AccountPlace
import com.nadi2.client.data.computer.AppQuestion
import com.nadi2.client.data.computer.MessagesChat
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Clock
import java.time.Duration
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

private const val MOST_QUERY = 200
private const val MOST_SUBJECT = 300
private const val MOST_TEXT = 20_000

private val NOTE = arrayOf("id", "title", "folder", "modifiedAt")

internal val NOTES_ACTIONS = mapOf(
    "search_notes" to AppAction("notes") {
        input.only("query", "limit")
        val query = input.words("query", MOST_QUERY)
        val limit = input.number("limit", most = 50, otherwise = 20)
        access()
        ask(AppQuestion.SearchNotes(query))
        ({ found(tell("search", fields("query" to query, "limit" to limit)), "notes", limit, NOTE) })
    },
    "read_note" to AppAction("notes") {
        input.only("noteId")
        val id = input.key("noteId")
        // macOS asks for its permission here the first time. A locked note is refused.
        val note = tell("summary", fields("noteId" to id)).fields() ?: refuse()
        fun name(key: String) = note.said(key).orEmpty().oneLine().ifEmpty { refuse() }
        if (note.said("id") != id || note.said("accountId").isNullOrEmpty()) refuse()
        ask(AppQuestion.ReadNote(AccountPlace(name("folder"), name("accountName")), name("title")))
        ({
            val read = tell("read", fields("approved" to note, "most" to MOST_TEXT)).fields() ?: refuse()
            JsonObject(note.kept(*NOTE) + read.text())
        })
    },
    "create_note" to AppAction("notes", writes = true) {
        input.only("title", "text")
        val title = input.words("title", MOST_SUBJECT)
        val text = input.optional("text", MOST_TEXT) ?: refuse()
        val place = tell("destination").fields() ?: refuse()
        fun name(key: String) = place.said(key).orEmpty().oneLine().ifEmpty { refuse() }
        if (place.said("accountId").isNullOrEmpty() || place.said("folderId").isNullOrEmpty()) refuse()
        ask(AppQuestion.AddNote(AccountPlace(name("name"), name("accountName")), title, text))
        ({ JsonObject(change("create", fields("place" to place, "title" to title, "text" to text)).fields()?.kept(*NOTE)?.takeIf { it.size == NOTE.size } ?: refuse(UNCERTAIN)) })
    },
)

private const val MOST_CONTACTS = 25

internal val CONTACTS_ACTIONS = mapOf(
    "search_contacts" to AppAction("contacts") {
        input.only("query")
        val query = input.words("query", MOST_QUERY)
        access()
        ask(AppQuestion.SearchContacts(query))
        ({ page("contacts", tell("search", fields("query" to query, "limit" to MOST_CONTACTS + 1)).entries().mapNotNull { it.fields()?.kept("name", "organization", "emails", "phones")?.let(::JsonObject) }, MOST_CONTACTS) })
    },
)

private const val MOST_ID = 998
private const val MOST_ADDRESSES = 20
private const val MOST_ADDRESS = 320
private val ADDRESS = Regex("[^\\s@,;:<>()\"\\p{Cc}\\p{Cf}]+@[^\\s@,;:<>()\"\\p{Cc}\\p{Cf}]+\\.[^\\s@,;:<>()\"\\p{Cc}\\p{Cf}]+")
private val MAIL = arrayOf("messageId", "copyId", "mailbox", "account", "from", "subject", "receivedAt")

/** Nothing here sends mail: a draft opens in Mail, and the person sends it there. */
internal val MAIL_ACTIONS = mapOf(
    "search_mac_mail" to AppAction("mail") {
        input.only("query", "mailbox", "limit")
        val query = input.words("query", MOST_QUERY)
        val limit = input.number("limit", most = 25, otherwise = 10)
        val sent = sent()
        access()
        ask(AppQuestion.SearchMail(sent, query))
        ({ found(tell("search", fields("query" to query, "sent" to sent, "limit" to limit)), "messages", limit, MAIL) })
    },
    "read_mac_mail" to AppAction("mail") {
        input.only("messageId", "copyId", "mailbox", "account")
        val id = input.key("messageId", MOST_ID)
        val sent = sent()
        val copy = if ("copyId" in input) input.key("copyId", MOST_ID) else null
        // macOS asks for its permission here the first time.
        val mail = tell("summary", fields("messageId" to id, "sent" to sent, "copy" to copy, "account" to input.optional("account"))).fields() ?: refuse()
        val account = mail.said("account").orEmpty().oneLine().ifEmpty { refuse() }
        val found = mail.said("copyId").orEmpty().ifEmpty { refuse() }
        if (mail.said("messageId") != id) refuse()
        ask(AppQuestion.ReadMail(account, sent, mail.said("subject").orEmpty().oneLine(), mail.said("from").orEmpty().oneLine()))
        ({
            val read = tell("read", fields("messageId" to id, "copy" to found, "sent" to sent, "most" to MOST_TEXT)).fields() ?: refuse()
            JsonObject(read.mail() + read.filterKeys { it == "to" || it == "cc" } + read.text())
        })
    },
    "draft_mac_mail" to AppAction("mail", writes = true) {
        input.only("to", "cc", "subject", "text")
        val to = addresses("to").ifEmpty { refuse() }
        val cc = addresses("cc")
        val subject = input.words("subject", MOST_SUBJECT)
        val text = input.optional("text", MOST_TEXT) ?: refuse()
        access()
        ask(AppQuestion.DraftMail(to, cc, subject, text))
        ({ JsonObject(change("draft", fields("to" to to, "cc" to cc, "subject" to subject, "text" to text)).fields()?.kept("subject")?.takeIf { it.isNotEmpty() } ?: refuse(UNCERTAIN)) })
    },
)

private fun AppWork.sent(): Boolean = when (input.optional("mailbox")) {
    null, "inbox" -> false
    "sent" -> true
    else -> refuse()
}

private fun AppWork.addresses(name: String): List<String> {
    val all = input[name] ?: return emptyList()
    val found = (all as? JsonArray ?: refuse()).map { (it as? JsonPrimitive)?.takeIf { one -> one.isString }?.content?.takeIf { one -> one.length <= MOST_ADDRESS && ADDRESS.matches(one) } ?: refuse() }
    return found.takeIf { it.size <= MOST_ADDRESSES } ?: refuse()
}

/** What a mail's ids are is longer than a title, and one that is cut names nothing. */
private fun JsonObject.mail(): Map<String, JsonElement> = kept(*MAIL) + filterKeys { it == "messageId" || it == "copyId" }

private fun JsonObject.text() = fields("text" to said("text").orEmpty().shortened(MOST_TEXT), "truncated" to ((this["truncated"] as? JsonPrimitive)?.booleanOrNull == true))

private fun found(answer: JsonElement, name: String, most: Int, names: Array<String>): JsonObject {
    val all = answer.fields() ?: refuse()
    val items = all[name].entries().mapNotNull { it.fields() }.map { JsonObject(if (names === MAIL) it.mail() else it.kept(*names)) }
    return JsonObject(page(name, items, most) + ("truncated" to JsonPrimitive(items.size > most || (all["truncated"] as? JsonPrimitive)?.booleanOrNull == true)))
}

private val OLDEST_FIX: Duration = Duration.ofSeconds(30)
private val AHEAD: Duration = Duration.ofSeconds(1)

/** Where the Mac is, to about a hundred metres, and only from now: an older place may be one the person has left. */
internal fun locationActions(clock: Clock) = mapOf(
    "get_current_location" to AppAction("location") {
        input.only()
        access()
        ask(AppQuestion.ShareLocation)
        ({
            val fix = tell("current").fields() ?: refuse()
            fun number(name: String) = (fix[name] as? JsonPrimitive)?.doubleOrNull
            fun rounded(name: String, most: Int) = number(name)?.takeIf { it in -most.toDouble()..most.toDouble() }?.let { BigDecimal(it).setScale(3, RoundingMode.HALF_UP).toDouble() } ?: refuse()
            val at = fix.said("capturedAt").orEmpty()
            val age = Duration.between(instant(at), clock.instant())
            if (age > OLDEST_FIX || age < AHEAD.negated()) refuse()
            fields("latitude" to rounded("latitude", 90), "longitude" to rounded("longitude", 180), "accuracyMeters" to number("accuracyMeters")?.takeIf { it > 0 }, "capturedAt" to at)
        })
    },
)

private const val MOST_MESSAGE = 4_000
private const val MOST_PEOPLE = 100

/** Line ends, tabs, and what joins the parts of an emoji or of a letter. */
private val ORDINARY = Regex("[\\n\\r\\t\\u200c\\u200d]")
private val HIDDEN = Regex("[\\p{Cc}\\p{Cf}]")

internal val MESSAGES_ACTIONS = mapOf(
    "read_mac_messages" to AppAction("messages") {
        input.only("chat", "limit")
        val id = if ("chat" in input) input.key("chat") else null
        val limit = input.number("limit", most = 50, otherwise = 20)
        access()
        val chat = id?.let { chat(it) }
        ask(AppQuestion.ReadMessages(chat, limit))
        ({
            // The people are those the person saw; someone who joined since makes it another chat.
            val found = tell("recent", fields("chat" to id, "people" to chat?.people, "limit" to limit)).entries().take(limit).mapNotNull { entry ->
                val message = entry.fields() ?: return@mapNotNull null
                val room = message["chat"].fields()?.kept("id", "name") ?: return@mapNotNull null
                JsonObject(message.kept("id", "from", "service", "sentAt") + message.message() + ("chat" to JsonObject(room)))
            }
            JsonObject(mapOf("messages" to JsonArray(found)))
        })
    },
    "send_mac_message" to AppAction("messages", writes = true) {
        input.only("chat", "text")
        val id = input.key("chat")
        val text = input.optional("text", MOST_MESSAGE)?.takeIf { it.isNotBlank() } ?: refuse()
        // The question shows it as it is sent, so nothing in it may be unseen.
        if (HIDDEN.containsMatchIn(text.replace(ORDINARY, ""))) refuse()
        access()
        val chat = chat(id)
        // Who is in a group can change after the person allowed it, so only one person can be written to.
        val person = chat.people.singleOrNull()?.takeIf { it.isNotEmpty() && it.oneLine() == it } ?: refuse()
        ask(AppQuestion.SendMessage(chat, text))
        ({
            change("send", fields("chat" to id, "text" to text, "recipient" to person))
            fields("chat" to id)
        })
    },
)

private suspend fun AppWork.chat(id: String): MessagesChat {
    val found = tell("chat", fields("chat" to id)).fields() ?: refuse()
    val people = found["people"].entries().map { (it as? JsonPrimitive)?.content ?: refuse() }
    if (found.said("id") != id || people.size > MOST_PEOPLE || people.any { it.length > MOST_LABEL }) refuse()
    return MessagesChat(found.said("name").orEmpty().shortened(MOST_LABEL).oneLine(), people)
}

private fun JsonObject.message() = fields("text" to said("text").orEmpty().shortened(MOST_MESSAGE), "truncated" to ((this["truncated"] as? JsonPrimitive)?.booleanOrNull == true))
