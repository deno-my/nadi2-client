package com.nadi2.client.data.vault

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** What people add to the Vault and filter it by. */
enum class VaultKind { LOGIN, CARD, CONTACT, API_KEY, VARIABLE }

/** How a value reaches a site or a command. [name] is a header's, [username] that of basic auth. */
@Serializable
data class VaultAuth(val type: String, val name: String? = null, val username: String? = null) {
    val kind: VaultKind
        get() = when (type) {
            "login" -> VaultKind.LOGIN
            "card" -> VaultKind.CARD
            "contact" -> VaultKind.CONTACT
            "command" -> VaultKind.VARIABLE
            else -> VaultKind.API_KEY
        }
}

@Serializable
data class CardPreview(val brand: String, val last4: String, val expMonth: Int, val expYear: Int, val name: String? = null, /** The saved contact it bills to. */ val billing: String? = null)

@Serializable
data class VaultContact(
    val name: String? = null,
    val line1: String? = null,
    val line2: String? = null,
    val city: String? = null,
    val region: String? = null,
    val postalCode: String? = null,
    val country: String? = null,
    val phone: String? = null,
    val email: String? = null,
)

/** What may be shown of a value without asking who is there. */
@Serializable
data class VaultPreview(val username: String? = null, /** The login has an authenticator key. */ val otp: Boolean = false, val card: CardPreview? = null, val contact: VaultContact? = null)

/** A saved item, without the value it protects. */
@Serializable
data class VaultItem(
    val name: String,
    val origin: String = "",
    /** Null when the saved settings cannot be read: the item can only be removed. */
    val auth: VaultAuth? = null,
    val title: String = "",
    val note: String = "",
    val preview: VaultPreview? = null,
    val policy: String? = null,
    /** Null on a server where every bot uses every item. */
    val allBots: Boolean? = null,
    val botIds: List<String> = emptyList(),
    val alsoOn: List<String>? = null,
) {
    /** Null for an item that cannot be read, or whose name today's rules refuse. */
    val kind: VaultKind? get() = auth?.takeIf { VaultName.matches(name) }?.kind

    companion object {
        const val ALLOW = "allow"
        const val ASK = "ask"
        const val BLOCK = "off"
    }
}

/** One value of a login. Not a data class, so its value is in no log. */
@Serializable
class LoginField(val label: String, val value: String, val hidden: Boolean)

@Serializable
class CardSecret(val number: String, val expMonth: Int, val expYear: Int, val cvc: String? = null, val name: String? = null, val billing: String? = null)

/** What an item protects, shown to its owner: a login's [fields], a [card], or a [value]. */
@Serializable
class VaultSecret(val fields: List<LoginField>? = null, /** The authenticator key. */ val otp: String? = null, val card: CardSecret? = null, val value: String? = null)

/** An item to save. What is null stays as it is on a saved item. Not a data class, for its [value]. */
class VaultSave(
    /** The saved item it changes, or the name a new variable asks for. */
    val name: String?,
    val origin: String,
    val auth: VaultAuth,
    val value: String? = null,
    val title: String? = null,
    val note: String? = null,
    val policy: String? = null,
    val allBots: Boolean? = null,
    val botIds: List<String>? = null,
    val alsoOn: List<String>? = null,
    /** The [value] holds an authenticator key. */
    val hasKey: Boolean = false,
)

/** What an older server left out of a save it otherwise took. */
enum class VaultDrop { ASK, BLOCK, BOTS, ALSO_ON, KEY }

fun VaultSave.droppedBy(saved: VaultItem): List<VaultDrop> = buildList {
    if (policy == VaultItem.ASK && saved.policy != VaultItem.ASK) add(VaultDrop.ASK)
    else if (policy == VaultItem.BLOCK && saved.policy == null) add(VaultDrop.BLOCK)
    if (allBots == false && saved.allBots == null) add(VaultDrop.BOTS)
    if (alsoOn != null && saved.alsoOn == null) add(VaultDrop.ALSO_ON)
    // A preview that could not be read says nothing of the key.
    if (hasKey && saved.preview?.otp == false) add(VaultDrop.KEY)
}

@Serializable
data class VaultUse(val at: String, val botName: String, val site: String? = null, val chat: VaultChat? = null)

@Serializable
data class VaultChat(val title: String)

/** A bot an item can be limited to, in any Space that uses the account's vault. */
@Serializable
data class VaultBot(val id: String, val name: String, val color: String? = null, val spaceId: String = "", val spaceName: String = "", val archived: Boolean = false)

@Serializable
data class BotAddress(val botId: String, val botName: String, val address: String)

/** The vault of the account, or of one space. */
interface VaultApi {
    suspend fun items(): Nadi2Result<List<VaultItem>>

    suspend fun save(item: VaultSave): Nadi2Result<VaultItem>

    suspend fun remove(name: String): Nadi2Result<Unit>

