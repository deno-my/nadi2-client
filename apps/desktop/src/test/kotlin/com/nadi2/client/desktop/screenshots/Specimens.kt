package com.nadi2.client.desktop.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nadi2.client.desktop.fake.FakeBots
import com.nadi2.client.ui.components.AvatarMember
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.BotBubble
import com.nadi2.client.ui.components.BrandMark
import com.nadi2.client.ui.components.BubbleList
import com.nadi2.client.ui.components.BubbleText
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.ChatRowItem
import com.nadi2.client.ui.components.CloseButton
import com.nadi2.client.ui.components.CodeBlock
import com.nadi2.client.ui.components.Composer
import com.nadi2.client.ui.components.ComposerAttachment
import com.nadi2.client.ui.components.ConfirmContent
import com.nadi2.client.ui.components.DateSeparator
import com.nadi2.client.ui.components.DialogSurface
import com.nadi2.client.ui.components.EmptyState
import com.nadi2.client.ui.components.ErrorCard
import com.nadi2.client.ui.components.GroupAvatar
import com.nadi2.client.ui.components.MessageSlot
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.Nadi2Switch
import com.nadi2.client.ui.components.Nadi2TextField
import com.nadi2.client.ui.components.OfflineBanner
import com.nadi2.client.ui.components.PageCard
import com.nadi2.client.ui.components.PaneHeader
import com.nadi2.client.ui.components.PersonAvatar
import com.nadi2.client.ui.components.SearchField
import com.nadi2.client.ui.components.SectionHeader
import com.nadi2.client.ui.components.Segment
import com.nadi2.client.ui.components.SegmentedControl
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.components.SheetHeader
import com.nadi2.client.ui.components.SheetSurface
import com.nadi2.client.ui.components.ToolCard
import com.nadi2.client.ui.components.ToolStatus
import com.nadi2.client.ui.components.TopBar
import com.nadi2.client.ui.components.UserBubble
import com.nadi2.client.ui.components.WorkingLabel
import com.nadi2.client.ui.components.inlineMarkdown
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.theme.Appearance
import com.nadi2.client.ui.theme.Nadi2Brand
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.userBubbleColors

/*
 * Screens built only from the design-system components, for the screens that do not exist yet
 * (the chat, the composer, the new-bot sheet). They follow the design mockups' content so the
 * components can be compared with them. Harness only; the real screens come in later steps.
 */

private const val CODE = """def week_total(items):
    # sum the cost of each item
    return sum(i.price for i in items)"""

/** The top of a chat: date, your message, a rich reply with a list, code and a link, a tool card and a page card. */
@Composable
fun ChatHistory() {
    val colors = Nadi2Theme.colors
    val mine = userBubbleColors(colors, FakeBots.NADI_COLOR, group = false)
    DateSeparator("Yesterday 18:20")
    UserBubble("Can you help me plan the week? Keep it simple.", mine)
    BotBubble {
        BubbleText(inlineMarkdown("Here is a **simple plan** for the week:"))
        BubbleList(
            listOf(
                inlineMarkdown("**Mon** groceries and meal prep"),
                inlineMarkdown("**Wed** gym after work"),
                inlineMarkdown("**Sat** family dinner at 7:30"),
            ),
        )
        BubbleText(inlineMarkdown("To total your grocery list, run this:"))
        CodeBlock(CODE, "python", onCopy = {})
        BubbleText(inlineMarkdown("More meal ideas at [example.com/meals](https://example.com/meals)."))
    }
    ToolCard("Wrote notes/groceries.md", "Write file", ToolStatus.DONE)
    PageCard("Weekly plan")
}

