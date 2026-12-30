package com.nadi2.client.data.calls

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

class SpokenWordsTest {
    private val clock = TestTimeSource()
    private val memory = SpokenMemory(clock)
    private val spoken = "I'm here and hearing you…"

    private fun echo(heard: String, spoken: String) = SpokenMemory(clock).run {
        remember(spoken)
        isEcho(heard)
    }

    @Test
    fun wordsAreComparedPlainly() {
        assertEquals(listOf("i", "am", "sure", "it", "is", "not", "manana"), wordsOf("I’m sure… it's not, MAÑANA!"))
        assertEquals(listOf("do", "not", "rozlacz", "sie"), wordsOf("don't 'rozłącz' się"))
    }

    @Test
    fun theBotsOwnVoiceIsKnown() {
        for (heard in listOf("I am here in", "hey I am here and here")) assertTrue(echo(heard, spoken), heard)
        for (heard in listOf("what should we do next", "I am not sure you are hearing me so let me say the whole thing again from the top", "I am here what about that")) assertFalse(echo(heard, spoken), heard)
        assertFalse(memory.isEcho("I am here in"))
    }

    @Test
    fun twoWordsAreAnEchoOnlySideBySideAndOneNever() {
        val newspaper = "Happy to, but I'm not sure which newspaper you mean"
        assertTrue(echo("happy to", newspaper))
        assertTrue(echo("tell me", "…just tell me the client…"))
        assertTrue(echo("new project", "…tell me which new project you meant…"))
        for (heard in listOf("hello there", "yes", "happy sure")) assertFalse(echo(heard, newspaper), heard)
    }

    @Test
    fun anEchoCanComeFromEarlierAndAcrossSentences() {
        memory.remember("Okay, give me a second")
        clock += 1.seconds
        memory.remember("I am checking the deploy now")
        assertTrue(memory.isEcho("a second I am checking"))
        assertTrue(memory.isEcho("okay give me a"))
        assertFalse(memory.isEcho("what should we do next"))
    }

    @Test
    fun whatWasSaidIsForgottenAfterAWhile() {
        memory.remember(spoken)
        clock += 14.seconds
        assertTrue(memory.isEcho("hey I am here and here"))
        clock += 2.seconds
        assertFalse(memory.isEcho("hey I am here and here"))
        memory.remember(spoken)
        memory.clear()
        assertFalse(memory.isEcho("hey I am here and here"))
    }

    @Test
    fun aGoodbyeEndsTheCall() {
        val goodbyes = listOf(
            "That's all", "ok thanks, bye!", "Goodbye", "that'll be all for now", "hang up", "End the call.", "alright, I'm done, thanks", "see you",
            "Chao", "ok gracias, adiós!", "Eso es todo por hoy", "bueno, nos vemos", "¡Hasta mañana!", "listo, eso sería todo, muchas gracias", "termina la llamada",
            "Do widzenia!", "Dobra, dzięki, to wszystko na dziś.", "Ok, na razie", "Rozłącz się", "Zakończ rozmowę.", "To wszystko, kończymy.", "Skończmy na tym.",
            "Rozłączę.", "Dobra, rozłącz się proszę.", "Dzięki, to na tyle, możesz kończyć.", "Okay, you can hang up, bye.", "i rozłącz się", "Dzięki i do widzenia.",
            "and hang up, please", "Thanks and goodbye!", "y cuelga", "Gracias y adiós.",
        )
        for (text in goodbyes) assertTrue(isGoodbye(text), text)
    }

    @Test
    fun whatOnlySoundsLikeAGoodbyeDoesNot() {
        val others = listOf(
            "bye the way, can you check the deploy", "that's all wrong, redo it", "tell me about goodbye songs", "I'm done with the draft, what's next", "",
            "before we wrap up that's all I had on the deploy today", "dile adiós al cliente", "eso es todo lo que sé del deploy", "chao no, espera, revisa los logs",
            "¿Eso es todo?", "¿Nada más?", "That's all?", "to wszystko źle, popraw to", "powiedz Ani do widzenia", "zakończ rozmowę z klientem mailem",
            "możesz kończyć ten raport", "nie rozłączaj się jeszcze", "i nie rozłączaj się", "rozłącz się i", "i rozłącz się z klientem", "zadzwoń do Ani i rozłącz się",
            "i dzięki", "call her and hang up", "dile adiós y cuelga", "To wszystko?", "dobra, na dziś wystarczy maili, a co jutro", "dzięki", "¿", "¿adiós",
        )
        for (text in others) assertFalse(isGoodbye(text), text)
    }
}
