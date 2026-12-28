package com.nadi2.client.desktop.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.desktop.fake.FakeBots
import com.nadi2.client.desktop.fake.FakeNadi2Server
import com.nadi2.client.desktop.fake.OffscreenWebs
import com.nadi2.client.ui.HomeScreen
import com.nadi2.client.ui.HomeStart
import com.nadi2.client.ui.SidebarViewModel
import com.nadi2.client.ui.components.LocalAvatarClock
import com.nadi2.client.ui.components.LocalWindowChrome
import com.nadi2.client.ui.components.WindowChrome
import com.nadi2.client.ui.pages.LocalHiddenWebs
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image as SkiaImage
import java.io.File

/*
 * Mockups only: how the app could keep clear of an iPad's clock, battery and keyboard in landscape.
 * The app is its real home on made-up data. The clock, the battery and the keyboard are stand-ins,
 * measured on an iPad Pro 13-inch simulator with iPadOS 27.0.
 */

/** The iPad's status bar: its safe area at the top. */
private val StatusBar = 32.dp

/** Where the date ends, from the left, and the battery's side starts, from the right. */
private val ClockEnd = 163.dp
private val BatteryRoom = 95.dp

private val KeyboardHeight = 498.dp

/** What the short bar covers from the end of the screen up. */
private val ShortBarHeight = 68.dp

private enum class Top { TODAY, BELOW, SHARED }

private enum class Keys(val room: Dp) { NONE(0.dp), FULL(KeyboardHeight), SHORT(ShortBarHeight) }

private class Mock(val name: String, val top: Top, val listOpen: Boolean = true, val keys: Keys = Keys.NONE, val dark: Boolean = true, val width: Int = 1376, val height: Int = 1032)

private val mocks = listOf(
    Mock("today-list-open", Top.TODAY),
    Mock("today-list-collapsed", Top.TODAY, listOpen = false),
    Mock("a-list-open", Top.BELOW),
    Mock("a-list-collapsed", Top.BELOW, listOpen = false),
    Mock("b-list-open", Top.SHARED),
    Mock("b-list-collapsed", Top.SHARED, listOpen = false),
    Mock("keyboard-full", Top.BELOW, keys = Keys.FULL),
    Mock("keyboard-short-bar", Top.BELOW, keys = Keys.SHORT),
    Mock("a-light", Top.BELOW, dark = false),
    Mock("a-duo-951x669", Top.BELOW, width = 951, height = 669),
)

@Composable
private fun MockHome(server: FakeNadi2Server, mock: Mock) {
    val session = remember { server.session(signedIn = true) }
    val preferences = remember { InMemoryLocalPreferences(mapOf(SidebarViewModel.KEY_EXPANDED to mock.listOpen)) }
    val chrome = remember {
        if (mock.top != Top.SHARED) WindowChrome()
        else WindowChrome(titleBarInset = ClockEnd + 12.dp) { modifier, strip -> Box(modifier) { Box(Modifier.padding(end = BatteryRoom)) { strip() } } }
    }
    CompositionLocalProvider(LocalWindowChrome provides chrome) {
        Box(Modifier.fillMaxSize().background(Nadi2Theme.colors.rail).padding(top = if (mock.top == Top.BELOW) StatusBar else 0.dp, bottom = mock.keys.room)) {
            HomeScreen(session, session.state.value as SessionState.SignedIn, preferences = preferences, start = HomeStart(chatWithBot = FakeBots.TRAVEL), offlineDisk = null)
        }
    }
}

@Composable
private fun SystemBar() {
    val ink = if ((Nadi2Theme.colors.background.luminance() < 0.5f)) Color.White else Color.Black
    Box(Modifier.fillMaxWidth().height(StatusBar)) {
        Row(Modifier.align(Alignment.CenterStart).padding(start = 25.dp), horizontalArrangement = Arrangement.spacedBy(11.dp)) {
            for (words in listOf("9:41 AM", "Tue 29 Dec")) Text(words, color = ink, fontSize = 13.6.sp, fontWeight = FontWeight.Medium)
        }
        Row(Modifier.align(Alignment.CenterEnd).padding(end = 26.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(1.5.dp)) {
                for (bar in listOf(4, 6, 9, 11)) Box(Modifier.size(3.dp, bar.dp).background(ink, RoundedCornerShape(1.dp)))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(1.dp)) {
                for (arc in listOf(15, 9, 4)) Box(Modifier.size(arc.dp, 3.dp).background(ink, RoundedCornerShape(2.dp)))
            }
            Box(Modifier.size(25.dp, 12.dp).background(ink, RoundedCornerShape(4.dp)))
        }
    }
}

