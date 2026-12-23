package com.nadi2.client.desktop.fake

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import java.util.concurrent.CopyOnWriteArrayList

/** Made-up notes of the bots, as `GET /memory` lists them. */
class FakeMemory {
    data class Note(val id: String, val scope: String, val botId: String?, val path: String, val content: String, val revision: Long = 1) {
        fun json() = """{"id":"$id","scope":"$scope","botId":${botId?.let { "\"$it\"" }},"path":"$path","content":${JsonPrimitive(content)},"revision":$revision,"updatedAt":"2026-12-10T08:15:00Z"}"""
    }

    val notes = CopyOnWriteArrayList(
        listOf(
            Note("note-main", "bot", FakeBots.WRITER, "MEMORY.md", "# Writer\n\n- Signs emails with Aina.\n- Keeps the bakery's posts under 60 words.\n- Prefers British spelling.\n"),
            Note("note-tone", "bot", FakeBots.WRITER, "tone-of-voice.md", "# Tone of voice\n\nWarm, plain and never pushy.\n"),
            Note("note-archive", "bot", FakeBots.WRITER, "ARCHIVE.md", "- The Deepavali menu ended on 9 November.\n"),
            Note("note-own", "member", FakeBots.WRITER, "MEMORY.md", "Aina likes a draft before nine.\n"),
            Note("note-seed", "bot", FakeBots.TRAVEL, "MEMORY.md", "# Travel planner\n\n"),
            Note("note-space", "user", null, "MEMORY.md", "# Shared\n\nThe bakery opens at 8 every day but Monday.\n"),
        ),
    )

    /** The answer for [path] below `/memory`, or null when the note changed since it was read. */
    fun answer(path: String, scope: String?, botId: String?, body: String): String? {
        if (path.isEmpty()) return notes.filter { it.scope == scope && (scope == "user" || it.botId == botId) }.joinToString(",", "[", "]") { it.json() }
        val note = notes.firstOrNull { it.id == path.substringBefore('/') } ?: return null
        if (path.endsWith("/remove")) {
            notes.remove(note)
            return """{"ok":true}"""
        }
        val sent = Json.parseToJsonElement(body).jsonObject
        if (sent.getValue("expectedRevision").jsonPrimitive.long != note.revision) return null
        val saved = note.copy(content = sent.getValue("content").jsonPrimitive.content, revision = note.revision + 1)
        notes[notes.indexOf(note)] = saved
        return saved.json()
    }

    companion object {
        const val BUDGET = """{"limitBytes":32768,"usedBytes":4000,"documents":[{"scope":"bot","path":"MEMORY.md","revision":1,"totalBytes":4000,"includedBytes":4000,"truncated":false}],"omitted":[]}"""
    }
}
