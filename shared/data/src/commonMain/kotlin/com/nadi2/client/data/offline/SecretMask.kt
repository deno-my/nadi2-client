package com.nadi2.client.data.offline

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Takes passwords, keys and other secrets out of what is kept on the device. It knows them by
 * their form (a private key, a token of a known service, a payment card's number, a login in a web
 * address) and by the words before them, in English and Malay ("Password: …", "kata laluan ialah …").
 *
 * A secret nobody named and with no form of its own, such as a password alone in a sentence, is not
 * known. Neither is one in a picture.
 *
 * One object serves one chat: a secret it has found once is taken out wherever else it comes up.
 */
class SecretMask {
    private val found = LinkedHashSet<String>()

    /** [message], a chat's message as the server sends it, without its secrets. [before] is the message before it. */
    fun message(message: JsonObject, before: JsonObject? = null): JsonObject {
        answerOf(message, before)?.let(::remember)
        return clean(message) as JsonObject
    }

    /** The same for messages in their order, so that what one of them names is taken out of them all. */
    fun messages(messages: List<JsonObject>, before: JsonObject? = null): List<JsonObject> {
        messages.forEachIndexed { i, message ->
            answerOf(message, if (i == 0) before else messages[i - 1])?.let(::remember)
            clean(message)
        }
        return messages.map { clean(it) as JsonObject }
    }

    /** [element] without its secrets. */
    fun clean(element: JsonElement): JsonElement = clean(null, element)

    private fun clean(key: String?, element: JsonElement): JsonElement = when (element) {
        is JsonNull -> element
        is JsonArray -> JsonArray(element.map { clean(key, it) })
        is JsonObject -> cleanFields(element)
        is JsonPrimitive -> when {
            key != null && isOwnField(key) -> element
            key != null && isLabel(key) && (element.isString || element.content.length >= MIN_NUMBER && element.content[0].isDigit()) -> JsonPrimitive(hide(element.content))
            element.isString -> text(element.content).let { if (it == element.content) element else JsonPrimitive(it) }
            else -> element
        }
    }

    /** A row of a card names its value in a field beside it: `{"k":"Password","v":"…"}`. */
    private fun cleanFields(fields: JsonObject): JsonObject {
        val name = NAMES.firstNotNullOfOrNull { (fields[it] as? JsonPrimitive)?.takeIf { name -> name.isString }?.content }
        val secret = name != null && isLabel(name)
        return JsonObject(fields.mapValues { (key, value) ->
            if (secret && key in VALUES && value is JsonPrimitive && value !is JsonNull) JsonPrimitive(hide(value.content)) else clean(key, value)
        })
    }

    /** [text] without its secrets. */
    fun text(text: String): String {
        if (text.length < MIN_TEXT) return text
        var out = lines(keyBlocks(text))
        for (secret in found) if (secret in out) out = out.replace(secret, dots(secret))
        return out
    }

    /** Whether anything in [text] is a secret. */
    fun finds(text: String): Boolean = text(text) != text

    private fun hide(secret: String): String {
        remember(secret)
        return dots(secret)
    }

    private fun remember(secret: String) {
        val value = secret.trim()
        // Short or plain words would take ordinary text out with them.
        if (value.length < MIN_REMEMBERED || value.length > MAX_REMEMBERED || DOT in value) return
        if (value.all { it.isLetter() && it.isLowerCase() } || value.all { it.isLetter() } && value.drop(1) == value.drop(1).lowercase()) return
        if (found.size < MAX_FOUND) found += value
    }

    /** Private keys, from their first line to their last, or to the end where that is missing. */
    private fun keyBlocks(text: String): String {
        var out = text
        var from = 0
        while (true) {
            val begin = out.indexOf("-----BEGIN ", from)
            if (begin < 0) break
            val headEnd = out.indexOf("-----", begin + 11)
            if (headEnd < 0) break
            val body = headEnd + 5
            if (!out.substring(begin, headEnd).contains("PRIVATE KEY")) {
                from = body
                continue
            }
            val end = out.indexOf("-----END ", body).let { if (it < 0) out.length else it }
            out = out.substring(0, body) + covered(out.substring(body, end)) + out.substring(end)
            from = end
        }
        val putty = out.indexOf("PuTTY-User-Key-File")
        return if (putty < 0) out else out.substring(0, putty) + covered(out.substring(putty))
    }

