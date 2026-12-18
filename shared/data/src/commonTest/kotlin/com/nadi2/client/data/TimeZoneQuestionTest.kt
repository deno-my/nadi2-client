package com.nadi2.client.data

import com.nadi2.client.data.settings.ZoneStep
import com.nadi2.client.data.settings.keptZones
import com.nadi2.client.data.settings.zonePlace
import com.nadi2.client.data.settings.zoneStep
import kotlin.test.Test
import kotlin.test.assertEquals

class TimeZoneQuestionTest {
    @Test
    fun anAccountWithNoZoneTakesTheDevices() = assertEquals(ZoneStep.ADOPT, zoneStep("Asia/Tokyo", null, null))

    @Test
    fun theSameZoneAsksNothing() = assertEquals(ZoneStep.NONE, zoneStep("Asia/Tokyo", "Asia/Tokyo", null))

    @Test
    fun anotherZoneAsksOnceForEachPair() {
        assertEquals(ZoneStep.ASK, zoneStep("Asia/Tokyo", "Asia/Kuala_Lumpur", null))
        val kept = keptZones("Asia/Tokyo", "Asia/Kuala_Lumpur")
        assertEquals(ZoneStep.NONE, zoneStep("Asia/Tokyo", "Asia/Kuala_Lumpur", kept))
        assertEquals(ZoneStep.ASK, zoneStep("Europe/Paris", "Asia/Kuala_Lumpur", kept))
    }

    @Test
    fun aPlaceIsReadFromTheZonesName() {
        assertEquals("Tokyo", zonePlace("Asia/Tokyo"))
        assertEquals("New York", zonePlace("America/New_York"))
        assertEquals("Buenos Aires", zonePlace("America/Argentina/Buenos_Aires"))
        // These names count the hours the other way round.
        assertEquals("GMT+9", zonePlace("Etc/GMT-9"))
        assertEquals("UTC", zonePlace("UTC"))
    }
}
