package com.nadi2.client.ui.files

import kotlin.io.encoding.Base64
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import platform.UIKit.UIPasteboard

/** Copying a picture to a clipboard of the test's own. */
class PictureClipboardIosTest {
    private val board = UIPasteboard.pasteboardWithUniqueName()
    private val gif = Base64.decode("R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7")

    @AfterTest
    fun clean() = UIPasteboard.removePasteboardWithName(board.name)

    @Test
    fun otherAppsGetTheFileItselfAndAPng() {
        val kinds = pasteboardKinds(CopiedPicture("dot.gif", gif))
        assertEquals(setOf("com.compuserve.gif", "public.png"), kinds.keys)
        assertTrue(board.takes(kinds))
        assertEquals(gif.size.toULong(), board.dataForPasteboardType("com.compuserve.gif")?.length)
        assertNotNull(board.dataForPasteboardType("public.png"))
        assertNotNull(board.image)
    }

    @Test
    fun whatIsNoPictureHasNothingToCopy() = assertTrue(pasteboardKinds(CopiedPicture("dot.gif", "words".encodeToByteArray())).isEmpty())
}
