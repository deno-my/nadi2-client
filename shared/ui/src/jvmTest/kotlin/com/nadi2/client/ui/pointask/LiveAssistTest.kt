package com.nadi2.client.ui.pointask

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class LiveAssistTest {
    /** Until all of it is built. */
    @Test
    fun itIsHidden() = assertFalse(LIVE_ASSIST)

    /** No bot, routine, link, notification or server message has a way to start it or to say yes: only these places name what does. */
    @Test
    fun onlyTheMenuStartsItAndOnlyAllowSaysYes() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
        val sources = listOf("shared", "apps").flatMap { File(root, it).listFiles().orEmpty().toList() }.map { File(it, "src") }.flatMap { src ->
            src.walk().filter { it.extension == "kt" && it.relativeTo(src).path.split(File.separator).first().let { set -> set == "main" || set.endsWith("Main") } }
        }
        fun naming(what: Regex) = sources.filter { file -> file.readLines().any { what.containsMatchIn(it) && !it.startsWith("import ") } }.map { it.name }.sorted()
        assertEquals(true, sources.size > 200)
        assertEquals(listOf("LiveStart.kt", "MacLiveAssist.kt"), naming(Regex("\\bLiveYes\\(")), "who can say yes")
        assertEquals(listOf("LivePermissions.kt", "LiveStart.kt"), naming(Regex("\\bLiveGrant\\(")), "who makes a permission")
        assertEquals(listOf("LiveSession.kt", "MacLiveBar.kt"), naming(Regex("\\bLiveOnce\\(")), "who can say yes to buying")
        assertEquals(listOf("MacComputer.kt", "MacLiveAssist.kt"), naming(Regex("\\bMacLiveAssist\\b")), "who can open it")
        assertEquals(listOf("Main.kt"), naming(Regex("\\blive\\.start\\(")), "who opens it")
    }
}
