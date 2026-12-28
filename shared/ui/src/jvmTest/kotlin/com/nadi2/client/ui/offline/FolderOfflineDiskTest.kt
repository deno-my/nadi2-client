package com.nadi2.client.ui.offline

import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FolderOfflineDiskTest {
    private val folder = createTempDirectory("offline-test").toFile()

    @AfterTest
    fun clean() {
        folder.deleteRecursively()
    }

    @Test
    fun keepsWhatItIsGiven() {
        val outside = File(folder, "outside").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val root = File(folder, "new/offline")
        checkOfflineDisk(FolderOfflineDisk(root), outside.path)
        if ("posix" in root.toPath().fileSystem.supportedFileAttributeViews()) {
            assertEquals("rwx------", PosixFilePermissions.toString(Files.getPosixFilePermissions(root.toPath())))
        }
    }

    @Test
    fun aWriteThatWasCutOffIsNotSeen() {
        val root = File(folder, "offline")
        File(root, "x").mkdirs()
        File(root, "x/half.json.part").writeText("half")
        assertEquals(emptyList(), FolderOfflineDisk(root).list("x"))
    }

    @Test
    fun aRunWithACacheOfItsOwnKeepsNothingUnlessItNamesAFolder() {
        fun folderFor(vararg properties: Pair<String, String>) = offlineFolder((mapOf("os.name" to "Mac OS X", "user.home" to "/Users/aina") + properties)::get)
        assertEquals(File("/Users/aina/Library/Caches/Nadi2/offline"), folderFor())
        assertNull(folderFor("nadi2.cacheDir" to "/tmp/x"))
        assertEquals(File("/tmp/y"), folderFor("nadi2.cacheDir" to "/tmp/x", "nadi2.offlineDir" to "/tmp/y"))
    }
}
