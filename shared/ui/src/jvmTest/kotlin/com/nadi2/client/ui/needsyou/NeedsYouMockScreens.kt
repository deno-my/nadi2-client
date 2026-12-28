package com.nadi2.client.ui.needsyou

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.chats.ChatSpace
import com.nadi2.client.data.thread.ANSWER_ALLOW
import com.nadi2.client.data.thread.ANSWER_ALWAYS
import com.nadi2.client.data.thread.ANSWER_DENY
import com.nadi2.client.data.thread.AskAction
import com.nadi2.client.data.thread.CardAccess
import com.nadi2.client.data.thread.ChoiceOption
import com.nadi2.client.data.thread.EmailAsk
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.ui.Account
import com.nadi2.client.ui.AppRail
import com.nadi2.client.ui.ChatAvatar
import com.nadi2.client.ui.ChatTitle
import com.nadi2.client.ui.Destination
import com.nadi2.client.ui.PinnedChats
import com.nadi2.client.ui.RailWidth
import com.nadi2.client.ui.SpaceTabs
import com.nadi2.client.ui.SplitPanel
import com.nadi2.client.ui.WindowStrip
import com.nadi2.client.ui.cards.AskCard
import com.nadi2.client.ui.cards.CardButton
import com.nadi2.client.ui.cards.CardHint
import com.nadi2.client.ui.cards.CardShell
import com.nadi2.client.ui.cards.CardText
import com.nadi2.client.ui.cards.ChoiceCard
import com.nadi2.client.ui.cards.SettledApprovalRow
import com.nadi2.client.ui.components.BotBubble
import com.nadi2.client.ui.components.BubbleText
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.ChatRowItem
import com.nadi2.client.ui.components.Composer
import com.nadi2.client.ui.components.CountBadge
import com.nadi2.client.ui.components.EmptyState
import com.nadi2.client.ui.components.GlassButton
import com.nadi2.client.ui.components.JumpToNewest
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.PageIcon
import com.nadi2.client.ui.components.PersonAvatar
import com.nadi2.client.ui.components.SearchField
import com.nadi2.client.ui.components.SectionHeader
import com.nadi2.client.ui.components.TopBar
import com.nadi2.client.ui.components.UserBubble
import com.nadi2.client.ui.components.glass
import com.nadi2.client.ui.header
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.key
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.computer_needs_you
import com.nadi2.client.ui.resources.computer_title
import com.nadi2.client.ui.resources.home_search
import com.nadi2.client.ui.resources.page_pins_title
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.userBubbleColors
import kotlin.time.Instant
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

// ---- the made-up bots ----

private fun bot(id: String, name: String, color: String, preview: String = "", unread: Boolean = false, working: Boolean = false, pinned: Boolean = false, waiting: Boolean = false) =
    ChatRow(id, ChatRow.Kind.BOT, name, preview, null, color, emptyList(), pinned = pinned, unread = unread, working = working, waiting = waiting)

internal val Mail = bot("bot-mail-12", "Mail helper", "#2A92FE", "The other two replies are drafted.", unread = true, waiting = true)
internal val Travel = bot("bot-travel-4", "Travel planner", "#A97EFE", "Which day suits your parents?", waiting = true)
internal val LongName = bot("bot-holiday-31", "Pembantu Percutian Keluarga Pulau Pinang", "#1CC3B0", "Saya perlukan kata laluan hotel.", waiting = true)
internal val Forms = bot("bot-forms-8", "Form filler", "#FF781C", "The site asks for a code.", waiting = true)
internal val Research = bot("bot-research-2", "Researcher", "#FF5EB1", working = true)
internal val Garden = bot("bot-garden-3", "Garden", "#00C972", "Water the chillies tonight, it stays dry until Friday.", unread = true)
internal val Recipes = bot("bot-recipes-21", "Recipes", "#FFAF38", "Tonight: ginger chicken, 30 minutes.")
private val Budget = bot("bot-money-7", "Household budget", "#FF3E51", pinned = true)
private val Nadi = bot("bot-nadi-1", "Nadi", "#94A3B8", pinned = true)

