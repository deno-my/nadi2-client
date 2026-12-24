package com.nadi2.client.data.apps

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/** Where a skill came from, to open. */
@Serializable
data class SkillSource(val label: String, val url: String)

/** One of the person's skills. [description] says when bots use it. */
@Serializable
data class LibrarySkill(
    val id: String,
    val name: String,
    val description: String = "",
    /** [READY_MADE], [YOURS], [IMPORTED] or [BUILT_IN]. */
    val kind: String = IMPORTED,
    val editable: Boolean = false,
    val organization: Boolean = false,
    /** Of a ready-made one: its letters, category and one line about it. */
    val mark: String? = null,
    val category: String? = null,
    val line: String? = null,
    val source: SkillSource? = null,
    val botIds: List<String> = emptyList(),
    val removable: Boolean = false,
    /** The other skills that came with it and go with it. */
    val removesAlso: List<String> = emptyList(),
    /** Removing it takes it out of the person's other spaces too. */
    val everySpace: Boolean = false,
) {
    companion object {
        const val READY_MADE = "curated"
        const val YOURS = "yours"
        const val IMPORTED = "imported"
        const val BUILT_IN = "builtin"
    }
}

/** A ready-made skill. [skillId] is the one of the person's it was added as. */
@Serializable
data class ReadySkill(val name: String, val mark: String = "", val category: String = "", val line: String = "", val source: SkillSource? = null, val skillId: String? = null)

/** A skill the person taught a bot by showing it. */
@Serializable
data class TaughtSkillRow(val id: String, val name: String, val botId: String, val botName: String)

@Serializable
data class SkillLibrary(
    val skills: List<LibrarySkill> = emptyList(),
    val ready: List<ReadySkill> = emptyList(),
    val taught: List<TaughtSkillRow> = emptyList(),
    /** A skill written or imported here can be the whole organization's. */
    val canShare: Boolean = false,
)

/** A skill's SKILL.md: [content] as it is kept, and [body] to read. */
@Serializable
data class SkillDocument(val content: String, val body: String)

@Serializable
data class ImportedSkill(val name: String, val description: String = "", val files: Int = 0)

/** What a GitHub repo or folder would add. [source] with [digest] names exactly this. */
@Serializable
data class SkillImport(
    val name: String,
    val description: String = "",
    val source: String,
    val digest: String,
    val link: SkillSource? = null,
    val skills: List<ImportedSkill> = emptyList(),
    val notAdded: List<String> = emptyList(),
    val added: Boolean = false,
)

@Serializable
private data class WriteBody(val content: String, val organization: Boolean? = null)

@Serializable
private data class SkillBotsBody(val botIds: List<String>)

@Serializable
private data class SkillBots(val botIds: List<String> = emptyList())

@Serializable
private data class PreviewBody(val source: String)

@Serializable
private data class ImportBody(val source: String, val digest: String, val organization: Boolean? = null)

@Serializable
private data class SkillId(val id: String)

/** The skills page of the App API, on a server that also takes custom servers ([AppAccounts.redirectUri]). */
class SkillsApi(private val transport: AppApiTransport) {
    suspend fun library(): Nadi2Result<SkillLibrary> = transport.get("/skills/library", emptyList(), SkillLibrary.serializer())

    suspend fun document(skillId: String): Nadi2Result<SkillDocument> = transport.get("${path(skillId)}/document", emptyList(), SkillDocument.serializer())

    /** The text of a ready-made skill that is not added yet. */
    suspend fun readyDocument(name: String): Nadi2Result<SkillDocument> = transport.get("${ready(name)}/document", emptyList(), SkillDocument.serializer())

    suspend fun addReady(name: String): Nadi2Result<Unit> = done("${ready(name)}/add", JsonObject(emptyMap()), JsonObject.serializer())

    /** Answers the new skill's id. */
    suspend fun write(content: String, organization: Boolean): Nadi2Result<String> =
        transport.send("POST", "/skills", emptyList(), WriteBody(content, true.takeIf { organization }), WriteBody.serializer(), SkillId.serializer()).map { it.id }

    suspend fun rewrite(skillId: String, content: String): Nadi2Result<String> =
        transport.send("POST", path(skillId), emptyList(), WriteBody(content), WriteBody.serializer(), SkillId.serializer()).map { it.id }

    /** Answers the bots that use it now. */
    suspend fun setBots(skillId: String, botIds: List<String>): Nadi2Result<List<String>> =
        transport.send("POST", "${path(skillId)}/bots", emptyList(), SkillBotsBody(botIds), SkillBotsBody.serializer(), SkillBots.serializer()).map { it.botIds }

    suspend fun remove(skillId: String): Nadi2Result<Unit> = done("${path(skillId)}/remove", JsonObject(emptyMap()), JsonObject.serializer())

    suspend fun preview(source: String): Nadi2Result<SkillImport> =
        transport.send("POST", "/skills/import/preview", emptyList(), PreviewBody(source), PreviewBody.serializer(), SkillImport.serializer())

    suspend fun import(found: SkillImport, organization: Boolean): Nadi2Result<Unit> = done("/skills/import", ImportBody(found.source, found.digest, true.takeIf { organization }), ImportBody.serializer())

    private suspend fun <B> done(path: String, body: B, serializer: KSerializer<B>): Nadi2Result<Unit> =
        transport.send("POST", path, emptyList(), body, serializer, JsonObject.serializer()).map { }

    private fun path(id: String) = "/skills/${id.encodeURLPathPart()}"

    private fun ready(name: String) = "/skills/curated/${name.encodeURLPathPart()}"

    companion object {
        /** The most a SKILL.md holds, and the longest address of a repo. */
        const val MAX_CONTENT = 100_000
        const val MAX_SOURCE = 2048

        private val GITHUB = Regex("""^(https://)?github\.com/[^/\s]+/[^/\s]+""", RegexOption.IGNORE_CASE)

        /** Whether [source] names a GitHub repo or a folder in one. */
        fun isRepo(source: String): Boolean = GITHUB.containsMatchIn(source.trim())
    }
}
