package com.nadi2.client.desktop

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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
        assertEquals(IPHONE, known.toSet())
    }

    /** Swift leaves out what is between `#if DEBUG` and `#endif` of a Release build. */
    @Test
    fun aReleaseOfTheIphoneAppIsBuiltWithoutIt() {
        for (path in IPHONE) {
            val release = withoutDebug(File(root, path).readText())
            assertFalse(SOUND_CHECK.containsMatchIn(release), path)
        }
        assertEquals("", withoutDebug(File(root, IPHONE.first { "SoundCheck" in it }).readText()).lines().filterNot { it.startsWith("//") }.joinToString("").trim())
        val project = File(root, "apps/ios/Nadi2.xcodeproj/project.pbxproj").readText()
        val configurations = Regex("isa = XCBuildConfiguration;[\\s\\S]*?name = (\\w+);").findAll(project).toList()
        // Two for the project and two for each target: the app, its three extensions, the Watch app and its watch face.
        assertEquals(14, configurations.size)
        for (configuration in configurations.filter { it.groupValues[1] == "Release" }) {
            assertFalse(Regex("SWIFT_ACTIVE_COMPILATION_CONDITIONS|OTHER_SWIFT_FLAGS|\\bDEBUG\\b").containsMatchIn(configuration.value))
        }
    }

    @Test
    fun whatIsForDebugIsFound() {
        assertEquals("a\nd\n", withoutDebug("a\n#if DEBUG\nb\n#if os(iOS)\nc\n#endif\n#endif\nd\n"))
        assertEquals("a\nc\n", withoutDebug("a\n  #if DEBUG\nb\n  #else\nc\n  #endif\n"))
    }

    private fun withoutDebug(source: String): String {
        // For each open `#if`, whether it is `#if DEBUG` and what follows is left out.
        val open = ArrayDeque<Pair<Boolean, Boolean>>()
        return source.lines().filter { line ->
            val word = line.trim()
            when {
                word.startsWith("#if") -> open.addLast((word == "#if DEBUG").let { it to it })
                word == "#endif" -> return@filter !open.removeLast().first && open.none { it.second }
                word == "#else" && open.last().first -> {
                    open[open.lastIndex] = true to false
                    return@filter false
                }
            }
            open.none { it.second }
        }.joinToString("\n")
    }

    private companion object {
        val SOUND_CHECK = Regex("sound.?check", RegexOption.IGNORE_CASE)
        val IPHONE = setOf("apps/ios/Nadi2/Calls/SoundCheck.swift", "apps/ios/Nadi2/ContentView.swift")
    }
}
