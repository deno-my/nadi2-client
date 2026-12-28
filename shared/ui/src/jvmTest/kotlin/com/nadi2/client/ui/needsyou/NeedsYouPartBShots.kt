package com.nadi2.client.ui.needsyou

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.ui.ChatAvatar
import com.nadi2.client.ui.components.ChatRowItem
import com.nadi2.client.ui.components.CountBadge
import com.nadi2.client.ui.components.LocalAvatarClock
import com.nadi2.client.ui.components.UnreadDot
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import java.io.File
import java.util.Locale
import kotlin.test.Test
import org.jetbrains.skia.EncodedImageFormat

/**
 * Drawings only, to be approved: the red dot on a Space's tab and on a pinned bot's picture. The
 * app does not show either yet; [Tab] and [Pinned] copy its own and add the dot. Nothing is drawn
 * in a normal test run:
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

    private fun bot(id: String, name: String, color: String) = ChatRow(id = id, kind = ChatRow.Kind.BOT, name = name, color = color, memberColors = emptyList(), preview = "", updatedAt = null, pinned = true, unread = false)

    /** The tabs and the pinned bots where they stand, among the rows. */
    @Composable
    private fun InTheList() = Column(Modifier.fillMaxSize().background(Nadi2Theme.colors.background).padding(top = 8.dp)) {
        TabRow {
            Tab("Personal", Nadi2Icons.UserRound, 2, selected = true, needsYou = true)
            Tab("Family", Nadi2Icons.LayoutGrid, 0, needsYou = true)
            Tab("Work", Nadi2Icons.LayoutGrid, 4)
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.Center) {
            Pinned(bot("n", "Nadi", "#2A92FE"), needsYou = true)
            Pinned(bot("b", "Budget", "#3FA266"), working = true)
            Pinned(bot("g", "Garden", "#E5484D"), unread = true)
        }
        NeedsYouButton(3, isOpen = false) {}
        val avatar = Nadi2Theme.dimens.chatAvatar
        ChatRowItem("Travel", "", "9:38", unread = true, needsYou = true, avatar = { ChatAvatar(bot("t", "Travel", "#8E4EC6"), avatar) }, onClick = {})
        ChatRowItem("Recipes", "Three soups for the week", "8:20", unread = false, avatar = { ChatAvatar(bot("r", "Recipes", "#F76B15"), avatar) }, onClick = {})
    }

    @Composable
    private fun TabStates() = States {
        State("Quiet") { Pair { Tab("Family", Nadi2Icons.LayoutGrid, 0, it) } }
        State("Unread") { Pair { Tab("Family", Nadi2Icons.LayoutGrid, 3, it) } }
        State("Needs you") { Pair { Tab("Family", Nadi2Icons.LayoutGrid, 0, it, needsYou = true) } }
        State("Both") { Pair { Tab("Family", Nadi2Icons.LayoutGrid, 3, it, needsYou = true) } }
        State("Both, many") { Pair { Tab("Family", Nadi2Icons.LayoutGrid, 120, it, needsYou = true) } }
        State("All") { Pair { Tab("All", Nadi2Icons.Inbox, 7, it, needsYou = true) } }
        State("Past the edge") {
            TabRow(Modifier.width(if (Nadi2Theme.isDesktop) 178.dp else 230.dp), more = 8) {
                Tab("Personal", Nadi2Icons.UserRound, 0, selected = true)
                Tab("Family", Nadi2Icons.LayoutGrid, 2, needsYou = true)
            }
        }
    }

    @Composable
    private fun PinnedStates() = Column(Modifier.fillMaxSize().background(Nadi2Theme.colors.background).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        val row = bot("n", "Nadi", "#2A92FE")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Under("Quiet") { Pinned(row) }
            Under("Needs you") { Pinned(row, needsYou = true) }
            Under("+ working") { Pinned(row, needsYou = true, working = true) }
            Under("+ unread") { Pinned(row, needsYou = true, unread = true) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Under("+ both") { Pinned(row, needsYou = true, working = true, unread = true) }
            Under("Open") { Pinned(row, needsYou = true, selected = true) }
            Under("Long name") { Pinned(bot("k", "Family holiday helper", "#8E4EC6"), needsYou = true, unread = true) }
            Under("Another shape") { Pinned(bot("w", "Budget", "#3FA266"), needsYou = true, working = true) }
        }
    }

    @Composable
    private fun Under(label: String, content: @Composable () -> Unit) = Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption)
        content()
    }

    @Composable
    private fun States(content: @Composable () -> Unit) = Column(Modifier.fillMaxSize().background(Nadi2Theme.colors.background).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }

    @Composable
    private fun State(label: String, content: @Composable () -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(120.dp), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption)
        content()
    }

    /** The tab as it is open and as another one is. */
    @Composable
    private fun Pair(tab: @Composable (selected: Boolean) -> Unit) = TabRow {
        tab(true)
        Spacer(Modifier.width(24.dp))
        tab(false)
    }

    @Composable
    private fun TabRow(modifier: Modifier = Modifier, more: Int = 0, tabs: @Composable () -> Unit) {
        val colors = Nadi2Theme.colors
        val desktop = Nadi2Theme.isDesktop
        Box(modifier.height(if (desktop) 36.dp else Nadi2Layout.touchTarget)) {
            Row(Modifier.fillMaxHeight().padding(horizontal = 6.dp), horizontalArrangement = Arrangement.spacedBy(if (desktop) 2.dp else 4.dp)) { tabs() }
            HorizontalDivider(Modifier.align(Alignment.BottomCenter), Nadi2Layout.hairline, if (desktop) colors.paneDivider else colors.border)
            // A Space out of view that needs the person has its dot by the arrow.
            if (more > 0) Row(
                Modifier.align(Alignment.CenterEnd).width(if (desktop) 64.dp else 80.dp).fillMaxHeight().background(Brush.horizontalGradient(0f to colors.background.copy(alpha = 0f), 0.25f to colors.background)).padding(end = 2.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.End,
            ) {
                Dot(Modifier.padding(end = 4.dp))
                CountBadge(more, more = true)
                Nadi2Icon(Nadi2Icons.ChevronRight, if (desktop) 14.dp else 18.dp, colors.mutedForeground)
            }
        }
    }

    /** The red without the ring: it stands on the page, not on a picture. */
    @Composable
    private fun Dot(modifier: Modifier = Modifier) = Box(modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(Nadi2Theme.colors.needsYouFill))

    @Composable
    private fun Tab(title: String, icon: ImageVector, unread: Int, selected: Boolean = false, needsYou: Boolean = false) {
        val colors = Nadi2Theme.colors
        val desktop = Nadi2Theme.isDesktop
        val ink = if (selected) colors.foreground else colors.mutedForeground
        val weight = if (selected) FontWeight.SemiBold else FontWeight.Medium
        val inset = if (desktop) 5.dp else 10.dp
        Box(Modifier.fillMaxHeight()) {
            Row(Modifier.align(Alignment.Center).padding(horizontal = inset), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (desktop) 5.dp else 6.dp)) {
                Nadi2Icon(icon, if (desktop) 14.dp else 17.dp, ink)
                Text(title, color = ink, style = if (desktop) Nadi2Theme.type.control.copy(fontWeight = weight) else Nadi2Theme.type.secondary.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = weight), maxLines = 1)
                if (needsYou) Dot()
                if (unread > 0) CountBadge(unread)
            }
            if (selected) Spacer(Modifier.matchParentSize().padding(horizontal = inset).wrapContentHeight(Alignment.Bottom).height(2.dp).clip(RoundedCornerShape(2.dp)).background(colors.foreground))
        }
    }

    @Composable
    private fun Pinned(row: ChatRow, needsYou: Boolean = false, working: Boolean = false, unread: Boolean = false, selected: Boolean = false) {
        val colors = Nadi2Theme.colors
        val type = Nadi2Theme.type
        val desktop = Nadi2Theme.isDesktop
        val surface = if (selected) colors.sidebarAccent else colors.background
        Column(
            Modifier.width(Nadi2Theme.dimens.pinnedItemWidth).clip(RoundedCornerShape(Nadi2Radius.row)).background(surface).padding(vertical = if (desktop) Nadi2Spacing.sm else Nadi2Spacing.xs),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box {
                ChatAvatar(row, Nadi2Theme.dimens.pinnedAvatar, working = working)
                if (needsYou) NeedsYouDot(surface, Modifier.align(Alignment.TopEnd).offset(x = if (desktop) 2.dp else 0.dp, y = if (desktop) (-2).dp else 0.dp))
            }
            Spacer(Modifier.height(if (desktop) 6.dp else Nadi2Spacing.sm))
            Row(Modifier.padding(horizontal = Nadi2Spacing.xxs), verticalAlignment = Alignment.CenterVertically) {
                Text(row.name, Modifier.weight(1f, fill = false), color = colors.foreground, style = if (desktop) type.secondary else type.secondary.copy(fontWeight = if (unread) FontWeight.SemiBold else FontWeight.Normal), maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                if (unread) {
                    Spacer(Modifier.width(if (desktop) Nadi2Spacing.xxs else Nadi2Spacing.xs))
                    UnreadDot()
                }
            }
        }
    }
}
