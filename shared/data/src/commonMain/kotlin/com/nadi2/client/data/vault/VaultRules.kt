package com.nadi2.client.data.vault

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** What an item's name in the vault may be; one saved before the rule can only be removed. */
internal val VaultName = Regex("[a-z][a-z0-9_-]{0,63}")

/** What the forms of the Vault take, the same as the web app and the server. */
object VaultRules {
    const val MAX_TITLE = 80
    const val MAX_NOTE = 200
    const val MAX_FIELDS = 8
    const val MAX_LABEL = 64
    const val MAX_FIELD_VALUE = 4_096
    const val MAX_VALUE = 16_384
    const val MAX_OTHER_SITES = 10
    const val MAX_ITEMS = 1_000
    private const val MAX_KEY = 1_024

    /** The variable a command sees for [name]: `deploy-token` is `DEPLOY_TOKEN`. */
    fun variableName(name: String): String = name.uppercase().replace('-', '_')

    enum class VariableProblem { INVALID, RESERVED }

    /** Why [typed] cannot name a variable, or null when it can. */
    fun variableProblem(typed: String): VariableProblem? {
        val name = typed.trim().lowercase()
        if (!VaultName.matches(name)) return VariableProblem.INVALID
        val variable = variableName(name)
        return VariableProblem.RESERVED.takeIf { variable in RESERVED || RESERVED_PREFIXES.any(variable::startsWith) }
    }

    /** `https://www.example.com/` as `example.com`. */
    fun host(origin: String): String = (origin.httpsHost() ?: origin.substringAfter("://").substringBefore('/')).removePrefix("www.").ifEmpty { origin }

    /** The letter of the site's own name, so `app.example.com` is `E`; without a site, that of [title]. */
    fun letter(origin: String, title: String): String? {
        val parts = host(origin).substringBefore(':').split('.').filter { it.isNotEmpty() }
        val own = when {
            parts.size < 2 || parts.all { part -> part.all(Char::isDigit) } -> parts.firstOrNull()
            // A country's own endings, such as .com.my, take two places.
            parts.size > 2 && parts.last().length == 2 && parts[parts.lastIndex - 1] in SECOND_LEVEL -> parts[parts.lastIndex - 2]
            else -> parts[parts.lastIndex - 1]
        }
        return (own?.firstOrNull { it.isLetterOrDigit() } ?: title.firstOrNull { it.isLetterOrDigit() })?.uppercase()
    }

    /** The sites typed for a login besides its own; [sites] is null when they cannot be saved. */
    class OtherSites(val sites: List<String>?, val tooMany: Boolean = false)

    fun otherSites(typed: String): OtherSites {
        val sites = typed.split(Regex("[\\s,]+")).filter { it.isNotEmpty() }
        return when {
            sites.size > MAX_OTHER_SITES -> OtherSites(null, tooMany = true)
            sites.all { it.length <= 2_048 && '*' !in it && it.httpsHost() != null } -> OtherSites(sites)
            else -> OtherSites(null)
        }
    }

    /**
     * Whether [typed] is an authenticator key: a base32 secret, with spaces, dashes and case ignored,
     * or an `otpauth://totp` link with what authenticator apps show.
     */
    fun isAuthenticatorKey(typed: String): Boolean {
        val text = typed.trim()
        if (text.length > MAX_KEY) return false
        var secret = text
        if (text.startsWith("otpauth:", ignoreCase = true)) {
            if (!Regex("otpauth://totp([/?].*)?", RegexOption.IGNORE_CASE).matches(text)) return false
            val params = text.substringBefore('#').substringAfter('?', "").split('&').associate { it.substringBefore('=').lowercase() to it.substringAfter('=', "") }
            secret = params["secret"].orEmpty().replace("%3D", "=", ignoreCase = true).replace("%20", "").replace("+", "")
            if ((params["algorithm"] ?: "sha1").lowercase() !in listOf("sha1", "sha256", "sha512")) return false
            if ((params["digits"] ?: "6") !in listOf("6", "8") || (params["period"] ?: "30") !in listOf("30", "60")) return false
        }
        secret = secret.filterNot { it.isWhitespace() || it == '-' }.uppercase()
        val bare = secret.trimEnd('=')
        val padding = secret.length - bare.length
        val rest = bare.length % 8
        // A key is whole bytes; a length that cannot be is a slip of the finger, and would make wrong codes.
        if (rest in listOf(1, 3, 6) || padding > 0 && padding != (8 - rest) % 8) return false
        return Regex("[A-Z2-7]{16,256}").matches(bare)
    }

