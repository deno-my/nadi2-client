package com.nadi2.client.data.thread

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Which answered permissions shrink to one line, and how that line is titled, as in the current Nadi2 app. */
class SettledApprovalTest {
    private fun ask(json: String) = askPart(Json.parseToJsonElement(json).jsonObject)!!

    private val actions = """"actions":[{"id":"allow","label":"Allow once"},{"id":"always","label":"Always allow github.com"},{"id":"deny","label":"Deny"}]"""

    @Test
    fun anAnsweredApprovalSettlesAndAPendingOneDoesNot() {
        assertTrue(ask("""{"kind":"ask","approvalEffectId":"e","text":"Fetch github.com?","detail":"https://github.com/x","site":"github.com","status":"answered","answer":"always",$actions}""").isSettled)
        assertFalse(ask("""{"kind":"ask","approvalEffectId":"e","text":"Fetch github.com?","status":"pending",$actions}""").isSettled)
    }

    @Test
    fun aDraftARoutineChangeAPurchaseAndAnInstructionsChangeKeepTheirCards() {
        val answered = """"approvalEffectId":"e","status":"answered","answer":"allow",$actions"""
        assertFalse(ask("""{"kind":"ask","text":"Send it?",$answered,"outgoingDraft":{"source":"Gmail","values":{"kind":"email","to":"a@example.test","body":"Hi"}}}""").isSettled)
        assertFalse(ask("""{"kind":"ask","text":"Change the routine?",$answered,"routineUpdate":{"changes":[{"field":"name","before":"A","after":"B"}]}}""").isSettled)
        assertFalse(ask("""{"kind":"ask","text":"Buy it?",$answered,"receipt":{"items":[{"name":"Kettle","amount":"RM 80"}]}}""").isSettled)
        assertFalse(ask("""{"kind":"ask","text":"Update instructions?",$answered,"instructionUpdate":{"botId":"b","before":"a","after":"b","reason":"r"}}""").isSettled)
        // A question that is not a permission is not a permission line.
        assertFalse(ask("""{"kind":"ask","text":"Which?","status":"answered","answer":"a","actions":[{"id":"a","label":"A"}]}""").isSettled)
    }

    @Test
    fun theTitleDropsAllowAndTheQuestionMark() {
        assertEquals("Fetch github.com", settledApprovalTitle("Fetch github.com?"))
        assertEquals("Write file", settledApprovalTitle("Allow Write file?"))
        assertEquals("Run on your computer", settledApprovalTitle("  Run on your computer? "))
    }

    @Test
    fun decodesMarkdownEscapesInSettledApprovalTitles() {
        val ask = ask("""{"kind":"ask","approvalEffectId":"e","text":"Use Foo\\_Bar\\*app on your computer?","status":"answered","answer":"allow","actions":[{"id":"allow","label":"Allow in this space"},{"id":"deny","label":"Deny"}]}""")
        assertEquals("Use Foo_Bar*app on your computer", settledApprovalTitle(ask.text))
    }

    @Test
    fun aNameInBoldIsPlainInSettledApprovalTitles() {
        val ask = ask("""{"kind":"ask","approvalEffectId":"e","text":"Allow **Star\\*Lab** to read it?","status":"answered","answer":"allow",$actions}""")
        assertEquals("Star*Lab to read it", settledApprovalTitle(ask.text))
    }

    @Test
    fun aNoACancelAndAnExpiryAreNotAccepted() {
        val base = """"approvalEffectId":"e","text":"Run on your computer?","status":"answered""""
        assertTrue(ask("""{"kind":"ask",$base,"answer":"allow",$actions}""").accepted)
        assertFalse(ask("""{"kind":"ask",$base,"answer":"deny",$actions}""").accepted)
        assertFalse(ask("""{"kind":"ask",$base,"answer":"allow","expired":true,$actions}""").accepted)
        assertFalse(ask("""{"kind":"ask",$base,"answer":"deny","actions":[{"id":"allow","label":"Allow once"},{"id":"deny","label":"Cancel","outcome":"cancelled"}]}""").accepted)
    }
}
