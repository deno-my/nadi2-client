package com.nadi2.client.desktop.screenshots

import java.io.File
import org.jetbrains.skia.Color
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.Font
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.FontStyle
import org.jetbrains.skia.Image
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface

private val NAME = Regex("""call-(\d.*?)(-malay)?-(mac|iphone)-(light|dark)\.png""")
private const val WIDTH = 1560f
private const val GAP = 32f

/** A picture on a sheet, [width] pixels wide; [part] of it only, in points. */
private class Shown(val file: String, val width: Float, val part: Rect? = null)

/** What stands side by side under a [title]. */
private class SheetLine(val title: String, val tiles: List<Shown>)

private val PHONE_BAR = Rect.makeLTRB(0f, 612f, 390f, 820f)
private val MAC_BAR = Rect.makeLTRB(372f, 590f, 1274f, 794f)
private val MAC_CARD = Rect.makeLTRB(880f, 40f, 1274f, 700f)
private val MAC_CHAT = Rect.makeLTRB(372f, 0f, 1274f, 794f)

/** Copies the call pictures of [out] to `calls`, under names that read well, with four sheets that show every state. */
internal fun callOverviews(out: File) {
    val to = File(out, "calls").apply { mkdirs() }
    for (file in out.listFiles().orEmpty()) {
        val (name, malay, device, theme) = NAME.matchEntire(file.name)?.destructured ?: continue
        file.copyTo(File(to, name + (if ("ipad" in name) "" else "-$device") + (if (malay.isEmpty()) "" else "-malay") + (if (theme == "dark") "-dark" else "") + ".png"), overwrite = true)
    }

    fun both(title: String, name: String, look: String = "", phone: Rect? = null, mac: Rect? = null) = SheetLine(title, listOf(Shown("$name-iphone$look", 440f, phone), Shown("$name-mac$look", 1024f, mac)))
    fun bar(title: String, name: String, look: String = "") = both(title, "$name-bar", look, PHONE_BAR, MAC_BAR)
    val phoneDialog = Rect.makeLTRB(0f, 260f, 390f, 600f)
    val macDialog = Rect.makeLTRB(300f, 250f, 980f, 550f)

    sheet(to, "overview-1-start-and-problems", listOf(
        both("1. Call button in the empty message box", "01-call-button", phone = PHONE_BAR, mac = MAC_BAR),
        both("7. Microphone refused", "07-microphone-refused", phone = phoneDialog, mac = macDialog),
        SheetLine("8. No model credit: the bot cannot answer, the call stays on", listOf(Shown("08-no-model-credit-bar-iphone", 350f), Shown("08-no-model-credit-full-iphone", 350f), Shown("08-no-model-credit-full-mac", 350f, MAC_CARD))),
        SheetLine("8. The same in the bar, Mac", listOf(Shown("08-no-model-credit-bar-mac", 1024f, MAC_CHAT))),
        both("9. A meeting has the microphone", "09a-used-by-meeting", phone = PHONE_BAR, mac = MAC_BAR),
        both("9. Dictation has it: the round button is Send, so no call can start", "09b-used-by-dictation", phone = PHONE_BAR, mac = MAC_BAR),
    ))
    sheet(to, "overview-2-bar", listOf(
        bar("2. Calling", "02-calling"),
        bar("3. Listening", "03a-listening"),
        bar("3. Thinking", "03b-thinking"),
        bar("3. Speaking", "03c-speaking"),
        bar("4. Muted", "04-muted"),
        bar("5. Reconnecting", "05-reconnecting"),
        bar("6. Call ended, with a reason", "06-ended"),
        bar("10. Turn by turn: nothing heard", "10-not-caught"),
        SheetLine("11. Approval waiting\t12. Code asked for\t13. In another chat\t13. In Settings", listOf("11-approval-bar", "12-code-bar", "13a-in-another-chat", "13b-in-settings").map { Shown("$it-iphone", 350f) }),
        SheetLine("", listOf("11-approval-bar", "12-code-bar").map { Shown("$it-mac", 732f, MAC_CHAT) }),
        SheetLine("", listOf("13a-in-another-chat", "13b-in-settings").map { Shown("$it-mac", 732f) }),
    ))
    val full = listOf(
        "2. Calling" to "02-calling-full", "3. Listening" to "03a-listening-full", "3. Thinking" to "03b-thinking-full", "3. Speaking" to "03c-speaking-full",
        "4. Muted" to "04-muted-full", "5. Reconnecting" to "05-reconnecting-full", "6. Call ended" to "06-ended-full", "10. Nothing heard" to "10-not-caught-full",
        "11. Approval waiting" to "11-approval-full", "12. Code asked for" to "12-code-full", "14. Speed menu" to "14-speed-menu",
    )
    sheet(to, "overview-3-full-call", full.chunked(4).flatMap { four ->
        listOf(SheetLine(four.joinToString("\t") { it.first }, four.map { Shown("${it.second}-iphone", 350f) }), SheetLine("", four.map { Shown("${it.second}-mac", 350f, MAC_CARD) }))
    })
    sheet(to, "overview-4-card-ipad-dark-malay", listOf(
        SheetLine("15. Call card, closed\tOpen\tOpen, Mac", listOf(Shown("15a-card-closed-iphone", 350f), Shown("15b-card-open-iphone", 350f), Shown("15b-card-open-mac", 732f, MAC_CHAT))),
        SheetLine("15. Closed on the Mac: light, dark, Malay", listOf("", "-dark", "-malay").map { Shown("15a-card-closed-mac$it", 477f, Rect.makeLTRB(772f, 40f, 1274f, 340f)) }),
        SheetLine("16. iPad: full call and bar", listOf(Shown("16a-ipad-full", 732f), Shown("16b-ipad-bar", 732f))),
        bar("Dark: listening", "03a-listening", "-dark"),
        bar("Dark: thinking", "03b-thinking", "-dark"),
        bar("Dark: speaking", "03c-speaking", "-dark"),
        bar("Malay: listening", "03a-listening", "-malay"),
        bar("Malay: thinking", "03b-thinking", "-malay"),
        bar("Malay: speaking", "03c-speaking", "-malay"),
        SheetLine("Full call, speaking: dark and Malay", listOf("-iphone-dark", "-iphone-malay").map { Shown("03c-speaking-full$it", 350f) } + listOf("-mac-dark", "-mac-malay").map { Shown("03c-speaking-full$it", 350f, MAC_CARD) }),
        SheetLine("Call card: dark and Malay, iPhone", listOf("15a-card-closed-iphone-dark", "15b-card-open-iphone-dark", "15a-card-closed-iphone-malay", "15b-card-open-iphone-malay").map { Shown(it, 350f) }),
        SheetLine("Call card: dark and Malay, Mac", listOf("15b-card-open-mac-dark", "15b-card-open-mac-malay").map { Shown(it, 732f, MAC_CHAT) }),
    ))
}

