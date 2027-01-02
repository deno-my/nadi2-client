@file:OptIn(ExperimentalCoroutinesApi::class)

package com.nadi2.client.data.offline

import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.data.thread.ChatFileCache
import com.nadi2.client.data.thread.ChatTarget
import com.nadi2.client.data.thread.Delivery
import com.nadi2.client.data.thread.MemoryFileCacheDisk
import com.nadi2.client.data.thread.ThreadState
import com.nadi2.client.data.thread.ThreadStore
import com.nadi2.client.core.Nadi2Result
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/** What of the chats, the list and the files can be read again without a connection, and what must not be there. */
class OfflineReadingTest {
    private fun TestScope.settle(millis: Long = 20_000) {
        advanceTimeBy(millis)
        runCurrent()
    }

    /** Opens the chat of [bot] once, so the device keeps it. */
    private fun TestScope.visit(server: KeptServer, app: KeptServer.App, bot: String = "b1") {
        val chat = app.chat(bot)
        chat.start()
        settle()
        chat.stop()
        settle()
    }

    /** Scrolls up to where the chat starts, or to where nothing more comes. */
    private suspend fun readBack(chat: ThreadStore) = repeat(10) { if (chat.state.value.hasOlder && !chat.state.value.olderWaits) chat.loadOlder() }

    @Test
    fun withNoConnectionAtStartTheListAndTheChatsAreThere() = runTest {
        val server = KeptServer(this).apply { talk("b1", 90); talk("b2", 3) }
        val disk = server.disk()
        val first = server.App(disk)
        val list = first.list()
        list.start()
        settle(60_000)
        first.quit()

        server.drop()
        val app = server.App(disk)
        val again = app.list()
        again.start()
        runCurrent()
        assertEquals(setOf("Bot b1", "Bot b2"), again.state.value.list.spaces.single().rows.mapTo(HashSet()) { it.name })

        // Neither chat was ever opened here.
        val chat = app.chat("b1")
        chat.start()
        runCurrent()
        assertEquals((51..90).map { "message $it" }, chat.words)
        assertTrue(chat.state.value.hasOlder)
        settle()
        assertTrue(chat.state.value.offline, "it says that it is offline")
        chat.loadOlder()
        assertEquals((11..90).map { "message $it" }, chat.words)
        chat.loadOlder()
        assertEquals((1..90).map { "message $it" }, chat.words)
        assertFalse(chat.state.value.hasOlder, "that is where the chat starts")
        assertFalse(chat.state.value.olderWaits)
        val other = app.chat("b2")
        other.start()
        runCurrent()
        assertEquals(3, other.words.size)
        app.quit()
    }

    @Test
    fun theKeptChatShowsBeforeTheServerAnswersAndNothingMovesWhenItDoes() = runTest {
        val server = KeptServer(this).apply { talk("b1", 60) }
        val disk = server.disk()
        server.App(disk).also { visit(server, it) }.quit()

        val app = server.App(disk)
        val chat = app.chat("b1")
        val seen = mutableListOf<ThreadState>()
        chat.state.onEach { seen += it }.launchIn(app.life)
        chat.start()
        settle()
        val shown = seen.map { state -> state.messages.map { it.id } }.filter { it.isNotEmpty() }.distinct()
        assertEquals(1, shown.size, "one list of messages from first to last")
        assertTrue(seen.filter { it.messages.isNotEmpty() }.all { it.hasOlder })
        assertTrue(seen.none { it.loading && !it.opening && it.messages.isEmpty() }, "no spinner in between")
        app.quit()
    }

