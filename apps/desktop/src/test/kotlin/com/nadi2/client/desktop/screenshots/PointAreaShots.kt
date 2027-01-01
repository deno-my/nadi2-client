package com.nadi2.client.desktop.screenshots

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.AiConsent
import com.nadi2.client.data.auth.AiRecipient
import com.nadi2.client.data.point.PointBot
import com.nadi2.client.data.point.PointChat
import com.nadi2.client.data.point.PointNote
import com.nadi2.client.data.point.PointPick
import com.nadi2.client.data.point.PointPicture
import com.nadi2.client.data.point.PointRefusal
import com.nadi2.client.data.point.PointRole
import com.nadi2.client.data.point.PointSending
import com.nadi2.client.data.point.PointSource
import com.nadi2.client.data.point.PointingState
import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.data.point.ScreenPlace
import com.nadi2.client.data.thread.ChatFileCache
import com.nadi2.client.data.thread.ChatTarget
import com.nadi2.client.data.thread.MemoryFileCacheDisk
import com.nadi2.client.data.thread.PictureApi
import com.nadi2.client.data.thread.ThreadStore
import com.nadi2.client.data.thread.ThreadStores
import com.nadi2.client.data.voice.MicrophoneTurn
import com.nadi2.client.desktop.fake.FakeRecorder
import com.nadi2.client.ui.files.ChatFiles
import com.nadi2.client.ui.files.LocalChatFiles
import com.nadi2.client.ui.pointask.AnswerPanel
import com.nadi2.client.ui.pointask.AnswerView
import com.nadi2.client.ui.pointask.PictureNeed
import com.nadi2.client.ui.pointask.PointBox
import com.nadi2.client.ui.pointask.PointLayer
import com.nadi2.client.ui.pointask.PointWriting
import com.nadi2.client.ui.speech.Dictation
import com.nadi2.client.ui.speech.VoiceTyping
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Font
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.FontStyle
import org.jetbrains.skia.Paint
import org.jetbrains.skia.RRect
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface

private val CHART = ScreenBox(134, 208, 324, 180)
private val PHOTO = ScreenBox(180, 206, 440, 250)

/** An area over the sheet and the private window. */
private val BOTH = ScreenBox(462, 356, 388, 212)
private val PURPLE = PointBot("shop", "Shop helper", "s", "#A97EFE")
private val SCREEN = ScreenBox(0, 0, 1280, 800)

/** Voice typing with a made-up voice. */
private class Dictating(private val allowed: Boolean = true, private val asks: Boolean = false, val noCredit: Boolean = false) {
    fun typing(scope: CoroutineScope): VoiceTyping {
        val consent = AiConsent()
        val dictation = Dictation(
            scope, { Nadi2Result.Success(true) },
            consent = { if (asks) consent.ask(AiRecipient("v1", "OpenAI", AiRecipient.VOICE, privacyUrl = "https://openai.com/policies/privacy-policy")); null },
            transcribe = { if (noCredit) Nadi2Result.Failure(Nadi2Error.Http(402, "No", "VOICE_OUT_OF_CREDIT")) else Nadi2Result.Success("") },
            FakeRecorder(allowed), turn = MicrophoneTurn(),
        )
        return VoiceTyping(dictation, consent, openVoice = {})
    }
}

private fun pick(app: String, box: ScreenBox, png: ByteArray? = null, marked: Boolean = true, malay: Boolean = false) =
    PointPick(PointSource(app, PointRole.REGION, if (malay) "Kawasan" else "Area", picture = png?.let { PointPicture(it, box.width * 2, box.height * 2) }), box, 1, marked)

