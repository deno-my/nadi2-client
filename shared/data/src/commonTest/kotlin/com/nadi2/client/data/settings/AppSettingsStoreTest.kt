package com.nadi2.client.data.settings

import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppSettingsStoreTest {
    @Test
    fun startsWithTheSystemThemeAndTheDeviceLanguage() {
        val prefs = InMemoryLocalPreferences()
        assertEquals(AppSettings(Appearance.SYSTEM, AppLanguage.MALAY), AppSettingsStore(prefs, "ms-MY").settings.value)
        assertEquals(AppLanguage.ENGLISH, AppSettingsStore(prefs, "en_GB").settings.value.language)
        // A device language the app is not written in falls back to English.
        assertEquals(AppLanguage.ENGLISH, AppSettingsStore(prefs, "ja-JP").settings.value.language)
        assertEquals(AppLanguage.ENGLISH, AppSettingsStore(prefs, null).settings.value.language)
        // Opening with the defaults writes nothing, so a later device language change still applies.
        assertNull(prefs.string(AppSettingsStore.KEY_APPEARANCE))
        assertNull(prefs.string(AppSettingsStore.KEY_LANGUAGE))
    }

    @Test
    fun choicesAreSavedAndRestoredOnTheNextLaunch() {
        val prefs = InMemoryLocalPreferences()
        val store = AppSettingsStore(prefs, "en")
        store.setAppearance(Appearance.DARK)
        store.setLanguage(AppLanguage.MALAY)
        assertEquals(AppSettings(Appearance.DARK, AppLanguage.MALAY), store.settings.value)
        assertEquals("dark", prefs.string(AppSettingsStore.KEY_APPEARANCE))
        assertEquals("ms", prefs.string(AppSettingsStore.KEY_LANGUAGE))

        // A saved language wins over the device's.
        assertEquals(AppSettings(Appearance.DARK, AppLanguage.MALAY), AppSettingsStore(prefs, "en-US").settings.value)
    }

    @Test
    fun unknownSavedValuesFallBackToTheDefaults() {
        val prefs = InMemoryLocalPreferences(
            mapOf(AppSettingsStore.KEY_APPEARANCE to "sepia", AppSettingsStore.KEY_LANGUAGE to "fr"),
        )
        assertEquals(AppSettings(Appearance.SYSTEM, AppLanguage.ENGLISH), AppSettingsStore(prefs, "en").settings.value)
    }

    @Test
    fun choosingTheSameValueWritesNothing() {
        val prefs = InMemoryLocalPreferences()
        val store = AppSettingsStore(prefs, "en")
        store.setAppearance(Appearance.SYSTEM)
        store.setLanguage(AppLanguage.ENGLISH)
        assertNull(prefs.string(AppSettingsStore.KEY_APPEARANCE))
        assertNull(prefs.string(AppSettingsStore.KEY_LANGUAGE))
    }

    @Test
    fun languageTags() {
        assertEquals(AppLanguage.MALAY, AppLanguage.fromTag("MS"))
        assertEquals(AppLanguage.MALAY, AppLanguage.fromTag("ms_MY"))
        assertNull(AppLanguage.fromTag(""))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.forDevice("de"))
    }

    @Test
    fun appearanceFollowsTheDeviceOnlyForSystem() {
        assertTrue(Appearance.SYSTEM.isDark(systemDark = true))
        assertFalse(Appearance.SYSTEM.isDark(systemDark = false))
        assertFalse(Appearance.LIGHT.isDark(systemDark = true))
        assertTrue(Appearance.DARK.isDark(systemDark = false))
    }
}