/** A reply that failed, a retry, and a reply still being written. */
@Composable
fun ChattingHistory() {
    val colors = Nadi2Theme.colors
    val mine = userBubbleColors(colors, FakeBots.TRAVEL_COLOR, group = false)
    DateSeparator("Today 10:02")
    UserBubble("Plan a day in Penang for two, with good food.", mine)
    ErrorCard("Could not reach the model", "Check your connection, then try again.", onRetry = {}, onDetails = {})
    UserBubble("Try again please", mine)
    MessageSlot(if (Nadi2Theme.isDesktop) 0.85f else 1f, Alignment.CenterStart) {
        Row(horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
            BotAvatar(FakeBots.TRAVEL_COLOR, FakeBots.TRAVEL, 28.dp, working = true)
            BotBubble {
                BubbleText(inlineMarkdown("Here is a relaxed day in **George Town**:"))
                BubbleList(
                    listOf(
                        inlineMarkdown("**08:30** breakfast at a kopitiam on Lebuh Chulia"),
                        inlineMarkdown("**10:00** street art walk along Armenian Street"),
                        inlineMarkdown("**12:30** lunch at the hawker centre near"),
                    ),
                    ordered = true,
                )
            }
        }
    }
    WorkingLabel(modifier = Modifier.padding(start = 36.dp))
}

/** A short exchange in a group chat: your bubble takes the neutral grey there. */
@Composable
fun GroupHistory() {
    val colors = Nadi2Theme.colors
    DateSeparator("Today 08:15")
    UserBubble("Draft a short thank you note to my team", userBubbleColors(colors, FakeBots.WRITER_COLOR, group = false))
    BotBubble {
        BubbleText(inlineMarkdown("Here is a short note you can send:"))
        BubbleText(inlineMarkdown("Thank you all for the hard work on the launch. Lunch is on me this Friday."))
    }
}

/** The attachments of the composer mockup. */
@Composable
fun mockAttachments(): List<ComposerAttachment> = listOf(
    ComposerAttachment("sunday-beach.jpg") { PhotoThumb(28) },
    ComposerAttachment("Penang itinerary.pdf"),
)

/** A stand-in photo: sky, sea line and a sun, drawn with gradients only. */
@Composable
fun PhotoThumb(size: Int) {
    Box(
        Modifier.size(size.dp).clip(RoundedCornerShape(6.dp)).background(
            Brush.verticalGradient(0f to Color(0xFF7FB7E6), 0.52f to Color(0xFFCFE6F5), 0.53f to Color(0xFF3D8F6A), 1f to Color(0xFF2B6B4E)),
        ),
    )
}

/** A phone chat screen: top bar with the bot, the transcript, the composer. */
@Composable
fun PhoneChat(
    botName: String,
    botId: String,
    botColor: String,
    alignBottom: Boolean,
    composerText: String = "",
    attachments: Boolean = false,
    streaming: Boolean = false,
    transcript: @Composable ColumnScope.() -> Unit,
) {
    val colors = Nadi2Theme.colors
    Column(Modifier.fillMaxSize().background(colors.background)) {
        TopBar(
            hairline = true,
            leading = { Nadi2IconButton(Nadi2Icons.ChevronLeft, "Back", {}, iconSize = 26.dp) },
            trailing = { Nadi2IconButton(Nadi2Icons.Ellipsis, "More", {}) },
            center = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                    BotAvatar(botColor, botId, 28.dp)
                    Text(botName, color = colors.foreground, style = Nadi2Theme.type.cardTitle)
                }
            },
        )
        Column(
            Modifier.weight(1f).fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = if (alignBottom) 0.dp else 14.dp),
            verticalArrangement = Arrangement.spacedBy(Nadi2Theme.dimens.messageGap, if (alignBottom) Alignment.Bottom else Alignment.Top),
            content = transcript,
        )
        val state = rememberTextFieldState(composerText)
        Composer(
            state, "Message $botName", onSend = {},
            modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 0.dp),
            streaming = streaming,
            attachments = if (attachments) mockAttachments() else emptyList(),
            uploading = attachments,
        )
    }
}

