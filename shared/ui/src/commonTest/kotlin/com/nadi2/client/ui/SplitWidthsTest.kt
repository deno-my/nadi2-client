package com.nadi2.client.ui

import androidx.compose.ui.unit.dp
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.data.prefs.LocalPreferences
import com.nadi2.client.ui.theme.Nadi2Layout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SplitPaneWidthTest {
    @Test
    fun aWideWindowAllowsFrom220To420() {
        assertEquals(320.dp, SidebarWidth, "the chat list opens at 320")
        assertEquals(320.dp, SectionsSidebarWidth, "the Settings sections open at 320, as the chat list")
        assertEquals(220.dp, SplitPaneWidth.clamp(100.dp, 2000.dp))
        assertEquals(300.dp, SplitPaneWidth.clamp(300.dp, 2000.dp))
        assertEquals(420.dp, SplitPaneWidth.clamp(600.dp, 2000.dp))
    }

    @Test
    fun aNarrowerWindowCapsThePaneAt45Percent() {
        // 800 wide: 45% is 360, under the 420 cap.
        assertEquals(360.dp, SplitPaneWidth.maxFor(800.dp))
        assertEquals(360.dp, SplitPaneWidth.clamp(400.dp, 800.dp))
        assertEquals(300.dp, SplitPaneWidth.clamp(300.dp, 800.dp))
    }

    @Test
    fun theMinimumWinsInAVeryNarrowWindow() {
        // 400 wide: 45% is 180, under the minimum, so the pane keeps 220.
        assertEquals(220.dp, SplitPaneWidth.maxFor(400.dp))
        assertEquals(220.dp, SplitPaneWidth.clamp(300.dp, 400.dp))
    }

    @Test
    fun theRightPaneStartsAfterTheLeftPaneAndTheLine() {
        assertEquals(300.dp + Nadi2Layout.hairline, splitRightPaneStart(300.dp, 2000.dp, 1f))
        assertEquals(0.dp, splitRightPaneStart(300.dp, 2000.dp, 0f))
        // Clamped to the window, as the pane is drawn.
        assertEquals(360.dp + Nadi2Layout.hairline, splitRightPaneStart(420.dp, 800.dp, 1f))
    }
}

class SplitEndPaneWidthTest {
    @Test
    fun theProfileOpensAt340AndDragsFrom280To480() {
        assertEquals(340.dp, SplitEndPaneWidth.Default)
        assertEquals(280.dp, SplitEndPaneWidth.clamp(100.dp, 2000.dp))
        assertEquals(400.dp, SplitEndPaneWidth.clamp(400.dp, 2000.dp))
        assertEquals(480.dp, SplitEndPaneWidth.clamp(900.dp, 2000.dp))
    }

    @Test
    fun theChatKeepsAtLeast420() {
        // 800 of room: the chat keeps 420, so the profile goes up to 380.
        assertEquals(380.dp, SplitEndPaneWidth.maxFor(800.dp))
        assertEquals(380.dp, SplitEndPaneWidth.clamp(480.dp, 800.dp))
        assertEquals(300.dp, SplitEndPaneWidth.clamp(300.dp, 800.dp))
    }

    @Test
    fun withoutRoomForTheMinimumTheProfileDoesNotFitBeside() {
        assertTrue(SplitEndPaneWidth.fits(700.dp), "420 + 280")
        assertFalse(SplitEndPaneWidth.fits(699.dp))
    }
}

class SplitWidthsViewModelTest {
    @Test
    fun startsAtEachScreensDefaultAndWritesNothing() {
        val prefs = InMemoryLocalPreferences()
        val state = SplitWidthsViewModel(prefs).state.value
        assertEquals(SidebarWidth, state.widthOf(SplitScreen.BOTS))
        assertEquals(SectionsSidebarWidth, state.widthOf(SplitScreen.SETTINGS))
        SplitScreen.entries.forEach { assertNull(prefs.string(it.preferenceKey)) }
    }

    @Test
    fun aDragShowsAtOnceAndIsSavedWhenItEnds() {
        val prefs = InMemoryLocalPreferences()
        val vm = SplitWidthsViewModel(prefs)
        vm.drag(SplitScreen.BOTS, 360.dp)
        assertEquals(360.dp, vm.state.value.widthOf(SplitScreen.BOTS))
        assertNull(prefs.string(SplitScreen.BOTS.preferenceKey), "not saved mid drag")
        vm.commit(SplitScreen.BOTS)
        assertEquals(360.dp, SplitWidthsViewModel(prefs).state.value.widthOf(SplitScreen.BOTS), "a new launch keeps the width")
    }

    @Test
    fun botsAndSettingsRememberSeparately() {
        val prefs = InMemoryLocalPreferences()
        val vm = SplitWidthsViewModel(prefs)
        vm.drag(SplitScreen.BOTS, 400.dp)
        vm.commit(SplitScreen.BOTS)
        vm.drag(SplitScreen.SETTINGS, 260.dp)
        vm.commit(SplitScreen.SETTINGS)
        val next = SplitWidthsViewModel(prefs).state.value
        assertEquals(400.dp, next.widthOf(SplitScreen.BOTS))
        assertEquals(260.dp, next.widthOf(SplitScreen.SETTINGS))
    }

