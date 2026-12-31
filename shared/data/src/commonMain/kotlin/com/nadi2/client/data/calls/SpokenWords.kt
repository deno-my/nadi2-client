package com.nadi2.client.data.calls

import kotlin.time.ComparableTimeMark
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** [text] as plain words to compare: small letters without accents, and short forms written out. */
internal fun wordsOf(text: String): List<String> = buildList {
    val word = StringBuilder()
    fun end() {
        if (word.isEmpty()) return
        val said = word.toString().trim('\'')
        word.clear()
        val short = SHORT_FORMS.entries.firstOrNull { said.endsWith(it.key) && said.length > it.key.length }
        if (short == null) {
            if (said.isNotEmpty()) add(said)
        } else {
            add(said.removeSuffix(short.key))
            add(short.value)
        }
    }
    for (char in text.lowercase()) {
        when {
            char == '\'' || char == '’' -> word.append('\'')
            char.isLetterOrDigit() -> word.append(PLAIN[char] ?: char)
            else -> end()
        }
    }
    end()
}

private val SHORT_FORMS = mapOf("n't" to "not", "'m" to "am", "'re" to "are", "'ll" to "will", "'ve" to "have", "'s" to "is")

private val PLAIN = "áàâãäåąćçčéèêëęíìîïłńñóòôõöśšúùûüýźżž".zip("aaaaaaaccceeeeeiiiilnnooooossuuuuyzzz").toMap()

/**
 * What the bot said aloud lately. The microphone can hear the loudspeaker, and those words must not
 * come back to the bot as if the person had said them.
 */
class SpokenMemory(private val time: TimeSource.WithComparableMarks = TimeSource.Monotonic) {
    private class Said(val words: List<String>, val at: ComparableTimeMark)

    private val said = ArrayDeque<Said>()

    fun remember(text: String) {
        forgetOld()
        said += Said(wordsOf(text), time.markNow())
    }

    fun clear() = said.clear()

    /** Whether [heard] is the bot's own voice. It can start in one sentence and go on in the next. */
    fun isEcho(heard: String): Boolean {
        forgetOld()
        return isEchoOf(wordsOf(heard), said.flatMap { it.words })
    }

    private fun forgetOld() {
        while (said.firstOrNull()?.let { it.at.elapsedNow() > KEPT } == true) said.removeFirst()
    }

    internal companion object {
        private val KEPT = 15.seconds
        private const val MOST_SHARED = 0.6

        /**
         * One word is never an echo, as "yes" is the shortest answer. Two are one where they stand side by
         * side in what was [spoken]. More are one when most of them are in it.
         */
        fun isEchoOf(heard: List<String>, spoken: List<String>): Boolean = when (heard.size) {
            0, 1 -> false
            2 -> spoken.windowed(2).any { it == heard }
            else -> spoken.toSet().let { known -> heard.count { it in known } >= heard.size * MOST_SHARED }
        }
    }
}

/**
 * Whether the person ends the call with [text]: a goodbye, with nothing else in it than politeness.
 * "Call her and hang up" is work for the bot, and a question is no goodbye.
 */
fun isGoodbye(text: String): Boolean {
    if (text.any { it == '?' || it == '¿' || it == '？' }) return false
    val words = wordsOf(text)
    var at = 0
    var goodbye = false
    var joined = false
    while (at < words.size) {
        val left = words.subList(at, words.size)
        val bye = GOODBYES.longestAt(left)
        val more = POLITE.longestAt(left)
        joined = bye == 0 && more == 0 && left.first() in JOINING
        if (bye == 0 && more == 0 && !joined) return false
        if (bye >= more && bye > 0) goodbye = true
        at += maxOf(bye, more, 1)
    }
    // Cut off after "and": there was more to come.
    return goodbye && !joined
}

private fun Map<String, List<List<String>>>.longestAt(words: List<String>): Int =
    this[words.first()].orEmpty().filter { it.size <= words.size && words.subList(0, it.size) == it }.maxOfOrNull { it.size } ?: 0

private fun phrases(vararg lines: String): Map<String, List<List<String>>> = lines.flatMap { it.split(',') }.map { wordsOf(it) }.groupBy { it.first() }

private val GOODBYES = phrases(
    "bye, bye bye, goodbye, good bye, that's all, that is it, that'll be all, that will be it, hang up, you can hang up, please hang up",
    "end the call, end this call, you can end the call, I'm done, we're done, see you, see you later, see you soon, see you tomorrow",
    "talk to you later, talk later, talk soon, talk to you soon, good night",
    "chao, chau, adiós, eso es todo, eso sería todo, es todo, nada más, nos vemos, hasta luego, hasta mañana, hasta pronto",
    "cuelga, puedes colgar, termina la llamada, puedes terminar la llamada, corta la llamada, hablamos luego",
    "do widzenia, do usłyszenia, do zobaczenia, na razie, pa, pa pa, to wszystko, to tyle, to na tyle, rozłącz się, możesz się rozłączyć",
    "rozłączę, rozłączę się, rozłączam się, zakończ rozmowę, zakończ połączenie, kończymy, skończmy, skończmy na tym, możesz kończyć",
)

private val POLITE = phrases(
    "ok, okay, alright, all right, right, great, perfect, cool, good, fine, well, so, then, now, thanks, thank you, thanks a lot, thank you very much",
    "thanks so much, please, for now, for today, have a good day, have a nice day, take care, no",
    "gracias, muchas gracias, bueno, buenas noches, listo, vale, perfecto, pues, por hoy, por ahora, por favor",
    "dobra, dobrze, dzięki, dziękuję, wielkie dzięki, świetnie, super, jasne, proszę, na dziś, na dzisiaj, na teraz, miłego dnia",
)

private val JOINING = setOf("and", "y", "i", "e")
