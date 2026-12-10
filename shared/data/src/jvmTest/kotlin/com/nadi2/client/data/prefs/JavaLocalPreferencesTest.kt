package com.nadi2.client.data.prefs

import java.util.prefs.Preferences
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class JavaLocalPreferencesTest {
    private val node = Preferences.userRoot().node("com/nadi2/client-test/${System.nanoTime()}")

    @AfterTest
    fun cleanUp() {
        node.removeNode()
    }

    @Test
    fun unsetKeyReadsAsNull() {
        assertNull(JavaLocalPreferences(node).boolean("missing"))
    }

    @Test
    fun valueSurvivesANewInstance() {
        JavaLocalPreferences(node).setBoolean("sidebar.listOpen", false)
        assertEquals(false, JavaLocalPreferences(node).boolean("sidebar.listOpen"))
        JavaLocalPreferences(node).setBoolean("sidebar.listOpen", true)
        assertEquals(true, JavaLocalPreferences(node).boolean("sidebar.listOpen"))
    }

    @Test
    fun stringSurvivesANewInstance() {
        assertNull(JavaLocalPreferences(node).string("settings.language"))
        JavaLocalPreferences(node).setString("settings.language", "ms")
        assertEquals("ms", JavaLocalPreferences(node).string("settings.language"))
    }
}
