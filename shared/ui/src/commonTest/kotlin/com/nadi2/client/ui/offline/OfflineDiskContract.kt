package com.nadi2.client.ui.offline

import com.nadi2.client.data.offline.OfflineDisk
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What every platform's [disk], empty at first, does. [outside] is the whole path of a file with the bytes 1, 2, 3. */
internal fun checkOfflineDisk(disk: OfflineDisk, outside: String) {
    assertEquals(emptyList(), disk.list(""))
    assertNull(disk.read("a/b/c.json"))
    assertFalse(disk.has("a/b/c.json"))

    val bytes = ByteArray(5_000) { it.toByte() }
    assertTrue(disk.write("a/b/c.json", bytes))
    assertTrue(disk.write("top", ByteArray(0)))
    assertTrue(disk.has("a/b/c.json"))
    assertFalse(disk.has("a/b"), "a folder is no file")
    assertContentEquals(bytes, disk.read("a/b/c.json"))
    assertContentEquals(ByteArray(0), disk.read("top"))
    assertContentEquals(bytes.copyOf(10), disk.readHead("a/b/c.json", 10))
    assertContentEquals(bytes, disk.readHead("a/b/c.json", 9_000))
    assertEquals(setOf("a" to true, "top" to false), disk.list("").mapTo(HashSet()) { it.name to it.folder })
    val entry = disk.list("a/b").single()
    assertEquals("c.json" to 5_000L, entry.name to entry.size)
    assertTrue(entry.usedAt > 1_700_000_000_000, "${entry.usedAt}")

    assertTrue(disk.write("a/b/c.json", byteArrayOf(9)), "written over")
    assertContentEquals(byteArrayOf(9), disk.read("a/b/c.json"))

    assertTrue(disk.copyIn(outside, "files/x"))
    assertTrue(disk.copyIn(outside, "files/x"), "copied over")
    assertContentEquals(byteArrayOf(1, 2, 3), disk.read("files/x"))
    assertFalse(disk.copyIn("$outside-missing", "files/y"))
    assertFalse(disk.has("files/y"))
    assertEquals(listOf("x"), disk.list("files").map { it.name })
    disk.touch("files/x")
    assertTrue(disk.locate("files/x").endsWith("/files/x"))

    assertTrue(disk.write("files/y", byteArrayOf(1)))
    assertTrue(disk.append("files/y", byteArrayOf(2, 3)))
    assertContentEquals(byteArrayOf(1, 2, 3), disk.read("files/y"))
    assertFalse(disk.append("files/none", byteArrayOf(1)))

    // A file stands where a folder is needed.
    assertFalse(disk.write("top/under", byteArrayOf(1)))

    disk.delete("a")
    disk.delete("missing")
    assertFalse(disk.has("a/b/c.json"))
    assertEquals(setOf("top", "files"), disk.list("").mapTo(HashSet()) { it.name })
}
