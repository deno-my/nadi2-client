package com.nadi2.client.ui.pages

import androidx.compose.ui.graphics.Color
import com.nadi2.client.data.appcards.AppCardDomains
import com.nadi2.client.data.pages.HeardFromPage
import com.nadi2.client.data.pages.PageMessage
import com.nadi2.client.ui.appcards.AppCardGround
import com.nadi2.client.ui.appcards.AppCardShell
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import platform.Foundation.NSBundle
import platform.Foundation.NSDate
import platform.Foundation.NSRunLoop
import platform.Foundation.dateWithTimeIntervalSinceNow
import platform.Foundation.runUntilDate

/**
 * The iPhone's own page view, with a page in it that no screen shows. WebKit runs only inside an
 * app, so this does nothing as the bare program Gradle starts: put `test.kexe` in one to run it.
 */
class PageViewIosTest {
    /** Shows a page with [script], asks for its headings for [seconds] or [until] it has said enough, and gives all it said. */
    private fun saidBy(script: String, seconds: Int, until: (PageMessage) -> Boolean = { false }): List<PageMessage> {
        val heard = mutableListOf<HeardFromPage>()
        val bridge = PageBridge.open { heard += it }
        val view = PageView(locked = false, bridge)
        view.show(bridge.wrap("""<!DOCTYPE html><html><head></head><body><h2>Saturday</h2><script>$script</script></body></html>""", PageOffers(reply = true))!!)
        var tries = 0
        while (heard.none { until(it.message) } && tries++ < seconds * 4) {
            NSRunLoop.currentRunLoop.runUntilDate(NSDate.dateWithTimeIntervalSinceNow(0.25))
            bridge.askSections()
        }
        view.close()
        return heard.map { it.message }
    }

    private val inApp = NSBundle.mainBundle.bundleIdentifier != null

    @Test
    fun theAppAndItsPageHearEachOther() {
        if (!inApp) return
        val said = saidBy("parent.postMessage({ type: 'nadi2-page:reply', text: 'here' }, '*')", seconds = 30) { it is PageMessage.Sections }
        assertEquals(listOf("Saturday"), said.filterIsInstance<PageMessage.Sections>().first().sections.map { it.name })
        assertEquals(listOf("here"), said.filterIsInstance<PageMessage.Reply>().map { it.text })
    }

    /** What it would go to says so if it ever loads. The page may lose itself by trying, and then shows nothing. */
    @Test
    fun aPageCannotLeaveItsFrame() {
        if (!inApp) return
        val said = saidBy("location.href = 'data:text/html,' + encodeURIComponent('<script>parent.postMessage({ type: \\'nadi2-page:reply\\', text: \\'left\\' }, \\'*\\')<' + '/script>')", seconds = 5)
        println("still there: ${said.any { it is PageMessage.Sections }}")
        assertEquals(emptyList(), said.filterIsInstance<PageMessage.Reply>())
    }

    /** A connected app's card, in the view that lies in the chat's list. */
    @Test
    fun aCardInTheListAndTheAppHearEachOther() {
        if (!inApp) return
        val said = mutableListOf<String?>()
        val shell = AppCardShell(onHeard = { said += it.message["method"]?.jsonPrimitive?.content }, onEnded = {}, onGoing = {})
        val view = PageView(locked = false, shell, inChat = true)
        val card = """<script>addEventListener("message", (e) => parent.postMessage({ jsonrpc: "2.0", method: "heard " + e.data.method }, "*")); parent.postMessage({ jsonrpc: "2.0", method: "here" }, "*")</script>"""
        view.show(shell.document(card, AppCardDomains.of(null, emptyList()), "Card", AppCardGround(Color.White, Color.Gray, dark = false)))
        fun until(word: String) {
            var tries = 0
            while (word !in said && tries++ < 120) NSRunLoop.currentRunLoop.runUntilDate(NSDate.dateWithTimeIntervalSinceNow(0.25))
        }
        until("here")
        shell.tell(JsonObject(mapOf("method" to JsonPrimitive("hello"))))
        until("heard hello")
        view.close()
        assertEquals(listOf<String?>("here", "heard hello"), said)
    }
}