    @Test
    fun lostAndBackItCatchesUp() = runTest {
        val server = KeptServer(this).apply { talk("b1", 10) }
        val disk = server.disk()
        val app = server.App(disk)
        val chat = app.chat("b1")
        chat.start()
        settle()
        server.drop()
        settle(60_000)
        assertTrue(chat.state.value.offline)
        assertEquals(10, chat.words.size)

        chat.send("written offline")
        settle()
        val waiting = chat.state.value.messages.last()
        assertEquals(Delivery.FAILED, waiting.delivery, "never shown as sent")
        assertFalse("written offline" in disk.text(), "nor kept as part of the chat")

        repeat(70) { server.say("b1", "news ${it + 1}") }
        server.up = true
        settle(120_000)
        assertFalse(chat.state.value.offline)
        assertEquals(Delivery.SENT, chat.state.value.messages.last().delivery)
        chat.stop()
        settle()
        app.quit()

        server.drop()
        val later = server.App(disk)
        val again = later.chat("b1")
        again.start()
        runCurrent()
        readBack(again)
        assertEquals((1..10).map { "message $it" } + (1..70).map { "news $it" } + "written offline", again.words, "no gap")
        later.quit()
    }

    @Test
    fun anUnsentMessageStaysUnsentOverTheKeptChat() = runTest {
        val server = KeptServer(this).apply { say("b1", "ok"); say("b1", "sure", role = "bot") }
        val disk = server.disk()
        server.App(disk).also { visit(server, it) }.quit()
        server.up = false
        val app = server.App(disk)
        val chat = app.chat("b1")
        chat.start()
        settle()
        // The same words as an old message.
        chat.send("ok")
        settle()
        assertEquals(listOf(Delivery.SENT, Delivery.SENT, Delivery.FAILED), chat.state.value.messages.map { it.delivery })
        server.up = true
        settle(120_000)
        assertEquals(listOf("ok", "sure", "ok"), server.chats.getValue("b1").map { it.text }, "sent once")
        assertEquals(listOf(Delivery.SENT, Delivery.SENT, Delivery.SENT), chat.state.value.messages.map { it.delivery })
        app.quit()
    }

    @Test
    fun liveMessagesAreKeptAsTheyCome() = runTest {
        val server = KeptServer(this).apply { talk("b1", 2) }
        val disk = server.disk()
        val app = server.App(disk)
        val chat = app.chat("b1")
        chat.start()
        settle()
        server.event("b1", 3, "thread.message.created", """{"messageId":"b1-3","role":"bot","blocks":[{"kind":"text","text":"live"}]}""")
        server.event("b1", 4, "thread.message.updated", """{"messageId":"b1-1","blocks":[{"kind":"text","text":"changed"}]}""")
        server.event("b1", 5, "thread.message.reaction", """{"messageId":"b1-2","removed":true}""")
        settle()
        app.quit()
        server.up = false
        val later = server.App(disk)
        val again = later.chat("b1")
        again.start()
        runCurrent()
        assertEquals(listOf("changed", "live"), again.words)
        later.quit()
    }

    @Test
    fun messagesDeletedOnTheServerGoAtTheNextUpdate() = runTest {
        val server = KeptServer(this).apply { talk("b1", 90) }
        val disk = server.disk()
        server.App(disk).also { visit(server, it) }.quit()
        assertTrue("message 5\"" in disk.text() && "message 80\"" in disk.text())

        server.delete("b1", "b1-5")
        server.delete("b1", "b1-80")
        val app = server.App(disk)
        val chat = app.chat("b1")
        chat.start()
        runCurrent()
        settle()
        assertFalse("message 80" in chat.words)
        assertFalse("message 5\"" in disk.text() || "message 80\"" in disk.text())
        assertTrue("message 6\"" in disk.text())
        readBack(chat)
        settle()
        assertEquals(88, chat.words.size)
        app.quit()
    }

    @Test
    fun olderKeptMessagesOnScreenAreCorrectedToo() = runTest {
        val server = KeptServer(this).apply { talk("b1", 90); say("b1", "x") }
        val disk = server.disk()
        server.App(disk).also { visit(server, it) }.quit()
        server.up = false
        val app = server.App(disk)
        val chat = app.chat("b1")
        chat.start()
        runCurrent()
        readBack(chat)
        assertEquals(91, chat.words.size)
        server.delete("b1", "b1-1")
        server.delete("b1", "b1-7")
        server.chats.getValue("b1")[3].text = "edited"
        repeat(60) { server.say("b1", "news ${it + 1}") }
        server.up = true
        settle(120_000)
        assertEquals(server.chats.getValue("b1").map { it.text }, chat.words)
        assertFalse(chat.state.value.hasOlder)
        app.quit()
    }

