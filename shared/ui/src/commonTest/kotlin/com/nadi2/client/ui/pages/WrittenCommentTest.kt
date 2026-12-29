package com.nadi2.client.ui.pages

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.test.runTest

/** A comment being written belongs to the page it is written on, for as long as that is open. */
class WrittenCommentTest {
    private val host = PageHost { Nadi2Result.Failure(Nadi2Error.Network("offline")) }

    private fun written(pageId: String) = host.writtenOn(pageId).text.text.toString()

    @Test
    fun itStaysWhileThePageLoadsAgainAndGoesWithThePage() = runTest {
        host.open(PageRequest("p1", "Plan", "home"))
        host.writtenOn("p1").text.setTextAndPlaceCursorAtEnd("Too hot")
        host.load(again = true)
        assertEquals("Too hot", written("p1"), "also when it could not be read")
        host.open(PageRequest("p1", "Plan, renamed", "home"))
        assertEquals("Too hot", written("p1"))

        host.open(PageRequest("p2", "Budget", "home"))
        assertEquals("", written("p2"))
        host.open(PageRequest("p1", "Plan", "home"))
        assertEquals("", written("p1"))
        host.writtenOn("p1").text.setTextAndPlaceCursorAtEnd("Too early")
        host.close()
        host.open(PageRequest("p1", "Plan", "home"))
        assertEquals("", written("p1"))
    }
}
