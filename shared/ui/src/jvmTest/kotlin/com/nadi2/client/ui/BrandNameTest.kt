package com.nadi2.client.ui

import com.nadi2.client.core.AppInfo
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * People see "Nadi Bot" everywhere. "Nadi2" stays only in names they never see: packages, bundle
 * ids, headers, setting keys. This reads the sources, so a new string with the old name fails here.
 */
class BrandNameTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }

    private fun sources(vararg extensions: String): List<File> = listOf("shared", "apps").flatMap { top ->
        File(root, top).walk().onEnter { it.name != "build" && it.name != "openapi" && it.name != ".gradle" }
            .filter { it.isFile && it.extension in extensions && !it.path.contains(TEST_SOURCES) && it.name != "Package.swift" }.toList()
    }

    private fun File.at() = relativeTo(root).path

    @Test
    fun noTranslatedTextCarriesTheOldName() {
        val files = sources("xml").filter { "/values" in it.path }
        assertTrue(files.size > 20, "the string files were found")
        val bad = files.flatMap { file ->
            XML_TEXT.findAll(file.readText()).map { it.groupValues[1] }.filter { it.contains("nadi2", ignoreCase = true) }.map { "${file.at()}: $it" }
        }
        assertEquals(emptyList(), bad)
    }

    @Test
    fun noTextInTheCodeCarriesTheOldName() {
        val files = sources("kt", "swift")
        assertTrue(files.size > 100, "the sources were found")
        val bad = files.flatMap { file ->
            oldNamesIn(file.readText()).map { "${file.at()}: $it" }
        }
        assertEquals(emptyList(), bad)
    }

    /** The lines of [source]'s texts that carry the old name. */
    private fun oldNamesIn(source: String): List<String> =
        LITERAL.findAll(COMMENT.replace(source, "")).map { TEMPLATE.replace(it.value, "") }.filter { OLD_NAME in it && it !in NEVER_SHOWN }
            .map { it.lines().first { line -> OLD_NAME in line }.trim() }.toList()

    @Test
    fun theOldNameIsFoundInEveryKindOfText() {
        val quotes = "\"\"\""
        assertEquals(listOf("\"Open Nadi2\""), oldNamesIn("val a = \"Open Nadi2\""))
        assertEquals(listOf("\"Say \\\"hi\\\" to Nadi2\""), oldNamesIn("val a = \"Say \\\"hi\\\" to Nadi2\""))
        assertEquals(listOf("\"Nadi2\""), oldNamesIn("f(\"C:\\\\\", \"Nadi2\")"))
        assertEquals(listOf("Nadi2 here"), oldNamesIn("val a = $quotes\n  one \"line\"\n  Nadi2 here\n$quotes"))
        assertEquals(listOf("\"Nadi2\""), oldNamesIn("/* a */ val a = \"Nadi2\" // b"))
        assertEquals(emptyList(), oldNamesIn("// \"Nadi2\"\n/** \"Nadi2\" */\nval Nadi2 = \"\${Nadi2.name} is open\""))
    }

    /** Linux gives a thread half the stack a Mac does, and the drawings of the icons are texts of thousands of letters. */
    @Test
    fun aVeryLongTextIsReadOnASmallStack() {
        val long = "M1.5 2 ".repeat(20_000)
        val quotes = "\"\"\""
        val source = "/* $long */\nval a = \"$long\\n$long Nadi2\"\nval b = $quotes$long Nadi2$quotes\nval c = \"${"\\n".repeat(50_000)}Nadi2\""
        var found: Result<Int>? = null
        Thread(null, { found = runCatching { oldNamesIn(source).size } }, "small stack", 256 * 1024).apply { start() }.join()
        assertEquals(3, found!!.getOrThrow())
    }

    @Test
    fun noTextOfTheIphoneAppItselfCarriesTheOldName() {
        val files = sources("xcstrings")
        assertTrue(files.size >= 3, "the string files were found")
        assertEquals(emptyList(), files.filter { it.readText().contains("nadi2", ignoreCase = true) }.map { it.at() })
    }

    @Test
    fun theInstalledAppsAreCalledNadiBot() {
        val xcode = File(root, "apps/ios/Nadi2.xcodeproj/project.pbxproj").readText()
        val names = Regex("INFOPLIST_KEY_CFBundleDisplayName = (.*);").findAll(xcode).map { it.groupValues[1].trim('"') }.toList()
        // The app and its notification, widget and share extensions and the Watch app, each for debug and release.
        assertEquals(List(10) { "Nadi Bot" }, names)

        val desktop = File(root, "apps/desktop/build.gradle.kts").readText()
        assertTrue("packageName = \"Nadi Bot\"" in desktop)
        assertTrue("description = \"Nadi Bot desktop client\"" in desktop)

        val plist = XML_TEXT.findAll(File(root, "apps/ios/Nadi2/Info.plist").readText()).map { it.groupValues[1] }
        assertEquals(emptyList(), plist.filter { it.contains("nadi2", ignoreCase = true) }.toList())
        val web = File(root, "apps/web/src/wasmJsMain/resources/index.html").readText()
        assertTrue("<title>Nadi Bot" in web)
    }

    /** Settings shows the installed version on a phone and [AppInfo.VERSION] elsewhere, so they must not drift apart. */
    @Test
    fun everyAppCarriesTheSameVersion() {
        val xcode = File(root, "apps/ios/Nadi2.xcodeproj/project.pbxproj").readText()
        val ios = Regex("MARKETING_VERSION = (.*);").findAll(xcode).map { it.groupValues[1] }.toSet()
        val desktop = Regex("packageVersion = \"(.*)\"").find(File(root, "apps/desktop/build.gradle.kts").readText())!!.groupValues[1]
        val android = Regex("versionName = \"(.*)\"").find(File(root, "apps/android/build.gradle.kts").readText())!!.groupValues[1]
        assertEquals(setOf(AppInfo.VERSION), ios + desktop + android)
    }

    private companion object {
        const val OLD_NAME = "Nadi2"

        /** The cache folder keeps its name so files already there stay found; "Nadi2 credits" is only looked for, in errors saved long ago; the others are names of code objects. */
        val NEVER_SHOWN = setOf("\"Library/Caches/Nadi2\"", "\"Nadi2PageLinks\"", "\"Nadi2PagePrinter\"", "\"Nadi2 pinch listener\"", "\"Nadi2 credits\"")
        val TEST_SOURCES = Regex("/src/(\\w*Test|test)/")
        val XML_TEXT = Regex("<(?:string|item)\\b[^>]*>([^<]*)<")
        val COMMENT = Regex("(?m)/\\*[\\s\\S]*?\\*/|^\\s*//.*$")
        val TEMPLATE = Regex("\\$\\{[^}]*}")

        /** The possessive `*+` never goes back, so Java reads a text of any length in a loop; a plain `*` calls itself for every letter. */
        val LITERAL = Regex("\"\"\"[\\s\\S]*?\"\"\"|\"(?:[^\"\\\\\\n]++|\\\\.)*+\"")
    }
}