    @Test
    fun messagesTheServerLeavesOutMakeNoGap() = runTest {
        val server = KeptServer(this)
        repeat(300) { server.say("b1", "message ${it + 1}.", ago = (300 - it).minutes, hidden = it % 40 < 30 || it in 100..210) }
        val shown = server.chats.getValue("b1").filter { !it.hidden }.map { it.text }
        val disk = server.disk()
        server.App(disk).also { visit(server, it) }.quit()
        server.up = false
        val offline = server.App(disk)
        val chat = offline.chat("b1")
        chat.start()
        runCurrent()
        readBack(chat)
        assertEquals(shown, chat.words)
        assertFalse(chat.state.value.hasOlder)
        server.up = true
        server.say("b1", "news")
        settle(120_000)
        assertEquals(shown + "news", chat.words)
        offline.quit()
    }

    @Test
    fun aClearedChatIsClearedHereWithItsFiles() = runTest {
        val server = KeptServer(this).apply { talk("b1", 60); say("b1", "here", artifact = "art-1") }
        val disk = server.disk()
        val first = server.App(disk)
        visit(server, first)
        first.store.write { keepFile("art-1", byteArrayOf(1, 2, 3)) }
        settle()
        assertTrue(disk.paths.any { it.endsWith("/art-1") })
        first.quit()

        server.clear("b1")
        val app = server.App(disk)
        val chat = app.chat("b1")
        chat.start()
        settle()
        assertEquals(emptyList(), chat.words)
        assertFalse("message" in disk.text().replace("\"messages\"", ""))
        assertFalse(disk.paths.any { it.endsWith("/art-1") })
        app.quit()
    }

    @Test
    fun aChatThatLeftTheListGoes() = runTest {
        val server = KeptServer(this).apply { talk("b1", 3); talk("b2", 3) }
        val disk = server.disk()
        val app = server.App(disk)
        val list = app.list()
        list.start()
        settle(60_000)
        val both = disk.paths.count { it.endsWith("chat.json") }
        server.chats.remove("b2")
        list.refresh()
        settle()
        assertEquals(2 to 1, both to disk.paths.count { it.endsWith("chat.json") })
        app.quit()
    }

    @Test
    fun thirtyDaysAreKept() = runTest {
        val server = KeptServer(this)
        for (day in 40 downTo 0) server.say("b1", "day $day.", ago = day.days)
        val disk = server.disk()
        server.App(disk).also { visit(server, it) }.quit()
        assertFalse("day 31." in disk.text())
        assertTrue("day 29." in disk.text())

        // Ten days on, without the server.
        server.now += 10.days
        server.up = false
        val app = server.App(disk)
        val chat = app.chat("b1")
        chat.start()
        runCurrent()
        assertEquals("day 19.", chat.words.first { it != "day 20." })
        assertTrue(chat.state.value.hasOlder, "the server has more")
        assertFalse("day 25." in disk.text())
        app.quit()
    }

    @Test
    fun whenFullTheOldestGoFirstWhateverChatOrFile() = runTest {
        val server = KeptServer(this)
        for (day in 9 downTo 0) for (bot in listOf("b1", "b2")) server.say(bot, "day $day. " + "x".repeat(2_000), ago = day.days)
        val disk = server.disk()
        val app = server.App(disk, maxBytes = 30_000)
        server.now -= 8.days
        app.store.write { keepFile("old", ByteArray(3_000)) }
        settle()
        server.now += 8.days
        app.store.write { keepFile("new", ByteArray(3_000)) }
        visit(server, app, "b1")
        visit(server, app, "b2")
        assertTrue(disk.size <= 30_000, "${disk.size}")
        assertFalse(disk.paths.any { it.endsWith("/old") })
        assertTrue(disk.paths.any { it.endsWith("/new") })
        assertFalse("day 9." in disk.text())
        app.quit()

        server.up = false
        val later = server.App(disk)
        for (bot in listOf("b1", "b2")) {
            val chat = later.chat(bot)
            chat.start()
            runCurrent()
            assertTrue(chat.words.last().startsWith("day 0."), bot)
            assertEquals(chat.words.size, chat.words.map { it.substringBefore('.') }.distinct().size)
            assertTrue(chat.words.size in 2..8, "${chat.words.size}")
        }
        later.quit()
    }

