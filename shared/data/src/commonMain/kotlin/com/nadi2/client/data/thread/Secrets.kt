package com.nadi2.client.data.thread

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/**
 * What a card asks to have typed in without it entering the chat. [COMMAND] is a value for the bot's
 * commands, which can run over several lines. A payment [CARD] and a [CONTACT] have the fields of the
 * Vault, and are sent as the value the Vault saves.
 */
enum class SecretKind { LOGIN, API_KEY, PASSWORD, CODE, COMMAND, CARD, CONTACT }

/** One field of a login. The server types a [hidden] value only into a password field. */
data class LoginField(val label: String, val hidden: Boolean)

/** A filled-in [LoginField]. Not a data class, so its value cannot end up in a log by way of `toString`. */
class LoginValue(val label: String, val value: String, val hidden: Boolean)

const val LOGIN_USERNAME = "Username"
const val LOGIN_PASSWORD = "Password"

/** The longest values the server takes. */
const val LOGIN_VALUE_MAX = 4_096
const val SECRET_VALUE_MAX = 16_384

/** A request for a login or another secret as a card, or null for a block that is not one. */
internal fun secretPart(o: JsonObject): MessagePart.Secret? {
    if (o.text("input") != "secret") return null
    val text = o.text("text")?.let(::unescaped)?.takeIf { it.isNotBlank() } ?: return null
    val credential = o["credential"] as? JsonObject
    val auth = (credential?.get("auth") as? JsonObject)?.text("type")
    if (credential != null && auth == null) return null
    val codeSite = (o["oneTimeCode"] as? JsonObject)?.text("origin")
    val origin = codeSite ?: credential?.text("origin")?.takeIf { it.isNotBlank() }
    val kind = when {
        auth == "login" -> if (origin == null) return null else SecretKind.LOGIN
        auth == "command" -> SecretKind.COMMAND
        auth == "card" -> SecretKind.CARD
        auth == "contact" -> SecretKind.CONTACT
        codeSite != null -> SecretKind.CODE
        o.text("purpose") == "api_key" -> SecretKind.API_KEY
        o.text("purpose") == "password" -> SecretKind.PASSWORD
        else -> SecretKind.CODE
    }
    val labels = (o["loginFields"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }?.takeIf { it.isNotEmpty() }
    return MessagePart.Secret(
        kind = kind,
        text = text,
        origin = origin.takeIf { kind !in NO_SITE },
        fields = when {
            kind != SecretKind.LOGIN -> emptyList()
            labels == null -> listOf(LoginField(LOGIN_USERNAME, hidden = false), LoginField(LOGIN_PASSWORD, hidden = true))
            else -> labels.map { LoginField(it, hidden = !isIdentifierLabel(it)) }
        },
        detail = o.text("detail")?.takeIf { it.isNotBlank() },
        replaces = (o["replaces"] as? JsonObject)?.text("origin"),
        sharedBrowser = o.flag("sharedBrowser") == true,
        answered = o.text("status") == "answered",
        dismissed = o.flag("dismissed") == true,
        remembered = o.flag("remembered") != false,
    )
}

/** What is for no site in particular. */
private val NO_SITE = setOf(SecretKind.COMMAND, SecretKind.CARD, SecretKind.CONTACT)

/** The host of [origin], as the server names a site: with its port, without a leading `www.` unless [full]. */
internal fun siteHost(origin: String, full: Boolean = false): String {
    val host = origin.substringAfter("://").substringBefore('/')
    return if (full) host else host.removePrefix("www.")
}

private val CODE = Regex("""[A-Za-z0-9]+(-[A-Za-z0-9]+)*""")

/** Whether [typed] can be a one-time code: 4 to 12 letters, digits and single dashes. Spaces do not count. */
fun isOneTimeCode(typed: String): Boolean {
    val code = typed.filterNot { it.isWhitespace() }
    return code.length <= 12 && code.count { it != '-' } >= 4 && CODE.matches(code)
}

// Words that name who someone is, never a secret. The server's other apps keep the same list, in more
// scripts; a label in another script starts masked here.
private val IDENTIFIERS = (
    "id user username login email mail phone mobile cell tel telephone account member customer " +
        "pengguna emel akaun pelanggan ahli " +
        "usuario correo telefono movil cuenta dni identificacion " +
        "identifiant utilisateur dutilisateur courriel compte " +
        "benutzername nutzername kennung telefon telefonnummer konto kundennummer mobil handy"
    ).split(' ').toSet()
private val FILLERS = (
    "number no num name address or and of your the last first digit digits national tax employee e " +
        "nama nombor alamat atau " +
        "numero nombre direccion electronico de del el la o y " +
        "nom adresse electronique votre du le ou et " +
        "nummer oder und ihre ihr"
    ).split(' ').toSet()
private const val ACCENTED = "áàâäéèêëíìîïóòôöúùûüñç"
private const val PLAIN = "aaaaeeeeiiiioooouuuunc"
private val WORD = Regex("""[\p{L}\p{N}]+|[^\p{L}\p{N}\p{Z}\s\p{P}]""")

/**
 * Whether a login field's label names only who someone is, such as "Phone number", so its value is
 * shown as typed. Any other word keeps the field masked.
 */
fun isIdentifierLabel(label: String): Boolean {
    val plain = label.lowercase().replace(Regex("[.'\"]"), "").map { c -> ACCENTED.indexOf(c).let { if (it < 0) c else PLAIN[it] } }.joinToString("")
    val words = WORD.findAll(plain).map { it.value }.toList()
    return words.any { it in IDENTIFIERS } && words.all { word -> word in IDENTIFIERS || word in FILLERS || word.all { it.isDigit() } }
}

/**
 * Why the server refused a typed secret. Only its fixed refusals are told apart: any other message
 * could repeat what was typed, so none of it is kept.
 */
internal fun secretError(message: String): CardError = when (message) {
    "This item is blocked for bots. Allow it in the Vault, or dismiss the request." -> CardError.VaultBlocked
    "This bot can't use this item. Change it in the Vault, or dismiss the request." -> CardError.VaultOtherBots
    "Credential limit reached" -> CardError.VaultFull
    else -> CardError.Refused("")
}

private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
private fun JsonObject.flag(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull
