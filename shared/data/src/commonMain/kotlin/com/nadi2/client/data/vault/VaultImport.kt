package com.nadi2.client.data.vault

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** One login read from an export on this device. The file itself never leaves it. Not a data class, for its password. */
@Serializable
class ImportRow(val title: String, val origin: String, val username: String, val password: String)

/** Why a row was not saved. */
@Serializable
enum class ImportReason {
    @SerialName("notHttps") NOT_HTTPS,
    @SerialName("noPassword") NO_PASSWORD,
    @SerialName("duplicate") DUPLICATE,
    @SerialName("invalid") INVALID,

    /** The vault is full. */
    @SerialName("limit") LIMIT,

    /** The file has it twice; only the app says so, until the server answered for the first one. */
    @SerialName("repeat") REPEAT,
}

@Serializable
data class ImportResult(val added: Int, val notSaved: List<Row> = emptyList()) {
    /** A row that was sent and not saved, by its place. */
    @Serializable
    data class Row(val index: Int, val reason: ImportReason)
}

/** A row left out, named by its [line] in the file and its title or site, never by a user name. */
data class ImportProblem(val line: Int, val label: String, val reason: ImportReason)

enum class ImportFileProblem { TOO_LARGE, UNREADABLE, NO_LOGINS }

/** What an export holds: [rows] with the [lines] they start on, and the [problems] of the others. */
class ImportFile(val rows: List<ImportRow>, val lines: List<Int>, val problems: List<ImportProblem>)

/** What of a file is sent, against what the vault holds already. */
class ImportPlan(val file: ImportFile, saved: List<VaultItem>) {
    private class Repeat(val line: Int, val label: String, val of: Int)

    val rows = mutableListOf<ImportRow>()
    private val lines = mutableListOf<Int>()
    private val problems = mutableListOf<ImportProblem>()
    private val repeats = mutableListOf<Repeat>()

    init {
        // One whose value could not be read may be anyone's: the server checks it.
        val known = saved.filter { it.auth?.kind == VaultKind.LOGIN && it.preview != null }
            .flatMapTo(mutableSetOf()) { item -> (listOf(item.origin) + item.alsoOn.orEmpty()).map { it to item.preview?.username.orEmpty().trim() } }
        val sent = mutableMapOf<Pair<String, String>, Int>()
        file.rows.forEachIndexed { index, row ->
            val login = row.origin to row.username.trim()
            val line = file.lines[index]
            val first = sent[login]
            when {
                first != null -> repeats += Repeat(line, row.label, first)
                login in known -> problems += ImportProblem(line, row.label, ImportReason.DUPLICATE)
                rows.size >= VaultRules.MAX_ITEMS -> problems += ImportProblem(line, row.label, ImportReason.LIMIT)
                else -> {
                    sent[login] = rows.size
                    rows += row
                    lines += line
                }
            }
        }
    }

    /** Sent though it looks as if the vault has no room for them; the server has the last word. */
    private val pastRoom = maxOf(0, rows.size - maxOf(0, VaultRules.MAX_ITEMS - saved.size))

    /** How many are to be added, or were. */
    fun adds(result: ImportResult?): Int = result?.added ?: (rows.size - pastRoom)

    /** The rows left out, by their place in the file: by the file, the vault, and once there is a [result] by the server. */
    fun problems(result: ImportResult?): List<ImportProblem> {
        val answers = result?.notSaved.orEmpty().associate { it.index to it.reason }
        val server = answers.mapNotNull { (index, reason) -> rows.getOrNull(index)?.let { ImportProblem(lines[index], it.label, reason) } }
        // Once the server answered, a repeat has the answer of the row it repeats.
        val again = repeats.map { ImportProblem(it.line, it.label, if (result == null) ImportReason.REPEAT else answers[it.of] ?: ImportReason.DUPLICATE) }
        return (file.problems + problems + server + again).sortedBy { it.line }
    }

    /** How many were left out for each reason, only those there are. */
    fun counts(result: ImportResult?): Map<ImportReason, Int> {
        val counts = problems(result).groupingBy { it.reason }.eachCount().toMutableMap()
        if (result == null && pastRoom > 0) counts[ImportReason.LIMIT] = (counts[ImportReason.LIMIT] ?: 0) + pastRoom
        return counts.toList().sortedBy { ORDER.indexOf(it.first) }.toMap()
    }

    private companion object {
        val ORDER = listOf(ImportReason.DUPLICATE, ImportReason.REPEAT, ImportReason.NOT_HTTPS, ImportReason.NO_PASSWORD, ImportReason.LIMIT, ImportReason.INVALID)
    }
}

private val ImportRow.label: String get() = title.ifEmpty { VaultRules.host(origin) }

/** Reads the CSV a password manager exports, on this device, by the names of its columns. */
object VaultImport {
    const val MAX_FILE = 5_000_000L

    /** The most logins one request sends. */
    const val BATCH = 100

