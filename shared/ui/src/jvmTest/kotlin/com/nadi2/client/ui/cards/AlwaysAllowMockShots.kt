package com.nadi2.client.ui.cards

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
import com.nadi2.client.ui.apps.LocalChatBot
import com.nadi2.client.ui.components.LocalAvatarClock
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
 * Draws the mockups of "Always allow..." on an approval card. It does nothing in a normal test run:
 *
 * NADI2_MOCK_SHOTS=<folder> ./gradlew :shared:ui:jvmTest --tests '*AlwaysAllowMockShots*'
 */
class AlwaysAllowMockShots {
    private class Shot(val name: String, val label: String, val width: Int, val height: Int)

    private lateinit var folder: File
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // With a place to open, a card has the menu that leads to the approval settings.
    private val cards = FakeChat(emptyList()).let { ChatCards(it.chatApi(), it.store(scope), scope, ServerRoute.entries.toSet(), onOpenPlace = { _, _ -> }) }

    @Test
    fun draw() {
        folder = File(System.getenv("NADI2_MOCK_SHOTS")?.takeIf { it.isNotBlank() } ?: return).also { it.mkdirs() }
        val before = Locale.getDefault()
        Locale.setDefault(Locale.ENGLISH)
        try {
            val mac = states(phone = false)
            val light = listOf(
                shot("1-card-mac-light", "1. The card, light", dark = false) { RuleChatMock { RuleOfferCard() } },
                shot("2-editor-mac-light", "2. The editor, light", dark = false) { WithEditor(phone = false, read = false) },
            )
            overview("overview-mac", listOf(mac.take(3), mac.drop(3), light), scale = 1.2f)
            val phone = states(phone = true)
            val narrow = shot("1-card-iphone-narrow", "1. The card, 320 points wide", phone = true, width = 320) { RuleChatMock { RuleOfferCard() } }
            overview("overview-phone", listOf(phone.take(3), phone.drop(3) + narrow), scale = 1.4f)
        } finally {
            Locale.setDefault(before)
            scope.cancel()
        }
    }

    private fun states(phone: Boolean): List<Shot> {
        val on = if (phone) "iphone" else "mac"
        return listOf(
            shot("1-card-$on", "1. The card", phone) { RuleChatMock { RuleOfferCard() } },
            shot("2-editor-$on", "2. The editor, just opened", phone) { WithEditor(phone, read = false) },
            shot("3-editor-reading-$on", "3. The editor, with the reading", phone) { WithEditor(phone, read = true) },
            shot("4-saved-$on", "4. After Save and allow", phone) { RuleChatMock { RuleSavedRow() } },
            shot("5-existing-rule-$on", "5. The rule exists already (today)", phone) { RuleChatMock { ExistingRuleCard() } },
        )
    }

    @Composable
    private fun WithEditor(phone: Boolean, read: Boolean) {
        RuleChatMock { RuleOfferCard() }
        if (phone) RuleSheetMock(read) else RuleDialogMock(read)
    }

    private fun shot(name: String, label: String, phone: Boolean = false, dark: Boolean = true, width: Int = if (phone) 390 else 720, content: @Composable () -> Unit): Shot {
        val shot = Shot(name, label, width, if (phone) 844 else 520)
        draw(name, shot.width, shot.height, 2f) {
            Nadi2Theme(darkTheme = dark, formFactor = if (phone) Nadi2FormFactor.TOUCH else Nadi2FormFactor.DESKTOP) {
                Box(Modifier.fillMaxSize()) {
                    content()
                    if (phone) RuleHomeIndicator()
                }
            }
        }
        return shot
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
            CompositionLocalProvider(LocalLifecycleOwner provides shown, LocalAvatarClock provides { 1_000L }, LocalChatCards provides cards, LocalChatBot provides "b1", content = content)
        }
        try {
            // Words and fonts load on their own time.
            repeat(60) {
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
    }
}
