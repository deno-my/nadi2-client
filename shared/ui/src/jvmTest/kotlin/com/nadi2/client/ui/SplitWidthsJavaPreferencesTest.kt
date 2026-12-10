package com.nadi2.client.ui

import androidx.compose.ui.unit.dp
import com.nadi2.client.data.prefs.JavaLocalPreferences
import java.util.prefs.Preferences
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The split widths in the store the Mac app really uses, read back as a new launch would. */
class SplitWidthsJavaPreferencesTest {
    private val node = Preferences.userRoot().node("com/nadi2/client-test/split-${System.nanoTime()}")

    @AfterTest
    fun cleanUp() {
        node.removeNode()
    }

    @Test
    fun widthsSurviveARestart() {
        val vm = SplitWidthsViewModel(JavaLocalPreferences(node))
        vm.drag(SplitScreen.BOTS, 372.5.dp)
        vm.commit(SplitScreen.BOTS)
        vm.drag(SplitScreen.SETTINGS, 250.dp)
        vm.commit(SplitScreen.SETTINGS)

        val next = SplitWidthsViewModel(JavaLocalPreferences(node)).state.value
        assertEquals(372.5.dp, next.widthOf(SplitScreen.BOTS))
        assertEquals(250.dp, next.widthOf(SplitScreen.SETTINGS))
    }
}