private fun sheet(folder: File, name: String, lines: List<SheetLine>) {
    val files = lines.flatMap { it.tiles }.map { File(folder, "${it.file}.png") }
    // Only some pictures were drawn.
    if (files.any { !it.isFile }) return
    val font = Font(FontMgr.default.matchFamilyStyle("Helvetica", FontStyle.BOLD), 30f)
    val images = lines.map { line -> line.tiles.map { it to Image.makeFromEncoded(File(folder, "${it.file}.png").readBytes()) } }
    fun Shown.source(image: Image) = part?.let { Rect.makeLTRB(it.left * 2, it.top * 2, it.right * 2, it.bottom * 2) } ?: Rect.makeWH(image.width.toFloat(), image.height.toFloat())
    fun Shown.height(image: Image) = source(image).let { width * it.height / it.width }
    val heights = images.map { line -> line.maxOf { (tile, image) -> tile.height(image) } }
    val total = GAP + lines.indices.sumOf { (heights[it] + GAP + if (lines[it].title.isEmpty()) 0f else 46f).toDouble() }.toFloat()
    val surface = Surface.makeRasterN32Premul(WIDTH.toInt(), total.toInt())
    surface.canvas.clear(Color.makeRGB(205, 207, 212))
    var y = GAP
    for ((i, line) in lines.withIndex()) {
        if (line.title.isNotEmpty()) {
            var x = GAP
            for ((n, title) in line.title.split('\t').withIndex()) {
                surface.canvas.drawString(title, x, y + 28f, font, Paint().apply { color = Color.makeRGB(30, 32, 36) })
                x += line.tiles[n].width + GAP
            }
            y += 46f
        }
        var x = GAP
        for ((tile, image) in images[i]) {
            surface.canvas.drawImageRect(image, tile.source(image), Rect.makeXYWH(x, y, tile.width, tile.height(image)), FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR), null, true)
            x += tile.width + GAP
        }
        y += heights[i] + GAP
    }
    File(folder, "$name.png").writeBytes(surface.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)!!.bytes)
    println("  $name.png  ${surface.width}x${surface.height}px")
}
