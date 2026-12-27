package com.nadi2.client.data.computers

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import com.nadi2.client.data.onboarding.ComputerPricing
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** How large a cloud computer is. */
enum class MachineSize(val wire: String, val cpus: Int, val memoryGb: Int) {
    S("s", 2, 4), M("m", 4, 8), L("l", 8, 16);

    companion object {
        /** Null for a size this app does not know. */
        fun of(wire: String?): MachineSize? = entries.firstOrNull { it.wire == wire }
    }
}

@Serializable
data class CloudBot(val id: String, val name: String = "")

/** A computer the server hosts for a Space: the one its bots share, or a bot's own. */
@Serializable
data class CloudComputer(
    /** Null until it was started once. */
    val computerId: String? = null,
    val scope: String = "",
    /** No bot uses it any more; its files are still kept. */
    val unused: Boolean = false,
    val name: String? = null,
    val state: String = "",
    @SerialName("configuredSize") private val configured: String? = null,
    @SerialName("startedSize") private val started: String? = null,
    val hasMachine: Boolean = false,
    val savedBytes: Long? = null,
    val bots: List<CloudBot> = emptyList(),
    val busyBotName: String? = null,
    val canManage: Boolean = false,
    @SerialName("enabledSizes") private val sizes: List<String> = emptyList(),
    val pricing: ComputerPricing? = null,
) {
    /** The size it is to have; null for one this app does not know. */
    val configuredSize: MachineSize? get() = MachineSize.of(configured)

    /** The size it runs with now, which a change does not touch until it starts again. */
    val startedSize: MachineSize? get() = MachineSize.of(started)

    /** What it has now, or gets when it starts. */
    val size: MachineSize? get() = if (started != null) startedSize else configuredSize

    val enabledSizes: List<MachineSize> get() = sizes.mapNotNull(MachineSize::of)

    val shared: Boolean get() = scope == "team"

    /** Tells it from the others in the list. */
    val key: String get() = computerId ?: if (shared) "team" else "bot-${bots.firstOrNull()?.id}"

    val canReset: Boolean get() = canManage && !unused && computerId != null && (hasMachine || state == "error")

    val canDelete: Boolean get() = canManage && computerId != null

    val canResize: Boolean get() = canManage && !unused && (shared || bots.isNotEmpty()) && enabledSizes.size > 1
}

/** The hosted computers of the Space [spaceId] on the App API. */
class CloudComputersApi(private val transport: AppApiTransport, private val spaceId: String) {
    suspend fun list(): Nadi2Result<List<CloudComputer>> = transport.get(path, emptyList(), ListSerializer(CloudComputer.serializer()))

    /** Gives [computer] another size: when it next starts, or [now], which saves its files and shuts it down. */
    suspend fun resize(computer: CloudComputer, size: MachineSize, now: Boolean): Nadi2Result<Unit> {
        val to = "size" to JsonPrimitive(size.wire)
        if (now && computer.computerId != null) return post("${one(computer.computerId)}/resize", to)
        return if (computer.shared) post("$path/size", to) else post("$path/size", to, "botId" to JsonPrimitive(computer.bots.first().id))
    }

    /** Removes the machine without saving. The saved files stay for its next start. */
    suspend fun reset(computerId: String): Nadi2Result<Unit> = post("${one(computerId)}/reset")

    /** Deletes the machine and all its files. */
    suspend fun deleteData(computerId: String): Nadi2Result<Unit> = post("${one(computerId)}/delete-data")

    private val path = "/spaces/${spaceId.encodeURLPathPart()}/computers"

    private fun one(computerId: String) = "$path/${computerId.encodeURLPathPart()}"

    private suspend fun post(path: String, vararg fields: Pair<String, JsonElement>): Nadi2Result<Unit> =
        transport.send("POST", path, emptyList(), JsonObject(fields.toMap()), JsonObject.serializer(), JsonElement.serializer()).map { }
}
