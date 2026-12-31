package com.nadi2.client.data.calls

import com.nadi2.client.data.thread.LiveRun
import com.nadi2.client.data.thread.ThreadStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

class ReplySpeechTest {
    private val speech = ReplySpeech()
    private var run = LiveRun("run-1")

    private fun progress(vararg fields: Pair<String, Any>): String {
        run = ThreadStore.progressed(run, JsonObject(fields.associate { (name, value) -> name to if (value is Boolean) JsonPrimitive(value) else JsonPrimitive(value.toString()) }))
        return speech.take(run)
    }

    /** The first text of a try replaces what was there, and later ones add to it. */
    private fun writes(text: String) = progress("text" to text, "streaming" to true, "shown" to true)
    private fun adds(text: String) = progress("delta" to text, "streaming" to true, "shown" to true)

    private fun usesTool(): String {
        run = run.wentOnToStep()
        return speech.take(run)
    }

    /** The server saves what was written as a message, which takes the place of the text. */
    private fun saves(text: String): String {
        run = run.copy(text = "", textAtStep = 0)
        return speech.finish("run-1", text)
    }

    @Test
    fun eachSentenceIsSaidOnceWhenItIsFinished() {
        assertEquals("", writes("Booked for Fri"))
        assertEquals("Booked for Friday.", adds("day. The ho"))
        assertEquals("", adds("tel is near the station. "))
        assertEquals("The hotel is near the station.", adds("Any"))
        assertEquals("", speech.take(run))
    }

    @Test
    fun textThatThePersonMayNeverReadIsNotSaid() {
        assertEquals("", progress("text" to "Booked for Friday. The hotel", "streaming" to true))
        assertEquals("", progress("delta" to " is close. Bye", "streaming" to true, "shown" to true))
        assertEquals("**Booked** for Friday. The hotel is close.", saves("**Booked** for Friday. The hotel is close."))
    }

    @Test
    fun aToolInTheMiddleOfASentenceHoldsIt() {
        assertEquals("", writes("Booked for Fri"))
        assertEquals("", usesTool())
        assertEquals("", progress("activity" to true, "text" to "Searching the web. Reading a page."))
        assertEquals("Booked for Friday.", adds("day."))
    }

    @Test
    fun aSentenceTheReplyRepeatsIsSaidAgain() {
        assertEquals("Yes. Two rooms. Yes.", writes("Yes. Two rooms. Yes. And"))
    }

    @Test
    fun aSecondTrySaysOnlyWhatIsNew() {
        assertEquals("Checking the logs.", writes("Checking the logs. They"))
        assertEquals("", writes("Checking"))
        assertEquals("They look clean.", writes("Checking the logs. They look clean. Done"))
    }

    @Test
    fun textBeforeAStepIsSaidToItsEnd() {
        assertEquals("Your flight leaves at nine.", writes("Your flight leaves at nine. I will book"))
        assertEquals("", adds(" the taxi now."))
        assertEquals("I will book the taxi now.", saves("Your flight leaves at nine. I will book the taxi now."))
        assertEquals("The taxi is booked.", writes("The taxi is booked. It arrives at"))
        assertEquals("", adds(" eight."))
        assertEquals("It arrives at eight.", saves("The taxi is booked. It arrives at eight."))
    }

    @Test
    fun textThatBecomesANoteIsSaidToItsEnd() {
        writes("Your flight leaves at nine. I will book the taxi now.")
        assertEquals("I will book the taxi now.", usesTool())
        assertEquals("", progress("reset" to true, "text" to "Your flight leaves at nine.", "activity" to true))
        assertEquals("The taxi is booked.", writes("The taxi is booked. It"))
    }

    @Test
    fun aLaterPartThatStartsAlikeIsSaidWholeAndARewriteIsNot() {
        assertEquals("Sure.", writes("Sure. Opening"))
        assertEquals("Opening the report.", saves("Sure. Opening the report."))
        assertEquals("Sure. Totals are in.", writes("Sure. Totals are in. March"))
        saves("Sure. Totals are in. March is next.")
        writes("Let me check. Done with A.")
        assertEquals("Done with A.", usesTool())
        progress("reset" to true, "text" to "Done with A.", "activity" to true)
        assertEquals("It passed.", writes("Let me check. It passed. And"))
    }

