package com.nadi2.client.ui.files

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.artifacts.TableText
import com.nadi2.client.data.thread.ChatFileCache
import com.nadi2.client.data.thread.ChatTarget
import com.nadi2.client.data.thread.MemoryFileCacheDisk
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.waitFor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class TableFileUiTest {
    private val target = ChatTarget(botId = "b1")

    /** A chat's card for the file [name] that holds [text], and the viewer it opens. */
    private fun ComposeUiTest.chat(name: String, text: ByteArray, form: Nadi2FormFactor = Nadi2FormFactor.DESKTOP, seen: (TableFile) -> Unit = {}) {
        val files = ChatFiles(ChatFileCache(MemoryFileCacheDisk(), { _, _, onChunk ->
            onChunk(text, text.size)
            Nadi2Result.Success("text/csv")
        }))
        setContent {
            var open by mutableStateOf<TableFile?>(null)
            Nadi2Theme(darkTheme = false, formFactor = form) {
                CompositionLocalProvider(
                    LocalChatFiles provides files,
                    LocalChatFileHost provides ChatFileHost(target, onOpenImage = {}, onNotice = {}, onOpenTable = {
                        open = it
                        seen(it)
                    }),
                ) {
                    FileCard(MessagePart.File("art_1", name, "text/csv", text.size.toLong()), "CSV", target)
                    open?.let { TableFileViewer(it, onClose = { open = null }) }
                }
            }
        }
        onNodeWithText(name).performClick()
    }

    private fun ComposeUiTest.table(table: TableText) = setContent {
        Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) { Box(Modifier.size(400.dp, 300.dp)) { FileTable(table, rememberTableWidths(table)) } }
    }

    @Test
    fun aCardOpensItsRowsAsPlainWordsAndClosesAgain() = runComposeUiTest {
        var read: TableFile? = null
        chat("fares.csv", "Ferry,Fare\n**Fast** <b>,\"1,50\"\n".encodeToByteArray()) { read = it }
        waitFor("Ferry")
        assertTrue(shows("**Fast** <b>") && shows("1,50") && shows("1"), "signs are words here, and the row has its number")
        assertTrue(shows("Copy rows") && shows("Download") && shows("Open in…"))
        assertFalse(shows("Showing the first 1 rows. Open the file in another app to see them all."))
        assertEquals("fares.csv", read?.openName)
        onNodeWithContentDescription("Copy rows").performClick()
        waitFor("Copied")
        onNodeWithContentDescription("Close table").performClick()
        waitUntil { !shows("Ferry") }
    }

    @Test
    fun aLongFileSaysThatThisIsItsStart() = runComposeUiTest {
        var read: TableFile? = null
        val text = "n\n" + (1..2_500).joinToString("\n") { "row $it" }
        chat("long.csv", text.encodeToByteArray(), Nadi2FormFactor.TOUCH) { read = it }
        waitFor("Showing the first 2,000 rows. Open the file in another app to see them all.")
        assertTrue(shows("Download") && !shows("Save to Files"))
        assertEquals(text.length.toLong(), read?.size, "the whole file is there to save and to open")
        assertTrue(shows("row 1") && !shows("row 1500"), "only the rows in sight are laid out")
    }

    @Test
    fun aFileThatIsNoTableSaysSoAndOpensElsewhere() = runComposeUiTest {
        var read: TableFile? = null
        chat("broken.csv", byteArrayOf(0x50, 0x4B, 3, 4, 0, 0)) { read = it }
        waitFor("This file cannot be shown as a table. Open it in another app.")
        assertTrue(shows("Open in…") && shows("Download") && !shows("Copy rows"))
        assertNotNull(read)
        assertNull(read!!.table)
    }

    @Test
    fun theTitlesAndNumbersStayWhileItScrollsBothWays() = runComposeUiTest {
        val rows = List(500) { row -> List(40) { "r${row}c$it" } }
        table(TableText(List(40) { "title $it" }, rows))
        val top = onNodeWithText("title 0").getBoundsInRoot().top
        val side = onNodeWithText("1").getBoundsInRoot().right
        assertFalse(shows("title 39") || shows("r0c39"), "columns out of sight are not laid out")

        onNode(hasScrollToIndexAction()).performScrollToIndex(300)
        waitFor("r300c0")
        assertEquals(top, onNodeWithText("title 0").getBoundsInRoot().top)
        assertFalse(shows("r0c0"))

        onNodeWithTag(FILE_TABLE_TAG).performSemanticsAction(SemanticsActions.ScrollBy) { it(100_000f, 0f) }
        waitFor("title 39")
        assertTrue(shows("r300c39") && !shows("title 0"), "the titles go sideways with their cells")
        assertEquals(top, onNodeWithText("title 39").getBoundsInRoot().top)
        assertEquals(side, onNodeWithText("301").getBoundsInRoot().right)
        assertTrue(onNodeWithText("title 39").getBoundsInRoot().right <= 400.dp)
        val range = onNodeWithTag(FILE_TABLE_TAG).fetchSemanticsNode().config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange)!!
        assertEquals(range.maxValue(), range.value())
    }
}
