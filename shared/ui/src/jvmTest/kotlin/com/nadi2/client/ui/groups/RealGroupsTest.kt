package com.nadi2.client.ui.groups

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.nadi2.client.api.BytesUploadBody
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.data.bots.AppApiBotRepository
import com.nadi2.client.data.bots.BotAccessApi
import com.nadi2.client.data.bots.BotAccessChange
import com.nadi2.client.data.bots.BotSwitch
import com.nadi2.client.data.bots.NewBot
import com.nadi2.client.data.bots.SwitchChange
import com.nadi2.client.data.chats.ChatListStore
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.chats.ChatSpace
import com.nadi2.client.data.chats.GroupOutcome
import com.nadi2.client.data.spaces.InviteLink
import com.nadi2.client.data.spaces.InviteLinksApi
import com.nadi2.client.data.thread.AttachmentFile
import com.nadi2.client.data.thread.ChatTarget
import com.nadi2.client.data.thread.ComposerFiles
import com.nadi2.client.data.thread.MessageRole
import com.nadi2.client.data.thread.ThreadStore
import com.nadi2.client.data.thread.appApiFileUploader
import com.nadi2.client.ui.COMPOSER_PICKER_TAG
import com.nadi2.client.ui.HomeScreen
import com.nadi2.client.ui.files.FileActions
import com.nadi2.client.ui.files.LocalFileActions
import com.nadi2.client.ui.files.SaveOutcome
import com.nadi2.client.ui.files.SaveResult
import com.nadi2.client.ui.shows
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import java.io.File
import java.net.URI
import java.util.Locale
import java.util.UUID
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.jetbrains.skia.Image
import org.junit.Assume.assumeTrue

