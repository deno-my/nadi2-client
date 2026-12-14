package com.nadi2.client.data.prefs

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class InMemoryLocalPreferencesTest {
    @Test
    fun readsWhatWasWritten() {
        val prefs = InMemoryLocalPreferences()
        assertNull(prefs.boolean("a"))
        prefs.setBoolean("a", true)
        assertEquals(true, prefs.boolean("a"))
    }

    @Test
    fun startsFromInitialValues() {
        assertEquals(false, InMemoryLocalPreferences(mapOf("a" to false)).boolean("a"))
    }

    @Test
    fun keepsStringsApartFromBooleans() {
        val prefs = InMemoryLocalPreferences()
        prefs.setString("a", "dark")
        assertEquals("dark", prefs.string("a"))
        assertNull(prefs.boolean("a"))
        prefs.setBoolean("b", true)
        assertNull(prefs.string("b"))
    }
}
