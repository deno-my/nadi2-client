package com.nadi2.client.ui.computers

import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.data.computers.ScreenAddress
import com.nadi2.client.data.computers.ScreenPageState
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlinx.datetime.LocalDateTime

/** The keyboard of a phone on a live screen, and what the screen's page tells the app. */
class ScreenKeysTest {
    private fun sent(work: ScreenKeys.() -> Unit): List<String> {
        val scripts = mutableListOf<String>()
        ScreenKeys().apply { attach { scripts += it } }.work()
        return scripts.map { it.substringAfterLast(".apply(null,[").removeSuffix("])") }
    }

    @Test
    fun aFieldTellsWhatChanged() {
        assertEquals(TypedChange(0, "a"), TypedChange.of("  ", "  a"))
        assertEquals(TypedChange(1, ""), TypedChange.of("  a", "  "))
        assertEquals(TypedChange(2, "he"), TypedChange.of("teh", "the"), "the start both have stays")
        assertEquals(TypedChange(1, ""), TypedChange.of("a😀", "a"), "a pair of surrogates is one character")
    }

    @Test
    fun textGoesAsTextAndALineEndAsReturn() = assertEquals(
        listOf("""{"type":"text","text":"ls"}""", """{"type":"key","name":"Return"}""", """{"type":"text","text":"a"}"""),
        sent { type(TypedChange(0, "ls\na")) },
    )

    @Test
    fun controlGoesWithTheNextKeyOnly() = assertEquals(
        listOf("""{"type":"char","text":"c","control":true}""", """{"type":"text","text":"d"}""", """{"type":"key","name":"ArrowUp","control":true}"""),
        sent {
            type(TypedChange(0, "cd"), control = true)
            press(ScreenKey.UP, control = true)
        },
    )

    @Test
    fun deletingIsCounted() = assertEquals(listOf("""{"type":"backspace","count":3}"""), sent { type(TypedChange(3, "")) })

    @Test
    fun typedTextCannotEndTheScript() {
        val script = sent { type(TypedChange(0, "\"]);alert(1)//\u2028")) }.single()
        assertContains(script, "\\\"]);alert(1)//\\u2028")
        assertFalse('\u2028' in script)
    }

    @Test
    fun thePageSaysHowItIs() {
        val said = mutableListOf<Any>()
        val frame = ScreenFrame(assertNotNull(ScreenAddress.of("https://example.test/novnc/session/view/1.s/vnc.html", Nadi2Config("https://example.test"))), 0, control = false, onSay = { said += it }, onTouched = { said += "touched" })
        for (word in listOf("loading", "connected", "input", "something new", "failed")) frame.heard("""{"nadi2Screen":"$word"}""")
        frame.heard("no json")
        frame.heard("[]")
        frame.heard("""{"nadi2Screen":null}""")
        assertEquals(listOf<Any>(ScreenPageState.LOADING, ScreenPageState.CONNECTED, "touched", ScreenPageState.FAILED), said)
    }

    @Test
    fun aScreenshotIsNamedByItsTime() = assertEquals("screen-2026-12-05-09-03-07.png", screenshotName(LocalDateTime(2026, 12, 5, 9, 3, 7), "png"))
}
