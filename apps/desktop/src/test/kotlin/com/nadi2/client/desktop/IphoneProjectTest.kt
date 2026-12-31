package com.nadi2.client.desktop

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The project file of the iPhone app is written by hand, and Git joins two changes to it without a word. */
class IphoneProjectTest {
    /** Xcode keeps the last of two entries with one id, so a file would go into another program than its own. */
    @Test
    fun everyEntryHasAnIdOfItsOwn() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
        val ids = Regex("^\\s*([0-9A-F]{24}) (/\\*.*?\\*/ )?= \\{", RegexOption.MULTILINE).findAll(File(root, "apps/ios/Nadi2.xcodeproj/project.pbxproj").readText()).map { it.groupValues[1] }.toList()
        assertTrue(ids.size > 50, "the entries were found")
        assertEquals(emptySet(), ids.groupingBy { it }.eachCount().filterValues { it > 1 }.keys)
    }
}