    @Test
    fun aDragIsKeptInRange() {
        val vm = SplitWidthsViewModel(InMemoryLocalPreferences())
        vm.drag(SplitScreen.BOTS, 900.dp)
        assertEquals(SplitPaneWidth.Max, vm.state.value.widthOf(SplitScreen.BOTS))
        vm.drag(SplitScreen.BOTS, 10.dp)
        assertEquals(SplitPaneWidth.Min, vm.state.value.widthOf(SplitScreen.BOTS))
    }

    @Test
    fun resetPutsBackTheDefaultAndFollowsItFromThenOn() {
        val prefs = InMemoryLocalPreferences()
        val vm = SplitWidthsViewModel(prefs)
        vm.drag(SplitScreen.BOTS, 380.dp)
        vm.commit(SplitScreen.BOTS)
        vm.reset(SplitScreen.BOTS)
        assertEquals(SidebarWidth, vm.state.value.widthOf(SplitScreen.BOTS))
        assertEquals("", prefs.string(SplitScreen.BOTS.preferenceKey), "no number is saved, so a later default applies")
        assertEquals(SidebarWidth, SplitWidthsViewModel(prefs).state.value.widthOf(SplitScreen.BOTS))
    }

    @Test
    fun resetWithNothingSavedWritesNothing() {
        val prefs = InMemoryLocalPreferences()
        SplitWidthsViewModel(prefs).reset(SplitScreen.BOTS)
        assertNull(prefs.string(SplitScreen.BOTS.preferenceKey))
    }

    @Test
    fun aWidthSavedBeforeWinsOverTheDefault() {
        val prefs = InMemoryLocalPreferences(mapOf(SplitScreen.BOTS.preferenceKey to "300.0"))
        assertEquals(300.dp, SplitWidthsViewModel(prefs).state.value.widthOf(SplitScreen.BOTS))
    }

    @Test
    fun aBadOrOutOfRangeSavedValueIsIgnoredOrKeptInRange() {
        val prefs = InMemoryLocalPreferences(
            mapOf(SplitScreen.BOTS.preferenceKey to "wide", SplitScreen.SETTINGS.preferenceKey to "9000"),
        )
        val state = SplitWidthsViewModel(prefs).state.value
        assertEquals(SidebarWidth, state.widthOf(SplitScreen.BOTS))
        assertEquals(SplitPaneWidth.Max, state.widthOf(SplitScreen.SETTINGS))
    }

    @Test
    fun committingAnUnchangedWidthWritesNothing() {
        val writes = mutableListOf<String>()
        val saved = mutableMapOf<String, String>()
        val prefs = object : LocalPreferences {
            override fun boolean(key: String): Boolean? = null
            override fun setBoolean(key: String, value: Boolean) = Unit
            override fun string(key: String): String? = saved[key]
            override fun setString(key: String, value: String) {
                writes += key
                saved[key] = value
            }
        }
        val vm = SplitWidthsViewModel(prefs)
        vm.drag(SplitScreen.BOTS, 340.dp)
        vm.commit(SplitScreen.BOTS)
        vm.commit(SplitScreen.BOTS)
        assertEquals(listOf(SplitScreen.BOTS.preferenceKey), writes)
    }

    @Test
    fun theProfileWidthIsRememberedOnItsOwn() {
        val prefs = InMemoryLocalPreferences()
        val vm = SplitWidthsViewModel(prefs)
        assertEquals(SplitEndPaneWidth.Default, vm.state.value.endWidthOf(SplitScreen.BOTS))
        vm.dragEnd(SplitScreen.BOTS, 420.dp)
        assertNull(prefs.string("split.bots.profileWidth"), "not saved mid drag")
        vm.commitEnd(SplitScreen.BOTS)
        val next = SplitWidthsViewModel(prefs).state.value
        assertEquals(420.dp, next.endWidthOf(SplitScreen.BOTS))
        assertEquals(SidebarWidth, next.widthOf(SplitScreen.BOTS), "the chat list keeps its own width")
    }

    @Test
    fun theProfileWidthIsKeptInRangeAndResets() {
        val prefs = InMemoryLocalPreferences(mapOf("split.bots.profileWidth" to "9000"))
        val vm = SplitWidthsViewModel(prefs)
        assertEquals(SplitEndPaneWidth.Max, vm.state.value.endWidthOf(SplitScreen.BOTS))
        vm.dragEnd(SplitScreen.BOTS, 10.dp)
        assertEquals(SplitEndPaneWidth.Min, vm.state.value.endWidthOf(SplitScreen.BOTS))
        vm.resetEnd(SplitScreen.BOTS)
        assertEquals(SplitEndPaneWidth.Default, SplitWidthsViewModel(prefs).state.value.endWidthOf(SplitScreen.BOTS))
    }
}