private val Listed = listOf(Mail to "9:38", Forms to "9:37", Research to "9:30", LongName to "9:16", Garden to "9:02", Travel to "8:35", Recipes to "8:20")
/** The two Spaces: [unread] chats of this one, and three of the other. */
private fun spaces(unread: Int) = listOf(
    ChatSpace("personal", "Personal", isCurrent = true, rows = List(unread) { Garden.copy(id = "unread-$it") }, isDefault = true),
    ChatSpace("shop", "Kedai Aina", isCurrent = false, rows = listOf(Garden, Mail.copy(id = "x"), Garden.copy(id = "y"))),
)
private val Now = Instant.parse("2026-12-28T01:41:00Z")
private val Aina = Account("Aina Rahman", "aina@example.com", "")

// ---- the made-up cards ----

private val EmailCard = MessagePart.Ask(
    "Send email?", approval = true,
    actions = listOf(AskAction(ANSWER_ALLOW, "Allow once"), AskAction(ANSWER_ALWAYS, "Always allow"), AskAction(ANSWER_DENY, "Deny")),
    email = EmailAsk(listOf("bookings@areca.example"), emptyList(), setOf("bookings@areca.example"), "Room for four on 9 January", "Hello, do you have a family room for two nights from 9 January? We are two adults and two children. Thank you, Aina"),
)
private val MalayEmailCard = EmailCard.copy(
    text = "Hantar e-mel?",
    email = EmailAsk(listOf("tempahan@areca.example"), emptyList(), setOf("tempahan@areca.example"), "Bilik keluarga untuk empat orang pada 9 Januari", "Salam, adakah bilik keluarga masih kosong selama dua malam mulai 9 Januari? Kami dua orang dewasa dan dua orang kanak-kanak, dan kami perlukan bilik di tingkat bawah kerana ibu saya sukar menaiki tangga. Terima kasih, Aina"),
)
private val CommandCard = MessagePart.Ask(
    "Run on your computer?", approval = true, detail = "ls ~/Documents/Bookings", detailIsCode = true,
    actions = listOf(AskAction(ANSWER_ALLOW, "Allow once"), AskAction(ANSWER_DENY, "Deny")),
)
private val QuestionCard = MessagePart.Ask(
    "Which hotel should I ask first?", actions = listOf(AskAction("a", "Areca, near the jetty"), AskAction("b", "Seven Terraces, with a pool")),
)
private val DayQuestion = MessagePart.Choice(
    "Which day suits your parents?",
    listOf(ChoiceOption("sat", "A", "Saturday, with lunch on Armenian Street"), ChoiceOption("sun", "B", "Sunday, when the ferry is quieter"), ChoiceOption("none", "C", "Neither, look at next month")),
)
private val MalayDayQuestion = MessagePart.Choice(
    "Hari manakah yang paling sesuai untuk ibu bapa anda berjalan-jalan di George Town?",
    listOf(ChoiceOption("sat", "A", "Sabtu, dengan makan tengah hari di Lebuh Armenian sebelum cuaca menjadi terlalu panas"), ChoiceOption("sun", "B", "Ahad, apabila feri kurang sesak")),
)

@Composable
private fun WaitingCard(card: MessagePart.Ask, lit: Boolean = false) =
    AskCard(card, CardAccess.OPEN, null, {}, {}, if (lit) Modifier.needsYouRing() else Modifier)

// ---- 1. the chat ----

private sealed interface Line {
    class Mine(val text: String) : Line
    class Bots(val text: String) : Line
    class Card(val card: MessagePart.Ask) : Line
}