    /** The value of a login with [fields] and a [key] (null keeps the saved one), or null while it cannot be saved. */
    fun loginValue(fields: List<LoginField>, key: String?): String? {
        val kept = fields.map { LoginField(it.label.trim(), if (it.hidden) it.value else it.value.trim(), it.hidden) }
        if (kept.isEmpty() || kept.size > MAX_FIELDS) return null
        if (kept.any { it.label.length !in 1..MAX_LABEL || it.value.length !in 1..MAX_FIELD_VALUE }) return null
        if (kept.distinctBy { it.label.lowercase() }.size < kept.size) return null
        if (!key.isNullOrBlank() && !isAuthenticatorKey(key)) return null
        val value = JsonObject(
            buildMap {
                put("fields", JsonArray(kept.map { JsonObject(mapOf("label" to JsonPrimitive(it.label), "value" to JsonPrimitive(it.value), "hidden" to JsonPrimitive(it.hidden))) }))
                if (key != null) put("otp", JsonPrimitive(key.trim()))
            },
        ).toString()
        return value.takeIf { it.length <= MAX_VALUE }
    }

    fun cardBrand(digits: String): String? = BRANDS.firstOrNull { (prefix, _) -> prefix.matchesAt(digits, 0) }?.second

    /** `08/28`, `8/2028` or `0828` as the month and the whole year. */
    fun expiry(typed: String): Pair<Int, Int>? {
        val (month, year) = Regex("(\\d{1,2})\\s*(?:[/\\-.]\\s*)?(\\d{4}|\\d{2})").matchEntire(typed.trim())?.destructured ?: return null
        return (month.toInt() to if (year.length == 2) 2000 + year.toInt() else year.toInt()).takeIf { it.first in 1..12 }
    }

    /** `08/28`, as cards show it. */
    fun expiryText(month: Int, year: Int): String = "${month.toString().padStart(2, '0')}/${(year % 100).toString().padStart(2, '0')}"

    /** The value of a card, or null while it cannot be saved. */
    fun cardValue(digits: String, expiry: String, code: String, name: String, billing: String?): String? {
        val (month, year) = expiry(expiry) ?: return null
        if (digits.length !in 12..19 || !passesLuhn(digits) || year !in 2000..2100) return null
        if (code.isNotEmpty() && code.length !in 3..4 || name.trim().length > 200) return null
        return JsonObject(
            buildMap {
                put("number", JsonPrimitive(digits))
                put("expMonth", JsonPrimitive(month))
                put("expYear", JsonPrimitive(year))
                if (code.isNotEmpty()) put("cvc", JsonPrimitive(code))
                name.trim().takeIf { it.isNotEmpty() }?.let { put("name", JsonPrimitive(it)) }
                billing?.let { put("billing", JsonPrimitive(it)) }
            },
        ).toString()
    }

    private fun passesLuhn(digits: String): Boolean = digits.all(Char::isDigit) && digits.reversed().mapIndexed { index, digit ->
        val value = digit.digitToInt() * if (index % 2 == 1) 2 else 1
        if (value > 9) value - 9 else value
    }.sum() % 10 == 0

    /** The parts of a contact, by the name the server gives them, and how long each may be. */
    val CONTACT_PARTS = linkedMapOf("name" to 200, "line1" to 200, "line2" to 200, "city" to 100, "region" to 100, "postalCode" to 20, "country" to 100, "phone" to 40, "email" to 254)

