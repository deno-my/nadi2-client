package com.nadi2.client.ui.files

import kotlinx.coroutines.test.runTest
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SaveNoticeTest {
    private val before = Locale.getDefault()

    @BeforeTest
    fun english() = Locale.setDefault(Locale.ENGLISH)

    @AfterTest
    fun restore() = Locale.setDefault(before)

    @Test
    fun theNoticeNamesTheFileAsThePersonSavedIt() = runTest {
        assertEquals("Saved Trip plan.pdf", saveNotice(SaveResult(SaveOutcome.SAVED, "Trip plan.pdf"), "Penang itinerary.pdf"))
    }

    @Test
    fun withoutAChosenNameItNamesTheFileAsOffered() = runTest {
        assertEquals("Saved Penang itinerary.pdf", saveNotice(SaveResult(SaveOutcome.SAVED), "Penang itinerary.pdf"))
        assertEquals("Saved Penang itinerary.pdf", saveNotice(SaveResult(SaveOutcome.SAVED, " "), "Penang itinerary.pdf"))
    }

    @Test
    fun aCancelledSaveSaysNothing() = runTest {
        assertNull(saveNotice(SaveResult(SaveOutcome.CANCELLED), "Penang itinerary.pdf"))
    }
}