    @Test
    fun aFullDiskChangesNothingForTheChat() = runTest {
        val server = KeptServer(this).apply { talk("b1", 20, last = 1.days) }
        val disk = server.disk()
        val app = server.App(disk)
        visit(server, app)
        disk.capacity = disk.size
        repeat(30) { server.say("b1", "news ${it + 1}") }
        val chat = app.chat("b1")
        chat.start()
        settle()
        assertEquals("news 30", chat.words.last())
        server.event("b1", 51, "thread.message.created", """{"messageId":"b1-51","role":"bot","blocks":[{"kind":"text","text":"live"}]}""")
        settle()
        assertEquals("live", chat.words.last())
        app.quit()

        // What was kept is whole as far as it goes.
        server.up = false
        val later = server.App(disk)
        val again = later.chat("b1")
        again.start()
        runCurrent()
        assertEquals((1..20).map { "message $it" }, again.words)
        later.quit()
    }

    @Test
    fun aFullDiskFromTheStart() = runTest {
        val server = KeptServer(this).apply { talk("b1", 3) }
        val disk = server.disk().apply { capacity = 0 }
        val app = server.App(disk)
        val list = app.list()
        list.start()
        val chat = app.chat("b1")
        chat.start()
        settle()
        assertEquals(3, chat.words.size)
        assertEquals(1, list.state.value.list.spaces.single().rows.size)
        assertEquals(emptyList(), disk.paths)
        app.quit()
    }

    @Test
    fun aDamagedStoreOpensAndIsMadeAgain() = runTest {
        val garbage = listOf(ByteArray(0), byteArrayOf(0, -1, 7), "{".encodeToByteArray(), "[]".encodeToByteArray(), """{"messages":[1]}""".encodeToByteArray(), """{"messages":[{"seq":1,"createdAt":"2026-12-20T11:00:00Z"}]}""".encodeToByteArray())
        val server = KeptServer(this).apply { talk("b1", 50); talk("b2", 2, last = 2.days) }
        val whole = server.disk()
        val first = server.App(whole)
        first.list().start()
        settle(60_000)
        first.quit()
        for (path in whole.paths) for (bytes in garbage) {
            val disk = server.disk()
            for (each in whole.paths) disk.write(each, whole.read(each)!!)
            disk.write(path, bytes)
            server.up = false
            val offline = server.App(disk)
            val list = offline.list()
            list.start()
            val chat = offline.chat("b1")
            chat.start()
            settle(5_000)
            assertFalse(chat.state.value.opening || list.state.value.opening, "$path stuck")
            offline.quit()
            server.up = true
            val app = server.App(disk)
            app.list().start()
            val back = app.chat("b1")
            back.start()
            settle(60_000)
            assertEquals(40, back.words.size, path)
            back.stop()
            settle(5_000)
            app.quit()
            server.up = false
            val later = server.App(disk)
            val again = later.chat("b1")
            again.start()
            runCurrent()
            assertEquals("message 50", again.words.last(), "made again: $path")
            later.quit()
        }
    }

    @Test
    fun aDamagedDayLeavesNoGap() = runTest {
        val server = KeptServer(this)
        for (day in 4 downTo 0) server.say("b1", "day $day.", ago = day.days)
        val disk = server.disk()
        server.App(disk).also { visit(server, it) }.quit()
        disk.write(disk.paths.single { it.endsWith("2026-12-18.json") }, "x".encodeToByteArray())
        server.up = false
        val app = server.App(disk)
        val chat = app.chat("b1")
        chat.start()
        runCurrent()
        assertEquals(listOf("day 1.", "day 0."), chat.words)
        app.quit()
    }

