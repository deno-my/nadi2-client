package com.nadi2.client.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.data.thread.AttachmentLimits
import com.nadi2.client.data.thread.PendingFile
import com.nadi2.client.data.thread.SkipReason
import com.nadi2.client.data.thread.SkippedFile
import com.nadi2.client.data.thread.UploadStatus
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ComposerAttachmentsUiTest {
    private val files = listOf(
        PendingFile("f1", "Penang itinerary.pdf", "application/pdf", 245_760, null, UploadStatus.Uploaded("a1")),
        PendingFile("f2", "notes.txt", "text/plain", 300, null, UploadStatus.Uploading(100)),
        PendingFile("f3", "hotel-receipt.pdf", "application/pdf", 120_000, null, UploadStatus.Failed(Nadi2Error.Network("offline"))),
    )

    @Test
    fun chipsNameTheFilesAndOfferRemoveAndRetry() = runComposeUiTest {
        val removed = mutableListOf<String>()
        val retried = mutableListOf<String>()
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                ComposerFileChips(files, onRemove = { removed += it }, onRetry = { retried += it })
            }
        }
        onNodeWithText("Penang itinerary.pdf").assertExists()
        onNodeWithText("PDF, 240 KB").assertExists()
        onNodeWithText("Uploading").assertExists()
        onNodeWithText("Upload failed. Retry").assertExists()

        onNodeWithContentDescription("Remove notes.txt").performClick()
        onNodeWithContentDescription("Upload hotel-receipt.pdf again").performClick()
        assertEquals(listOf("f2"), removed)
        assertEquals(listOf("f3"), retried)
    }

    @Test
    fun skippedFilesAreNamedWithWhy() = runComposeUiTest {
        var dismissed = false
        setContent {
            Nadi2Theme(darkTheme = false, formFactor = Nadi2FormFactor.DESKTOP) {
                Column {
                    SkippedFilesNote(
                        listOf(SkippedFile("beach-video.mov", SkipReason.TOO_LARGE), SkippedFile("tool.exe", SkipReason.NOT_SUPPORTED)),
                        AttachmentLimits(),
                        onDismiss = { dismissed = true },
                    )
                }
            }
        }
        onNodeWithText("Skipped beach-video.mov (over 10 MB)\nSkipped tool.exe (this type of file can't be sent)").assertExists().performClick()
        assertEquals(true, dismissed)
    }
}