/**
 * Group chats against a real server that runs on this computer, in the whole app, with other signed-in
 * devices and people beside it. Skipped unless NADI2_TEST_SERVER is set; see docs/development.md.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class RealGroupsTest {
    private val address = System.getenv("NADI2_TEST_SERVER")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val password = "test-${UUID.randomUUID()}"
    private val locale = Locale.getDefault()

    @BeforeTest
    fun setUp() {
        assumeTrue("NADI2_TEST_SERVER is not set", !address.isNullOrBlank())
        check(URI(address!!).host == "127.0.0.1") { "Only a server on this computer" }
        Dispatchers.setMain(Dispatchers.Unconfined)
    }

    @AfterTest
    fun tearDown() {
        scope.cancel()
        Locale.setDefault(locale)
        Dispatchers.resetMain()
    }

    /** One signed-in device, with the data of the app on it but no screen. */
    private inner class Device(val email: String, val session: SessionManager) {
        val store = ChatListStore({ space -> session.appTransport { space } }, scope)
        val signedIn get() = session.state.value as SessionState.SignedIn

        fun load(): Device = apply { runBlocking { store.refresh() } }

        /** The Space the person had first. */
        val home: ChatSpace get() = store.state.value.list.spaces.single { it.isDefault }

        fun group(name: String) = store.state.value.list.spaces.flatMap { it.rows }.firstOrNull { it.kind == ChatRow.Kind.GROUP && it.name == name }

        fun bots(vararg names: String, space: String = home.spaceId): List<String> = runBlocking {
            names.map { AppApiBotRepository(session.appTransport { space }).create(NewBot(it, "#2A92FE")).value().id }.also { store.refresh() }
        }

        fun makeGroup(name: String, bots: List<String>, space: String = home.spaceId): ChatRow = runBlocking { store.createGroup(space, name, bots).value() }

        fun chat(group: ChatRow, files: ComposerFiles? = null) = ThreadStore(session.appApi { group.spaceId }, ChatTarget(groupId = group.id, spaceId = group.spaceId), scope, files = files).also { it.start() }
    }

    private fun <T> Nadi2Result<T>.value(): T = when (this) {
        is Nadi2Result.Success -> value
        is Nadi2Result.Failure -> error("The server refused: $error")
    }

    private fun Nadi2Result<*>.status() = ((this as? Nadi2Result.Failure)?.error as? Nadi2Error.Http)?.status

    private fun session(at: String = address!!) = SessionManager(SessionTokenStore(InMemorySecureStore()), { null }, Nadi2Config(at))

    private fun person(name: String): Device = runBlocking {
        val email = "${name.lowercase()}-${UUID.randomUUID()}@example.test"
        Device(email, session().also { it.signUp(name, email, password).value() })
    }.load()

    /** Another device of the same person, on the server [at]. */
    private fun Device.another(at: String = address!!): Device = Device(email, session(at).also { runBlocking { it.signIn(email, password).value() } }).load()

    /** The server tells of changes in the list at most every ten seconds, so what comes from elsewhere can take that long. */
    private fun soon(what: String, check: () -> Boolean) = runBlocking {
        runCatching { withTimeout(20_000) { while (!check()) delay(50) } }.onFailure { throw AssertionError("Not soon enough: $what", it) }
        Unit
    }

    /** Saves to a folder of the test in place of the person's own dialog. */
    private class Saves(private val folder: File) : FileActions {
        var saved: File? = null
        override val canShare = false
        override fun open(path: String, name: String, onFailed: () -> Unit) = Unit
        override fun share(path: String, name: String, anchor: Rect?) = Unit
        override fun save(path: String, name: String, picture: Boolean, done: (SaveResult) -> Unit) {
            saved = File(path).copyTo(File(folder, name), overwrite = true)
            done(SaveResult(SaveOutcome.SAVED, name))
        }
    }

    private fun Device.open(form: Nadi2FormFactor = Nadi2FormFactor.DESKTOP, saves: FileActions? = null, dark: Boolean = true, test: ComposeUiTest.() -> Unit) {
        val size = if (form == Nadi2FormFactor.DESKTOP) DpSize(1280.dp, 860.dp) else DpSize(402.dp, 874.dp)
        runDesktopComposeUiTest(size.width.value.toInt(), size.height.value.toInt()) {
            setContent {
                Nadi2Theme(darkTheme = dark, formFactor = form, reduceMotion = true) {
                    CompositionLocalProvider(LocalFileActions provides saves) { Box(Modifier.requiredSize(size)) { HomeScreen(session, signedIn) } }
                }
            }
            test()
        }
    }

    private fun ComposeUiTest.until(what: String, check: () -> Boolean) = runCatching { waitUntil(what, 20_000) { check() } }.onFailure { shot("failed-${what.filter { it.isLetterOrDigit() || it == ' ' }}") }.getOrThrow()
    private fun ComposeUiTest.see(text: String) = until("\"$text\" shows") { shows(text) }
    private fun ComposeUiTest.seePart(text: String) = until("\"$text\" shows") { has(text) }
    private fun ComposeUiTest.seeGone(text: String) = until("\"$text\" is gone") { !shows(text) }
    private fun ComposeUiTest.has(text: String) = onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
    private fun ComposeUiTest.any(matcher: SemanticsMatcher) = onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()

    private fun ComposeUiTest.press(words: String) {
        val button = (hasText(words) or hasContentDescription(words)) and hasClickAction()
        until("\"$words\" can be pressed") { any(button) }
        onAllNodes(button).onLast().run {
            try { performScrollTo() } catch (_: AssertionError) { }
            performClick()
        }
    }

    private fun row(name: String) = hasText(name) and hasClickAction()

    private fun ComposeUiTest.openChat(name: String) {
        until("the row of $name") { any(row(name)) }
        onAllNodes(row(name)).onFirst().performClick()
        see("Message $name")
    }

    private fun ComposeUiTest.menuOf(name: String, form: Nadi2FormFactor = Nadi2FormFactor.DESKTOP) {
        until("the row of $name") { any(row(name)) }
        // The row can move away under the finger as news comes in.
        repeat(3) {
            val row = onAllNodes(row(name)).onFirst()
            if (form == Nadi2FormFactor.DESKTOP) row.performMouseInput { rightClick() } else row.performTouchInput { longClick() }
            if (runCatching { waitUntil(timeoutMillis = 2_000) { shows("Move to") } }.isSuccess) return
        }
        see("Move to")
    }

    private fun ComposeUiTest.openNewGroup() {
        until("New") { any(hasContentDescription("New") and hasClickAction()) }
        onAllNodes(hasContentDescription("New") and hasClickAction()).onFirst().performClick()
        press("New group chat")
        see("0 of 10")
    }

    private fun ComposeUiTest.choice(name: String) = onNode(hasText(name) and isToggleable())
    private fun ComposeUiTest.pick(vararg names: String) = names.forEach { choice(it).performScrollTo().performClick() }
    private val nameField = hasSetTextAction() and hasContentDescription("Name")
    private val create = hasText("Create") and hasClickAction()
    private val inPicker = hasAnyAncestor(hasTestTag(COMPOSER_PICKER_TAG))
    private fun ComposeUiTest.box(name: String) = onNode(hasSetTextAction() and hasContentDescription("Message $name"))

    /** The names the `@` list of the open chat offers, of those given. */
    private fun ComposeUiTest.offered(chat: String, names: List<String>): Set<String> {
        box(chat).performTextReplacement("")
        box(chat).performTextInput("@")
        return names.filterTo(LinkedHashSet()) { any(hasText(it) and inPicker) }
    }

    private fun ComposeUiTest.shot(name: String) {
        val folder = System.getenv("NADI2_TEST_SHOTS")?.takeIf { it.isNotBlank() } ?: return
        val image = Image.makeFromBitmap(onAllNodes(isRoot()).onLast().captureToImage().asSkiaBitmap())
        File(folder).mkdirs()
        File(folder, "$name.png").writeBytes(image.encodeToData()!!.bytes)
    }

    private val eleven = (1..11).map { "Bot $it." }

    @Test
    fun aGroupIsMadeOfTwoToTenBots() {
        val aina = person("Aina")
        val ids = aina.bots(*eleven.toTypedArray())
        aina.open {
            openNewGroup()
            pick("Bot 1.")
            see("1 of 10")
            onNode(create).assertIsNotEnabled()
            pick("Bot 2.")
            shot("1-new-group-no-name")
            onNode(create).performClick()
            // Without a name it takes those of its bots.
            see("Message Bot 1., Bot 2.")
            openNewGroup()
            pick(*eleven.take(10).toTypedArray())
            see("10 of 10")
            choice("Bot 11.").performScrollTo().assertIsNotEnabled()
            onAllNodes(nameField).onLast().performScrollTo().performTextInput("All ten")
            onNode(create).performClick()
            see("Message All ten")
            shot("1-group-of-ten")
        }
        aina.load()
        assertEquals(ids.take(2), aina.group("Bot 1., Bot 2.")?.memberIds)
        assertEquals(ids.take(10), aina.group("All ten")?.memberIds)
        // The form does not let these through; the server does not either.
        runBlocking {
            for (bots in listOf(ids.take(1), ids, listOf(ids[0], ids[0]))) assertEquals(400, aina.store.createGroup(aina.home.spaceId, "Wrong", bots).status(), "${bots.size}")
            for (name in listOf(" ", "x".repeat(81))) assertEquals(400, aina.store.createGroup(aina.home.spaceId, name, ids.take(2)).status())
        }
        assertEquals(2, aina.load().home.rows.count { it.kind == ChatRow.Kind.GROUP })
    }

    @Test
    fun aGroupIsRenamedPinnedAndPutInASection() {
        val aina = person("Aina")
        val ids = aina.bots("Writer", "Researcher")
        aina.makeGroup("Penang trip", ids)
        runBlocking { aina.store.createSection(aina.home.spaceId, "Trips").value() }
        val phone = aina.another()
        for (form in Nadi2FormFactor.entries) {
            val before = phone.load().home.rows.single { it.kind == ChatRow.Kind.GROUP }.name
            val after = "Trip on ${form.name.lowercase()}"
            aina.open(form) {
                openChat(before)
                if (form == Nadi2FormFactor.DESKTOP) press("Group settings") else press(before)
                see("Group settings")
                onNode(nameField).performTextReplacement(after)
                press("Save")
                seeGone("Save")
                assertEquals(ids, phone.load().group(after)?.memberIds)
                shot("2-renamed-${form.name.lowercase()}")
            }
            aina.open(form) {
                menuOf(after, form)
                press("Pin")
                soon("the pin") { phone.load().group(after)?.pinned == true }
                menuOf(after, form)
                press("Unpin")
                soon("no pin") { phone.load().group(after)?.pinned == false }
                menuOf(after, form)
                press("Move to")
                press("Trips")
                soon("the section") { phone.load().group(after)?.sectionId == phone.home.sections.single().id }
                see("Trips")
                shot("2-in-section-${form.name.lowercase()}")
                menuOf(after, form)
                press("Move to")
                press("Unassigned")
                soon("no section") { phone.load().group(after)?.sectionId == null }
            }
        }
        assertEquals(ids, phone.home.rows.single { it.kind == ChatRow.Kind.GROUP }.memberIds)
    }

    @Test
    fun theOpenChatsListOfBotsFollowsTheGroup() {
        val names = listOf("Everyone", "Writer", "Researcher", "Coach", "Planner")
        val aina = person("Aina")
        val (writer, researcher, coach, planner) = aina.bots("Writer", "Researcher", "Coach", "Planner")
        aina.makeGroup("Penang trip", listOf(writer, researcher, coach))
        val phone = aina.another()
        aina.open {
            openChat("Penang trip")
            until("the three") { offered("Penang trip", names) == setOf("Everyone", "Writer", "Researcher", "Coach") }
            shot("3-picker-before")
            box("Penang trip").performTextReplacement("")
            press("Group settings")
            press("Add bots")
            choice("Planner").performClick()
            press("Add")
            see("Remove Planner")
            until("the added one") { offered("Penang trip", names) == names.toSet() }
            box("Penang trip").performTextReplacement("")
            press("Remove Researcher")
            seeGone("Remove Researcher")
            until("without the one taken out") { offered("Penang trip", names) == names.toSet() - "Researcher" }
            assertTrue(any(hasText("All 3 bots") and inPicker))
            shot("3-picker-after")
            assertEquals(listOf(writer, coach, planner), phone.load().group("Penang trip")?.memberIds)
            // The same when another device changes them.
            box("Penang trip").performTextReplacement("")
            assertIs<GroupOutcome.Done>(runBlocking { phone.store.setGroupBots(phone.group("Penang trip")!!, listOf(writer, researcher)) })
            until("the change from the other device") { offered("Penang trip", names) == setOf("Everyone", "Writer", "Researcher") }
            box("Penang trip").performTextReplacement("")
            see("A group needs at least 2 bots.")
        }
    }

    /** A second person in the Space of the first. */
    private fun Device.guest(name: String): Device = runBlocking {
        val url = store.spaces.invite(home.spaceId).value().url
        val guest = person(name)
        InviteLinksApi(guest.session.appTransport()).accept(InviteLink.Space(url.substringAfterLast('/'))).value()
        load()
        guest.load()
    }

    @Test
    fun ofTwoChangesAtOnceTheSecondIsToldAndNothingIsLost() {
        val aina = person("Aina")
        val (writer, researcher, coach, planner) = aina.bots("Writer", "Researcher", "Coach", "Planner")
        val made = aina.makeGroup("Penang trip", listOf(writer, researcher, coach))
        val budi = aina.guest("Budi")
        aina.open {
            openChat("Penang trip")
            press("Group settings")
            press("Add bots")
            choice("Planner").performClick()
            see("4 of 10")
            assertIs<GroupOutcome.Done>(runBlocking { budi.store.setGroupBots(budi.group("Penang trip")!!, listOf(writer, researcher)) })
            // Before the news of it is here.
            onAllNodes(hasText("Add") and hasClickAction()).onLast().performClick()
            see("The bots in this group changed. Try again.")
            see("3 of 10")
            shot("4-bots-changed")
            assertEquals(listOf(writer, researcher), budi.load().group("Penang trip")?.memberIds)
            press("Add")
            see("Remove Planner")
        }
        assertEquals(listOf(writer, researcher, planner), budi.load().group("Penang trip")?.memberIds)

        // At the very same time, again and again: one is done, the other is told, and the group is as the one left it.
        val tablet = aina.another()
        repeat(12) { round ->
            runBlocking {
                tablet.store.refresh()
                budi.store.refresh()
                val start = tablet.group("Penang trip")!!.memberIds
                val asked = listOf(tablet to listOf(writer, researcher, coach), budi to listOf(writer, planner)).map { (who, bots) -> who to if (start == bots) bots + (listOf(coach, planner).first { it !in bots }) else bots }
                val outcomes = asked.map { (who, bots) -> async(Dispatchers.IO) { who.store.setGroupBots(who.group("Penang trip")!!, bots) } }.awaitAll()
                assertEquals(1, outcomes.count { it is GroupOutcome.Done }, "round $round: $outcomes")
                assertEquals(1, outcomes.count { it is GroupOutcome.BotsChanged }, "round $round: $outcomes")
                val winner = asked[outcomes.indexOfFirst { it is GroupOutcome.Done }].second
                assertEquals(winner, asked[outcomes.indexOf(GroupOutcome.BotsChanged)].first.group("Penang trip")?.memberIds, "round $round")
                assertEquals(winner, aina.load().group("Penang trip")?.memberIds)
            }
        }
        assertEquals(made.id, aina.group("Penang trip")?.id)
    }

    @Test
    fun aGroupIsDeletedHereAndElsewhere() {
        val aina = person("Aina")
        val ids = aina.bots("Writer", "Researcher")
        val phone = aina.another()
        for (form in Nadi2FormFactor.entries) {
            aina.makeGroup("Penang trip", ids)
            aina.makeGroup("Kedah trip", ids)
            aina.open(form) {
                openChat("Penang trip")
                if (form == Nadi2FormFactor.DESKTOP) press("Group settings") else press("Penang trip")
                press("Delete group")
                see("Delete Penang trip?")
                press("Delete")
                seeGone("Message Penang trip")
                seeGone("Delete Penang trip?")
                assertFalse(shows("This group was deleted."))
                assertEquals(null, phone.load().group("Penang trip"))
            }
            aina.open(form) {
                openChat("Kedah trip")
                runBlocking { phone.store.removeGroup(phone.group("Kedah trip")!!).value() }
                see("This group was deleted.")
                seeGone("Message Kedah trip")
                until("the row is gone") { !any(row("Kedah trip")) }
                shot("5-deleted-elsewhere-${form.name.lowercase()}")
            }
        }
        // A change to one that is gone says so and does not bring it back.
        val gone = aina.makeGroup("Gone", ids)
        runBlocking {
            phone.store.refresh()
            aina.store.removeGroup(gone).value()
            assertEquals(GroupOutcome.Gone, phone.store.renameGroup(gone, "Back"))
            phone.store.removeGroup(gone).value()
        }
        assertEquals(2, phone.load().home.rows.count { it.kind == ChatRow.Kind.BOT })
    }

    @Test
    fun aMemberOfASharedSpaceMayNotDeleteOrClear() {
        val aina = person("Aina")
        val (writer, researcher, coach) = aina.bots("Writer", "Researcher", "Coach")
        val trip = aina.makeGroup("Penang trip", listOf(writer, researcher))
        val said = aina.chat(trip)
        assertTrue(said.send("Three hotels by the ferry"))
        soon("the replies") { said.state.value.messages.count { it.role != MessageRole.USER } >= 2 && !said.state.value.working }
        val budi = aina.guest("Budi")
        val space = aina.home.spaceId
        runBlocking {
            val access = BotAccessApi(aina.session.appTransport { space })
            // A bot on the computer of all bots cannot be restricted.
            for (bot in listOf(writer, coach)) AppApiBotRepository(aina.session.appTransport { space }).setSwitch(bot, SwitchChange(BotSwitch.OWN_COMPUTER, true)).value()
            assertTrue(access.save(coach, BotAccessChange(access.read(coach).value(), selected = true)).value().selected)
            // One in a group cannot be kept to a few.
            assertEquals(409, access.save(writer, BotAccessChange(access.read(writer).value(), selected = true)).status())
            aina.store.refresh()
            budi.store.refresh()
        }
        val seen = budi.group("Penang trip")!!
        assertFalse(seen.canDelete)
        assertTrue(aina.group("Penang trip")!!.canDelete)
        for (form in Nadi2FormFactor.entries) {
            val inSpace = budi.another().also { it.session.actIn(space) }
            inSpace.open(form) {
                until("the Space") { any(hasContentDescription("Personal", substring = true)) || any(hasText("Personal")) }
                if (!any(row("Penang trip"))) onAllNodes((hasText("Personal") or hasContentDescription("Personal", substring = true)) and hasClickAction()).onLast().performClick()
                menuOf("Penang trip", form)
                assertTrue(shows("Pin"))
                assertTrue(shows("Export chat"))
                assertFalse(shows("Clear conversation"))
                assertFalse(shows("Delete"))
                shot("6-menu-of-a-member-${form.name.lowercase()}")
            }
            inSpace.open(form) {
                until("the Space") { any(hasContentDescription("Personal", substring = true)) || any(hasText("Personal")) }
                if (!any(row("Penang trip"))) onAllNodes((hasText("Personal") or hasContentDescription("Personal", substring = true)) and hasClickAction()).onLast().performClick()
                openChat("Penang trip")
                if (form == Nadi2FormFactor.DESKTOP) press("Group settings") else press("Penang trip")
                see("Remove Writer".takeIf { seen.memberIds.size > 2 } ?: "A group needs at least 2 bots.")
                assertFalse(shows("Delete group"))
                shot("6-settings-of-a-member-${form.name.lowercase()}")
            }
        }
        runBlocking {
            assertEquals(403, budi.store.removeGroup(seen).status())
            val cleared = budi.store.clear(seen)
            assertEquals(403, cleared.status(), "$cleared")
            assertTrue(aina.load().group("Penang trip")!!.preview.isNotEmpty())
        }
        aina.open {
            openNewGroup()
            see("Everyone in Personal can see this group, write in it and change it.")
            until("why it cannot be picked") { any(hasText("Coach") and hasText("Restricted access") and isToggleable()) }
            choice("Coach").assertIsNotEnabled()
            shot("6-restricted-bot")
        }
        runBlocking {
            assertEquals(409, aina.store.createGroup(space, "Refused", listOf(writer, coach)).status())
            assertIs<GroupOutcome.Failed>(aina.store.setGroupBots(aina.group("Penang trip")!!, listOf(writer, researcher, coach)))
        }
    }

    /** The bots that answered since the message [since] was sent, by name. */
    private fun ThreadStore.answeredAfter(since: String): List<String> {
        val messages = state.value.messages
        val from = messages.indexOfLast { m -> m.role == MessageRole.USER && since in m.parts.toString() }
        if (from < 0 || state.value.working) return emptyList()
        val names = state.value.members.associate { it.botId to it.name }
        return messages.drop(from + 1).filter { it.role != MessageRole.USER }.mapNotNull { names[it.botId] }.distinct().sorted()
    }

    @Test
    fun aMessageWakesTheBotsItNamesAndTheListFollows() {
        val aina = person("Aina")
        val all = listOf("Coach", "Researcher", "Writer")
        val trip = aina.makeGroup("Penang trip", aina.bots("Writer", "Researcher", "Coach"))
        val phone = aina.another().also { it.store.start() }
        val chat = phone.chat(trip)
        fun working() = phone.group("Penang trip")?.working == true
        fun ComposeUiTest.write(name: String?, pick: String?, text: String) {
            if (name != null) {
                box("Penang trip").performTextInput("@$name")
                until("$pick is offered") { any(hasText(pick!!) and inPicker) }
                box("Penang trip").performKeyInput { pressKey(Key.Enter) }
            }
            box("Penang trip").performTextInput(text)
            box("Penang trip").performKeyInput { pressKey(Key.Enter) }
        }
        aina.open {
            openChat("Penang trip")
            assertFalse(working())
            write("Res", "Researcher", "work for 4 seconds on hotels")
            soon("the other device's list says so") { working() }
            until("this list says so") { any(hasText("Penang trip") and hasText("Working…")) }
            shot("7-one-bot-at-work")
            soon("idle again") { !working() }
            until("this list is idle") { !any(hasText("Penang trip") and hasText("Working…")) }
            soon("one bot answered") { chat.answeredAfter("on hotels") == listOf("Researcher") }

            write("Eve", "Everyone", "work for 4 seconds on ferries")
            soon("all at work") { chat.state.value.runs.size == 3 && working() }
            until("this list says so again") { any(hasText("Penang trip") and hasText("Working…")) }
            shot("7-everyone-at-work")
            soon("idle after all") { !working() }
            soon("all answered") { chat.answeredAfter("on ferries") == all }

            write(null, null, "no names here, just museums")
            soon("all answer what names nobody") { chat.answeredAfter("just museums") == all }
        }
        Locale.setDefault(Locale.forLanguageTag("ms"))
        aina.open {
            until("the row") { any(row("Penang trip")) }
            onAllNodes(row("Penang trip")).onFirst().performClick()
            until("the box") { any(hasSetTextAction() and hasContentDescription("Penang trip", substring = true)) }
            val box = onNode(hasSetTextAction() and hasContentDescription("Penang trip", substring = true))
            box.performTextInput("@Sem")
            until("Semua is offered") { any(hasText("Semua") and inPicker) }
            shot("7-semua")
            box.performKeyInput { pressKey(Key.Enter) }
            box.performTextInput("work for 2 seconds on makanan")
            box.performKeyInput { pressKey(Key.Enter) }
            soon("all answered in Malay") { chat.answeredAfter("on makanan") == all }
            assertTrue(chat.state.value.messages.any { "@everyone work for 2 seconds on makanan" in it.parts.toString() })
        }
    }

    @Test
    fun aSearchFindsTheGroupAndWhatIsInIt() {
        val aina = person("Aina")
        val trip = aina.makeGroup("Penang trip", aina.bots("Writer", "Researcher"))
        val transport = aina.session.appTransport { trip.spaceId }
        val files = ComposerFiles(ChatTarget(groupId = trip.id, spaceId = trip.spaceId), scope, appApiFileUploader(transport))
        val chat = aina.chat(trip, files)
        soon("the chat") { !chat.state.value.loading }
        files.add(listOf(AttachmentFile("itinerary-zebra.txt", "text/plain", BytesUploadBody("Day one: the ferry".encodeToByteArray()))))
        assertTrue(chat.send("The quokka plan is at https://example.test/walrus-map"))
        soon("the replies") { chat.answeredAfter("quokka").size == 2 }
        // The list's own last message is another one, so what is found is from the server.
        assertTrue(chat.send("Thank you"))
        soon("the next replies") { chat.answeredAfter("Thank you").size == 2 }
        for (form in Nadi2FormFactor.entries) for ((words, found) in listOf("penang" to "Penang trip", "quokka" to "The quokka plan", "zebra" to "itinerary-zebra.txt", "walrus" to "walrus-map")) aina.open(form) {
            until("the list") { any(row("Penang trip")) }
            onAllNodes(hasSetTextAction()).onFirst().performTextInput(words)
            seeGone("Searching…")
            seePart(found)
            waitForIdle()
            val hit = hasText(found, substring = true) and hasClickAction() and !hasSetTextAction()
            until("the hit for $words") { any(hit) }
            shot("8-search-$words-${form.name.lowercase()}")
            onAllNodes(hit).onFirst().performClick()
            see("Message Penang trip")
        }
    }

    @Test
    fun aGroupIsReadSnoozedExportedAndCleared() {
        val aina = person("Aina")
        val trip = aina.makeGroup("Penang trip", aina.bots("Writer", "Researcher"))
        val phone = aina.another()
        val chat = phone.chat(trip)
        val folder = File.createTempFile("nadi2-real", "").also { it.delete(); it.mkdirs() }
        for (form in Nadi2FormFactor.entries) {
            val saves = Saves(folder)
            aina.open(form, saves) {
                until("the list") { any(row("Penang trip")) }
                val words = "ferry times ${form.name.lowercase()}"
                assertTrue(chat.send(words))
                soon("the replies") { chat.answeredAfter(words).size == 2 }
                menuOf("Penang trip", form)
                if (!shows("Mark as unread")) {
                    press("Mark as read")
                    soon("read") { phone.load().group("Penang trip")?.unread == false }
                    menuOf("Penang trip", form)
                }
                press("Mark as unread")
                soon("unread") { phone.load().group("Penang trip")?.unread == true }
                menuOf("Penang trip", form)
                press("Mark as read")
                soon("read again") { phone.load().group("Penang trip")?.unread == false }

                menuOf("Penang trip", form)
                press("Export chat")
                until("the file") { saves.saved != null }
                val text = saves.saved!!.readText()
                assertTrue(words in text && "Writer" in text && "Researcher" in text, text)
                assertTrue(saves.saved!!.name.endsWith(".md"), saves.saved!!.name)

                menuOf("Penang trip", form)
                press("Snooze")
                press("1 hour")
                soon("snoozed") { phone.load().group("Penang trip")?.snoozedUntil != null }
                see("Snoozed")
                until("it left the chats") { !any(row("Penang trip")) }
                press("Snoozed")
                shot("9-snoozed-${form.name.lowercase()}")
                menuOf("Penang trip", form)
                press("Unsnooze")
                soon("back") { phone.load().group("Penang trip")?.snoozedUntil == null }

                menuOf("Penang trip", form)
                press("Clear conversation")
                see("Clear the conversation in Penang trip?")
                press("Clear")
                soon("empty") { phone.load().group("Penang trip")?.preview == "" }
                soon("the open chat on the other device is empty") { chat.state.value.messages.isEmpty() }
                assertEquals(2, phone.group("Penang trip")?.memberIds?.size)
            }
        }
        folder.deleteRecursively()
    }

    /** Set NADI2_TEST_OLD_SERVER to a server from before the routes for groups, on the same database. */
    @Test
    fun aServerWithoutTheRoutesShowsAGroupToRead() {
        val old = System.getenv("NADI2_TEST_OLD_SERVER")
        assumeTrue("NADI2_TEST_OLD_SERVER is not set", !old.isNullOrBlank())
        check(URI(old!!).host == "127.0.0.1") { "Only a server on this computer" }
        val aina = person("Aina")
        aina.makeGroup("Penang trip", aina.bots("Writer", "Researcher", "Coach"))
        val there = aina.another(old)
        there.store.start()
        soon("what the server can do") { ServerRoute.EXPORT_CHAT in there.store.routes.value }
        for (route in listOf(ServerRoute.CREATE_GROUP, ServerRoute.CHANGE_GROUP, ServerRoute.REMOVE_GROUP)) assertFalse(route in there.store.routes.value)
        for (form in Nadi2FormFactor.entries) {
            there.open(form) {
                until("the row") { any(row("Penang trip")) }
                // What the server can do is known by the time the menu has this.
                menuOf("Penang trip", form)
                until("the menu") { shows("Export chat") }
                assertTrue(shows("Snooze"))
                assertFalse(shows("Pin"))
                assertFalse(shows("Delete"))
                shot("10-old-server-menu-${form.name.lowercase()}")
            }
            there.open(form) {
                openChat("Penang trip")
                if (form == Nadi2FormFactor.DESKTOP) press("Group settings") else press("Penang trip")
                see("3 of 10")
                see("Researcher")
                onNode(nameField).assertDoesNotExist()
                assertFalse(shows("Add bots"))
                assertFalse(shows("Remove Writer"))
                assertFalse(shows("Delete group"))
                shot("10-old-server-settings-${form.name.lowercase()}")
            }
            there.open(form) {
                until("the row") { any(row("Penang trip")) }
                onAllNodes(hasContentDescription("New") and hasClickAction()).onFirst().performClick()
                see("New bot")
                see("New Space")
                assertFalse(shows("New group chat"))
                shot("10-old-server-new-${form.name.lowercase()}")
            }
        }
    }
}
