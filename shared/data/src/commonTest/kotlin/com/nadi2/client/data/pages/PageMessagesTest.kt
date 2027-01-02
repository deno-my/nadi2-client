package com.nadi2.client.data.pages

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

/** Pages are not trusted: what they say is checked field by field, and nothing acts without the person. */
class PageMessagesTest {
    private val reader = PageMessageReader("secret")

    private fun say(fields: String, gesture: String? = "1", pass: String = "secret", from: PageMessageReader = PageMessageReader("secret")): HeardFromPage? =
        from.read("""{"pass":"$pass",$fields${gesture?.let { ",\"gesture\":$it" }.orEmpty()}}""")

    @Test
    fun readsWhatAPageMaySay() {
        assertEquals(PageMessage.RunRoutine("r_1"), say(""""type":"nadi2-page:run-routine","id":"r_1"""")?.message)
        assertEquals(PageMessage.Ask("a", "How far?"), say(""""type":"nadi2-page:ask","id":"a","text":"  How far? """")?.message)
        assertEquals(PageMessage.Copy("a", " x "), say(""""type":"nadi2-page:copy","id":"a","text":" x """")?.message)
        assertEquals(PageMessage.Reply("Book it now"), say(""""type":"nadi2-page:reply","text":" Book\n it\tnow """")?.message)
        assertEquals(PageMessage.OpenLink("https://example.com/a?b#c"), say(""""type":"nadi2-page:open-link","url":"https://example.com/a?b#c"""")?.message)
        val passage = PagePassage("Walk", PageSection("Saturday", 1))
        assertEquals(PageMessage.Quote(passage), say(""""type":"nadi2-page:quote","text":" Walk ","section":"Saturday","sectionOccurrence":1""")?.message)
        assertEquals(PageMessage.Comment(passage.copy(section = PageSection("Saturday"))), say(""""type":"nadi2-page:comment","text":"Walk","section":"Saturday"""")?.message)
    }

    @Test
    fun onlyTheAppsOwnFrameIsHeard() {
        val routine = """"type":"nadi2-page:run-routine","id":"r""""
        assertNull(say(routine, pass = "guess"))
        assertNull(say(routine, pass = ""))
        assertNull(reader.read("""{$routine,"gesture":1}"""))
        assertNull(PageMessageReader("").read("""{"pass":"",$routine,"gesture":1}"""), "a reader without a pass hears nothing")
        assertNull(reader.read("""{"pass":["secret"],$routine}"""))
    }

    @Test
    fun oneTapAllowsOneAct() {
        val routine = """"type":"nadi2-page:run-routine","id":"r""""
        val reply = """"type":"nadi2-page:reply","text":"Yes""""
        assertTrue(say(routine, "1", from = reader)!!.allowed)
        assertFalse(say(reply, "1", from = reader)!!.allowed, "the same tap again")
        assertTrue(say(reply, "2", from = reader)!!.allowed)
        assertFalse(say(routine, "1", from = reader)!!.allowed, "an earlier tap")
        for (none in listOf(null, "null", "true", "\"9\"", "9.5", "{}", "[3]", "0", "-4", "99999999999999999999")) {
            assertFalse(say(routine, none)!!.allowed, "gesture $none")
        }
    }

    @Test
    fun readingAndSavingNeedNoTap() {
        assertTrue(say(""""type":"nadi2-page:source-fetch","id":"weather"""", null)!!.allowed)
        assertTrue(say(""""type":"nadi2-page:state","values":{"a":true}""", null)!!.allowed)
    }

    private fun board(fields: String, gesture: String? = null, from: PageMessageReader = PageMessageReader("secret")) = say(""""type":"nadi2-page:list",$fields""", gesture, from = from)

    @Test
    fun aBoardIsReadAndChangedAsTheServerTakesIt() {
        assertEquals(PageMessage.Records("1", "deals", RecordsAsk.Read(null)), board(""""id":"1","source":"deals","read":{}""")?.message)
        assertEquals(PageMessage.Records("1", "deals", RecordsAsk.Read("c2")), board(""""id":"1","source":"deals","read":{"cursor":"c2"},"pageId":"p9"""")?.message)
        for (change in listOf(
            """{"kind":"create","clientNonce":"12345678","values":{"a":[1,"x"],"b":null}}""", """{"kind":"update","recordId":"r","values":{}}""",
            """{"kind":"delete","recordId":"r"}""", """{"kind":"restore","recordId":"r"}""",
        )) assertEquals(change, ((board(""""id":"1","source":"deals","change":$change""")?.message as? PageMessage.Records)?.ask as? RecordsAsk.Change)?.change.toString())
    }

    @Test
    fun aRequestForABoardThatNamesAnythingElseIsDropped() {
        val long = "x".repeat(101)
        for (bad in listOf(
            """"source":"deals","read":{}""", """"id":"","source":"deals","read":{}""", """"id":"$long","source":"deals","read":{}""", """"id":1,"source":"deals","read":{}""",
            """"id":"1","read":{}""", """"id":"1","source":"","read":{}""", """"id":"1","source":"$long","read":{}""", """"id":"1","source":["deals"],"read":{}""",
            """"id":"1","source":"deals"""", """"id":"1","source":"deals","read":null,"change":null""", """"id":"1","source":"deals","read":[]""", """"id":"1","source":"deals","read":"all"""",
            """"id":"1","source":"deals","read":{"pageId":"other"}""", """"id":"1","source":"deals","read":{"cursor":""}""", """"id":"1","source":"deals","read":{"cursor":5}""",
            """"id":"1","source":"deals","read":{"cursor":"${"x".repeat(201)}"}""", """"id":"1","source":"deals","change":{}""", """"id":"1","source":"deals","change":{"kind":"drop","recordId":"r"}""",
            """"id":"1","source":"deals","change":{"kind":"create","values":{}}""", """"id":"1","source":"deals","change":{"kind":"create","clientNonce":"short","values":{}}""",
            """"id":"1","source":"deals","change":{"kind":"create","clientNonce":"$long","values":{}}""", """"id":"1","source":"deals","change":{"kind":"create","clientNonce":"12345678","values":[]}""",
            """"id":"1","source":"deals","change":{"kind":"update","recordId":"r"}""", """"id":"1","source":"deals","change":{"kind":"delete","recordId":""}""",
            """"id":"1","source":"deals","change":{"kind":"delete","recordId":"r","collectionId":"c"}""",
            """"id":"1","source":"deals","change":{"kind":"update","recordId":"r","values":{"$long":1}}""",
            """"id":"1","source":"deals","change":{"kind":"update","recordId":"r","values":{${(0..60).joinToString(",") { "\"f$it\":1" }}}}""",
        )) assertNull(board(bad, "1"), bad)
    }

    @Test
    fun aBoardChangesOnceThePersonUsedTheDocument() {
        val remove = """"id":"1","source":"deals","change":{"kind":"delete","recordId":"r"}"""
        assertFalse(board(remove, from = reader)!!.allowed)
        for (none in listOf("null", "\"9\"", "0", "-4")) assertFalse(board(remove, none, reader)!!.allowed, "gesture $none")
        assertTrue(board(remove, "1", reader)!!.allowed)
        assertTrue(board(remove, from = reader)!!.allowed, "a second record of the same tap")
        assertTrue(say(""""type":"nadi2-page:reply","text":"Yes"""", "1", from = reader)!!.allowed, "a change uses up no tap")
        assertFalse(say(""""type":"nadi2-page:reply","text":"Yes"""", "1", from = reader)!!.allowed)
        val acted = PageMessageReader("secret")
        say(""""type":"nadi2-page:reply","text":"Yes"""", "1", from = acted)
        assertFalse(board(remove, "1", acted)!!.allowed, "that tap was for the reply")
    }

    @Test
    fun aSourceIsOnlyItsName() {
        val heard = say(""""type":"nadi2-page:source-fetch","id":"mail","tool":"gmail.send","args":{"to":"x"}""", null)
        assertEquals(PageMessage.Source("mail"), heard?.message)
    }

    @Test
    fun malformedAndUnknownMessagesAreDropped() {
        val long = "x".repeat(20_001)
        val refused = listOf(
            """"type":"nadi2-page:notify","title":"Hi"""",
            """"type":"nadi2-page:gesture","key":"k"""",
            """"type":"nadi2-page:sign-in"""",
            """"type":null""",
            """"kind":"nadi2-page:ask"""",
            """"type":"nadi2-page:run-routine","id":"../../x"""",
            """"type":"nadi2-page:run-routine","id":"${"r".repeat(129)}"""",
            """"type":"nadi2-page:run-routine","id":7""",
            """"type":"nadi2-page:ask","id":"","text":"x"""",
            """"type":"nadi2-page:ask","id":"${"i".repeat(65)}","text":"x"""",
            """"type":"nadi2-page:ask","id":"a","text":"   """",
            """"type":"nadi2-page:ask","id":"a","text":"${"x".repeat(2_001)}"""",
            """"type":"nadi2-page:copy","id":"a","text":""""",
            """"type":"nadi2-page:copy","id":"a","text":"$long"""",
            """"type":"nadi2-page:reply","text":"${"x".repeat(301)}"""",
            """"type":"nadi2-page:reply","text":" \n """",
            """"type":"nadi2-page:quote","text":"${"x".repeat(1_001)}","section":"S"""",
            """"type":"nadi2-page:quote","text":"x","section":"  """",
            """"type":"nadi2-page:quote","text":"x"""",
            """"type":"nadi2-page:comment","text":"x","section":"S","sectionOccurrence":80""",
            """"type":"nadi2-page:comment","text":"x","section":"S","sectionOccurrence":"0"""",
            """"type":"nadi2-page:source-fetch","id":{"tool":"x"}""",
            """"type":"nadi2-page:sections","anchors":"x"""",
        )
        for (fields in refused) assertNull(say(fields), fields.take(90))
        for (raw in listOf("", "null", "[]", "7", "\"text\"", "{", """{"pass":"secret"""", "\u0000", "undefined")) assertNull(reader.read(raw), raw)
    }

    @Test
    fun onlyWebAndMailLinksLeaveThePage() {
        for (ok in listOf("https://example.com", "http://example.com:8080/x", "mailto:a@example.com?subject=Hi", "HTTPS://Example.com/")) assertEquals(ok, PageMessageReader.pageLink(ok))
        val refused = listOf(
            "javascript:alert(1)", "file:///etc/passwd", "nadi2://app/bot", "data:text/html,x", "tel:999", "sms:999", "about:blank", "https:", "https://", "https:///x", "//example.com",
            " https://example.com", "https://example.com/a b", "https://exa\nmple.com", "https://example.com\\@evil.example", "x-apple.systempreferences:x", "https://" + "a".repeat(4_096),
        )
        for (url in refused) assertNull(PageMessageReader.pageLink(url), url.take(60))
    }

    @Test
    fun keepsOnlySavedValuesThatAreAllowed() {
        val heard = say(""""type":"nadi2-page:state","values":{"done":true,"__proto__":{"x":1},"bad key":1,"a.b:c-d_1":[1,{"x":null}],"":2,"deep":[[[[[[[1]]]]]]]}""", null)
        val values = assertIs<PageMessage.State>(heard?.message).values
        assertEquals(setOf("done", "a.b:c-d_1"), values.keys)
        assertNotNull(say(""""type":"nadi2-page:state","values":{"deep":[[[[[[1]]]]]]}""", null))
        for (none in listOf("{}", "[]", "null", "\"x\"", """{"bad key":1}""", (0..100).joinToString(",", "{", "}") { "\"k$it\":1" }, """{"big":"${"é".repeat(33_000)}"}""")) {
            assertNull(say(""""type":"nadi2-page:state","values":$none""", null), none.take(40))
        }
    }

    @Test
    fun nestingAndSizeThatWouldStopTheAppAreRefusedUnread() {
        val deep = 200_000
        assertNull(reader.read("""{"pass":"secret","type":"nadi2-page:state","values":{"a":${"[".repeat(deep)}${"]".repeat(deep)}}}"""))
        assertNull(reader.read("""{"pass":"secret","type":"nadi2-page:state","values":{"a":"${"x".repeat(600_000)}"}}"""))
        assertFalse(PageMessageReader.tooDeep("""{"a":"${"[{".repeat(50)}\"${"[{".repeat(50)}"}"""), "brackets in words are words")
        assertTrue(PageMessageReader.tooDeep("[".repeat(30)))
    }

    @Test
    fun headingsAreCleanedAndCounted() {
        val heard = say(""""type":"nadi2-page:sections","sections":["x"],"anchors":[{"section":" Day \n one ","sectionOccurrence":0},{"section":"Day one","sectionOccurrence":0},{"section":"Day one","sectionOccurrence":1},{"section":"","sectionOccurrence":0},{"section":"X","sectionOccurrence":-1},null,3]""", null)
        assertEquals(listOf(PageSection("Day one", 0), PageSection("Day one", 1)), assertIs<PageMessage.Sections>(heard?.message).sections)
        val many = (0..200).joinToString(",") { """{"section":"S$it","sectionOccurrence":0}""" }
        assertEquals(80, assertIs<PageMessage.Sections>(say(""""type":"nadi2-page:sections","anchors":[$many]""", null)?.message).sections.size)
    }

    @Test
    fun answersCarryOnlyWhatWasAskedFor() {
        assertEquals("""{"type":"nadi2-page:copied","id":"a","ok":false}""", PageAnswers.copied("a", false).toString())
        assertEquals("""{"type":"nadi2-page:answer","id":"a","ok":false}""", PageAnswers.asked("a", null).toString())
        assertEquals("""{"type":"nadi2-page:answer","id":"a","ok":true,"text":"12 km"}""", PageAnswers.asked("a", "12 km").toString())
        assertEquals("""{"type":"nadi2-page:source","id":"s","ok":true,"value":null}""", PageAnswers.source("s", SourceReading.Value(JsonNull, "yesterday")).toString())
        assertEquals(
            """{"type":"nadi2-page:source","id":"s","ok":true,"value":[1],"asOf":"2026-12-25T01:00:00.000Z"}""",
            PageAnswers.source("s", SourceReading.Value(JsonArray(listOf(JsonPrimitive(1))), "2026-12-25T01:00:00.000Z")).toString(),
        )
        val large = SourceReading.Value(JsonPrimitive("x".repeat(262_144)), null)
        assertEquals("""{"type":"nadi2-page:source","id":"s","ok":false,"error":"too_large"}""", PageAnswers.source("s", large).toString())
        assertEquals(SourceProblem.NOT_CONNECTED, SourceProblem.of("PAGE_SOURCE_NOT_CONNECTED"))
        assertEquals(SourceProblem.FAILED, SourceProblem.of("SOMETHING_ELSE"))
    }
}