private val After = listOf(
    Line.Mine("While you wait, what else came in today?"),
    Line.Bots("Three things that matter:\n\n1. The school moved pick-up to 1:15 on Thursday.\n2. Your water bill is RM 38.20, due on 4 January.\n3. Faridah asks if Sunday lunch is still on."),
    Line.Mine("Tell Faridah yes, and ask what we should bring."),
    Line.Bots("I drafted this:\n\n\"Hi Faridah, we would love to come on Sunday. What can we bring? The children are asking about your curry puffs.\"\n\nIt is in your drafts, so you can change it first."),
    Line.Mine("Good. And the bill?"),
    Line.Bots("I put it on your list for 2 January, two days before it is due. The amount is about the same as last month."),
    Line.Mine("Anything from the bank?"),
    Line.Bots("Only the monthly statement. Nothing in it looks unusual, and your balance covers the rent."),
    Line.Mine("Thanks. Draft the other two replies as well."),
    Line.Bots("The other two replies are drafted. Both are short, and neither has gone out."),
)
private val OneCard = listOf(Line.Mine("Ask the Areca if they have a family room."), Line.Bots("Here is what I will send them."), Line.Card(EmailCard)) + After
private val ThreeCards = listOf(
    Line.Mine("Ask the Areca if they have a family room."), Line.Bots("Here is what I will send them."), Line.Card(EmailCard),
    Line.Mine("Compare it with our last booking."), Line.Bots("The old booking is on your Mac."), Line.Card(CommandCard),
    Line.Bots("Two hotels fit what you want."), Line.Card(QuestionCard),
) + After
private val MalayChat = listOf(
    Line.Mine("Tanya Hotel Areca sama ada bilik keluarga masih kosong."), Line.Bots("Ini yang akan saya hantar."), Line.Card(MalayEmailCard),
    Line.Mine("Sementara menunggu, apa lagi yang masuk hari ini?"),
    Line.Bots("Tiga perkara penting:\n\n1. Sekolah menukar waktu mengambil anak kepada 1:15 petang pada hari Khamis.\n2. Bil air anda RM 38.20, perlu dibayar sebelum 4 Januari.\n3. Faridah bertanya sama ada makan tengah hari Ahad masih jadi."),
    Line.Mine("Beritahu Faridah jadi, dan tanya apa yang patut kami bawa."),
    Line.Bots("Saya sudah buat draf:\n\n\"Hai Faridah, kami memang mahu datang pada hari Ahad. Apa yang boleh kami bawa?\"\n\nDraf itu ada dalam folder draf anda, jadi anda boleh mengubahnya dahulu."),
    Line.Mine("Bagus. Bil pula?"),
    Line.Bots("Saya letakkan dalam senarai anda untuk 2 Januari, dua hari sebelum tarikh akhir. Jumlahnya hampir sama dengan bulan lepas."),
    Line.Mine("Ada apa-apa daripada bank?"),
    Line.Bots("Hanya penyata bulanan. Tiada apa-apa yang luar biasa, dan baki anda cukup untuk sewa."),
)
private val QuietChat = listOf(
    Line.Mine("What can I cook in half an hour?"),
    Line.Bots("Ginger chicken. You have everything but spring onions.\n\n1. Slice the chicken and the ginger thinly.\n2. Fry the ginger until its edges brown.\n3. Add the chicken, soy sauce and a little water."),
    Line.Mine("How much soy sauce?"),
    Line.Bots("Two tablespoons for four people. Taste it before you add salt."),
)

internal enum class Chat(val row: ChatRow, internal val cards: Int) {
    QUIET(Recipes, 0), ONE(Mail, 1), THREE(Mail, 3), MALAY(LongName, 1), MALAY_THREE(LongName, 3);
}

private fun Chat.lines(): List<Line> = when (this) {
    Chat.QUIET -> QuietChat
    Chat.ONE -> OneCard
    Chat.THREE -> ThreeCards
    Chat.MALAY, Chat.MALAY_THREE -> MalayChat
}

/** The notice, the messages and the message box. After the jump ([jumped]) the first card is in view, with a ring for a moment. */
@Composable
internal fun ChatMock(chat: Chat, jumped: Boolean = false) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val lines = chat.lines()
    Column(Modifier.fillMaxSize()) {
        if (chat.cards > 0) NeedsYouNotice(LocalWords.current.sendEmail, 1, chat.cards, away = !jumped)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val first = lines.asReversed().indexOfLast { it is Line.Card }
            // It begins at the card: one first drawn in the middle of a scroll would wait for its words without end.
            val state = rememberLazyListState(if (jumped) first else 0)
            if (jumped) LaunchedEffect(Unit) {
                delay(200)
                state.scrollToItem(first, -state.layoutInfo.viewportSize.height / 3)
            }
            LazyColumn(
                Modifier.fillMaxSize(), state, reverseLayout = true, contentPadding = PaddingValues(horizontal = if (desktop) 32.dp else 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(Nadi2Theme.dimens.messageGap, Alignment.Bottom), horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                items(lines.asReversed()) { line ->
                    Box(Modifier.widthIn(max = Nadi2Theme.dimens.threadMaxWidth).fillMaxWidth()) {
                        when (line) {
                            is Line.Mine -> UserBubble(line.text, userBubbleColors(colors, chat.row.color, group = false))
                            is Line.Bots -> BotBubble { BubbleText(AnnotatedString(line.text)) }
                            is Line.Card -> WaitingCard(line.card, lit = jumped && line === lines.first { it is Line.Card })
                        }
                    }
                }
            }
            JumpToNewest(jumped, {}, Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp))
        }
        val side = if (desktop) 32.dp else 12.dp
        Box(Modifier.fillMaxWidth().padding(start = side, end = side, top = 6.dp, bottom = if (desktop) 18.dp else 34.dp), contentAlignment = Alignment.Center) {
            val hint = if (LocalWords.current === Malay) "Mesej ${chat.row.name}" else "Message ${chat.row.name}"
            Composer(rememberTextFieldState(), hint, onSend = {}, modifier = Modifier.widthIn(max = Nadi2Theme.dimens.threadMaxWidth))
        }
    }
}

