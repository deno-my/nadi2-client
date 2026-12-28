package com.nadi2.client.data.computers

import com.nadi2.client.core.Nadi2Config
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Instant

class ScreenAddressTest {
    private val server = Nadi2Config("https://nadi.example")
    private val local = Nadi2Config("http://127.0.0.1:3100")
    private val hour = 3_600_000L

    private fun session(kind: String = "view", ends: Long = hour, seal: String = "secret", host: String = "https://nadi.example") = "$host/novnc/session/$kind/$ends.$seal/vnc.html?autoconnect=1#x"

    @Test
    fun theAddressIsNeverWrittenDown() {
        val address = assertNotNull(ScreenAddress.of(session(), server))
        assertFalse("secret" in address.toString())
        val state = BotComputerState(screen = address)
        assertFalse("secret" in state.toString(), "a state that is logged does not tell of it either")
        assertEquals(session(), address.open())
    }

    @Test
    fun aServerBehindOneHttpsAddressServesItsScreensThere() {
        assertEquals(session(), ScreenAddress.of(session(host = "http://10.0.0.4:3000"), server)?.open())
        assertEquals(session(), ScreenAddress.of(session(host = "https://192.168.1.9"), server)?.open())
        assertEquals("https://screens.example/a?b=1", ScreenAddress.of("https://screens.example/a?b=1", server)?.open())
    }

    @Test
    fun plainHttpIsOnlyForAServerNearby() {
        assertNull(ScreenAddress.of("http://screens.example/vnc.html", server))
        assertNull(ScreenAddress.of("http://10.0.0.evil.example/vnc.html", server))
        assertNull(ScreenAddress.of("ws://screens.example/vnc.html", server))
        assertNull(ScreenAddress.of("javascript:alert(1)", server))
        assertNull(ScreenAddress.of("", server))
        assertNull(ScreenAddress.of(null, server))
        assertEquals("http://127.0.0.1:3000/vnc.html", ScreenAddress.of("http://127.0.0.1:3000/vnc.html", local)?.open())
        assertEquals("http://192.168.0.7:6080/vnc.html", ScreenAddress.of("http://192.168.0.7:6080/vnc.html", local)?.open())
    }

    @Test
    fun aRenewedPermissionDoesNotLoadTheScreenAgain() {
        val held = ScreenAddress.of(session(ends = hour, seal = "a"), server)!!
        val next = ScreenAddress.of(session(ends = 2 * hour, seal = "b"), server)!!
        assertTrue(held.sameScreen(next))
        assertSame(held, held.keptOver(next, Instant.fromEpochMilliseconds(0)))
        assertSame(next, held.keptOver(next, Instant.fromEpochMilliseconds(50 * 60_000L)), "the old one is about to end")
        val control = ScreenAddress.of(session("control"), server)!!
        assertFalse(held.sameScreen(control))
        assertSame(control, held.keptOver(control, Instant.fromEpochMilliseconds(0)))
    }

    @Test
    fun theViewStaysOnTheServerOfTheScreen() {
        val address = ScreenAddress.of(session(), server)!!
        assertTrue(address.holds("https://nadi.example/novnc/other"))
        assertTrue(address.holds("https://nadi.example:443/"))
        assertFalse(address.holds("https://nadi.example.evil.test/novnc"))
        assertFalse(address.holds("http://nadi.example/"))
        assertFalse(address.holds("about:blank"))
    }

    @Test
    fun theCheckAsksForAStatusAlone() {
        assertEquals("https://nadi.example/novnc/session/view/1.s/vnc.html?a=1&nadi2_probe=1", ScreenAddress.of("https://nadi.example/novnc/session/view/1.s/vnc.html?a=1#frag", server)?.probe())
        assertEquals("https://screens.example/a?nadi2_probe=1", ScreenAddress.of("https://screens.example/a", server)?.probe())
    }
}

class ScreenReconnectTest {
    private val said = ScreenPageState.entries.associateBy { it.name.lowercase() }

    @Test
    fun aDropAfterALongConnectionAlwaysComesBack() {
        val screen = ScreenReconnect(control = false)
        var now = 0L
        repeat(10) {
            screen.loaded()
            assertNull(screen.report(said.getValue("connected"), now))
            now += 6_000
            assertEquals(true, screen.report(said.getValue("disconnected"), now))
            assertEquals(1_000, screen.delayMillis)
        }
    }

    @Test
    fun oneThatOnlyFlashesUpIsGivenUp() {
        val screen = ScreenReconnect(control = false)
        val answers = List(4) {
            screen.loaded()
            screen.report(ScreenPageState.CONNECTED, 0)
            screen.report(ScreenPageState.DISCONNECTED, 100).also { if (it == true) screen.report(ScreenPageState.FAILED, 100) }
        }
        assertEquals(listOf<Boolean?>(true, true, true, false), answers)
    }

    @Test
    fun aPageThatNeverConnectsIsTriedAFewTimes() {
        fun tries(control: Boolean): Int {
            val screen = ScreenReconnect(control)
            var n = 0
            do screen.loaded() while (screen.stalled(0) && ++n < 20)
            return n
        }
        assertEquals(2, tries(control = false))
        assertEquals(3, tries(control = true))
    }
}
