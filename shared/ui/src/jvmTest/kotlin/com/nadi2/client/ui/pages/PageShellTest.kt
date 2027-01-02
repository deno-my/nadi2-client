package com.nadi2.client.ui.pages

import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What is put around a page before it is shown. */
class PageShellTest {
    private val shell = PageShell(pass = "PASS-WORD", key = "GUARD-KEY")
    private val page = """<!DOCTYPE html><meta http-equiv="Content-Security-Policy" content="default-src 'none'"><html data-reply data-run-routine><head><meta charset="utf-8"></head><body><div id="root">"Hi" &amp; bye</div></body></html>"""

    /** The document inside the frame. */
    private fun inner(document: String) = document.substringAfter("srcdoc=\"").substringBefore("\"").replace("&quot;", "\"").replace("&amp;", "&")

    @Test
    fun thePageIsShutInAFrameThatReachesNothing() {
        val document = assertNotNull(shell.wrap(page, PageOffers()))
        assertContains(document, "sandbox=\"allow-scripts\"")
        assertFalse("allow-same-origin" in document || "allow-popups" in document || "allow-forms" in document || "allow-top-navigation" in document)
        for (part in listOf(document.substringBefore("<iframe"), inner(document))) assertContains(part, "default-src 'none'")
        assertFalse(Regex("(connect|script|img|frame)-src[^;\"]*(https?:|\\*)").containsMatchIn(document), "nothing loads from anywhere")
        assertContains(inner(document), "<div id=\"root\">\"Hi\" &amp; bye</div>")
    }

    @Test
    fun aViewLoadsTheFrameWithThePageAndNothingElse() {
        assertTrue(pageShellAllows("about:blank", mainFrame = true))
        assertTrue(pageShellAllows("about:srcdoc", mainFrame = false))
        assertTrue(pageShellAllows("about:srcdoc#sunday", mainFrame = false))
        for (url in listOf("https://evil.example/", "http://localhost:8080/", "file:///etc/hosts", "javascript:alert(1)", "data:text/html,hi", "blob:null/1", "mailto:a@b.example", "", null)) {
            assertFalse(pageShellAllows(url, mainFrame = true), "$url")
            assertFalse(pageShellAllows(url, mainFrame = false), "$url in a frame")
        }
    }

    @Test
    fun onlyTheFrameAroundThePageHasThePass() {
        val document = assertNotNull(shell.wrap(page, PageOffers(quoteLabel = "Quote")))
        assertContains(document.substringBefore("<iframe"), "PASS-WORD")
        assertFalse("PASS-WORD" in inner(document))
        assertEquals(1, Regex("GUARD-KEY").findAll(inner(document)).count())
        assertTrue(inner(document).indexOf("GUARD-KEY") < inner(document).indexOf("<body>"), "the guard comes before anything of the page")
        assertContains(inner(document), "doc.currentScript.remove()")
    }

    @Test
    fun theAppSaysWhatAPageMayDoAndNotThePage() {
        val none = inner(assertNotNull(shell.wrap(page, PageOffers())))
        assertContains(none, "<html><head>")
        assertFalse("data-run-routine" in none || "data-reply" in none)
        val all = inner(assertNotNull(shell.wrap(page, PageOffers(reply = true, ask = true, runRoutine = true, live = true, touch = true))))
        assertContains(all, "<html data-touch data-reply data-ask data-run-routine data-live><head>")
        assertContains(inner(assertNotNull(shell.wrap(page, PageOffers(records = true)))), "<html data-lists><head>")
    }

    @Test
    fun aPageAskedForItsHeadingsBeforeItIsThereIsAskedOnceItIs() {
        val bridge = PageBridge.open { }
        var asked = 0
        bridge.askSections()
        val view = bridge.showing { if ("nadi2-app:sections" in it.envelope) asked++ }
        assertEquals(0, asked)
        view.loaded()
        assertEquals(1, asked)
    }

    @Test
    fun aBoardTheLastDocumentWasUsedForIsNotChangedByTheNext() {
        val heard = mutableListOf<Boolean>()
        var gone = 0
        val bridge = PageBridge.open({ gone++ }) { heard += it.allowed }
        val pass = assertNotNull(bridge.wrap(page, PageOffers())).substringAfter("const pass = \"").substringBefore("\"")
        fun remove(tap: Int?) = """{"pass":"$pass","type":"nadi2-page:list","id":"1","source":"deals","change":{"kind":"delete","recordId":"r"},"gesture":$tap}"""
        val first = bridge.showing { }
        first.hear(remove(3))
        first.hear(remove(null))
        bridge.wrap(page, PageOffers(quoteLabel = "Quote"))
        first.hear(remove(null))
        first.hear(remove(1))
        val second = bridge.showing { }
        second.hear(remove(null))
        first.gone()
        assertEquals(0, gone, "another shows the page already")
        second.gone()
        assertEquals(1, gone)
        assertEquals(listOf(true, true, false, true, false), heard)
    }

    @Test
    fun aDocumentOfAnotherShapeIsNotWrapped() {
        for (other in listOf("", "<p>Hi</p>", "<html><head></head></html>", "<!DOCTYPE html><script>1</script><html><head>", "<!DOCTYPE html><html onload=\"x()\" data-a=\"><script>\"><body>", "<!DOCTYPE html><html><body>")) {
            assertNull(shell.wrap(other, PageOffers()), other)
        }
    }

    @Test
    fun wordsInAButtonCannotEndTheScript() {
        val document = inner(assertNotNull(shell.wrap(page, PageOffers(quoteLabel = "</script><img src=x>\"'`"))))
        assertFalse("</script><img" in document)
    }

    @Test
    fun aNewViewCountsTapsFromTheStartAndAnOldOneIsNotHeard() {
        val heard = mutableListOf<Boolean>()
        val bridge = PageBridge.open { heard += it.allowed }
        val pass = assertNotNull(bridge.wrap(page, PageOffers())).substringAfter("const pass = \"").substringBefore("\"")
        fun reply(tap: Int) = """{"pass":"$pass","type":"nadi2-page:reply","text":"Yes","gesture":$tap}"""
        val first = bridge.showing { }
        first.hear(reply(5))
        val second = bridge.showing { }
        first.hear(reply(6))
        second.hear(reply(1))
        second.hear(reply(1))
        first.gone()
        second.hear(reply(2))
        second.gone()
        second.hear(reply(3))
        assertEquals(listOf(true, true, false, true), heard)
    }
}
