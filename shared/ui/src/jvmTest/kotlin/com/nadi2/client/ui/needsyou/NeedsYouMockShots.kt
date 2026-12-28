package com.nadi2.client.ui.needsyou

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.ui.FakeChat
import com.nadi2.client.ui.cards.ChatCards
import com.nadi2.client.ui.cards.LocalChatCards
import com.nadi2.client.ui.components.LocalAvatarClock
import com.nadi2.client.ui.components.LocalWindowChrome
import com.nadi2.client.ui.components.WindowChrome
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import java.util.Locale
import kotlin.test.Test
import org.jetbrains.skia.Image as SkiaImage

/**
 * Draws the mockups of "Needs you". It does nothing in a normal test run:
 *
 * NADI2_MOCK_SHOTS=<folder> ./gradlew :shared:ui:jvmTest --tests '*NeedsYouMockShots*'
 *
 * NADI2_MOCK_ONLY=<start of a name>,<another> draws only those again, and the overviews.
 */
class NeedsYouMockShots {
    private class Shot(val name: String, val label: String, val width: Int, val height: Int)

    private lateinit var folder: File
    private val only = System.getenv("NADI2_MOCK_ONLY")?.split(',')?.filter { it.isNotBlank() }.orEmpty()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // With a place to open, an approval has the menu that leads to the approval settings.
    private val cards = FakeChat(emptyList()).let { ChatCards(it.chatApi(), it.store(scope), scope, ServerRoute.entries.toSet(), onOpenPlace = { _, _ -> }) }

    @Test
    fun draw() {
        folder = File(System.getenv("NADI2_MOCK_SHOTS")?.takeIf { it.isNotBlank() } ?: return).also { it.mkdirs() }
        val before = Locale.getDefault()
        Locale.setDefault(Locale.ENGLISH)
        try {
            mac()
            phone()
        } finally {
            Locale.setDefault(before)
            scope.cancel()
        }
    }

    private fun mac() {
        val one = window("1-notice-one-mac-dark", "1. One card waits, out of view") { MacChat(Chat.ONE, 4) }
        val three = window("1-notice-three-mac-dark", "1. Three cards wait") { MacChat(Chat.THREE, 6) }
        val jumped = window("1-notice-jumped-mac-dark", "1. Just after the jump") { MacChat(Chat.ONE, 4, jumped = true) }
        val oneLight = window("1-notice-one-mac-light", "1. One card, light", dark = false) { MacChat(Chat.ONE, 4) }
        val threeLight = window("1-notice-three-mac-light", "1. Three cards, light", dark = false) { MacChat(Chat.THREE, 6) }
        val jumpedLight = window("1-notice-jumped-mac-light", "1. After the jump, light", dark = false) { MacChat(Chat.ONE, 4, jumped = true) }
        val list = window("2-button-mac-dark", "2. The button, over Pages") { MacChat(Chat.QUIET, 4) }
        val none = window("2-button-absent-mac-dark", "2. Nothing waits: no button, no dot") { MacChat(Chat.QUIET, 0) }
        val page = window("3-page-mac-dark", "3. The page", height = PAGE) { MacPage(PageState.CARDS) }
        val answered = window("3-page-answered-mac-dark", "3. Just after one is answered", height = PAGE) { MacPage(PageState.ANSWERED) }
        val pageLight = window("3-page-mac-light", "3. The page, light", dark = false, height = PAGE) { MacPage(PageState.CARDS) }
        val empty = window("3-page-empty-mac-dark", "3. The empty page") { MacPage(PageState.EMPTY) }
        val dots = shot("4-red-dot-mac-dark", "4. The red dot beside unread badges", 700, 420, density = 3f) { MacDots() }
        val rows = shot("5-rows-mac-dark", "5. Rows: needs you, working, unread, quiet", 320, 460, density = 3f) { RowKinds() }
        malay {
            val chat = window("6-malay-notice-mac-dark", "6. Long name and Malay") { MacChat(Chat.MALAY, 4) }
            val malayPage = window("6-malay-page-mac-dark", "6. The page in Malay", height = PAGE) { MacPage(PageState.MALAY) }
            Locale.setDefault(Locale.ENGLISH)
            overview("overview-mac", listOf(listOf(one, three, jumped), listOf(oneLight, threeLight, jumpedLight), listOf(list, none, empty), listOf(page, answered, pageLight), listOf(malayPage, chat, dots, rows)), scale = 1f)
        }
    }

