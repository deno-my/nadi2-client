package com.nadi2.client.computer.live

import java.text.Normalizer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The words of `buying-words.json`, which the server's check shares. How each is written there is explained in it. */
internal object BuyingWords {
    private val INVISIBLE = Regex("[\\p{Cf}\\p{Mn}&&[\\u00AD\\u034F\\u061C\\u200B-\\u200F\\u202A-\\u202E\\u2060-\\u2069\\uFE00-\\uFE0F\\uFEFF]]")
    private val SPACES = Regex("[\\s\\p{Z}\\p{Cc}]+")

    private val lists: JsonObject = checkNotNull(javaClass.getResourceAsStream("/live/buying-words.json")) { "The buying words are missing" }
        .use { Json.parseToJsonElement(it.readBytes().decodeToString()).jsonObject }

    val buys = Words("buys")
    val harmless = Words("harmless")
    val shop = Words("shop")
    val total = Words("total")
    val notTotal = Words("notTotal")
    val seller = Words("seller")
    val search = Words("search")

    /** As a person sees it: without case, invisible letters and other forms of the same letter. */
    fun plain(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFKC).replace(INVISIBLE, "").replace(SPACES, " ").trim().lowercase()

    /** The languages of a list, for its test. */
    fun languages(list: String): Set<String> = lists.getValue(list).jsonObject.keys

    class Words(list: String) {
        private val pattern = Regex(lists.getValue(list).jsonObject.values.flatMap { it.jsonArray }.joinToString("|") { pattern(it.jsonPrimitive.content) })

        operator fun contains(text: String): Boolean = pattern.containsMatchIn(plain(text))

        /** [text] after the word it begins with, or null when it does not. */
        fun after(text: String): String? = pattern.find(plain(text))?.let { text.trim().drop(it.value.length).trim(' ', ':', '：') }
    }

    private fun pattern(entry: String): String {
        val word = plain(entry.trimStart('^', '='))
        val escaped = Regex.escape(word)
        // Other scripts write words together, or add to them.
        val inside = if (word.all { !it.isLetter() || Character.UnicodeScript.of(it.code) == Character.UnicodeScript.LATIN }) "(?<![\\p{L}\\p{N}])$escaped(?![\\p{L}\\p{N}])" else escaped
        return when (entry.first()) {
            '=' -> "^\\P{L}*$escaped\\P{L}*$"
            '^' -> "^[^\\p{L}\\p{N}]*$inside"
            else -> inside
        }
    }
}