// ---- 2. and 5. the chat list ----

/** The rows of the list under Pages, the newest first. With [waiting] false nobody waits, and those bots say their last words. */
@Composable
private fun Rows(waiting: Boolean, selected: ChatRow?, answered: ChatRow? = null) {
    val avatar = Nadi2Theme.dimens.chatAvatar
    for ((row, time) in Listed) {
        if (waiting && row.waiting && row != answered) NeedsYouRow(row.name, time, row.unread, selected = row == selected) { ChatAvatar(row, avatar) }
        else ChatRowItem(row.name, row.preview, time, row.unread && row != answered, selected = row == selected, working = row.working) { ChatAvatar(row, avatar, working = row.working) }
    }
}

/** A row of each kind, for picture 5. */
@Composable
internal fun RowKinds() {
    val avatar = Nadi2Theme.dimens.chatAvatar
    Column(Modifier.fillMaxSize().background(Nadi2Theme.colors.background).padding(vertical = 12.dp)) {
        NeedsYouRow(Travel.name, "8:35") { ChatAvatar(Travel, avatar) }
        NeedsYouRow(Mail.name, "9:38", unread = true) { ChatAvatar(Mail, avatar) }
        NeedsYouRow(Forms.name, "9:37", count = 3) { ChatAvatar(Forms, avatar) }
        NeedsYouRow(LongName.name, "Yesterday", count = 12) { ChatAvatar(LongName, avatar) }
        ChatRowItem(Research.name, "", "9:30", false, working = true) { ChatAvatar(Research, avatar, working = true) }
        ChatRowItem(Garden.name, Garden.preview, "9:02", true) { ChatAvatar(Garden, avatar) }
        ChatRowItem(Recipes.name, Recipes.preview, "8:20", false) { ChatAvatar(Recipes, avatar) }
    }
}

