package com.nadi2.client.ui.pages

import com.nadi2.client.data.pages.HeardFromPage
import com.nadi2.client.data.pages.PageMessage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import platform.Foundation.NSBundle
import platform.Foundation.NSDate
import platform.Foundation.NSRunLoop
import platform.Foundation.dateWithTimeIntervalSinceNow
import platform.Foundation.runUntilDate

/**
 * The iPhone's own page view, with a page in it that no screen shows. WebKit runs only inside an
 * app, so this does nothing as the bare program Gradle starts: put `test.kexe` in one to run it.
 */
class PageViewIosTest {
    private val heard = mutableListOf<HeardFromPage>()

    private fun check(script: String) {
        if (NSBundle.mainBundle.bundleIdentifier != null) assertEquals(listOf("Saturday"), sectionsOf(script))
    }

    private fun sectionsOf(script: String): List<String> {
        val bridge = PageBridge.open { heard += it }
        val view = PageView(locked = false, bridge)
        view.show(bridge.wrap("""<!DOCTYPE html><html><head></head><body><h2>Saturday</h2><script>$script</script></body></html>""", PageOffers(reply = true))!!)
        var tries = 0
        while (heard.isEmpty() && tries++ < 60) {
            NSRunLoop.currentRunLoop.runUntilDate(NSDate.dateWithTimeIntervalSinceNow(0.25))
            bridge.askSections()
        }
        view.close()
        return assertIs<PageMessage.Sections>(heard.firstOrNull()?.message, "the page was never heard").sections.map { it.name }
    }

    @Test
    fun theAppAndItsPageHearEachOther() = check("")

    @Test
    fun aPageCannotLeaveItsFrame() = check("location.href = 'data:text/html,<h2>Elsewhere</h2>'")
}