/** A desktop chat pane: header with the bot, the transcript centred to 720, the composer. */
@Composable
fun MacChatPane(
    botName: String,
    botId: String,
    botColor: String,
    alignBottom: Boolean,
    composerText: String = "",
    attachments: Boolean = false,
    streaming: Boolean = false,
    transcript: @Composable ColumnScope.() -> Unit,
) {
    val colors = Nadi2Theme.colors
    Column(Modifier.fillMaxSize().background(colors.background)) {
        PaneHeader(
            actions = {
                Nadi2IconButton(Nadi2Icons.Search, "Search", {}, tint = colors.mutedForeground, iconSize = 17.dp, square = true)
                Nadi2IconButton(Nadi2Icons.PanelLeft, "Bot profile", {}, tint = colors.mutedForeground, iconSize = 17.dp, square = true)
            },
        ) {
            BotAvatar(botColor, botId, 26.dp)
            Text(botName, color = colors.foreground, style = Nadi2Theme.type.cardTitle)
        }
        Box(Modifier.weight(1f).fillMaxWidth().padding(start = 32.dp, end = 32.dp, top = 20.dp, bottom = 14.dp), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = Nadi2Layout.threadMaxWidth).fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(Nadi2Theme.dimens.messageGap, if (alignBottom) Alignment.Bottom else Alignment.Top),
                content = transcript,
            )
        }
        val state = rememberTextFieldState(composerText)
        Box(Modifier.fillMaxWidth().padding(start = 32.dp, end = 32.dp, bottom = 18.dp), contentAlignment = Alignment.Center) {
            Composer(
                state, "Message $botName", onSend = {},
                modifier = Modifier.widthIn(max = Nadi2Layout.threadMaxWidth),
                streaming = streaming,
                attachments = if (attachments) mockAttachments() else emptyList(),
                uploading = attachments,
            )
        }
    }
}

/** The new-bot form: avatar, name, colour, look, what it does. */
@Composable
fun NewBotForm() {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val name = rememberTextFieldState("Meal planner")
    val about = rememberTextFieldState()
    Column(verticalArrangement = Arrangement.spacedBy(if (desktop) 16.dp else 22.dp)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            BotAvatar(Nadi2Brand.botColors.first().toHex(), FakeBots.RESEARCHER, if (desktop) 80.dp else 96.dp)
        }
        Nadi2TextField(name, "Name", textStyle = if (desktop) Nadi2Theme.type.body else Nadi2Theme.type.title.copy(textAlign = TextAlign.Center))
        Column {
            FieldLabel("Colour")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Nadi2Brand.botColors.forEachIndexed { i, c ->
                    val d = if (desktop) 26.dp else 34.dp
                    Box(Modifier.size(d + 6.dp).clip(RoundedCornerShape(50)).background(if (i == 0) colors.foreground else Color.Transparent).padding(1.5.dp)) {
                        Box(Modifier.fillMaxSize().clip(RoundedCornerShape(50)).background(colors.background).padding(1.5.dp)) {
                            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(50)).background(c))
                        }
                    }
                }
            }
        }
        Column {
            FieldLabel("Look")
            Row(horizontalArrangement = Arrangement.spacedBy(if (desktop) 12.dp else 14.dp)) {
                listOf(FakeBots.NADI, FakeBots.WRITER, FakeBots.TRAVEL, FakeBots.RESEARCHER).forEachIndexed { i, id ->
                    Box(Modifier.clip(RoundedCornerShape(12.dp)).background(if (i == 3) colors.accent else Color.Transparent).padding(4.dp)) {
                        BotAvatar(Nadi2Brand.botColors.first().toHex(), id, 40.dp)
                    }
                }
            }
        }
        Column {
            FieldLabel("What it does")
            Nadi2TextField(about, "Plans meals for the week and makes a shopping list", singleLine = false, minHeight = if (desktop) 72.dp else 92.dp)
        }
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(text, Modifier.padding(bottom = if (Nadi2Theme.isDesktop) 8.dp else 6.dp), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption)
}

/** The new-bot sheet on a phone. */
@Composable
fun NewBotSheet(modifier: Modifier = Modifier) {
    SheetSurface(modifier) {
        SheetHeader("New bot", onCancel = {})
        Column(Modifier.weight(1f).padding(start = 20.dp, end = 20.dp, top = 8.dp)) { NewBotForm() }
        Nadi2Button("Create", {}, Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 42.dp), pill = true)
    }
}

