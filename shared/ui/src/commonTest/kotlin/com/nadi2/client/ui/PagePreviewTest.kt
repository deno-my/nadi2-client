package com.nadi2.client.ui

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.pages.SavedPage
import com.nadi2.client.ui.pages.PageReads
import com.nadi2.client.ui.pages.PageRequest
import com.nadi2.client.ui.pages.measured
import com.nadi2.client.ui.pages.measuredHeight
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TestTimeSource
import kotlinx.coroutines.test.runTest

class PagePreviewTest {
    private val request = PageRequest("p1", "Plan", "s1")

    @Test
    fun theScriptComesAfterTheDoctypeSoThePageKeepsItsMode() {
        val html = measured("<!doctype html>\n<html><p>Hi</p></html>")
        assertTrue(html.startsWith("<!doctype html><script>"))
        assertTrue(html.endsWith("</script>\n<html><p>Hi</p></html>"))
        assertTrue(measured("<p>Hi</p>").startsWith("<script>"))
    }

    @Test
    fun aPagesOwnTitleIsNoHeight() {
        assertEquals(900f, measuredHeight("nadi2-preview-height:900"))
        for (title in listOf(null, "", "Weekly plan", "nadi2-preview-height:", "nadi2-preview-height:NaN", "nadi2-preview-height:-4")) assertNull(measuredHeight(title))
    }

    @Test
    fun aPageIsReadOnceForItsCardAndForOpeningIt() = runTest {
        val clock = TestTimeSource()
        var count = 0
        val reads = PageReads(clock) { Nadi2Result.Success(SavedPage(it.pageId, "Plan", "${++count}")) }
        suspend fun html(version: Int = 0, again: Boolean = false) = (reads.read(request, version, again) as Nadi2Result.Success).value.html
        assertEquals("1", html(version = 1))
        assertEquals("1", html())
        // A newer version in the chat, a reload and time each read it again.
        assertEquals("2", html(version = 2))
        assertEquals("3", html(again = true))
        clock += 6.minutes
        assertEquals("4", html())
    }

    @Test
    fun aFailedReadIsNotKept() = runTest {
        var count = 0
        val reads = PageReads { if (++count == 1) Nadi2Result.Failure(Nadi2Error.Network("down")) else Nadi2Result.Success(SavedPage(it.pageId, "Plan", "")) }
        assertTrue(reads.read(request) is Nadi2Result.Failure)
        assertTrue(reads.read(request) is Nadi2Result.Success)
    }
}