    @Test
    fun theSavedReplyLeavesItsUnsaidEnd() {
        writes("Booked for Friday. The hotel is near")
        assertEquals("The hotel is near the station.", saves("Booked for Friday.\n\nThe hotel is near the station."))
        writes("Booked for Friday. All set. Bye")
        assertEquals("", saves("**Booked** for Friday. All set."))
        writes("Booked for Friday. All set")
        assertEquals("All set.\n\nI also saved the receipt.", saves("Booked for Friday. All set.\n\nI also saved the receipt."))
        writes("I booked the room. The invite is sent")
        assertEquals("The invite is sent. Done.", saves("I booked the room. The invite is sent. Done."))
    }

    @Test
    fun aSentenceSavedDifferentlyOrALineBetweenIsPassedOver() {
        writes("Saved the key [redacted]. All set. Any")
        assertEquals("Anything else?", saves("Saved the key ••••. All set. Anything else?"))
        writes("Found it. It is sunny. Any")
        assertEquals("Anything else?", saves("Found it.\nWeb search\nIt is sunny. Anything else?"))
        // The same words far on in another text are not what was said.
        writes("Done. Next")
        assertEquals("The room is booked. The taxi too. Done.", saves("The room is booked. The taxi too. Done."))
    }

    @Test
    fun aQuestionAndWhatFollowsItsAnswerAreSaidWhole() {
        assertEquals("I need one thing.", writes("I need one thing. Which"))
        assertEquals("Which account should I use?", saves("Which account should I use?"))
        assertEquals("Using the work account. I need one thing.", writes("Using the work account. I need one thing. More"))
    }

    @Test
    fun aReplyWhoseVoiceFailedIsSaidWholeOnceItIsSaved() {
        assertEquals("Booked for Friday.", writes("Booked for Friday. The ho"))
        speech.forget("run-1")
        assertEquals("", adds("tel is close. Any"))
        assertEquals("Booked for Friday. The hotel is close. Anything else?", saves("Booked for Friday. The hotel is close. Anything else?"))
    }

    @Test
    fun anotherReplyDoesNotTouchThisOne() {
        writes("Booked for Friday. The")
        assertEquals("Earlier reply.", speech.finish("run-0", "Earlier reply."))
        assertEquals("First.", speech.take(LiveRun("run-2", text = "First. Next", shown = true)))
        assertEquals("The hotel is close.", adds(" hotel is close. Bye"))
    }

    @Test
    fun aLongTextWaitsForTheSavedReply() {
        val long = "word ".repeat(30).trim() + "."
        assertEquals("Short one. $long", writes("Short one. $long $long After"))
        assertEquals("", adds(" that. Then"))
        assertEquals("$long After that. Then the end.", saves("Short one. $long $long After that. Then the end."))
    }

    @Test
    fun sentencesAreCutWhereAPersonWouldPause() {
        fun cut(text: String) = sentencesOf(text).map { text.substring(it.from, it.to) }
        assertEquals(listOf("It is 3.5 km, e.g. by bus.", "Go!"), cut("It is 3.5 km, e.g. by bus. Go!"))
        assertEquals(listOf("ask dr. lim at 9 a.m. or later.", "she knows.", "ok"), cut("ask dr. lim at 9 a.m. or later. she knows. ok"))
        assertEquals(listOf("1. Pack.", "2. Leave"), cut("1. Pack.\n2. Leave"))
        assertEquals(listOf("\"Yes.\"", "She left."), cut("\"Yes.\" She left. —"))
        assertEquals(listOf("好。", "再见"), cut("好。再见"))
    }

    @Test
    fun codeWaitsForTheSavedReply() {
        assertEquals("Run this.", writes("Run this.\n```\nls -l\n```\nThat is all. Bye"))
        assertEquals("", adds(" now. And"))
    }
}
