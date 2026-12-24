package com.nadi2.client.data.bots

/** The email address of one of the person's own bots; [address] is null until a name is claimed at [domain]. */
data class BotEmail(
    val domain: String,
    val address: String?,
    /** The person's own email is verified, which claiming needs. */
    val canClaim: Boolean = true,
)

/** Why a name cannot be an address. */
enum class EmailNameProblem { LENGTH, TAKEN, CHARACTERS }

/** Names of roles, alone or before a separator (`support-team`), which the server gives to nobody. */
private val ReservedNames = setOf(
    "abuse", "accounts", "admin", "administrator", "billing", "careers", "contact", "help", "hello", "hi", "hostmaster", "info", "jobs", "legal", "mail",
    "mailer-daemon", "marketing", "no-reply", "noc", "noreply", "notifications", "partners", "postmaster", "press", "privacy", "root", "sales", "security",
    "support", "team", "verify", "webmaster",
)

private const val OWN_NAME = "nadi2"
private const val SEPARATORS = "._-"
private const val LONGEST_NAME = 64

/** The accented Latin letters a bot's name may have, by the plain letter each is. */
private val PlainLetters: Map<Char, Char> = mapOf(
    'a' to "àáâãäåāăą", 'c' to "çćč", 'd' to "ď", 'e' to "èéêëēėęě", 'g' to "ğģ", 'i' to "ìíîïīį", 'l' to "ľļ", 'n' to "ñńňņ",
    'o' to "òóôõöōő", 'r' to "ŕř", 's' to "śşšș", 't' to "ťțţ", 'u' to "ùúûüūůűų", 'y' to "ýÿ", 'z' to "źžż",
).flatMap { (plain, accented) -> accented.map { it to plain } }.toMap()

/** The name as it is claimed: the server keeps names in lower case. */
fun emailName(typed: String): String = typed.trim().lowercase()

/** What is wrong with [typed] as the name of an address, or null when it can be claimed. */
fun emailNameProblem(typed: String): EmailNameProblem? {
    val name = emailName(typed)
    val plain = { c: Char -> c in 'a'..'z' || c in '0'..'9' }
    return when {
        name.length !in 2..LONGEST_NAME -> EmailNameProblem.LENGTH
        !plain(name.first()) || !plain(name.last()) || ".." in name || name.any { !plain(it) && it !in SEPARATORS } -> EmailNameProblem.CHARACTERS
        name.startsWith(OWN_NAME) || ReservedNames.any { name.startsWith(it) && (name.length == it.length || name[it.length] in SEPARATORS) } -> EmailNameProblem.TAKEN
        else -> null
    }
}

/** A first name to claim, from the bot's own: "research-helper" for "Research Helper". Empty when nothing in it can be one. */
fun suggestedEmailName(botName: String): String = botName.lowercase()
    .map { PlainLetters[it] ?: it }.joinToString("")
    .replace(Regex("[^a-z0-9]+"), "-").trim('-').take(LONGEST_NAME).trimEnd('-')
    .takeIf { emailNameProblem(it) == null }.orEmpty()