    private fun phone() {
        val one = screen("1-notice-one-iphone-dark", "1. One card waits") { PhoneChat(Chat.ONE) }
        val three = screen("1-notice-three-iphone-dark", "1. Three cards wait") { PhoneChat(Chat.THREE) }
        val jumped = screen("1-notice-jumped-iphone-dark", "1. Just after the jump") { PhoneChat(Chat.ONE, jumped = true) }
        val oneLight = screen("1-notice-one-iphone-light", "1. One card, light", dark = false) { PhoneChat(Chat.ONE) }
        val threeLight = screen("1-notice-three-iphone-light", "1. Three cards, light", dark = false) { PhoneChat(Chat.THREE) }
        val jumpedLight = screen("1-notice-jumped-iphone-light", "1. After the jump, light", dark = false) { PhoneChat(Chat.ONE, jumped = true) }
        val list = screen("2-button-iphone-dark", "2. The button, first in the list") { PhoneList(4) }
        val none = screen("2-button-absent-iphone-dark", "2. Nothing waits") { PhoneList(0) }
        val page = screen("3-page-iphone-dark", "3. The page") { PhonePage(PageState.CARDS) }
        val end = screen("3-page-end-iphone-dark", "3. The page, scrolled down") { PhonePage(PageState.CARDS, atEnd = true) }
        val answered = screen("3-page-answered-iphone-dark", "3. Just after one is answered") { PhonePage(PageState.ANSWERED) }
        val empty = screen("3-page-empty-iphone-dark", "3. The empty page") { PhonePage(PageState.EMPTY) }
        val pageLight = screen("3-page-iphone-light", "3. The page, light", dark = false) { PhonePage(PageState.CARDS) }
        val endLight = screen("3-page-end-iphone-light", "3. Scrolled down, light", dark = false) { PhonePage(PageState.CARDS, atEnd = true) }
        val back = screen("4-red-dot-iphone-dark", "4. The red dot is on Back") { PhoneChat(Chat.QUIET, unread = 3, dot = true) }
        val dots = shot("4-red-dot-states-iphone-dark", "4. Back, in each state", 390, 384, phone = true, density = 3f) { PhoneDots() }
        val rows = shot("5-rows-iphone-dark", "5. Rows", 390, 530, phone = true, density = 3f) { RowKinds() }
        malay {
            val chat = screen("6-malay-notice-iphone-dark", "6. Long name and Malay") { PhoneChat(Chat.MALAY) }
            val malayPage = screen("6-malay-page-iphone-dark", "6. The page in Malay") { PhonePage(PageState.MALAY) }
            val narrow = shot("6-malay-notice-iphone-narrow", "6. Three cards, 320 wide", 320, 844, phone = true) { WithIndicator { PhoneChat(Chat.MALAY_THREE) } }
            Locale.setDefault(Locale.ENGLISH)
            overview("overview-phone", listOf(listOf(one, three, jumped, oneLight, threeLight, jumpedLight), listOf(list, none, page, end, answered, empty), listOf(pageLight, endLight, back, chat, malayPage, narrow), listOf(rows, dots)), scale = 1f)
        }
    }

    private fun malay(draw: () -> Unit) {
        Locale.setDefault(Locale.forLanguageTag("ms"))
        try {
            words = Malay
            draw()
        } finally {
            words = English
            Locale.setDefault(Locale.ENGLISH)
        }
    }

    private var words = English

    @Composable
    private fun WithIndicator(content: @Composable () -> Unit) = Box(Modifier.fillMaxSize()) {
        content()
        HomeIndicator()
    }

    private fun window(name: String, label: String, dark: Boolean = true, height: Int = 800, content: @Composable () -> Unit) = shot(name, label, 1280, height, dark = dark, content = content)

    private fun screen(name: String, label: String, dark: Boolean = true, content: @Composable () -> Unit) = shot(name, label, 390, 844, phone = true, dark = dark) { WithIndicator(content) }

    private fun shot(name: String, label: String, width: Int, height: Int, phone: Boolean = false, dark: Boolean = true, density: Float = 2f, content: @Composable () -> Unit): Shot {
        val again = only.isEmpty() || only.any { name.startsWith(it) } || !File(folder, "$name.png").exists()
        if (again) draw(name, width, height, density) {
            // Room for the window's own buttons, which the system draws.
            CompositionLocalProvider(LocalWords provides words, LocalWindowChrome provides if (phone) WindowChrome() else WindowChrome(titleBarInset = 78.dp)) {
                Nadi2Theme(darkTheme = dark, formFactor = if (phone) Nadi2FormFactor.TOUCH else Nadi2FormFactor.DESKTOP, content = content)
            }
        }
        return Shot(name, label, width, height)
    }

    private fun overview(name: String, rows: List<List<Shot>>, scale: Float) {
        val width = rows.maxOf { row -> row.sumOf { it.width } + GAP * (row.size + 1) }
        val height = rows.sumOf { row -> row.maxOf { it.height } + LABEL + GAP } + GAP
        draw(name, width, height, scale) {
            Nadi2Theme(darkTheme = true, formFactor = Nadi2FormFactor.DESKTOP) {
                Column(Modifier.fillMaxSize().background(Color(0xFF3A3A3D)).padding(GAP.dp), verticalArrangement = Arrangement.spacedBy(GAP.dp)) {
                    for (row in rows) Row(horizontalArrangement = Arrangement.spacedBy(GAP.dp)) {
                        for (shot in row) Column {
                            Text(shot.label, Modifier.height(LABEL.dp), color = Color.White, fontSize = 20.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold)
                            Image(SkiaImage.makeFromEncoded(File(folder, "${shot.name}.png").readBytes()).toComposeImageBitmap(), null, Modifier.size(shot.width.dp, shot.height.dp), filterQuality = FilterQuality.High)
                        }
                    }
                }
            }
        }
    }

    private fun draw(name: String, width: Int, height: Int, density: Float, content: @Composable () -> Unit) {
        val shown = object : LifecycleOwner {
            override val lifecycle: Lifecycle = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
        }
        val scene = ImageComposeScene((width * density).toInt(), (height * density).toInt(), Density(density)) {
            CompositionLocalProvider(LocalLifecycleOwner provides shown, LocalAvatarClock provides { 1_000L }, LocalChatCards provides cards, content = content)
        }
        try {
            // Words and fonts load on their own time.
            repeat(40) {
                scene.render(System.nanoTime())
                Thread.sleep(16)
            }
            File(folder, "$name.png").writeBytes(scene.render(System.nanoTime()).encodeToData(EncodedImageFormat.PNG)!!.bytes)
        } finally {
            scene.close()
        }
    }

    private companion object {
        const val GAP = 32
        const val LABEL = 40

        /** A window high enough for all four cards. */
        const val PAGE = 1180
    }
}
