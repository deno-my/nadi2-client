package com.nadi2.client.ui

import com.nadi2.client.core.AppMessages
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.data.settings.AppLanguage
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The app is whole in every language it offers: a string added in one only would show in English. */
class LanguagesTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
    private val resources = File(root, "shared/ui/src/commonMain/composeResources")

    private fun strings(folder: String): Map<String, String> = File(resources, folder).listFiles { f -> f.extension == "xml" }!!
        .flatMap { file -> ENTRY.findAll(file.readText()).map { "${file.name}/${it.groupValues[2]}" to it.groupValues[3] } }.toMap()

    @Test
    fun everyStringIsInEveryLanguageWithTheSameGaps() {
        val english = strings("values")
        assertTrue(english.size > 2_000, "the strings were found")
        for (language in AppLanguage.entries - AppLanguage.ENGLISH) {
            val other = strings("values-${language.tag}")
            assertEquals(english.keys, other.keys, language.tag)
            val gaps = english.keys.filter { key -> GAP.findAll(english.getValue(key)).map { it.value }.toSet() != GAP.findAll(other.getValue(key)).map { it.value }.toSet() }
            assertEquals(emptyList(), gaps, language.tag)
        }
    }

    @Test
    fun everyStringOfTheIphoneAppIsInEveryLanguage() {
        val files = File(root, "apps/ios/Nadi2").listFiles { f -> f.extension == "xcstrings" }!!
        assertTrue(files.size >= 3)
        for (file in files) {
            val text = file.readText()
            val entries = Regex("\"localizations\"").findAll(text).count()
            for (language in AppLanguage.entries) assertEquals(entries, Regex("\"${language.tag}\"\\s*:").findAll(text).count(), "${file.name} ${language.tag}")
        }
    }

    @Test
    fun theAppsOwnReasonsHaveWordsInEveryLanguage() {
        val messages = AppMessages::class.java.declaredFields.filter { it.type == String::class.java }.map { it.get(null) as String }
        assertTrue(messages.size > 10)
        for (message in messages) assertNotNull(errorCopy(Nadi2Error.Unexpected(message)), message)
    }

    private companion object {
        val ENTRY = Regex("<(string|plurals)\\s+name=\"([^\"]+)\"[^>]*>([\\s\\S]*?)</\\1>")
        val GAP = Regex("%\\d\\$[a-z]")
    }
}