    private val TITLE = setOf("name", "title", "account", "accountname", "itemname")
    private val URL = setOf("url", "uri", "loginuri", "loginurl", "website", "websiteurl", "site", "web", "hostname")
    private val USERNAME = listOf("username", "user", "login", "loginusername", "loginname", "userid", "email", "emailaddress")
    private val PASSWORD = listOf("password", "loginpassword", "pass")

    sealed interface Read {
        class File(val file: ImportFile) : Read

        class Refused(val problem: ImportFileProblem) : Read
    }

    fun read(text: String): Read {
        val records = records(text) ?: return Read.Refused(ImportFileProblem.UNREADABLE)
        val start = records.indexOfFirst { !it.blank }
        val header = records.getOrNull(start)?.cells.orEmpty().map { name -> name.lowercase().filter { it in 'a'..'z' || it in '0'..'9' } }
        fun columns(names: Collection<String>) = names.flatMap { name -> header.indices.filter { header[it] == name } }
        val title = columns(TITLE)
        val url = columns(URL)
        val username = columns(USERNAME)
        val password = columns(PASSWORD)
        if (url.isEmpty() || password.isEmpty()) return Read.Refused(ImportFileProblem.NO_LOGINS)
        val rows = mutableListOf<ImportRow>()
        val lines = mutableListOf<Int>()
        val problems = mutableListOf<ImportProblem>()
        for (record in records.drop(start + 1)) {
            if (record.blank) continue
            // More cells than the header: a comma outside quotes moved them, so none can be trusted, not even as a name.
            if (record.cells.size > header.size) {
                problems += ImportProblem(record.line, "", ImportReason.INVALID)
                continue
            }
            fun first(columns: List<Int>) = columns.map { record.cells.getOrElse(it) { "" }.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()
            val name = first(title).shortened()
            val origin = origin(first(url))
            // A password keeps its spaces.
            val secret = password.map { record.cells.getOrElse(it) { "" } }.firstOrNull { it.isNotEmpty() }.orEmpty()
            val user = first(username)
            val reason = when {
                origin == null -> ImportReason.NOT_HTTPS
                secret.isEmpty() -> ImportReason.NO_PASSWORD
                VaultRules.loginValue(listOfNotNull(LoginField("Username", user, false).takeIf { user.isNotEmpty() }, LoginField("Password", secret, true)), null) == null -> ImportReason.INVALID
                else -> null
            }
            if (reason != null) problems += ImportProblem(record.line, name.ifEmpty { origin?.let(VaultRules::host).orEmpty() }, reason)
            else {
                rows += ImportRow(name, origin!!, user, secret)
                lines += record.line
            }
        }
        return Read.File(ImportFile(rows, lines, problems))
    }

    /** The first HTTPS site of a cell, which may list several; a host without a scheme counts when it has a dot. */
    internal fun origin(cell: String): String? = cell.split(',', '\r', '\n').map { it.trim() }.firstNotNullOfOrNull { site ->
        val bare = "://" !in site
        val host = (if (bare) "https://$site" else site).httpsHost() ?: return@firstNotNullOfOrNull null
        val name = host.substringBefore(':')
        // "3.14" is a number, not a site; a whole address has four parts.
        val number = name.all { it.isDigit() || it == '.' } && name.count { it == '.' } != 3
        "https://$host".takeUnless { bare && ('.' !in name || number) }
    }

    /** Without leaving half of a character such as an emoji. */
    private fun String.shortened(): String = take(VaultRules.MAX_TITLE).let { if (it.lastOrNull()?.isHighSurrogate() == true) it.dropLast(1) else it }.trim()

    private class Record(val cells: List<String>, val line: Int) {
        val blank: Boolean get() = cells.all { it.isBlank() }
    }

    /**
     * The records of a CSV text (RFC 4180): quoted fields may hold commas, quotes and line breaks.
     * Null for any other quote, as reading past it would change a value.
     */
    private fun records(text: String): List<Record>? {
        val records = mutableListOf<Record>()
        var cells = mutableListOf<String>()
        val field = StringBuilder()
        var quoted = false
        var closed = false
        var line = 1
        var start = 1
        var at = if (text.startsWith('\uFEFF')) 1 else 0
        while (at < text.length) {
            val char = text[at]
            val next = text.getOrNull(at + 1)
            at++
            if (quoted) {
                when {
                    char != '"' -> {
                        field.append(char)
                        if (char == '\n' || char == '\r' && next != '\n') line++
                    }
                    next == '"' -> {
                        field.append('"')
                        at++
                    }
                    else -> {
                        quoted = false
                        closed = true
                    }
                }
                continue
            }
            if (closed && char !in ",\n\r") return null
            closed = false
            when (char) {
                '"' -> if (field.isNotEmpty()) return null else quoted = true
                ',' -> {
                    cells += field.toString()
                    field.clear()
                }
                '\n', '\r' -> {
                    if (char == '\r' && next == '\n') at++
                    cells += field.toString()
                    records += Record(cells, start)
                    start = ++line
                    cells = mutableListOf()
                    field.clear()
                }
                else -> field.append(char)
            }
        }
        if (quoted) return null
        if (field.isNotEmpty() || cells.isNotEmpty()) records += Record(cells + field.toString(), start)
        return records
    }
}