@Composable
private fun Keyboard(modifier: Modifier) {
    val dark = (Nadi2Theme.colors.background.luminance() < 0.5f)
    val ink = if (dark) Color.White else Color.Black
    Column(modifier.fillMaxWidth().height(KeyboardHeight).clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)).background(if (dark) Color(0xFF212121) else Color(0xFFCBCCD1)).padding(horizontal = 5.dp)) {
        Row(Modifier.fillMaxWidth().height(63.dp), verticalAlignment = Alignment.CenterVertically) {
            for (word in listOf("I", "The", "I'm")) Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Text(word, color = ink, fontSize = 17.sp) }
        }
        val rows = listOf(
            listOf("`", "1", "2", "3", "4", "5", "6", "7", "8", "9", "0", "-", "=", "delete"),
            listOf("tab", "q", "w", "e", "r", "t", "y", "u", "i", "o", "p", "[", "]", "\\"),
            listOf("caps", "a", "s", "d", "f", "g", "h", "j", "k", "l", ";", "'", "return"),
            listOf("shift", "z", "x", "c", "v", "b", "n", "m", ",", ".", "/", "shift "),
            listOf("emoji", ".?123", "mic", " ", ".?123 ", "hide"),
        )
        for ((index, row) in rows.withIndex()) Row(Modifier.padding(bottom = 9.dp).fillMaxWidth().height(if (index == 0) 59.dp else 79.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for (key in row) Box(
                Modifier.weight(if (key == " ") 4.6f else if (key.length > 1) 1.6f else 1f).fillMaxHeight().background(if (dark) Color(0xFF444444) else Color.White, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) { Text(key.trim(), color = ink, fontSize = if (key.trim().length > 1) 16.sp else 24.sp) }
        }
    }
}

/** The bar that stays when the keyboard is hidden with its own key. */
@Composable
private fun ShortBar(modifier: Modifier) {
    Row(
        modifier.offset(x = 373.dp, y = (-24).dp).size(630.dp, 44.dp).background(Color(0xFF3A3D44), CircleShape).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (word in listOf("keys", "I", "The", "I'm", "mic")) Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Text(word, color = Color.White, fontSize = 17.sp) }
    }
}

private fun draw(server: FakeNadi2Server, mock: Mock, out: File) {
    server.reset()
    val scene = ImageComposeScene((mock.width * DENSITY).toInt(), (mock.height * DENSITY).toInt(), Density(DENSITY)) {
        CompositionLocalProvider(LocalAvatarClock provides { 1_000L }, LocalHiddenWebs provides OffscreenWebs.shared, LocalLifecycleOwner provides remember { ShownLifecycle() }) {
            Nadi2Theme(darkTheme = mock.dark, formFactor = Nadi2FormFactor.TOUCH) {
                Box(Modifier.fillMaxSize()) {
                    MockHome(server, mock)
                    SystemBar()
                    if (mock.keys == Keys.FULL) Keyboard(Modifier.align(Alignment.BottomCenter))
                    if (mock.keys == Keys.SHORT) ShortBar(Modifier.align(Alignment.BottomStart))
                }
            }
        }
    }
    try {
        scene.settle(millis = 4_000)
        if (mock.keys != Keys.NONE) {
            val box = scene.nodes().filter { SemanticsActions.SetText in it.config }.maxBy { it.boundsInRoot.top }
            box.config[SemanticsActions.SetText].action?.invoke(AnnotatedString("Can we leave an hour later on Sunday?"))
            scene.settle(millis = 700)
        }
        File(out, "${mock.name}.png").writeBytes(scene.render(System.nanoTime()).encodeToData(EncodedImageFormat.PNG)!!.bytes)
        println("  ${mock.name}")
    } finally {
        scene.close()
    }
}

/** One sheet: each row a label and its pictures. The rows for today's keyboard are captures of the running app. */
private fun overview(out: File, captures: File) {
    fun mock(name: String) = File(out, "$name.png")
    val rows = listOf(
        "Today" to listOf("List open (drawn)" to mock("today-list-open"), "List collapsed (drawn)" to mock("today-list-collapsed")),
        "A: strip below the status bar (recommended)" to listOf("List open" to mock("a-list-open"), "List collapsed" to mock("a-list-collapsed")),
        "B: one shared row" to listOf("List open" to mock("b-list-open"), "List collapsed" to mock("b-list-collapsed")),
        "Keyboard today (captures of the running app)" to listOf("Full keyboard" to File(captures, "ipad-keyboard-open.png"), "Short bar" to File(captures, "ipad-statusbar-normal-keyboard-bar.png")),
        "Keyboard, new design (with A)" to listOf("Full keyboard" to mock("keyboard-full"), "Short bar" to mock("keyboard-short-bar")),
        "A elsewhere" to listOf("Light" to mock("a-light"), "iPhone Duo inner display, 951 x 669" to mock("a-duo-951x669")),
    )
    val scene = ImageComposeScene(2 * 1000 + 72, rows.size * 850 + 24, Density(1f)) {
        Nadi2Theme(darkTheme = true, formFactor = Nadi2FormFactor.TOUCH) {
            Column(Modifier.fillMaxSize().background(Color(0xFF30333A)).padding(24.dp)) {
                for ((title, pictures) in rows) Column(Modifier.height(850.dp)) {
                    Text(title, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        for ((label, file) in pictures) Column(Modifier.width(1000.dp)) {
                            Text(label, Modifier.padding(vertical = 4.dp), color = Color(0xFFC9CCD3), fontSize = 18.sp)
                            Image(remember { SkiaImage.makeFromEncoded(file.readBytes()).toComposeImageBitmap() }, null, Modifier.fillMaxWidth(), filterQuality = FilterQuality.High)
                        }
                    }
                }
            }
        }
    }
    File(out, "overview.png").writeBytes(scene.render().encodeToData(EncodedImageFormat.PNG)!!.bytes)
    scene.close()
}

fun main(args: Array<String>) {
    val out = File(args[0]).also { it.mkdirs() }
    val only = args.getOrNull(2).orEmpty()
    val server = FakeNadi2Server(showcase = true)
    for (mock in mocks) if (mock.name.startsWith(only)) draw(server, mock, out)
    overview(out, File(args[1]))
    kotlin.system.exitProcess(0)
}