/** A page of Pages, as its own row draws it. */
@Composable
private fun PageLine(title: String) {
    val desktop = Nadi2Theme.isDesktop
    Row(
        Modifier.fillMaxWidth().padding(horizontal = if (desktop) 8.dp else 0.dp).height(if (desktop) 34.dp else 48.dp).padding(horizontal = if (desktop) 12.dp else 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (desktop) 12.dp else 16.dp),
    ) {
        Box(Modifier.size(if (desktop) 28.dp else 48.dp), contentAlignment = Alignment.Center) { PageIcon(if (desktop) 16.dp else 24.dp) }
        Text(title, Modifier.weight(1f), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.body.copy(fontSize = if (desktop) 14.sp else 16.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun MacList(waiting: Int, selected: ChatRow? = null, pageOpen: Boolean = false, answered: ChatRow? = null) {
    Column(Modifier.fillMaxSize().background(Nadi2Theme.colors.background)) {
        Row(
            Modifier.fillMaxWidth().padding(start = Nadi2Spacing.md, end = Nadi2Spacing.sm, top = Nadi2Spacing.md, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SearchField(rememberTextFieldState(), Modifier.weight(1f))
            Nadi2IconButton(Nadi2Icons.Plus, "New", {}, tint = Nadi2Theme.colors.mutedForeground, iconSize = 18.dp, square = true)
        }
        SpaceTabs(spaces(unread = Listed.count { (row, _) -> row.unread && row != selected && row != answered }), "personal", Now, {})
        PinnedChats(listOf(Nadi, Budget), null, {}, Modifier.padding(vertical = Nadi2Spacing.xs))
        if (waiting > 0) NeedsYouButton(waiting, selected = pageOpen)
        SectionHeader(stringResource(Res.string.page_pins_title), collapsible = true, onClick = {})
        PageLine("Penang weekend")
        PageLine("Meal plan for January")
        Box(Modifier.height(Nadi2Spacing.sm))
        Rows(waiting > 0, selected, answered)
    }
}

@Composable
internal fun PhoneList(waiting: Int) {
    val colors = Nadi2Theme.colors
    Box(Modifier.fillMaxSize().background(colors.background)) {
        Column(Modifier.fillMaxSize()) {
            StatusBar()
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                GlassButton({}) { PersonAvatar("Aina Rahman", 38.dp, fill = androidx.compose.ui.graphics.Color.Transparent) }
                GlassButton(Nadi2Icons.Plus, "New", {}, iconSize = 24.dp)
            }
            SpaceTabs(spaces(unread = Listed.count { (row, _) -> row.unread }), "personal", Now, {})
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                if (waiting > 0) NeedsYouButton(waiting)
                PinnedChats(listOf(Nadi, Budget), null, {}, Modifier.padding(top = if (waiting > 0) 4.dp else 12.dp, bottom = 4.dp))
                SectionHeader(stringResource(Res.string.page_pins_title), collapsible = true, onClick = {})
                PageLine("Penang weekend")
                Box(Modifier.height(Nadi2Spacing.sm))
                Rows(waiting > 0, null)
                Box(Modifier.height(100.dp))
            }
        }
        Row(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(0f to colors.background.copy(alpha = 0f), 0.45f to colors.background))
                .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 30.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            GlassButton(Nadi2Icons.Blocks, "App Connect", {}, size = 48.dp)
            Row(Modifier.weight(1f).height(48.dp).glass(CircleShape).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Nadi2Icon(Nadi2Icons.Search, 17.dp, colors.mutedForeground)
                Text(stringResource(Res.string.home_search), color = colors.mutedForeground, style = Nadi2Theme.type.control)
            }
        }
    }
}

// ---- 3. the page ----

internal enum class PageState { CARDS, ANSWERED, EMPTY, MALAY }

/** One waiting card: whose it is, how long it has waited, and the card. */
@Composable
private fun PageItem(row: ChatRow, waited: String, inHeader: Boolean = true, card: @Composable () -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    Column(Modifier.widthIn(max = 520.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ChatAvatar(row, if (desktop) 32.dp else 38.dp)
            Column(Modifier.weight(1f)) {
                Text(row.name, color = colors.foreground, style = Nadi2Theme.type.cardTitle, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Text(waited, color = colors.mutedForeground, style = Nadi2Theme.type.caption)
            }
            if (inHeader) Nadi2Button(LocalWords.current.openInChat, {}, variant = ButtonVariant.OUTLINE, size = ButtonSize.SMALL, height = if (desktop) null else 36.dp)
        }
        card()
    }
}

/** A card whose answer is a secret or a screen: what is asked, and the way to the chat. */
@Composable
private fun OnlyInChatCard(icon: ImageVector, title: String, sub: String, text: String? = null) = CardShell(icon, title, sub) {
    val words = LocalWords.current
    if (text != null) CardText(text)
    CardHint(words.onlyInChat, Nadi2Icons.Lock)
    Row { CardButton(words.openInChat, ButtonVariant.PRIMARY, enabled = true) {} }
}

@Composable
internal fun PageMock(state: PageState, atEnd: Boolean = false) {
    val words = LocalWords.current
    val desktop = Nadi2Theme.isDesktop
    if (state == PageState.EMPTY) {
        Box(Modifier.fillMaxSize().padding(bottom = 60.dp), contentAlignment = Alignment.Center) { EmptyState(words.nothing, words.nothingBody, icon = HandIcon) }
        return
    }
    val scroll = rememberScrollState()
    if (atEnd) LaunchedEffect(scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
    val malay = state == PageState.MALAY
    Column(
        Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = if (desktop) 32.dp else 16.dp).padding(top = if (desktop) 24.dp else 16.dp, bottom = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(if (desktop) 28.dp else 30.dp),
    ) {
        if (state == PageState.ANSWERED) {
            PageItem(Mail, words.answered) { SettledApprovalRow(EmailCard.copy(answered = true, answer = ANSWER_ALLOW, detail = EmailCard.email!!.body), "answered") }
        } else {
            PageItem(if (malay) LongName else Mail, words.waited(if (malay) "3 jam" else "3 hours")) { WaitingCard(if (malay) MalayEmailCard else EmailCard) }
        }
        // The same card as in the chat, without "type your own answer below": there is no message box here.
        PageItem(Travel, words.waited(if (malay) "1 jam" else "1 hour")) { ChoiceCard(if (malay) MalayDayQuestion else DayQuestion, CardAccess.OPEN, null, {}, {}) }
        PageItem(if (malay) Mail else LongName, words.waited(if (malay) "25 minit" else "25 minutes"), inHeader = false) {
            OnlyInChatCard(Nadi2Icons.KeyRound, if (malay) "Kata laluan untuk akaun tempahan Hotel Areca" else "Password for your Areca booking account", "https://areca.example")
        }
        PageItem(Forms, words.waited(if (malay) "4 minit" else "4 minutes"), inHeader = false) {
            OnlyInChatCard(
                Nadi2Icons.Monitor, stringResource(Res.string.computer_needs_you), stringResource(Res.string.computer_title),
                if (malay) "Laman web itu meminta anda membuktikan bahawa anda manusia. Ambil alih kawalan dan selesaikan teka-teki itu." else "The site wants to know that you are a person. Take control and solve its puzzle.",
            )
        }
    }
}

// ---- the windows around them ----

/** The icon bar with the red dot on Chats while [dot]. The dot sits where that icon is drawn: first, in a button of 36 under a gap of 4. */
@Composable
internal fun Rail(place: Destination, dot: Boolean) = Box {
    val colors = Nadi2Theme.colors
    AppRail(place, Aina, {})
    if (dot) NeedsYouDot(if (place == Destination.CHATS) colors.railAccent else colors.rail, Modifier.offset(x = 30.dp, y = 8.dp))
}

@Composable
internal fun MacWindow(waiting: Int, selected: ChatRow? = null, title: @Composable () -> Unit, pageOpen: Boolean = false, answered: ChatRow? = null, right: @Composable () -> Unit) {
    val colors = Nadi2Theme.colors
    Column(Modifier.fillMaxSize().background(colors.rail)) {
        WindowStrip(
            titleStart = RailWidth + MAC_LIST + Nadi2Spacing.md, onToggleSidebar = {},
            trailing = { if (!pageOpen) Nadi2IconButton(Nadi2Icons.PanelRight, "Profile", {}, tint = colors.mutedForeground, square = true) }, title = title,
        )
        Row(Modifier.weight(1f).fillMaxWidth().padding(end = Nadi2Layout.panelGap, bottom = Nadi2Layout.panelGap)) {
            Rail(Destination.CHATS, dot = waiting > 0)
            SplitPanel(MAC_LIST, 1280.dp, {}, {}, {}, Modifier.weight(1f), left = { MacList(waiting, selected, pageOpen, answered) }, right = right)
        }
    }
}

private val MAC_LIST = 320.dp

@Composable
internal fun MacChat(chat: Chat, waiting: Int, jumped: Boolean = false) =
    MacWindow(waiting, chat.row, title = { ChatTitle(chat.row.header(), 24.dp, {}) }) { ChatMock(chat, jumped) }

@Composable
internal fun MacPage(state: PageState) {
    val waiting = when (state) {
        PageState.EMPTY -> 0
        PageState.ANSWERED -> 3
        else -> 4
    }
    MacWindow(
        waiting, pageOpen = true, answered = Mail.takeIf { state == PageState.ANSWERED },
        title = {
            Row(Modifier.padding(horizontal = Nadi2Spacing.sm), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NeedsYouWords(Nadi2Theme.type.cardTitle, 16.dp)
                Text("Personal", color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary, maxLines = 1)
            }
        },
    ) { PageMock(state) }
}

/** The phone's Back button with what waits elsewhere: a blue count for unread, as today, and the red dot for "Needs you". */
@Composable
internal fun PhoneBack(unread: Int, dot: Boolean) = Row(
    Modifier.height(Nadi2Layout.touchTarget).clip(CircleShape).clickable(role = Role.Button) {}.padding(start = 9.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Box {
        Nadi2Icon(Nadi2Icons.ChevronLeft, 26.dp, Nadi2Theme.colors.foreground)
        if (dot) NeedsYouDot(Nadi2Theme.colors.background, Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-3).dp))
    }
    if (unread > 0) CountBadge(unread, Modifier.padding(start = 2.dp))
}

@Composable
internal fun PhoneHeader(row: ChatRow, unread: Int = 0, dot: Boolean = false) = TopBar(
    hairline = true, leading = { PhoneBack(unread, dot) },
    // As wide as the buttons at both ends leave it, so a long name ends in dots before them.
    center = { Box(Modifier.padding(horizontal = 72.dp)) { ChatTitle(row.header(), 28.dp, {}) } },
)

@Composable
internal fun PhoneChat(chat: Chat, jumped: Boolean = false, unread: Int = 0, dot: Boolean = false) = Column(Modifier.fillMaxSize().background(Nadi2Theme.colors.background)) {
    StatusBar()
    PhoneHeader(chat.row, unread, dot)
    ChatMock(chat, jumped)
}

@Composable
internal fun PhonePage(state: PageState, atEnd: Boolean = false) = Column(Modifier.fillMaxSize().background(Nadi2Theme.colors.background)) {
    StatusBar()
    TopBar(
        hairline = true, leading = { PhoneBack(0, false) },
        center = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                NeedsYouWords(Nadi2Theme.type.cardTitle, 16.dp)
                Text("Personal", color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.footnote, maxLines = 1)
            }
        },
    )
    PageMock(state, atEnd)
}

// ---- 4. the dots side by side ----

/** The top left of the window, and the icon bar in its other states, each named under it. */
@Composable
internal fun MacDots() = Row(Modifier.fillMaxSize().background(Nadi2Theme.colors.rail)) {
    Box(Modifier.size(width = 372.dp, height = 420.dp)) {
        Row {
            Box(Modifier.padding(top = 12.dp)) { Rail(Destination.CHATS, dot = true) }
            Box(Modifier.padding(top = 12.dp).size(320.dp, 408.dp).clip(RoundedCornerShape(12.dp))) { MacList(4) }
        }
    }
    for ((name, place, dot) in listOf(Triple("Nothing waits", Destination.CHATS, false), Triple("Needs you", Destination.CHATS, true), Triple("Needs you, in Boards", Destination.BOARDS, true))) {
        Column(Modifier.padding(top = 12.dp, start = 20.dp).size(width = 84.dp, height = 408.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.height(340.dp)) { Rail(place, dot) }
            Text(name, color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

/** The header of an open chat with what can wait elsewhere. */
@Composable
internal fun PhoneDots() = Column(Modifier.fillMaxSize().background(Nadi2Theme.colors.background).padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
    for ((name, unread, dot) in listOf(Triple("Nothing elsewhere", 0, false), Triple("Unread in another Space, as today", 3, false), Triple("Another chat needs you", 0, true), Triple("Both", 3, true))) Column {
        Text(name, Modifier.padding(start = 16.dp, bottom = 2.dp), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption)
        PhoneHeader(Recipes, unread, dot)
    }
}

@Composable
private fun StatusBar() {
    val ink = Nadi2Theme.colors.foreground
    Row(Modifier.fillMaxWidth().height(47.dp).padding(start = 38.dp, end = 30.dp, bottom = 8.dp), verticalAlignment = Alignment.Bottom) {
        Text("9:41", Modifier.weight(1f), color = ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Box(Modifier.size(27.dp, 13.dp).clip(RoundedCornerShape(3.5.dp)).background(ink.copy(alpha = 0.85f)))
    }
}

/** The bar at an iPhone's bottom edge, over everything. */
@Composable
internal fun HomeIndicator() = Box(Modifier.fillMaxSize().padding(bottom = 8.dp), contentAlignment = Alignment.BottomCenter) {
    Box(Modifier.size(134.dp, 5.dp).clip(RoundedCornerShape(3.dp)).background(Nadi2Theme.colors.foreground))
}