/** Pictures of an area, from marking it to the answer, over a made-up desktop. What is on it is the same drawing as the picture that is sent. */
internal fun pointAreaShots(shot: (screen: String, malay: Boolean, interact: (ImageComposeScene) -> Unit, content: @Composable () -> Unit) -> Unit) {
    fun each(name: String, interact: (ImageComposeScene) -> Unit = {}, content: @Composable (malay: Boolean) -> Unit) {
        for (malay in listOf(false, true)) shot("point-area-$name${if (malay) "-malay" else ""}", malay, interact) { content(malay) }
    }

    @Composable
    fun Layer(state: PointingState, at: ScreenBox, writing: PointWriting = PointWriting(), systemVersion: Int = 27) {
        val corner = DpOffset((at.x + at.width).dp, (at.y + at.height).dp)
        PointLayer(state, SCREEN, { corner }, here = true, manyBots = true, { if (at == PHOTO) null else NUMBERS_ICON }, PointBox(writing, { null }, onType = {}, onSend = {}), PictureNeed(systemVersion, {}, {}))
    }

    @Composable
    fun asking(malay: Boolean, words: String, sending: PointSending = PointSending.Writing, voice: Dictating = Dictating()): PointWriting {
        val scope = rememberCoroutineScope()
        return remember { PointWriting().also { it.open = true; it.sending = sending; it.voice = voice.typing(scope); it.text.setTextAndPlaceCursorAtEnd(words) } }
    }
    fun which(malay: Boolean) = if (malay) "Bulan mana yang paling menonjol di sini?" else "Which month stands out here?"
    fun at(box: ScreenBox) = ScreenPlace((box.x + box.width).toDouble(), (box.y + box.height).toDouble())

    each("1-drag") {
        Sheet()
        Layer(PointingState(PURPLE, taking = pick("Numbers", CHART)), CHART)
    }
    each("2-question") { malay ->
        Sheet()
        Layer(PointingState(PURPLE, picks = listOf(pick("Numbers", CHART, chart(Nadi2Theme.colors.isDark), malay = malay))), CHART, asking(malay, which(malay)))
    }
    fun talk(scene: ImageComposeScene) {
        scene.settle(millis = 600)
        scene.click(scene.nodes().last { n -> SemanticsActions.OnClick in n.config && n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it == "Dictate" || it == "Imlak" } }.boundsInRoot.center)
        // The button that is there now would show that the pointer is on it.
        scene.sendPointerEvent(PointerEventType.Move, Offset(4f, 4f))
        scene.settle(millis = 900)
    }
    for ((name, voice) in listOf("2f-question-talk" to Dictating(), "2f-question-not-allowed" to Dictating(allowed = false), "2f-question-may-it" to Dictating(asks = true), "2f-question-no-credit" to Dictating(noCredit = true))) each(name, {
        talk(it)
        if (voice.noCredit) {
            it.pressNamed(if (it.nodes().any { n -> "Stop dictating" in n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }) "Stop dictating" else "Henti taip suara")
        }
    }) { malay ->
        Sheet()
        Layer(PointingState(PURPLE, picks = listOf(pick("Numbers", CHART, chart(Nadi2Theme.colors.isDark), malay = malay))), CHART, asking(malay, which(malay), voice = voice))
    }
    each("2a-picture-comes") { malay ->
        Sheet()
        Layer(PointingState(PURPLE, taking = pick("Numbers", CHART)), CHART, asking(malay, which(malay)).also { it.about = CHART })
    }
    val low = ScreenBox(134, 560, 560, 150)
    for ((name, area) in listOf("2c-low" to low, "2d-full-screen" to SCREEN)) each(name) { malay ->
        Sheet()
        Layer(PointingState(PURPLE, picks = listOf(pick("Numbers", area, chart(Nadi2Theme.colors.isDark), malay = malay))), area, asking(malay, which(malay)).also { it.about = area })
    }
    for ((name, why) in listOf("2e-no-picture-failed" to PointRefusal.UNREADABLE, "2e-no-picture-password" to PointRefusal.PASSWORD, "2e-no-picture-not-allowed" to PointRefusal.NO_RECORDING)) each(name) { malay ->
        Sheet()
        Layer(PointingState(PURPLE, note = PointNote(why, CHART, at(CHART))), CHART, asking(malay, which(malay)).also { it.about = CHART })
    }
    each("2b-several") { malay ->
        val dark = Nadi2Theme.colors.isDark
        Sheet()
        val part = ScreenBox(134, 420, 200, 120)
        Layer(PointingState(PURPLE, picks = listOf(pick("Numbers", part, photo()), pick("Numbers", CHART.copy(width = 100), photo()), pick("Safari", BOTH.copy(x = 700, height = 60), photo()), pick("Numbers", CHART, chart(dark), malay = malay))), CHART, asking(malay, which(malay)))
    }
    each("3-no-text") { malay ->
        Page()
        Layer(PointingState(PURPLE, picks = listOf(pick("Safari", PHOTO, photo(), marked = false, malay = malay))), PHOTO, asking(malay, if (malay) "Berapa beg biji kopi yang tinggal?" else "How many bags of beans are left?"))
    }
    for ((name, talks) in listOf("4a-answer" to false, "4b-answer-talk" to true)) each(name, { it.settle(millis = 2_400); if (talks) talk(it) }) { malay ->
        val dark = Nadi2Theme.colors.isDark
        Sheet()
        val scope = rememberCoroutineScope()
        val panel = remember {
            val stores = ThreadStores(scope)
            val talk = Talk(scope, malay, { says("December. It is about twice the other months.", "Disember. Ia kira-kira dua kali ganda bulan lain.") }, null)
            val chat = PointChat.of(stores, PURPLE.id, MutableStateFlow(false)) { ThreadStore(talk.api, ChatTarget(botId = PURPLE.id), it, pictures = PictureApi(talk.transport)) }
            chat.message().send(which(malay), listOf(pick("Numbers", CHART, chart(dark), malay = malay)))
            AnswerPanel(scope, PURPLE, chat, MutableStateFlow(listOf(PURPLE, PointBot("b", "Accounts", "s"))), { null }, { null }, {}, {}, voiceOf = { Dictating().typing(scope) })
        }
        val files = remember { ChatFiles(ChatFileCache(MemoryFileCacheDisk(), { _, _, onChunk -> chart(dark).let { onChunk(it, it.size) }; Nadi2Result.Success("image/png") })) }
        CompositionLocalProvider(LocalChatFiles provides files) { AnswerView(panel, Modifier.offset(218.dp, 400.dp)) }
    }
    each("5-not-allowed") {
        Sheet()
        Layer(PointingState(PURPLE, note = PointNote(PointRefusal.NO_RECORDING, CHART, at(CHART))), CHART)
    }
    each("5-not-allowed-macos14") {
        Sheet()
        Layer(PointingState(PURPLE, note = PointNote(PointRefusal.NO_RECORDING, CHART, at(CHART))), CHART, systemVersion = 14)
    }
    for ((name, why) in listOf("6a-private" to PointRefusal.PRIVATE, "6a-password" to PointRefusal.PASSWORD, "6a-failed" to PointRefusal.UNREADABLE, "6a-own-window" to PointRefusal.OWN_WINDOW)) each(name) {
        Sheet()
        if (why == PointRefusal.PRIVATE) Private()
        Layer(PointingState(PURPLE, note = PointNote(why, BOTH, at(BOTH))), BOTH)
    }
    for ((name, error) in listOf("6b-refused" to Nadi2Error.Http(400, "No", "BAD_REQUEST"), "6c-not-sent" to Nadi2Error.Network(""))) each(name) { malay ->
        Sheet()
        val failed = PointSending.Failed(error, mayHaveIt = error is Nadi2Error.Network, ofPicture = true)
        Layer(PointingState(PURPLE, picks = listOf(pick("Numbers", CHART, chart(Nadi2Theme.colors.isDark), malay = malay))), CHART, asking(malay, which(malay), failed))
    }
}

