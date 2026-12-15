package com.nadi2.client.core

import kotlin.test.Test
import kotlin.test.assertEquals

class AppVersionTest {
    @Test
    fun theInstalledVersionIsTheOneShown() {
        assertEquals("2.0.0", appVersion("2.0.0"))
    }

    @Test
    fun withNoneInstalledTheSharedVersionShows() {
        assertEquals(AppInfo.VERSION, appVersion(null))
        assertEquals(AppInfo.VERSION, appVersion(" "))
    }
}