    /** The value of a contact, or null while nothing in it is filled in. */
    fun contactValue(parts: Map<String, String>): String? {
        val filled = parts.mapValues { it.value.trim() }.filterValues { it.isNotEmpty() }
        if (filled.isEmpty() || filled.any { (part, text) -> text.length > CONTACT_PARTS.getValue(part) }) return null
        return JsonObject(filled.mapValues { JsonPrimitive(it.value) }).toString()
    }

    private val SECOND_LEVEL = setOf("com", "co", "net", "org", "gov", "gob", "edu", "ac", "or", "ne", "go")

    private val BRANDS = listOf(
        Regex("4") to "Visa",
        Regex("5[1-5]|222[1-9]|22[3-9]|2[3-6]|27[01]|2720") to "Mastercard",
        Regex("3[47]") to "Amex",
        Regex("6011|65|64[4-9]|622") to "Discover",
        Regex("3(0[0-5]|[68])") to "Diners Club",
        Regex("35(2[89]|[3-8])") to "JCB",
        Regex("62") to "UnionPay",
    )

    // Names that change how shells and programs start, what they load, or how they reach the network.
    private val RESERVED = (
        "PATH HOME USER LOGNAME SHELL PWD OLDPWD TERM IFS ENV BASH_ENV BASHOPTS SHELLOPTS CDPATH GLOBIGNORE PROMPT_COMMAND PS4 TMPDIR DISPLAY XAUTHORITY " +
            "SSH_AUTH_SOCK NODE_OPTIONS NODE_PATH PYTHONPATH PYTHONHOME PYTHONSTARTUP PERL5LIB PERL5OPT RUBYOPT JAVA_TOOL_OPTIONS JDK_JAVA_OPTIONS " +
            "HTTP_PROXY HTTPS_PROXY ALL_PROXY NO_PROXY SSL_CERT_FILE SSL_CERT_DIR SSLKEYLOGFILE REQUESTS_CA_BUNDLE CURL_CA_BUNDLE NODE_EXTRA_CA_CERTS " +
            "NODE_TLS_REJECT_UNAUTHORIZED GIT_SSL_CAINFO GIT_SSL_NO_VERIFY OPENSSL_CONF OPENSSL_ENGINES OPENSSL_MODULES GIT_SSH GIT_SSH_COMMAND GIT_ASKPASS " +
            "GIT_PROXY_COMMAND GIT_EXTERNAL_DIFF GIT_PAGER GIT_EDITOR GIT_EXEC_PATH GIT_TEMPLATE_DIR GCONV_PATH SSH_ASKPASS SSH_ASKPASS_REQUIRE"
        ).split(' ').toSet()
    private val RESERVED_PREFIXES = listOf("LD_", "DYLD_", "NADI2_", "GIT_CONFIG_", "NPM_CONFIG_")
}

private val HttpsAddress = Regex("https://([^/?#@\\\\\\s]+)(?:[/?#]\\S*)?", RegexOption.IGNORE_CASE)
private val HostAndPort = Regex("(\\[[0-9a-f:.]+]|[^\\[\\]:]+)(?::(\\d{1,5}))?")

/** The host, with a port other than 443, of an HTTPS address without a user name; null for anything else. */
internal fun String.httpsHost(): String? {
    val authority = HttpsAddress.matchEntire(trim())?.groupValues?.get(1) ?: return null
    val (host, port) = HostAndPort.matchEntire(authority.lowercase())?.destructured ?: return null
    val bare = host.removeSuffix(".")
    if (bare.isEmpty() || bare.any { it in "%<>^|\"'`{}, " } || ".." in bare) return null
    if (port.isNotEmpty() && port.toInt() > 65_535) return null
    return if (port.isEmpty() || port.toInt() == 443) bare else "$bare:${port.toInt()}"
}