    /** Refused until the person has said who they are, see [com.nadi2.client.data.auth.asksWhoIsThere]. */
    suspend fun reveal(name: String): Nadi2Result<VaultSecret>

    /** The latest uses, newest first. */
    suspend fun uses(name: String): Nadi2Result<List<VaultUse>>

    suspend fun bots(): Nadi2Result<List<VaultBot>>

    /** The addresses the bots sign up and receive mail with. */
    suspend fun botAddresses(): Nadi2Result<List<BotAddress>>

    /** Saves up to [VaultImport.BATCH] logins. */
    suspend fun import(rows: List<ImportRow>): Nadi2Result<ImportResult>
}

/**
 * [VaultApi] over the App API, on a server with [com.nadi2.client.data.ServerRoute.VAULT]. With
 * [spaceBots] it is the own vault of the space [transport] acts in, for these bots of that space.
 */
class AppApiVault(private val transport: AppApiTransport, private val spaceBots: (() -> List<VaultBot>)? = null) : VaultApi {
    private val scope = if (spaceBots == null) "account" else "space"
    private val scoped: Map<String, JsonElement> = mapOf("scope" to JsonPrimitive(scope))

    override suspend fun items() = transport.get("/vault", listOfNotNull("scope" to scope, ("everySpace" to "true").takeIf { spaceBots == null }), ListSerializer(VaultItem.serializer()))

    override suspend fun save(item: VaultSave) = post(
        "/vault",
        buildMap {
            putAll(scoped)
            if (spaceBots == null) put("everySpace", JsonPrimitive(true))
            put(
                "destination",
                JsonObject(
                    buildMap {
                        item.name?.let { put("name", JsonPrimitive(it)) }
                        put("origin", JsonPrimitive(item.origin))
                        put("auth", Json.encodeToJsonElement(VaultAuth.serializer(), item.auth))
                    },
                ),
            )
            item.value?.let { put("value", JsonPrimitive(it)) }
            item.title?.let { put("title", JsonPrimitive(it)) }
            item.note?.let { put("note", JsonPrimitive(it)) }
            item.policy?.let { put("policy", JsonPrimitive(it)) }
            item.allBots?.let { put("allBots", JsonPrimitive(it)) }
            item.botIds?.let { put("botIds", it.toJson()) }
            item.alsoOn?.let { put("alsoOn", it.toJson()) }
        },
        VaultItem.serializer(),
    )

    override suspend fun remove(name: String) = post("${item(name)}/remove", scoped, JsonElement.serializer()).map { }

    override suspend fun reveal(name: String) = post("${item(name)}/reveal", scoped, VaultSecret.serializer())

    override suspend fun uses(name: String) = transport.get("${item(name)}/activity", listOf("scope" to scope), ListSerializer(VaultUse.serializer()))

    override suspend fun bots(): Nadi2Result<List<VaultBot>> = spaceBots?.let { Nadi2Result.Success(it()) } ?: transport.get("/vault-bots", emptyList(), ListSerializer(VaultBot.serializer()))

    override suspend fun botAddresses(): Nadi2Result<List<BotAddress>> = if (spaceBots != null) Nadi2Result.Success(emptyList()) else transport.get("/bots/email-addresses", emptyList(), Addresses.serializer()).map { it.addresses }

    override suspend fun import(rows: List<ImportRow>) =
        post("/vault/import", scoped + ("rows" to Json.encodeToJsonElement(ListSerializer(ImportRow.serializer()), rows)), ImportResult.serializer())

    private fun item(name: String) = "/vault/${name.encodeURLPathPart()}"

    private suspend fun <T> post(path: String, body: Map<String, JsonElement>, answer: KSerializer<T>): Nadi2Result<T> =
        transport.send("POST", path, emptyList(), JsonObject(body), JsonObject.serializer(), answer)

    private fun List<String>.toJson() = JsonArray(map(::JsonPrimitive))

    @Serializable
    private class Addresses(val addresses: List<BotAddress> = emptyList())
}

/** Sends [rows] a batch at a time and answers as one import of them all; once the vault is full the rest are not sent. */
suspend fun VaultApi.importAll(rows: List<ImportRow>): Nadi2Result<ImportResult> {
    var added = 0
    val notSaved = mutableListOf<ImportResult.Row>()
    for (offset in rows.indices step VaultImport.BATCH) {
        if (notSaved.any { it.reason == ImportReason.LIMIT }) {
            for (index in offset..rows.lastIndex) notSaved += ImportResult.Row(index, ImportReason.LIMIT)
            break
        }
        when (val sent = import(rows.subList(offset, minOf(offset + VaultImport.BATCH, rows.size)))) {
            is Nadi2Result.Failure -> return sent
            is Nadi2Result.Success -> {
                added += sent.value.added
                sent.value.notSaved.mapTo(notSaved) { it.copy(index = offset + it.index) }
            }
        }
    }
    return Nadi2Result.Success(ImportResult(added, notSaved))
}