    @Test
    fun aStoreOfAnOlderAppIsStartedAgain() = runTest {
        val server = KeptServer(this).apply { talk("b1", 5) }
        for (stamp in listOf(null, """{"v":0}""", """{"v":99}""")) {
            val disk = server.disk()
            server.up = true
            server.App(disk).also { visit(server, it) }.quit()
            if (stamp == null) disk.delete("store.json") else disk.write("store.json", stamp.encodeToByteArray())
            disk.write("something/of/old.json", "secret".encodeToByteArray())
            val app = server.App(disk)
            val chat = app.chat("b1")
            chat.start()
            settle()
            assertEquals(5, chat.words.size)
            assertFalse(disk.paths.any { "old" in it }, "$stamp")
            chat.stop()
            settle()
            app.quit()
            server.up = false
            val later = server.App(disk)
            assertNotNull(later.store.chat("bot:b1").open(), "$stamp")
            later.quit()
        }
    }

    @Test
    fun aLockedPhoneLosesNothing() = runTest {
        val server = KeptServer(this).apply { talk("b1", 5) }
        val disk = server.disk()
        server.App(disk).also { visit(server, it) }.quit()
        val before = disk.paths
        disk.locked = true
        val app = server.App(disk)
        val chat = app.chat("b1")
        chat.start()
        settle()
        assertEquals(5, chat.words.size)
        assertEquals(before, disk.paths)
        disk.locked = false
        chat.stop()
        // It finds its folder once the phone is unlocked.
        settle(120_000)
        assertEquals(5, app.store.chat("bot:b1").open()?.messages?.size)
        app.quit()
    }

    @Test
    fun signingOutDeletesTheAccountAndWhatIsStillOnItsWay() = runTest {
        val server = KeptServer(this).apply { talk("b1", 5) }
        val disk = server.disk()
        val app = server.App(disk)
        visit(server, app)
        app.store.write { keepFile("art-1", byteArrayOf(1)) }
        app.store.forget()
        app.store.keep("late", kotlinx.serialization.json.JsonPrimitive("late"))
        settle()
        assertEquals(listOf("store.json"), disk.paths)
        assertNull(app.store.chat("bot:b1").open())
        app.quit()
    }

    @Test
    fun oneAccountNeverReadsAnothers() = runTest {
        val server = KeptServer(this).apply { say("b1", "aina only") }
        val disk = server.disk()
        server.App(disk).also { visit(server, it) }.quit()

        // Ben signs in, without the sign-out of Aina having reached the device.
        server.user = "ben"
        server.up = false
        val ben = server.App(disk)
        val chat = ben.chat("b1")
        chat.start()
        settle()
        assertEquals(emptyList(), chat.words)
        assertNull(ben.store.value("list:"))
        server.up = true
        server.chats["b1"]!!.clear()
        server.say("b1", "ben only")
        settle(120_000)
        assertEquals(listOf("ben only"), chat.words)
        assertFalse("aina only" in disk.text(), "what was left of her goes once the server says who it is")
        ben.quit()
    }

    @Test
    fun aNewTokenOfTheSamePersonFindsTheirChats() = runTest {
        val server = KeptServer(this).apply { talk("b1", 5) }
        val disk = server.disk()
        server.App(disk, token = "one").also { visit(server, it) }.quit()
        val app = server.App(disk, token = "two")
        settle()
        assertEquals(5, app.store.chat("bot:b1").open()?.messages?.size)
        app.quit()
        server.up = false
        val later = server.App(disk, token = "two")
        assertNotNull(later.store.chat("bot:b1").open())
        later.quit()
        assertNull(server.App(disk, token = "one").store.chat("bot:b1").open(), "the old one opens nothing")
    }

