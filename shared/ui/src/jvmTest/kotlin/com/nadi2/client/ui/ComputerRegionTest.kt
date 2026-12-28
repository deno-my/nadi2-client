package com.nadi2.client.ui

import androidx.compose.ui.ImageComposeScene
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

/**
 * Dates on a Windows or Linux computer, where Java says the region once, as it starts. The app then makes
 * its own language Java's default, so each case starts a Java of its own, as the app does.
 */
class ComputerRegionTest {
    private fun written(app: String, vararg java: String): String {
        val process = ProcessBuilder(listOf(File(System.getProperty("java.home"), "bin/java").path, "-Djava.awt.headless=true") + java + listOf("-cp", System.getProperty("java.class.path"), ComputerRegion::class.java.name, app))
            .redirectError(ProcessBuilder.Redirect.INHERIT).apply { environment().keys.removeAll { it == "LANG" || it.startsWith("LC_") } }.start()
        val said = process.inputStream.bufferedReader().readText()
        assertEquals(true, process.waitFor(1, TimeUnit.MINUTES) && process.exitValue() == 0, said)
        return said.lines().last { it.isNotBlank() }
    }

    /** Windows in American English with its regional format set to English (Malaysia). */
    @Test
    fun theRegionIsReadBeforeTheAppSetsItsLanguage() {
        val malaysia = arrayOf("-Duser.language=en", "-Duser.country=US", "-Duser.language.format=en", "-Duser.country.format=MY")
        assertEquals("en | 14 Jan | 4:05 pm | MONDAY", written("en", *malaysia).lowercaseClock())
        assertEquals("ms | 14 Jan | 4:05 PTG | MONDAY", written("ms", *malaysia))
    }

    private fun String.lowercaseClock() = replace("PM", "pm")

    private fun linux(vararg variables: Pair<String, String>) = systemDates({ null }, variables.toMap()::get).localeTag

    /** Ubuntu's settings write the chosen formats in LC_TIME, which Java does not read. */
    @Test
    fun linuxWritesDatesAsItsFormatsSay() {
        assertEquals("en-MY", linux("LANG" to "en_US.UTF-8", "LC_TIME" to "en_MY.UTF-8"))
        assertEquals("ms-MY", linux("LANG" to "en_US.UTF-8", "LC_TIME" to "ms_MY"))
        assertEquals("ca-ES", linux("LANG" to "ca_ES.UTF-8@valencia"))
        assertEquals("en-GB", linux("LC_ALL" to "en_GB.UTF-8", "LC_TIME" to "en_US.UTF-8", "LANG" to "en_US.UTF-8"))
        assertEquals("en-US", linux("LC_ALL" to "", "LC_TIME" to "", "LANG" to "en_US.UTF-8"))
        val dates = systemDates({ null }, mapOf("LANG" to "en_US.UTF-8", "LC_TIME" to "en_MY.UTF-8")::get)
        assertEquals(DayOfWeek.MONDAY, dates.firstDayOfWeek)
        assertEquals("14 Jan", JavaDateTimeFormat(formatLocaleTag("en", dates.localeTag), dates.hour24).date(LocalDate(2026, 1, 14), withYear = false))
    }

    @Test
    fun aLinuxWithoutARegionGoesByJava() {
        val java = systemFormatLocale.toLanguageTag()
        for (value in listOf("C", "C.UTF-8", "POSIX", "en", "nonsense")) assertEquals(java, linux("LC_TIME" to value, "LANG" to "en_GB.UTF-8"), value)
        assertEquals(java, linux())
    }

    /** What a Mac says of itself comes before both. */
    @Test
    fun aMacIsAskedFirst() = assertEquals("en-US-u-rg-myzzzz", systemDates(mapOf("AppleLocale" to "en_US@rg=myzzzz")::get, mapOf("LC_TIME" to "en_GB.UTF-8")::get).localeTag)
}

/** Shows the app's language as the app does, then writes a date with what Java said of the computer. */
internal object ComputerRegion {
    @JvmStatic
    fun main(args: Array<String>) {
        val scene = ImageComposeScene(10, 10) { ProvideAppLanguage(args.single()) {} }
        scene.render()
        scene.close()
        val dates = systemDates { null }
        val format = JavaDateTimeFormat(formatLocaleTag(args.single(), dates.localeTag), dates.hour24)
        val clock = format.time(LocalTime(16, 5)).replace('\u202f', ' ').replace('\u00a0', ' ')
        println(listOf(Locale.getDefault().toLanguageTag(), format.date(LocalDate(2026, 1, 14), withYear = false), clock, dates.firstDayOfWeek).joinToString(" | "))
    }
}
