package com.nadi2.client.desktop

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The sound check is for developers. No build that people get holds it, so none can open it. */
class DevToolsTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }

    @Test
    fun onlyADevelopmentBuildForAMacGetsIt() {
        // The release, a build that takes updates, and a development build, as build.gradle.kts decides. The packaging
        // stops when it is found in one of the first two.
        assertEquals("false, false, true", System.getProperty("nadi2.devTools"))
        val classes = System.getProperty("nadi2.mainClasses").split(File.pathSeparator).flatMap { folder -> File(folder).walk().filter { it.extension == "class" } }
        assertTrue(classes.any { it.name == "MainKt.class" }, "the classes were found")
        assertEquals(emptyList(), classes.filter { "/dev/" in it.path || "SoundCheck" in it.name })
        // It was built, apart from them.
        Class.forName("com.nadi2.client.desktop.dev.SoundCheck")
    }

    @Test
    fun theCodeOfEveryBuildDoesNotKnowIt() {
        val sources = listOf("shared", "apps").flatMap { top -> File(root, top).walk().onEnter { it.name != "build" }.filter { it.extension in setOf("kt", "swift") } }
        val known = sources.filter { SOUND_CHECK.containsMatchIn(it.readText()) }.map { it.relativeTo(root).path }.filter { "/src/test/" !in it && "/src/devTools/" !in it }
        assertEquals(emptyList(), known)
    }

    private companion object {
        val SOUND_CHECK = Regex("sound.?check", RegexOption.IGNORE_CASE)
    }
}