    @Test
    fun twoServersAreApartAndSigningOutOfOneLeavesTheOther() = runTest {
        val server = KeptServer(this).apply { say("b1", "from the first") }
        val disk = server.disk()
        // The same account and even the same token on both.
        val first = server.App(disk, token = "same")
        visit(server, first)
        first.quit()
        server.chats["b1"]!!.clear()
        server.say("b1", "from the second")
        val second = server.App(disk, token = "same", server = "http://127.0.0.1:3199")
        assertNull(second.store.chat("bot:b1").open())
        visit(server, second)
        assertEquals(listOf("from the second"), second.store.chat("bot:b1").open()!!.messages.map { it.plainText })
        second.store.forget()
        second.quit()
        assertFalse("from the second" in disk.text())
        val again = server.App(disk, token = "same")
        assertEquals(listOf("from the first"), again.store.chat("bot:b1").open()!!.messages.map { it.plainText })
        again.quit()
    }

    @Test
    fun switchedOffNothingIsKeptAndWhatWasKeptIsGone() = runTest {
        val server = KeptServer(this).apply { talk("b1", 5) }
        val disk = server.disk()
        val preferences = InMemoryLocalPreferences()
        val app = server.App(disk, preferences = preferences)
        assertTrue(app.store.on.value, "on from the start")
        val chat = app.chat("b1")
        chat.start()
        settle()
        app.store.setOn(false)
        server.event("b1", 6, "thread.message.created", """{"messageId":"b1-6","role":"bot","blocks":[{"kind":"text","text":"live"}]}""")
        settle()
        assertEquals("live", chat.words.last())
        assertEquals(emptyList(), disk.paths)
        app.quit()

        val still = server.App(disk, preferences = preferences)
        assertFalse(still.store.on.value)
        visit(server, still)
        assertEquals(emptyList(), disk.paths)
        still.store.setOn(true)
        settle()
        visit(server, still)
        assertNotNull(still.store.chat("bot:b1").open())
        still.quit()
    }

    @Test
    fun clearEmptiesItAndOnlyNewsIsReadInAgain() = runTest {
        val server = KeptServer(this).apply { talk("b1", 5, last = 1.hours); talk("b2", 5, last = 1.hours) }
        val disk = server.disk()
        val app = server.App(disk)
        val list = app.list()
        list.start()
        settle(60_000)
        app.store.measure()
        settle()
        assertTrue(app.store.used.value!! > 0)
        app.store.clear()
        settle()
        assertFalse("message 1" in disk.text())
        assertTrue(app.store.used.value!! < 500, "${app.store.used.value}")
        server.now += 1.minutes
        server.say("b2", "news")
        list.refresh()
        settle(60_000)
        assertNull(app.store.chat("bot:b1").open())
        assertNotNull(app.store.chat("bot:b2").open())
        app.quit()
    }

    @Test
    fun secretsAreNeverWrittenAndComeBackWithTheServer() = runTest {
        val server = KeptServer(this).apply {
            say("b1", "what is your password?", role = "bot")
            say("b1", "tr1cky-One")
            say("b1", "API key: zxy987wvu654")
            say("b2", "the PIN is 4821")
        }
        val disk = server.disk()
        val first = server.App(disk)
        first.list().start()
        settle(60_000)
        first.quit()
        for (secret in listOf("tr1cky-One", "zxy987wvu654", "4821")) assertFalse(secret in disk.text(), secret)

        val app = server.App(disk)
        val chat = app.chat("b1")
        val seen = mutableListOf<String>()
        chat.state.onEach { state -> state.messages.lastOrNull()?.let { seen += it.plainText } }.launchIn(app.life)
        chat.start()
        settle()
        server.event("b1", 9, "thread.message.created", """{"messageId":"b1-9","role":"user","blocks":[{"kind":"text","text":"password: n3wOne99"}]}""")
        settle()
        assertEquals("API key: ••••••••", seen.first())
        assertTrue("API key: zxy987wvu654" in chat.words, "the server's copy takes its place")
        assertFalse("n3wOne99" in disk.text())
        app.quit()
    }

