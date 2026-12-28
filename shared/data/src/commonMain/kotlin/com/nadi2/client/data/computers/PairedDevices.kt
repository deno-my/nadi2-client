package com.nadi2.client.data.computers

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

enum class DeviceKind { COMPUTER, BROWSER, PHONE }

/** A device of the person's own that bots can use. */
data class PairedDevice(
    val id: String,
    val name: String,
    val kind: DeviceKind = DeviceKind.COMPUTER,
    /** `macos`, `windows` or `linux`; null when the server does not say. */
    val platform: String? = null,
    /** Null for a phone or a browser, of which the server does not say it. */
    val connected: Boolean? = null,
    /** The one bots use when the person names none. */
    val isDefault: Boolean = false,
    val needsUpdate: Boolean = false,
)

/** Whether a bot may use one of the person's computers. */
@Serializable
enum class BotAccessMode(val wire: String) {
    @SerialName("allow") ALLOW("allow"),

    @SerialName("ask") ASK("ask"),

    @SerialName("never") NEVER("never"),
}

@Serializable
data class DeviceBot(
    val botId: String,
    val name: String = "",
    val color: String? = null,
    val spaceId: String = "",
    val spaceName: String = "",
    /** A bot the server says nothing of is always allowed, as one that was never set. */
    val mode: BotAccessMode = BotAccessMode.ALLOW,
)

/** The person's own devices, on the App API. */
class PairedDevicesApi(private val transport: AppApiTransport) {
    /** The computers first, then browsers, then phones. */
    suspend fun list(): Nadi2Result<List<PairedDevice>> = transport.get("/devices", emptyList(), Devices.serializer()).map { all ->
        all.devices.map { PairedDevice(it.deviceId, it.name, platform = it.platform, connected = it.connected, isDefault = it.preferred, needsUpdate = it.needsUpdate) } +
            all.browsers.map { PairedDevice(it.deviceId, it.name, DeviceKind.BROWSER) } +
            all.phones.map { PairedDevice(it.deviceId, it.name, DeviceKind.PHONE) }
    }

    suspend fun remove(deviceId: String): Nadi2Result<Unit> = post("${path(deviceId)}/remove")

    /** Bots use this computer when the person names none. */
    suspend fun makeDefault(deviceId: String): Nadi2Result<Unit> = post("${path(deviceId)}/default")

    suspend fun bots(deviceId: String): Nadi2Result<List<DeviceBot>> = transport.get("${path(deviceId)}/bots", emptyList(), Bots.serializer()).map { it.bots }

    suspend fun setAccess(deviceId: String, botId: String, mode: BotAccessMode): Nadi2Result<Unit> =
        post("${path(deviceId)}/bots", "botId" to JsonPrimitive(botId), "mode" to JsonPrimitive(mode.wire))

    private fun path(deviceId: String) = "/devices/${deviceId.encodeURLPathPart()}"

    private suspend fun post(path: String, vararg fields: Pair<String, JsonElement>): Nadi2Result<Unit> =
        transport.send("POST", path, emptyList(), JsonObject(fields.toMap()), JsonObject.serializer(), JsonElement.serializer()).map { }

    @Serializable
    private data class Device(
        val deviceId: String,
        val name: String = "",
        val platform: String? = null,
        val connected: Boolean = false,
        val preferred: Boolean = false,
        val needsUpdate: Boolean = false,
    )

    @Serializable
    private data class Devices(val devices: List<Device> = emptyList(), val phones: List<Device> = emptyList(), val browsers: List<Device> = emptyList())

    @Serializable
    private data class Bots(val bots: List<DeviceBot> = emptyList())
}

/**
 * Which bots may use one computer, as the person sets it: nothing is sent until [save]. The order is
 * the one at opening, so a row does not move under the hand that changes it.
 */
data class BotAccessDraft(val bots: List<DeviceBot>, val changed: Map<String, BotAccessMode> = emptyMap()) {
    fun mode(bot: DeviceBot): BotAccessMode = changed[bot.botId] ?: bot.mode

    val dirty: Boolean get() = changed.isNotEmpty()

    fun with(bot: DeviceBot, mode: BotAccessMode): BotAccessDraft = copy(changed = if (mode == bot.mode) changed - bot.botId else changed + (bot.botId to mode))

    /** [botId] was saved, with the mode it has here. */
    fun saved(botId: String): BotAccessDraft {
        val mode = changed[botId] ?: return this
        return BotAccessDraft(bots.map { if (it.botId == botId) it.copy(mode = mode) else it }, changed - botId)
    }

    /** The bots are in more than one Space, so each says which. */
    val severalSpaces: Boolean get() = bots.distinctBy { it.spaceId }.size > 1

    companion object {
        fun of(bots: List<DeviceBot>): BotAccessDraft =
            BotAccessDraft(bots.sortedWith(compareBy({ listOf(BotAccessMode.ALLOW, BotAccessMode.NEVER, BotAccessMode.ASK).indexOf(it.mode) }, { it.name.lowercase() })))
    }
}
