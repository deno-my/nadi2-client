package com.nadi2.client.ui.pointask

import com.nadi2.client.data.live.LiveTarget
import com.nadi2.client.data.point.PointBot
import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.data.point.ScreenPlace
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.data.settings.AppSettingsStore
import java.time.LocalTime
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assume.assumeTrue

/**
 * Can another program press Allow? It needs a person at the Mac and a program that may use Accessibility, so it only
 * runs when asked for. It shows the real permission over a made-up window. A press of Allow is only written down, with its time.
 */
class PressByHandTest {
    @Test
    fun anotherProgramCannotPressAllow() {
        assumeTrue(System.getenv("NADI2_PRESS_BY_HAND") != null)
        val pressed = CopyOnWriteArrayList<LocalTime>()
        val view = LiveView(PointBot("a", "Rexi", "s"), "Google Gemini", { null }, MacPressGuard::isPerson, onClick = {}, onAllow = { println("Allow pressed at ${LocalTime.now().also(pressed::add)}") }, onClose = {})
        val panels = LivePanels(AppSettingsStore(InMemoryLocalPreferences(), "en"), CarbonKeys)
        runBlocking {
            withContext(Dispatchers.Main) {
                MacPressGuard.guard(true)
                view.pointer = ScreenPlace(200.0, 200.0)
                view.askedAt = view.pointer
                view.asking = LiveAsking(LiveTarget(1, 1, 1, "Test", "Made-up window", ScreenBox(0, 0, 100, 100))).also { it.settled = true }
                panels.open(view)
            }
            try {
                println("Within 60 seconds, in another terminal: swift press.swift ${ProcessHandle.current().pid()}")
                Thread.sleep(60_000)
                val byPrograms = pressed.size
                println("Pressed by programs: $byPrograms. Now click Allow yourself, within 20 seconds.")
                Thread.sleep(20_000)
                println("Pressed by you: ${pressed.size - byPrograms}")
                assertEquals(0, byPrograms, "a program pressed Allow")
                assertEquals(true, pressed.size > byPrograms, "your own click was not heard")
            } finally {
                withContext(Dispatchers.Main) {
                    panels.close()
                    MacPressGuard.guard(false)
                }
            }
        }
    }
}
