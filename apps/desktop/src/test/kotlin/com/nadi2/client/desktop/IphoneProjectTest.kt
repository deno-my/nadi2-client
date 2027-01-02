package com.nadi2.client.desktop

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The project file of the iPhone app is written by hand, and Git joins two changes to it without a word. */
class IphoneProjectTest {
    private val ios = File(generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }, "apps/ios")
    private val project = File(ios, "Nadi2.xcodeproj/project.pbxproj").readText()

    /** Xcode keeps the last of two entries with one id, so a file would go into another program than its own. */
    @Test
    fun everyEntryHasAnIdOfItsOwn() {
        val ids = Regex("^\\s*([0-9A-F]{24}) (/\\*.*?\\*/ )?= \\{", RegexOption.MULTILINE).findAll(project).map { it.groupValues[1] }.toList()
        assertTrue(ids.size > 50, "the entries were found")
        assertEquals(emptySet(), ids.groupingBy { it }.eachCount().filterValues { it > 1 }.keys)
    }

    /** With other names an update would take people's Watch app away, or the bots from their watch faces. */
    @Test
    fun theWatchAppKeepsTheNamesItAlwaysHad() {
        for (app in listOf("com.nadi2.app", "com.nadi2.app.dev")) {
            for (id in listOf("$app.watchkitapp", "$app.watchkitapp.complications")) assertEquals(1, project.split("PRODUCT_BUNDLE_IDENTIFIER = $id;").size - 1, id)
            assertEquals(1, project.split("INFOPLIST_KEY_WKCompanionAppBundleIdentifier = $app;").size - 1, app)
        }
        val groups = Regex("NADI_APP_GROUP = (.*);").findAll(project).groupingBy { it.groupValues[1] }.eachCount()
        // The app, widgets, share sheet, Watch app and complications.
        assertEquals(mapOf("group.com.nadi2.app.dev" to 5, "group.com.nadi2.app" to 5), groups)
        for (version in listOf("CURRENT_PROJECT_VERSION", "MARKETING_VERSION")) assertEquals(1, Regex("$version = (.*);").findAll(project).map { it.groupValues[1] }.toSet().size, "one $version for all")

        val shelf = File(ios, "Nadi2Watch/WatchShelf.swift").readText()
        for (name in listOf("complicationKind = \"WatchChatComplication\"", "scheme = \"nadi2-watch\"", "\"watch-chats.json\"", "struct ChatEntity:", "struct ChatEntityQuery:")) assertTrue(name in shelf, name)
        val face = File(ios, "Nadi2WatchComplications/Nadi2Complications.swift").readText()
        for (name in listOf("struct ChatComplication: Widget", "struct ChatComplicationIntent: WidgetConfigurationIntent", "var bot: ChatEntity?")) assertTrue(name in face, name)
        assertTrue("struct TalkToBotIntent: AppIntent" in File(ios, "Nadi2Watch/WatchShortcuts.swift").readText())
        assertTrue("<string>nadi2-watch</string>" in File(ios, "Nadi2Watch/Info.plist").readText())
    }
}