@Composable
private fun Words(text: String, modifier: Modifier = Modifier, bold: Boolean = false, size: Int = 13, color: Color = if (Nadi2Theme.colors.isDark) Color(0xFFECECEE) else Color(0xFF1D1D1F)) =
    Text(text, modifier, color = color, style = Nadi2Theme.type.control.copy(fontSize = size.sp, lineHeight = (size + 6).sp, fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal))

/** A made-up window at [box] of the screen. What is in it has its place from the corner of the window. */
@Composable
internal fun Window(box: ScreenBox, title: String, private: Boolean = false, page: @Composable BoxScope.() -> Unit) {
    val dark = Nadi2Theme.colors.isDark
    val bar = if (private) Color(0xFF3A3B40) else if (dark) Color(0xFF2B2B2E) else Color(0xFFF0F0F2)
    Box(Modifier.offset(box.x.dp, box.y.dp).size(box.width.dp, box.height.dp).shadow(if (private) 24.dp else 0.dp, RoundedCornerShape(12.dp)).clip(RoundedCornerShape(12.dp)).background(if (dark) Color(0xFF1E1E20) else Color.White)) {
        Box(Modifier.fillMaxWidth().height(44.dp).background(bar)) {
            Row(Modifier.padding(14.dp), Arrangement.spacedBy(8.dp)) { for (light in listOf(0xFFFF5F57, 0xFFFEBC2E, 0xFF28C840)) Box(Modifier.size(12.dp).background(Color(light), CircleShape)) }
            if (private) Words(title, Modifier.align(Alignment.Center), bold = true, color = Color(0xFFF0F1F3)) else Words(title, Modifier.align(Alignment.Center), bold = true)
        }
        page()
    }
}

@Composable
private fun Drawing(png: ByteArray, box: ScreenBox) =
    Image(org.jetbrains.skia.Image.makeFromEncoded(png).toComposeImageBitmap(), null, Modifier.offset((box.x - 110).dp, (box.y - 64).dp).size(box.width.dp, box.height.dp))

@Composable
private fun Sheet() = Desktop {
    Words("Shop costs, December", Modifier.offset(32.dp, 62.dp), bold = true, size = 22)
    Drawing(chart(Nadi2Theme.colors.isDark), CHART)
    Column(Modifier.offset(32.dp, 360.dp).width(720.dp), Arrangement.spacedBy(28.dp)) {
        for (cells in listOf(listOf("Item", "November", "December"), listOf("Beans", "RM 4,210", "RM 4,380"), listOf("Milk", "RM 1,120", "RM 1,095"), listOf("Electricity", "RM 640", "RM 1,310"), listOf("Rent", "RM 3,500", "RM 3,500"))) {
            Row { for (cell in cells) Words(cell, Modifier.width(200.dp)) }
        }
    }
}

