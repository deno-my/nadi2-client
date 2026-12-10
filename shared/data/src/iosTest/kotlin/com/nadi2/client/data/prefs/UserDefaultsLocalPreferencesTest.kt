package com.nadi2.client.data.prefs

import platform.Foundation.NSUserDefaults
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class UserDefaultsLocalPreferencesTest {
    private val suite = "com.nadi2.client.test.${kotlin.random.Random.nextLong()}"
    private val defaults = NSUserDefaults(suiteName = suite)

    @AfterTest
    fun cleanUp() {
        defaults.removePersistentDomainForName(suite)
    }

    @Test
    fun unsetKeysReadAsNull() {
        val prefs = UserDefaultsLocalPreferences(defaults)
        assertNull(prefs.boolean("missing"))
        assertNull(prefs.string("missing"))
    }

    @Test
    fun valuesSurviveANewInstance() {
        UserDefaultsLocalPreferences(defaults).setString("settings.appearance", "dark")
        UserDefaultsLocalPreferences(defaults).setBoolean("sidebar.listOpen", false)
        assertEquals("dark", UserDefaultsLocalPreferences(defaults).string("settings.appearance"))
        assertEquals(false, UserDefaultsLocalPreferences(defaults).boolean("sidebar.listOpen"))
    }
}