/** The new-bot dialog on a computer. */
@Composable
fun NewBotDialog() {
    DialogSurface(width = 440.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("New bot", Modifier.weight(1f), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.headline)
            CloseButton({})
        }
        Spacer(Modifier.height(14.dp))
        NewBotForm()
        Spacer(Modifier.height(20.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm, Alignment.End)) {
            Nadi2Button("Cancel", {}, variant = ButtonVariant.SECONDARY)
            Nadi2Button("Create", {})
        }
    }
}

/** The sign-out confirmation, as drawn over Settings. */
@Composable
fun SignOutConfirm() {
    ConfirmContent(
        "Sign out?",
        "You will need to sign in again to see your chats on this ${if (Nadi2Theme.isDesktop) "computer" else "device"}.",
        "Sign out", onConfirm = {}, onDismiss = {}, destructive = true,
    )
}

/** Every component on one sheet, labelled, for review in both themes and both form factors. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ComponentSheet() {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val cell = if (desktop) 400.dp else 358.dp
    FlowRow(
        Modifier.fillMaxSize().background(colors.background).padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Specimen("Avatars", cell) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                BotAvatar(FakeBots.NADI_COLOR, FakeBots.NADI, 44.dp)
                BotAvatar(FakeBots.WRITER_COLOR, FakeBots.WRITER, 44.dp)
                BotAvatar(FakeBots.TRAVEL_COLOR, FakeBots.TRAVEL, 44.dp, working = true)
                BotAvatar(FakeBots.RESEARCHER_COLOR, FakeBots.RESEARCHER, 44.dp, workingDot = true)
                GroupAvatar(listOf(AvatarMember(FakeBots.TRAVEL, FakeBots.TRAVEL_COLOR), AvatarMember(FakeBots.WRITER, FakeBots.WRITER_COLOR)), 44.dp)
                PersonAvatar("Aina", 40.dp)
                BrandMark(40.dp)
            }
        }
        Specimen("Section header, chat row", cell) {
            SectionHeader("Pinned", icon = Nadi2Icons.Pin)
            ChatRowItem("Nadi", "I saved your weekly plan as a page.", "09:41", unread = true) { BotAvatar(FakeBots.NADI_COLOR, FakeBots.NADI, Nadi2Theme.dimens.chatAvatar) }
            SectionHeader("Personal", collapsible = true)
            ChatRowItem("Writer", "Here is a short thank you note for the team.", "08:15", unread = false, selected = desktop) {
                BotAvatar(FakeBots.WRITER_COLOR, FakeBots.WRITER, Nadi2Theme.dimens.chatAvatar)
            }
        }
        Specimen("Search, text field", cell) {
            SearchField(rememberTextFieldState())
            Spacer(Modifier.height(8.dp))
            Nadi2TextField(rememberTextFieldState(), "Email")
        }
        Specimen("Buttons", cell) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Nadi2Button("Continue in browser", {}, icon = Nadi2Icons.Globe)
                Nadi2Button("Sign out", {}, variant = ButtonVariant.SECONDARY, icon = Nadi2Icons.LogOut)
                Nadi2Button("Sign out", {}, variant = ButtonVariant.DESTRUCTIVE, pill = !desktop)
                Nadi2Button("Cancel", {}, variant = ButtonVariant.GHOST)
                Nadi2Button("Try again", {}, size = ButtonSize.SMALL, icon = Nadi2Icons.RefreshCw)
                Nadi2Button("Details", {}, variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL)
                Nadi2Button("New bot", {}, icon = Nadi2Icons.Plus, pill = true)
                Nadi2Button("Disabled", {}, enabled = false)
            }
        }
        Specimen("Toggles, segmented control", cell) {
            var on by remember { mutableStateOf(true) }
            var theme by remember { mutableStateOf(if (colors.isDark) Appearance.DARK else Appearance.LIGHT) }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Nadi2Switch(on, { on = it })
                Nadi2Switch(false, {})
            }
            Spacer(Modifier.height(10.dp))
            SegmentedControl(
                listOf(Segment(Appearance.SYSTEM, "System", Nadi2Icons.Monitor), Segment(Appearance.LIGHT, "Light", Nadi2Icons.Sun), Segment(Appearance.DARK, "Dark", Nadi2Icons.Moon)),
                theme, { theme = it }, Modifier.fillMaxWidth(),
            )
        }
        Specimen("Message bubbles (bot's chat, group chat)", cell) {
            Column(verticalArrangement = Arrangement.spacedBy(Nadi2Theme.dimens.messageGap)) {
                UserBubble("Can you help me plan the week?", userBubbleColors(colors, FakeBots.NADI_COLOR, group = false))
                UserBubble("Dinner on Saturday?", userBubbleColors(colors, null, group = true))
                BotBubble { BubbleText(inlineMarkdown("Here is a **simple plan** with `code` and a [link](https://example.com).")) }
            }
        }
        Specimen("Code block", cell) { CodeBlock(CODE, "python", onCopy = {}) }
        Specimen("Tool card, page card", cell) {
            ToolCard("Wrote notes/groceries.md", "Write file", ToolStatus.DONE)
            Spacer(Modifier.height(8.dp))
            ToolCard("Searching the web", "Web search", ToolStatus.RUNNING)
            Spacer(Modifier.height(8.dp))
            PageCard("Weekly plan")
        }
        Specimen("Composer", cell) {
            Composer(rememberTextFieldState(), "Message Nadi", onSend = {})
            Spacer(Modifier.height(8.dp))
            Composer(rememberTextFieldState("Use these for the trip summary"), "Message Writer", onSend = {}, attachments = mockAttachments(), uploading = true)
            Spacer(Modifier.height(8.dp))
            Composer(rememberTextFieldState(), "Message Travel planner", onSend = {}, streaming = true)
        }
        Specimen("Settings sections (style A)", cell) {
            SettingsSection("Account") {
                row("Aina Rahman", subtitle = "aina@example.com", leading = { PersonAvatar("Aina", 40.dp) }, trailing = if (desktop) SettingsTrailing.Button("Edit") {} else SettingsTrailing.Chevron)
                row("Password", trailing = if (desktop) SettingsTrailing.Button("Change") {} else SettingsTrailing.Chevron)
            }
            Spacer(Modifier.height(16.dp))
            SettingsSection("Apps", footer = "Bots can use the apps you turn on.") {
                row("Email", icon = Nadi2Icons.Mail, trailing = SettingsTrailing.Switch(true) {})
                row("Notes", icon = Nadi2Icons.FileText, trailing = SettingsTrailing.Switch(false) {})
                row("English", trailing = SettingsTrailing.Check)
            }
        }
        Specimen("Sheet header", cell) {
            SheetSurface { SheetHeader("New bot", onCancel = {}) }
        }
        Specimen("Dialog", cell) { SignOutConfirm() }
        Specimen("Empty state", cell) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                EmptyState("No chats yet", "Start a chat with a bot and it will show up here.", actionLabel = "New bot")
            }
        }
        Specimen("Offline, error, working", cell) {
            OfflineBanner("You are offline. New messages will show when you are back online.", onRetry = if (desktop) ({}) else null)
            Spacer(Modifier.height(8.dp))
            ErrorCard("Could not reach the model", "Check your connection, then try again.", onRetry = {}, onDetails = {})
            Spacer(Modifier.height(8.dp))
            WorkingLabel()
        }
    }
}

@Composable
private fun Specimen(title: String, width: androidx.compose.ui.unit.Dp, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.width(width)) {
        Text(title, Modifier.padding(bottom = 8.dp), color = Nadi2Theme.colors.faintForeground, style = Nadi2Theme.type.footnote.copy(fontWeight = FontWeight.SemiBold))
        content()
    }
}

private fun Color.toHex(): String {
    fun h(v: Float) = (v * 255).toInt().toString(16).padStart(2, '0').uppercase()
    return "#${h(red)}${h(green)}${h(blue)}"
}