@Composable
private fun Page() = Desktop("Safari", "stock.example", listOf("File", "Edit", "View", "History", "Bookmarks", "Window")) {
    Words("Back room", Modifier.offset(70.dp, 62.dp), bold = true, size = 22)
    Drawing(photo(), PHOTO)
    Column(Modifier.offset(540.dp, 146.dp).width(420.dp), Arrangement.spacedBy(8.dp)) {
        Words("Shelf 2", bold = true, size = 14)
        Words("Photo from Monday 28 December", size = 14)
        Words("Beans on top, jars below. Send a new photo every Monday before the order goes out.", size = 14)
    }
}

@Composable
private fun Private() = Window(ScreenBox(640, 300, 500, 400), "Private window", private = true) {
    Column(Modifier.offset(30.dp, 70.dp), Arrangement.spacedBy(6.dp)) {
        Words("Birthday gifts", bold = true, size = 18)
        Words("Three ideas under RM 100")
    }
}

/** Twice as large as on the screen, as the Mac takes it. */
private fun png(box: ScreenBox, draw: org.jetbrains.skia.Canvas.() -> Unit): ByteArray {
    val surface = Surface.makeRasterN32Premul(box.width * 2, box.height * 2)
    surface.canvas.scale(2f, 2f)
    surface.canvas.draw()
    return surface.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)!!.bytes
}

private fun paint(color: Long) = Paint().also { it.color = color.toInt() }
private fun org.jetbrains.skia.Canvas.box(x: Int, y: Int, width: Int, height: Int, color: Long, round: Float = 0f) = drawRRect(RRect.makeXYWH(x.toFloat(), y.toFloat(), width.toFloat(), height.toFloat(), round), paint(color))

private val charts by lazy { listOf(false, true).associateWith(::drawnChart) }
private fun chart(dark: Boolean) = charts.getValue(dark)

private fun drawnChart(dark: Boolean) = png(CHART) {
    val ink = if (dark) 0xFFECECEE else 0xFF1D1D1F
    fun font(size: Float, style: FontStyle = FontStyle.NORMAL) = Font(FontMgr.default.matchFamilyStyle("Helvetica Neue", style), size)
    drawRect(Rect.makeWH(324f, 180f), paint(if (dark) 0xFF1E1E20 else 0xFFFFFFFF))
    drawString("Electricity, RM a month", 12f, 24f, font(13f, FontStyle.BOLD), paint(ink))
    for ((i, month) in listOf("Jul" to 610, "Aug" to 655, "Sep" to 590, "Oct" to 625, "Nov" to 640, "Dec" to 1310).withIndex()) {
        val (name, cost) = month
        val height = (cost * 0.074).toInt()
        box(16 + i * 50, 152 - height, 40, height, 0xFF2FA65A, 3f)
        for ((text, y) in listOf("$cost" to 146f - height, name to 168f)) font(11f).let { drawString(text, 36f + i * 50 - it.measureTextWidth(text) / 2, y, it, paint(ink)) }
    }
}

private val thePhoto by lazy {
    png(PHOTO) {
        fun bag(x: Int, y: Int, color: Long) {
            box(x, y, 52, 82, color, 5f)
            box(x + 10, y + 34, 32, 26, 0xFFF4EDE0, 3f)
        }
        fun jar(x: Int, y: Int, color: Long) {
            box(x + 5, y, 34, 10, 0xFF8C8F92, 3f)
            box(x, y + 9, 44, 55, 0xFFE9EEF0, 8f)
            box(x + 4, y + 26, 36, 34, color, 5f)
        }
        box(0, 0, 440, 250, 0xFFCFC6B8)
        for ((x, color) in listOf(40 to 0xFF7A4B32, 104 to 0xFF7A4B32, 168 to 0xFFA8693F)) bag(x, 32, color)
        for ((x, color) in listOf(286 to 0xFFC99A4B, 344 to 0xFF6E8B5B)) jar(x, 50, color)
        box(0, 114, 440, 12, 0xFF8A6A4B)
        for ((x, color) in listOf(48 to 0xFF6E8B5B, 106 to 0xFFC99A4B, 164 to 0xFFB4553D)) jar(x, 160, color)
        bag(300, 142, 0xFF7A4B32)
        box(0, 224, 440, 12, 0xFF8A6A4B)
    }
}

private fun photo() = thePhoto
