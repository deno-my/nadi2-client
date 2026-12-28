package com.nadi2.client.ui.needsyou

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.chats.ChatSpace
import com.nadi2.client.ui.ChatAvatar
import com.nadi2.client.ui.PinnedChats
import com.nadi2.client.ui.SpaceTabs
import com.nadi2.client.ui.components.ChatRowItem
import com.nadi2.client.ui.components.LocalAvatarClock
import com.nadi2.client.ui.key
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import java.io.File
import java.util.Locale
import kotlin.test.Test
import kotlin.time.Instant
import org.jetbrains.skia.EncodedImageFormat

/**
 * The states of the red dots on a Space's tab and on a pinned chat, and the button over them, as
 * the app draws them. Nothing is drawn in a normal test run:
 *
 * NADI2_PART_B_SHOTS=<folder> ./gradlew :shared:ui:jvmTest --tests '*NeedsYouPartBShots*'
 */
class NeedsYouPartBShots {
    @Test
    fun draw() {
        val folder = File(System.getenv("NADI2_PART_B_SHOTS")?.takeIf { it.isNotBlank() } ?: return).also { it.mkdirs() }
        val before = Locale.getDefault()
        Locale.setDefault(Locale.ENGLISH)
        try {
            for ((device, form, width) in listOf(Triple("mac", Nadi2FormFactor.DESKTOP, 340), Triple("iphone", Nadi2FormFactor.TOUCH, 390))) for (dark in listOf(true, false)) {
                val end = "$device-${if (dark) "dark" else "light"}"
                fun shot(name: String, wide: Int, height: Int, content: @Composable () -> Unit) = draw(File(folder, "$name-$end.png"), wide, height) { Nadi2Theme(darkTheme = dark, formFactor = form, content = content) }
                shot("1-in-the-list", width, if (form == Nadi2FormFactor.DESKTOP) 330 else 420) { InTheList() }
                shot("2-tab-states", if (form == Nadi2FormFactor.DESKTOP) 520 else 620, if (form == Nadi2FormFactor.DESKTOP) 340 else 400) { TabStates() }
                shot("3-pinned-states", if (form == Nadi2FormFactor.DESKTOP) 520 else 620, if (form == Nadi2FormFactor.DESKTOP) 290 else 340) { PinnedStates() }
            }
        } finally {
            Locale.setDefault(before)
        }
    }

    private fun draw(file: File, width: Int, height: Int, content: @Composable () -> Unit) {
        val shown = object : LifecycleOwner {
            override val lifecycle: Lifecycle = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
        }
        val scene = ImageComposeScene(width * 3, height * 3, Density(3f)) {
            CompositionLocalProvider(LocalLifecycleOwner provides shown, LocalAvatarClock provides { 1_000L }, content = content)
        }
        try {
            // Words and fonts load on their own time.
            repeat(40) {
                scene.render(System.nanoTime())
                Thread.sleep(16)
            }
            file.writeBytes(scene.render(System.nanoTime()).encodeToData(EncodedImageFormat.PNG)!!.bytes)
        } finally {
            scene.close()
        }
    }

    private fun bot(id: String, name: String, color: String, working: Boolean = false, unread: Boolean = false) =
        ChatRow(id = id, kind = ChatRow.Kind.BOT, name = name, color = color, memberColors = emptyList(), preview = "", updatedAt = null, pinned = true, unread = unread, working = working)

    private fun space(name: String, unread: Int = 0, first: Boolean = false) = ChatSpace(name, name, isCurrent = first, rows = List(unread) { bot("$name-$it", "Bot", "#2A92FE", unread = true) }, isDefault = first)

    @Composable
    private fun Tabs(spaces: List<ChatSpace>, needing: Set<String> = emptySet(), modifier: Modifier = Modifier, origins: Map<String, String> = emptyMap()) =
        SpaceTabs(spaces, spaces.first().spaceId.takeIf { origins.isEmpty() }, Instant.DISTANT_FUTURE, onSelect = {}, modifier, origins, needsYou = { it.spaceId in needing })

    /** The button, the tabs and the pinned bots where they stand, among the rows. */
    @Composable
    private fun InTheList() = Column(Modifier.fillMaxSize().background(Nadi2Theme.colors.background).padding(top = 8.dp)) {
        Tabs(listOf(space("Personal", 2, first = true), space("Family"), space("Work", 4)), setOf("Personal", "Family"))
        NeedsYouButton(3, isOpen = false) {}
        PinnedChats(
            listOf(bot("n", "Nadi", "#2A92FE"), bot("b", "Budget", "#3FA266", working = true), bot("g", "Garden", "#E5484D", unread = true)),
            selected = null, onOpenChat = {}, modifier = Modifier.padding(vertical = Nadi2Spacing.xs), needsYou = { it.id == "n" },
        )
        val avatar = Nadi2Theme.dimens.chatAvatar
        ChatRowItem("Travel", "", "9:38", unread = true, needsYou = true, avatar = { ChatAvatar(bot("t", "Travel", "#8E4EC6"), avatar) }, onClick = {})
        ChatRowItem("Recipes", "Three soups for the week", "8:20", unread = false, avatar = { ChatAvatar(bot("r", "Recipes", "#F76B15"), avatar) }, onClick = {})
    }

    /** Each state on the open tab and on another one. */
    @Composable
    private fun TabStates() = Column(Modifier.fillMaxSize().background(Nadi2Theme.colors.background).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        fun two(unread: Int) = listOf(space("Family", unread), space("Work", unread))
        val both = setOf("Family", "Work")
        State("Quiet") { Tabs(two(0)) }
        State("Unread") { Tabs(two(3)) }
        State("Needs you") { Tabs(two(0), both) }
        State("Both") { Tabs(two(3), both) }
        State("Both, many") { Tabs(two(120), both) }
        State("All") { Tabs(two(3), setOf("Work"), origins = mapOf("Family" to "One", "Work" to "Two")) }
        State("Past the edge") { Tabs(listOf(space("Personal", first = true), space("Family", 2), space("Work", 6)), setOf("Work"), Modifier.width(if (Nadi2Theme.isDesktop) 178.dp else 230.dp)) }
    }

    @Composable
    private fun PinnedStates() = Column(Modifier.fillMaxSize().background(Nadi2Theme.colors.background).padding(vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Pinned(bot("1", "Quiet", "#2A92FE"), bot("2", "Needs you", "#2A92FE"), bot("3", "+ working", "#2A92FE", working = true), bot("4", "+ unread", "#2A92FE", unread = true))
        Pinned(
            bot("5", "+ both", "#3FA266", working = true, unread = true), bot("6", "Open", "#3FA266"), bot("7", "Family holiday helper", "#8E4EC6", unread = true),
            ChatRow("8", ChatRow.Kind.GROUP, "A group", "", null, null, listOf("#2A92FE", "#3FA266", "#E5484D"), pinned = true, unread = false),
        )
    }

    @Composable
    private fun Pinned(vararg rows: ChatRow) = PinnedChats(rows.toList(), selected = rows.firstOrNull { it.name == "Open" }?.key, onOpenChat = {}, needsYou = { it.name != "Quiet" })

    @Composable
    private fun State(label: String, content: @Composable () -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(120.dp), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption)
        content()
    }
}
