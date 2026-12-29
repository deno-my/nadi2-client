package com.nadi2.client.computer.live

import com.nadi2.client.computer.ControlBounds
import com.nadi2.client.computer.UiControl
import com.nadi2.client.computer.host.ScreenAction
import com.nadi2.client.computer.host.json
import com.nadi2.client.data.live.LiveAsk
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The buying check on the windows of `buying-pages.json`, which is for the server's check too. */
class BuyingCheckTest {
    private val file = json(checkNotNull(javaClass.getResourceAsStream("/buying-pages.json")).use { it.readBytes().decodeToString() }).jsonObject

    private fun JsonObject.text(key: String) = get(key)?.takeIf { it != JsonNull }?.jsonPrimitive?.contentOrNull

    private fun controls(lines: JsonArray): List<UiControl> = lines.flatMapIndexed { y, line ->
        line.jsonArray.mapIndexed { x, it ->
            val control = it.jsonObject
            val role = control.getValue("role").jsonPrimitive.content
            val window = if (control["dialog"] == JsonPrimitive(true)) DIALOG else 11
            UiControl("$window/$y.$x", role, control.text("name").orEmpty(), control.text("text").orEmpty(), ControlBounds(x * 200, y * 40, 180, control.text("height")?.toInt() ?: 30), role == "AXTextField" || role == "AXTextArea", focused = false)
        }
    }

    private fun named(controls: List<UiControl>, which: JsonElement): UiControl {
        val number = which.jsonPrimitive.takeUnless { it.isString }?.intOrNull
        return if (number != null) controls.filter { it.role == "AXButton" }[number] else assertNotNull(controls.firstOrNull { it.name == which.jsonPrimitive.content }, "$which")
    }

    /** "refused", the question, or null. */
    private fun answer(controls: List<UiControl>, step: JsonObject): String? {
        val focused = step["in"]?.let { named(controls, it) }
        val now = controls.map { it.copy(focused = it === focused) }
        val page = LivePage(now, setOf(DIALOG).filter { id -> now.any { it.id.startsWith("$id/") } }.toSet())
        val used = (step["press"] ?: step["fill"])?.let { named(now, it) }
        val action = when {
            "press" in step -> ScreenAction.Click(element = now.indexOf(used))
            "fill" in step -> ScreenAction.SetValue(now.indexOf(used), step.text("text").orEmpty())
            "key" in step -> ScreenAction.Key(step.text("key").orEmpty())
            else -> ScreenAction.Type(step.text("type").orEmpty())
        }
        val check = BuyingCheck(page)
        val asks = check.of(action, used, page)
        return if (asks.isPress && check.refusesPresses) "refused" else asks.why?.name
    }

    @Test
    fun everyPageAsksWhatItShould() {
        val wrong = file.getValue("pages").jsonArray.map { it.jsonObject }.flatMap { page ->
            val controls = controls(page.getValue("lines").jsonArray)
            page.getValue("steps").jsonArray.map { it.jsonObject }.mapNotNull { step ->
                val wanted = if (step["refused"] == JsonPrimitive(true)) "refused" else step.text("ask")
                val given = answer(controls, step)
                "${page.text("language")} ${page.text("name")}: $step gave $given".takeIf { given != wanted }
            }
        }
        assertTrue(wrong.isEmpty(), wrong.joinToString("\n"))
    }

    @Test
    fun theQuestionShowsWhatIsWrittenThereAndNothingElse() {
        val orders = file.getValue("pages").jsonArray.map { it.jsonObject }.filter { "order" in it }
        for (page in orders) {
            val controls = controls(page.getValue("lines").jsonArray)
            val wanted = page.getValue("order").jsonObject
            val pressed = named(controls, page.getValue("steps").jsonArray.first().jsonObject.getValue("press"))
            assertEquals(LiveOrder(wanted.text("item"), wanted.text("total"), wanted.text("seller")), LiveOrder.on(LivePage(controls), pressed), "${page.text("language")} ${page.text("name")}")
        }
        assertTrue(orders.size >= LANGUAGES.size)
    }

    /** It may ask when nothing is bought, but not so often that people stop reading. */
    @Test
    fun ordinaryWindowsSeldomLeadToAQuestion() {
        val all = file.getValue("ordinary").jsonArray.map { it.jsonObject }
        assertEquals(50, all.size)
        var steps = 0
        val asked = all.flatMap { window ->
            fun words(key: String) = window[key]?.jsonArray.orEmpty().map { it.jsonPrimitive.content }
            var y = 0
            fun control(role: String, name: String, text: String = "") = UiControl("11/${y++}", role, name, text, ControlBounds(0, y * 40, 100, 30), role == "AXTextField", focused = false)
            val controls = words("texts").map { control("AXStaticText", "", it) } + words("fields").map { control("AXTextField", it) } + words("presses").map { control("AXButton", it) }
            val presses = controls.filter { it.role == "AXButton" }.map { ScreenAction.Click(controls.indexOf(it)) to it }
            val fills = controls.filter { it.role == "AXTextField" }.map { ScreenAction.SetValue(controls.indexOf(it), "Text") to it }
            val returns = controls.filter { it.role == "AXTextField" }.map { ScreenAction.Key("return") to it }
            (presses + fills + returns).mapNotNull { (action, control) ->
                steps++
                val now = controls.map { it.copy(focused = it === control) }
                val page = LivePage(now)
                BuyingCheck(page).of(action, now.first { it.id == control.id }.takeIf { action !is ScreenAction.Key }, page).why?.let { "${window.text("name")}: ${action::class.simpleName} ${control.name} gave $it" }
            }
        }
        val windows = asked.map { it.substringBefore(':') }.distinct()
        println("The buying check asked for ${asked.size} of $steps steps, in ${windows.size} of 50 ordinary windows:\n${asked.joinToString("\n")}")
        assertTrue(windows.size <= 5, asked.joinToString("\n"))
    }

    @Test
    fun everyListHasEveryLanguage() {
        for (list in listOf("buys", "harmless", "shop", "total", "notTotal", "seller")) assertEquals(LANGUAGES, BuyingWords.languages(list), list)
        assertEquals(LANGUAGES + "fi", file.getValue("pages").jsonArray.map { it.jsonObject.text("language") }.toSet())
    }

    /** The server checks with the same three files. Change its copies and the values in its test together with these. */
    @Test
    fun theServerHasTheSameFiles() {
        val files = mapOf(
            "/live/buying-words.json" to "8465813c6166034f6d1a87d4d09a04570146497502ee7d0fda2abb5a46bd00ae",
            "/buying-pages.json" to "309be5cb9bf0f330f047d0b858535e5c0864636c498c9558dc6a2487fa1a4493",
            "/live-asks.json" to "c383de5bbf6d4fc7ca6a6b372bbaf617320256e90b37bdaa4967d0661e202d05",
        )
        for ((name, hash) in files) {
            // Without its spaces, as each side lays them out in its own way.
            val content = json(checkNotNull(javaClass.getResourceAsStream(name)).use { it.readBytes().decodeToString() }).toString()
            assertEquals(hash, MessageDigest.getInstance("SHA-256").digest(content.toByteArray()).joinToString("") { "%02x".format(it) }, name)
        }
    }

    private companion object {
        const val DIALOG = 12L
        val LANGUAGES = setOf("en", "ms", "id", "zh", "ta", "ar", "ja", "ko", "th", "vi", "es", "fr", "de", "pt")
    }
}