    @Test
    fun aPasswordAnsweredInOneWordIsNotKeptInTheListEither() = runTest {
        val server = KeptServer(this).apply {
            say("b1", "what is your password?", role = "bot")
            say("b1", "tr1cky-One")
            say("b2", "Tuesday then")
            say("b3", "Okay")
        }
        val disk = server.disk()
        server.App(disk).also {
            it.list().start()
            settle(60_000)
        }.quit()
        assertFalse("tr1cky-One" in disk.text())
        server.up = false
        val app = server.App(disk)
        val list = app.list()
        list.start()
        settle()
        assertEquals(mapOf("b1" to "", "b2" to "Tuesday then", "b3" to "Okay"), list.state.value.list.spaces.flatMap { it.rows }.associate { it.id to it.preview })
        app.quit()
    }

    @Test
    fun openedFilesAreThereWithoutTheServerButNotThoseWithSecrets() = runTest {
        val server = KeptServer(this)
        val disk = server.disk()
        val files = mapOf(
            "picture" to byteArrayOf(0x89.toByte(), 0x50, 0, 0, 1, 2, 3),
            "notes" to "Milk and eggs".encodeToByteArray(),
            "env" to "DB_PASSWORD=hunter2x".encodeToByteArray(),
            "pem" to "-----BEGIN PRIVATE KEY-----\nabc\n-----END PRIVATE KEY-----".encodeToByteArray(),
            "kdbx" to byteArrayOf(0x03, 0xD9.toByte(), 0xA2.toByte(), 0x9A.toByte(), 0, 0, 0, 1),
            "long" to ByteArray(2_000_000) { 'a'.code.toByte() },
        )
        fun cache(app: KeptServer.App): ChatFileCache {
            val session = MemoryFileCacheDisk()
            disk.outside = { path -> session.read(path) }
            return ChatFileCache(KeptFiles(session, app.store), { id, _, onChunk ->
                if (!server.up) Nadi2Result.Failure(com.nadi2.client.core.Nadi2Error.Network("offline")) else files.getValue(id).let { onChunk(it, it.size); Nadi2Result.Success(null) }
            })
        }
        val app = server.App(disk)
        settle()
        val open = cache(app)
        val from = ChatTarget(botId = "b1")
        for (id in files.keys) assertIs<Nadi2Result.Success<String>>(open.file(id, from))
        open.store("export-chat", "a whole chat".encodeToByteArray())
        settle()
        app.quit()

        server.up = false
        val later = server.App(disk)
        settle()
        val again = cache(later)
        for (id in listOf("picture", "notes")) {
            val path = assertIs<Nadi2Result.Success<String>>(again.file(id, from), id).value
            assertContentEquals(files.getValue(id), again.read(path))
            assertEquals(3, again.read(path, 3)!!.size)
        }
        for (id in listOf("env", "pem", "kdbx", "long")) assertIs<Nadi2Result.Failure>(again.file(id, from), id)
        assertFalse("a whole chat" in disk.text())
        assertNull(again.read("offline:store.json"), "only opened files")
        later.quit()
    }

    @Test
    fun whatWasKeptOfTheFormerAddressGoes() = runTest {
        val server = KeptServer(this).apply { talk("b1", 3) }
        val disk = server.disk()
        fun foldersOf(address: String) = disk.paths.filter { it.startsWith(OfflineStore.folderName(address)) }
        for (address in listOf("https://nadi2.com", "https://www.nadi2.com", "https://other.example")) disk.write("${OfflineStore.folderName(address)}/u/account.json", "{}".encodeToByteArray())
        disk.write(OfflineStore.STAMP, """{"v":${OfflineStore.VERSION}}""".encodeToByteArray())
        server.App(disk, server = "https://nadi.bot")
        runCurrent()
        assertEquals(emptyList(), foldersOf("https://nadi2.com") + foldersOf("https://www.nadi2.com"))
        assertEquals(1, foldersOf("https://other.example").size)
    }
}