    /** What a line says of the ones under it. */
    private class Under {
        /** The line before ended with a label, so this one is its value. */
        var value = false

        /** The columns of a table whose heading is a label. */
        var columns: Set<Int> = emptySet()

        /** The same of the table's last row, which is its heading when a rule comes next. */
        var heading: Set<Int> = emptySet()
    }

    private fun lines(text: String): String {
        val under = Under()
        if ('\n' !in text) return line(text, under)
        return text.split('\n').joinToString("\n") { line(it, under) }
    }

    private fun line(line: String, under: Under): String {
        if (line.isBlank()) return line
        val trimmed = line.trim()
        if (trimmed.startsWith("|")) return tableRow(line, under)
        under.columns = emptySet()
        under.heading = emptySet()
        if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) return line
        if (under.value) {
            under.value = false
            // The value under its label, unless what follows is a sentence of its own.
            if (trimmed.split(' ').size <= MAX_WORDS_UNDER && !trimmed.endsWith(':')) {
                val value = trimmed.trim(*WRAPPING)
                if (value.isNotEmpty() && DOT !in value) return line.replace(value, hide(value))
            }
        }
        val known = cards(tokens(addresses(line)))
        return labels(known, under)
    }

    private fun tableRow(line: String, under: Under): String {
        val cells = line.split('|')
        val names = cells.map { isLabel(it) }
        // A heading names the column under it, any other cell the value beside it.
        val rule = cells.drop(1).dropLast(1).all { cell -> cell.isNotBlank() && cell.trim().all { it == '-' || it == ':' } }
        if (rule) {
            under.columns = under.heading
            return line
        }
        under.heading = names.withIndex().filter { it.value }.mapTo(HashSet()) { it.index }
        val out = cells.mapIndexed { i, cell ->
            val value = cell.trim().trim(*WRAPPING)
            val secret = value.isNotEmpty() && !names[i] && (i in under.columns || i > 0 && names[i - 1])
            if (secret) cell.replace(value, hide(value)) else if (names[i]) cell else labels(cards(tokens(addresses(cell))), Under())
        }
        return out.joinToString("|")
    }

    /** `https://name:password@host` and `?token=…`. */
    private fun addresses(line: String): String {
        if ("://" !in line) return line
        val login = LOGIN.replace(line) { m -> m.groupValues[1] + hide(m.groupValues[2]) + "@" }
        return PARAMETER.replace(login) { m -> if (isLabel(m.groupValues[2]) || m.groupValues[2].lowercase() in PARAMETERS) m.groupValues[1] + m.groupValues[2] + "=" + hide(m.groupValues[3]) else m.value }
    }

    private fun tokens(line: String): String {
        if (line.length < MIN_TOKEN || TOKEN_STARTS.none { it in line }) return line
        return TOKEN.replace(line) { hide(it.value) }
    }

    /** The number of a payment card, by its length, first digit and check digit. */
    private fun cards(line: String): String {
        if (line.count { it.isDigit() } < 13) return line
        return CARD.replace(line) { m ->
            val digits = m.value.filter { it.isDigit() }
            if (digits.length in 13..19 && digits[0] in '2'..'6' && isLuhn(digits)) hide(m.value) else m.value
        }
    }

    private fun isLuhn(digits: String): Boolean = digits.reversed().mapIndexed { i, c ->
        val n = c - '0'
        if (i % 2 == 0) n else (n * 2).let { if (it > 9) it - 9 else it }
    }.sum() % 10 == 0

    /** What follows a label and `:`, `=` or "is". */
    private fun labels(line: String, under: Under): String {
        if (!LABEL_HINT.containsMatchIn(line)) return line
        val out = StringBuilder()
        var from = 0
        while (true) {
            val mark = MARK.find(line, from) ?: break
            val after = mark.range.last + 1
            val label = isLabelEnd(line.substring(maxOf(0, mark.range.first - LABEL_REACH), mark.range.first))
            if (!label) {
                out.append(line, from, after)
                from = after
                continue
            }
            var start = after
            while (start < line.length && (line[start].isWhitespace() || line[start] in OPENING)) start++
            if (start >= line.length) {
                under.value = true
                break
            }
            val sign = mark.value.trim() in SIGNS
            val end = valueEnd(line, start, quote = line[start - 1].takeIf { it in QUOTES }, wholeLine = sign, seed = SEED.containsMatchIn(line.substring(0, mark.range.first)))
            val value = line.substring(start, end)
            val secret = value.isNotBlank() && DOT !in value && if (sign) value.length >= MIN_AFTER_SIGN && !isNothing(value) else looksChosen(value, says = mark.value.trim().lowercase() in SAYS, last = line.substring(end).trim(*SENTENCE, *WRAPPING).isEmpty())
            out.append(line, from, start).append(if (secret) hide(value) else value)
            from = end
        }
        return out.append(line, from, line.length).toString()
    }

    /** Where the value starting at [start] ends: at its quote, or after a few words at the line's end, or else after its first word. */
    private fun valueEnd(line: String, start: Int, quote: Char?, wholeLine: Boolean, seed: Boolean): Int {
        if (quote != null) line.indexOf(quote, start).let { if (it > start) return it }
        val word = line.indexOfFirst(start) { it.isWhitespace() || it == '|' || it == '<' }
        val rest = line.length - line.takeLastWhile { it.isWhitespace() || it in CLOSING }.length
        if (seed && rest > start) return rest
        val next = MARK.find(line, start)?.takeIf { it.value.trim() in SIGNS }
        if (wholeLine && next == null && rest > start && line.substring(start, rest).trim().split(' ').size <= MAX_WORDS) return rest
        return trimEnd(line, start, word)
    }

    private fun trimEnd(line: String, start: Int, end: Int): Int {
        var at = end
        while (at > start + 1 && line[at - 1] in SENTENCE) at--
        return at
    }

    private inline fun String.indexOfFirst(from: Int, test: (Char) -> Boolean): Int {
        for (i in from until length) if (test(this[i])) return i
        return length
    }

    /** After "is", a word that says something of the password is not the password. One of letters only has to be the [last] and come after a word that [says] what it is. */
    private fun looksChosen(value: String, says: Boolean, last: Boolean): Boolean =
        value.length >= MIN_AFTER_SIGN && value.lowercase().trim(*SENTENCE) !in PLAIN_WORDS && (value.any { !it.isLetter() && it != '-' && it != '\'' && it != '’' } || says && last && value.length >= MIN_WORD)

    private fun isNothing(value: String): Boolean = value.lowercase().trim(*SENTENCE, *WRAPPING) in NOTHING

    /** The person's one-word answer to a bot that asked for a password or a code. */
    private fun answerOf(message: JsonObject, before: JsonObject?): String? {
        if (before == null || role(message) != "user" || role(before) != "bot") return null
        val asked = words(before).takeLast(MAX_ASKED)
        if (!LABEL_HINT.containsMatchIn(asked) || !ANY_LABEL.containsMatchIn(asked) || !ASKING.containsMatchIn(asked)) return null
        val answer = words(message).trim()
        return answer.takeIf(::mayAnswer)?.also { found += it }
    }

    private fun role(message: JsonObject): String? = (message["role"] as? JsonPrimitive)?.content

    private fun words(message: JsonObject): String = (message["blocks"] as? JsonArray).orEmpty().mapNotNull { ((it as? JsonObject)?.get("text") as? JsonPrimitive)?.content }.joinToString("\n")

    companion object {
        private const val DOT = '•'
        private const val MIN_TEXT = 4
        private const val MIN_TOKEN = 12
        private const val MIN_NUMBER = 3
        private const val MIN_AFTER_SIGN = 3
        private const val MIN_WORD = 6
        private const val MIN_REMEMBERED = 6
        private const val MAX_REMEMBERED = 4_096
        private const val MAX_FOUND = 200
        private const val MAX_WORDS = 7
        private const val MAX_WORDS_UNDER = 3
        private const val MAX_ASKED = 600
        private const val LABEL_REACH = 60

        /** Up to this long a secret is as wide as any other, so its length does not tell. A longer one, a key, keeps its room on the page. */
        private const val SHORT = 24
        private const val SHORT_DOTS = 8

        private val WRAPPING = charArrayOf('*', '_', '`', '"', '\'', '“', '”', '‘', '’', ' ', '\t', '\r')
        private val SENTENCE = charArrayOf('.', ',', ';', '!', '?', ')', ']', '}', '"', '\'', '`', '*', '”', '’')
        private const val OPENING = "*_`\"'“‘(["
        private const val CLOSING = "*_`\"'”’)],;"
        private const val QUOTES = "\"'`"
        private val SIGNS = setOf(":", "=", "：", "=>", "->", "→")

        /** The fields of a row that name it, and those that hold its value. */
        private val NAMES = listOf("k", "label", "name", "key", "field")
        private val VALUES = setOf("v", "value", "answer", "before", "after", "shown")

        /** Fields of the server's own, which hold no words of anyone's. */
        private val OWN = setOf("id", "kind", "role", "seq", "status", "type", "color", "mimeType", "avatarSet", "image", "k", "key", "field", "emoji", "trigger", "timezone", "locale", "provider")

        private fun isOwnField(key: String) = key in OWN || key.endsWith("Id") || key.endsWith("Ids") || key.endsWith("At")

        private val TOKEN_STARTS = listOf(
            "sk-", "sk_", "rk_", "ghp_", "gho_", "ghu_", "ghs_", "ghr_", "github_pat_", "glpat-", "xox", "xapp-", "AKIA", "ASIA", "AIza", "ya29.", "GOCSPX-", "eyJ", "SG.", "hf_",
            "npm_", "pypi-", "dop_v1_", "shpat_", "shpss_", "whsec_", "gsk_", "xai-", "pplx-", "r8_", "lin_api_", "ntn_", "secret_", "tskey-", "dckr_pat_", "sq0", "AGE-SECRET-KEY-",
            "sbp_", "key-", "AA", "earer ", "asic ", "hvs.",
        )
        private val TOKEN = Regex(
            """\b(?:sk|rk)[-_][A-Za-z0-9_-]{16,}|\bgh[pousr]_[A-Za-z0-9]{20,}|\bgithub_pat_[A-Za-z0-9_]{20,}|\bglpat-[A-Za-z0-9_-]{16,}|\bxox[a-z]-[A-Za-z0-9-]{10,}|\bxapp-[A-Za-z0-9-]{10,}""" +
                """|\bA[KS]IA[A-Z0-9]{16}\b|\bAIza[A-Za-z0-9_-]{30,}|\bya29\.[A-Za-z0-9_-]{20,}|\bGOCSPX-[A-Za-z0-9_-]{20,}|\beyJ[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{8,}(?:\.[A-Za-z0-9_-]*)?""" +
                """|\bSG\.[A-Za-z0-9_-]{16,}\.[A-Za-z0-9_-]{16,}|\b(?:hf|npm|gsk|r8|ntn|sbp|secret)_[A-Za-z0-9]{20,}|\bpypi-[A-Za-z0-9_-]{20,}|\bdop_v1_[a-f0-9]{32,}|\bshp(?:at|ss|ca|pa)_[A-Za-z0-9]{20,}""" +
                """|\bwhsec_[A-Za-z0-9+/=]{16,}|\b(?:xai|pplx|tskey|key)-(?=[A-Za-z-]*\d)[A-Za-z0-9-]{20,}|\blin_api_[A-Za-z0-9]{20,}|\bdckr_pat_[A-Za-z0-9_-]{20,}|\bsq0[a-z]{3}-[A-Za-z0-9_-]{20,}""" +
                """|\bAGE-SECRET-KEY-[A-Z0-9]{20,}|\bhvs\.[A-Za-z0-9_-]{20,}|\b\d{8,10}:AA[A-Za-z0-9_-]{30,}|(?<=[Bb]earer )[A-Za-z0-9._~+/=-]{16,}|(?<=[Bb]asic )(?=[A-Za-z]*[0-9+/=])[A-Za-z0-9+/=]{16,}""",
        )
        private val CARD = Regex("""(?<![\d.])\d(?:[ -]?\d){12,18}(?![\d.])""")
        private val LOGIN = Regex("""(://[^\s/:@]{0,200}:)([^\s/@]{1,400})@""")
        private val PARAMETER = Regex("""([?&#])([A-Za-z0-9_.-]{1,60})=([^\s&#)"'<>\]]{4,})""")
        private val PARAMETERS = setOf("key", "sig", "signature", "code", "auth", "x-amz-signature", "x-amz-credential", "x-amz-security-token", "x-goog-signature", "ticket", "session", "jwt", "otp")

        /** Words that end a label. They come after a boundary or as the end of a name such as `DB_PASSWORD` or `clientSecret`. */
        private const val LABEL =
            """(?:pass(?:word|wd|phrase|code)s?|pwd|p/w|passkey|pin(?:[ _-]?(?:code|number|no\.?))?|otp|tac|cvv2?|cvc|secrets?|credentials?""" +
                """|(?:one[ -]?time|verification|security|access|login|log[ -]in|sign[ -]?in|auth(?:entication|orization|orisation)?|confirmation|recovery|backup|2fa|mfa|activation|unlock)[ _-]?(?:codes?|keys?|tokens?|secrets?|pins?)""" +
                """|(?:api|secret|private|client|refresh|bearer|session|webhook|signing|encryption|service|app|bot|deploy|personal access|ssh|master|account)[ _-]?(?:api[ _-]?)?(?:keys?|tokens?|secrets?)|token|jwt""" +
                """|connection[ _-]?string|(?:seed|recovery|backup|mnemonic|secret)[ _-]?(?:phrase|words)|mnemonic""" +
                """|kata[ -]?(?:laluan|sandi|kunci)|frasa (?:laluan|pemulihan|benih|rahsia)|(?:nombor|no\.?|kod)[ -]?pin|rahsia""" +
                """|kod (?:pengesahan|keselamatan|akses|log masuk|sekali guna|pemulihan|sandaran|pengaktifan|laluan|otp|tac)|kunci (?:api|rahsia|peribadi|persendirian|akses|keselamatan|pemulihan))"""

        /** A label at the end of what stands before a sign, with the words that may follow it: "Password for the router". */
        private val LABEL_END = Regex(
            """(?:^|[^\p{L}])""" + LABEL + """(?:[ ](?:for|to|of|untuk|bagi|di|anda|awak|saya|baharu|baru|sementara|semasa)\b[^:=.]{0,30}|[ ]?\([^)]{0,30}\))?["'”’*_`)\]\s]*$""",
            RegexOption.IGNORE_CASE,
        )
        private val WHOLE_LABEL = Regex(
            """^[\s*_`"'“”‘’]*(?:[\p{L}0-9 _./-]{0,40}[^\p{L}])?""" + LABEL + """(?:[ ](?:for|to|of|untuk|bagi|di|anda|awak|baharu|baru|sementara)\b.{0,30}|[ ]?\([^)]{0,30}\))?[\s*_`"'“”‘’:：?]*$""",
            RegexOption.IGNORE_CASE,
        )
        private val CAMEL_END = Regex("""[a-z0-9](?:Password|Passwd|Passphrase|Passcode|Secret|Token|ApiKey|SecretKey|PrivateKey|AccessKey|AuthKey|Credentials?)["'\s]*$""")
        private val ANY_LABEL = Regex("""(?:^|[^\p{L}])""" + LABEL + """(?:$|[^\p{L}])""", RegexOption.IGNORE_CASE)
        private val SEED = Regex("""(?:phrase|words|mnemonic|frasa)""", RegexOption.IGNORE_CASE)

        /** Asked of every line first, as it is quick: whether a label can be in it at all. */
        private val LABEL_HINT = Regex("""pass|pwd|p/w|pin|otp|tac|cvv|cvc|secret|credential|code|key|token|jwt|string|phrase|words|mnemonic|kata|frasa|rahsia|kod|kunci""", RegexOption.IGNORE_CASE)

        /** What stands between a label and its value. */
        private val MARK = Regex("""=>|->|→|[:=：]|\s(?:is now|is|was|are|to|ialah|adalah|iaitu|kepada)\s""", RegexOption.IGNORE_CASE)
        private val SAYS = setOf("is", "is now", "was", "ialah", "adalah", "iaitu")
        private val ASKING = Regex("""\?|\b(?:send|give|tell|type|enter|paste|share|reply|provide|need|what|hantar|beri|berikan|taip|masukkan|tampal|kongsi|balas|perlu|apakah|apa)\b""", RegexOption.IGNORE_CASE)

        private val NOTHING = setOf("none", "n/a", "null", "nil", "true", "false", "yes", "no", "undefined", "empty", "required", "optional", "tiada", "ya", "tidak", "string", "number")

        /** Said of a password, not one. */
        private val PLAIN_WORDS = setOf(
            "required", "wrong", "incorrect", "correct", "invalid", "valid", "expired", "missing", "needed", "optional", "stored", "saved", "hidden", "encrypted", "secure", "changed", "updated", "reset", "rotated",
            "deleted", "removed", "revoked", "working", "different", "similar", "strong", "always", "already", "another", "something", "nothing", "anything", "incomplete", "accepted", "rejected", "denied", "shown",
            "displayed", "generated", "created", "provided", "included", "available", "unavailable", "visible", "sensitive", "private", "secret", "public", "temporary", "permanent", "ending", "about", "still",
            "kept", "never", "being", "going", "ready", "active", "inactive", "enabled", "disabled", "blocked", "locked", "unlocked", "connect", "continue", "access", "sign-in", "sign", "someone", "everyone",
            "diperlukan", "disimpan", "dihantar", "diterima", "ditolak", "dipadam", "dikemas", "ditukar", "sensitif", "tersimpan", "terlalu", "sangat", "untuk", "kepada", "sementara", "sekali", "berbeza", "betul", "salah",
        )

        private fun isLabelEnd(text: String): Boolean = LABEL_HINT.containsMatchIn(text) && (LABEL_END.containsMatchIn(text) || CAMEL_END.containsMatchIn(text))

        /** One word that may be the password or the code somebody asked for. */
        private fun mayAnswer(text: String): Boolean = text.length in MIN_AFTER_SIGN + 1..MAX_REMEMBERED && text.none { it.isWhitespace() } && text.any { !it.isLetter() }

        /**
         * [text], the last message of a chat as its row shows it, as it may be kept. The row does not say
         * what the message answers, so a word that may be a password is left out.
         */
        fun preview(text: String): String = if (mayAnswer(text.trim())) "" else SecretMask().text(text)

        /** Whether [text] as a whole names a secret, as a table's cell or a field's name does. */
        internal fun isLabel(text: String): Boolean =
            text.length <= 80 && LABEL_HINT.containsMatchIn(text) && (WHOLE_LABEL.containsMatchIn(text) || CAMEL_END.containsMatchIn(text))

        internal fun dots(secret: String): String = if (secret.length <= SHORT) DOT.toString().repeat(SHORT_DOTS) else covered(secret)

        /** As many dots, on as many lines. */
        private fun covered(secret: String): String = secret.map { if (it == '\n' || it == '\r') it else DOT }.joinToString("")
    }
}
