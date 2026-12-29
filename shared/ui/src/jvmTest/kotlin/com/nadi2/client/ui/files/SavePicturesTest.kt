package com.nadi2.client.ui.files

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.test.runTest

/** Saving several pictures at once: into a folder of a computer, and to a phone's Photos. */
class SavePicturesTest {
    private val folder = Files.createTempDirectory("nadi2-save").toFile()
    private val source = File(folder, "source").apply { writeText("new") }
    private val chosen = File(folder, "chosen").apply { mkdirs() }

    @AfterTest
    fun clean() {
        folder.deleteRecursively()
    }

    @Test
    fun aFileThatIsThereIsNeverReplaced() {
        File(chosen, "beach.png").writeText("old")
        File(chosen, "beach 2.png").writeText("old too")
        assertEquals("beach 3.png", copyBeside(source, chosen, "beach.png")?.name)
        assertEquals("beach 4.png", copyBeside(source, chosen, "beach.png")?.name)
        assertEquals(listOf("old", "old too", "new", "new"), listOf("beach.png", "beach 2.png", "beach 3.png", "beach 4.png").map { File(chosen, it).readText() })
    }

    @Test
    fun aNameWithoutAnEndingGetsItsNumberToo() {
        assertEquals("beach", copyBeside(source, chosen, "beach")?.name)
        assertEquals("beach 2", copyBeside(source, chosen, "beach")?.name)
    }

    @Test
    fun whatCannotBeCopiedAnswersNull() {
        assertNull(copyBeside(File(folder, "missing"), chosen, "beach.png"))
        assertNull(copyBeside(source, File(folder, "no such folder"), "beach.png"))
        assertEquals(0, chosen.list()?.size)
    }

    private val three = listOf("a", "b", "c").map { NamedFile("/tmp/$it", "$it.png") }

    private fun saveAll(vararg outcomes: SaveOutcome): SaveAllResult {
        lateinit var result: SaveAllResult
        FakeFileActions(*outcomes).saveAll(three) { result = it }
        return result
    }

    @Test
    fun onePictureThatFailsLeavesTheOthers() {
        assertEquals(SaveAllResult(SaveOutcome.SAVED_TO_PHOTOS, 3), saveAll(SaveOutcome.SAVED_TO_PHOTOS))
        assertEquals(SaveAllResult(SaveOutcome.SAVED_TO_PHOTOS, 2), saveAll(SaveOutcome.SAVED_TO_PHOTOS, SaveOutcome.FAILED, SaveOutcome.SAVED_TO_PHOTOS))
        assertEquals(SaveAllResult(SaveOutcome.FAILED, 0), saveAll(SaveOutcome.FAILED))
        assertEquals(SaveAllResult(SaveOutcome.PHOTOS_DENIED, 0), saveAll(SaveOutcome.PHOTOS_DENIED))
    }

    @Test
    fun oneNoticeTellsOfAll() = runTest {
        assertEquals("Saved 3 pictures", saveAllNotice(SaveAllResult(SaveOutcome.SAVED, 3), 3))
        assertEquals("Saved 3 pictures to Photos", saveAllNotice(SaveAllResult(SaveOutcome.SAVED_TO_PHOTOS, 3), 3))
        assertEquals("Saved 1 of 3 pictures. The others could not be saved.", saveAllNotice(SaveAllResult(SaveOutcome.SAVED, 1), 3))
        assertEquals("Could not save the pictures.", saveAllNotice(SaveAllResult(SaveOutcome.FAILED, 0), 3))
        assertEquals("Allow Nadi Bot to add photos in Settings to save pictures.", saveAllNotice(SaveAllResult(SaveOutcome.PHOTOS_DENIED, 0), 3))
        assertNull(saveAllNotice(SaveAllResult(SaveOutcome.CANCELLED, 0), 3))
    }
}
