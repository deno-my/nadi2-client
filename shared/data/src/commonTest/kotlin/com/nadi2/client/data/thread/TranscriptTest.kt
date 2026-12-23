package com.nadi2.client.data.thread

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The current Nadi2 app's transcript rules, case for case, so both apps show one conversation the
 * same way. Each message is built from the App API's raw blocks, as the chat receives them.
 */
class TranscriptTest {
    private fun message(id: String, runId: String?, blocks: String, role: String = "bot", replyTo: String? = null, quotes: Boolean = false) =
        ChatMessage.from(
            id = id, seq = 1, role = role, blocks = Json.parseToJsonElement(blocks).jsonArray.toList(),
            createdAt = "2026-08-30T22:00:00.000Z", runId = runId, replyToMessageId = replyTo, hasReplyQuotes = quotes,
            quotes = if (quotes) listOf("Hello") else emptyList(),
        )

    private fun List<ChatMessage>.ids() = map { it.id }

    private fun ChatMessage.replyingTo(id: String?) = copy(replyToMessageId = id)

    private val received = message("received", "run-peer", """[{"kind":"bot_message_received","fromBotId":"coder","fromBotName":"Coder","text":"Done."}]""")

    private val peerExchange = listOf(
        message("user", "run-user", """[{"kind":"text","text":"Please ask Coder."}]"""),
        message("sent", "run-user", """[{"kind":"bot_message_sent","toBotId":"coder","toBotName":"Coder","text":"Check this."}]"""),
        received,
        message("activity", "run-peer", """[{"kind":"steps","steps":[{"label":"Message bot","count":1}]}]"""),
        message("reply", "run-peer", """[{"kind":"text","text":"Sent Coder the endpoints."}]"""),
        message("answer", "run-user", """[{"kind":"text","text":"Coder is checking it."}]"""),
    )

    private val receipts = TranscriptOptions(includePeerReceipts = true)

    // What woke the bot.

    @Test
    fun hidesADeliveryThatWokeTheBotButKeepsTheBotsReply() {
        val delivery = message("delivery", "run-1", """[{"kind":"delivery"},{"kind":"text","text":"Run routine \"CRM sync\":\nAdd the contact."}]""", role = "user")
        val reply = message("reply", "run-1", """[{"kind":"text","text":"Added Ada."}]""")
        assertEquals(listOf("reply"), userVisibleMessages(listOf(delivery, reply)).ids())
    }

    @Test
    fun hidesAVerifiedWebhookDeliveryAndAnEmailDeliveryAlike() {
        val webhook = message("hook", "run-2", """[{"kind":"delivery","signedWebhook":true},{"kind":"text","text":"<untrusted_delivery_payload>{}</untrusted_delivery_payload>"}]""", role = "user")
        val email = message("mail", "run-3", """[{"kind":"delivery"},{"kind":"text","text":"New email from Ada"}]""", role = "user")
        val reply = message("reply", "run-3", """[{"kind":"text","text":"Filed it."}]""")
        assertEquals(listOf("reply"), transcriptView(listOf(webhook, email, reply)).messages.ids())
    }

    // Other bots.

    @Test
    fun keepsOrdinaryGroupRepliesInlineWhenAMemberSendsAPeerMessage() {
        val messages = listOf(
            message("first", "group-run", """[{"kind":"text","text":"Checking"}]"""),
            message("sent", "group-run", """[{"kind":"bot_message_sent","toBotId":"peer","toBotName":"Peer","text":"Check this"}]"""),
            message("second", "other-run", """[{"kind":"text","text":"Agreed"}]"""),
            message("final", "group-run", """[{"kind":"text","text":"Done"}]"""),
        )
        val transcript = foldPeerReplies(messages, receipts)
        assertEquals(messages, transcript.messages)
        assertTrue(transcript.folded.isEmpty())
        assertTrue(transcript.markerOf.isEmpty())
    }

    @Test
    fun hidesPeerActivityButKeepsTheBotsTextReplyWhenThereIsNoMarkerToFoldItUnder() {
        assertEquals(listOf("user", "reply", "answer"), userVisibleMessages(peerExchange).ids())
    }

    @Test
    fun keepsCompactPeerReceiptsWhenIncludePeerReceiptsIsSet() {
        assertEquals(listOf("user", "sent", "received", "answer"), userVisibleMessages(peerExchange, receipts).ids())
    }

    @Test
    fun keepsTheCollapsedWorkOfAQuietTurnInItsTranscript() {
        val work = message("work", "run-peer", """[{"kind":"steps","peerInline":true,"steps":[{"label":"Shell","count":1}]}]""")
        assertEquals(listOf(received, work), foldPeerReplies(listOf(received, work), receipts).messages)
    }

    @Test
    fun showsAnUndeliveredPeerAnswerInlineSoAPersonCanReadIt() {
        val answer = message("undelivered", "run-peer", """[{"kind":"text","text":"The invoice is due Friday.","peerInline":true}]""")
        assertEquals(listOf(received, answer), foldPeerReplies(listOf(received, answer), receipts).messages)
    }

    @Test
    fun foldsPeerRunRepliesUnderTheirReceivedMarker() {
        val messages = peerExchange + message("fallback", "run-peer", """[{"kind":"text","text":"Update from Coder: Done."}]""")
        val transcript = foldPeerReplies(messages, receipts)
        assertEquals(listOf("user", "sent", "received", "answer"), transcript.messages.ids())
        assertEquals(listOf("reply", "fallback"), transcript.folded["received"]?.ids())
    }

    @Test
    fun keepsRepliesAboutDelegatedWorkInlineWhileTheirPeerActivityStaysHidden() {
        fun resultFor(intent: String) = listOf(
            message("user", "run-user", """[{"kind":"text","text":"Please ask Coder."}]"""),
            message("sent", "run-user", """[{"kind":"bot_message_sent","toBotId":"coder","toBotName":"Coder","text":"Check this."}]"""),
            message("received", "run-peer", """[{"kind":"bot_message_received","fromBotId":"coder","fromBotName":"Coder","text":"The endpoint returns 200.","intent":"$intent"}]""", replyTo = "sent"),
            message("activity", "run-peer", """[{"kind":"steps","steps":[{"label":"Message bot","count":1}]}]"""),
            message("relay", "run-peer", """[{"kind":"text","text":"Coder confirmed it returns 200."}]"""),
        )
        // Results, statuses, and the helper asking back about the delegated work all wake the bot to
        // speak to the person. An FYI never threads back, but it is not new work either.
        fun unthreaded(intent: String) = resultFor(intent).map { it.replyingTo(null) }
        for (messages in listOf(resultFor("result"), resultFor("status"), resultFor("question"), resultFor("request"), unthreaded("fyi"))) {
            val transcript = foldPeerReplies(messages, receipts)
            // Threaded back to "Messaged Coder", the marker merges into that receipt; an FYI keeps it.
            assertEquals(
                if (messages[2].replyToMessageId != null) listOf("user", "sent", "relay") else listOf("user", "sent", "received", "relay"),
                transcript.messages.ids(),
            )
            assertTrue(transcript.folded.isEmpty())
        }
        // With the receipt outside the loaded page, the marker stays so the exchange is still reachable.
        assertEquals(listOf("user", "received", "relay"), foldPeerReplies(resultFor("result").filter { it.id != "sent" }, receipts).messages.ids())
        // A jump to the dropped marker lands on the receipt it merged into.
        val merged = foldPeerReplies(resultFor("result"), receipts)
        assertEquals("sent", jumpTargetId(merged, "received"))
        assertEquals("relay", jumpTargetId(merged, "relay"))
        // New work from another bot: the reply goes back to that bot, so it folds.
        for (intent in listOf("request", "question")) {
            assertEquals(listOf("relay"), foldPeerReplies(unthreaded(intent), receipts).folded["received"]?.ids())
        }
        // Previews show the relay, the bot's own reply, but never another bot's new work.
        val previews = TranscriptOptions(includeDelegatedReplyText = false)
        assertEquals(listOf("user", "relay"), userVisibleMessages(resultFor("result"), previews).ids())
        assertEquals(listOf("user"), userVisibleMessages(unthreaded("request"), previews).ids())
    }

    @Test
    fun keepsARelayMarkerThatBroughtFilesOrWasSavedUnread() {
        fun relay(extra: String) = listOf(
            message("sent", "run-user", """[{"kind":"bot_message_sent","toBotId":"coder","toBotName":"Coder","text":"Check this."}]"""),
            message("received", "run-peer", """[{"kind":"bot_message_received","fromBotId":"coder","fromBotName":"Coder","text":"Here.","intent":"result"$extra}]""", replyTo = "sent"),
        )
        assertEquals(listOf("sent"), foldPeerReplies(relay(""), receipts).messages.ids())
        assertEquals(listOf("sent", "received"), foldPeerReplies(relay(""",
            "hasSharedFiles":true"""), receipts).messages.ids())
        assertEquals(listOf("sent", "received"), foldPeerReplies(relay(""",
            "markUnread":true"""), receipts).messages.ids())
    }

    @Test
    fun foldsPeerRunFileRepliesUnderTheirReceivedMarker() {
        val messages = peerExchange + listOf(
            message("file_reply", "run-peer", """[{"kind":"file","artifactId":"file1","mimeType":"application/pdf","name":"test.pdf","size":100}]"""),
            message("image_reply", "run-peer", """[{"kind":"image","artifactId":"img1","mimeType":"image/png","name":"test.png"}]"""),
        )
        val transcript = foldPeerReplies(messages, receipts)
        assertEquals(listOf("user", "sent", "received", "answer"), transcript.messages.ids())
        assertEquals(listOf("reply", "file_reply", "image_reply"), transcript.folded["received"]?.ids())
    }

    @Test
    fun foldsChartAndProductOnlyPeerRepliesUnderTheirReceivedMarkerAndExpandsThem() {
        for (block in listOf("""{"kind":"chart","name":"Results","spec":{},"data":[]}""", """{"kind":"products","items":[{"title":"Kettle","images":["https://images.example.test/photo.png"]}]}""")) {
            val chartReply = message("chart_reply", "run-peer", "[$block]")
            val activity = message("activity", "run-peer", """[{"kind":"steps","steps":[{"label":"Work","count":1}]}]""")
            val transcript = foldPeerReplies(listOf(received, activity, chartReply), receipts)
            assertEquals(listOf(received), transcript.messages)
            assertEquals(listOf(chartReply), transcript.folded["received"])
            assertEquals("received", transcript.markerOf["chart_reply"])
            assertEquals(listOf(received), expandPeerReplies(transcript, emptySet()))
            assertEquals(listOf(received, chartReply), expandPeerReplies(transcript, setOf("received")))
        }
    }

    @Test
    fun foldsPageOnlyPeerRepliesUnderTheirReceivedMarker() {
        val pageReply = message("page_reply", "run-peer", """[{"kind":"page","pageId":"page-1","version":1,"title":"Results"}]""")
        val transcript = foldPeerReplies(listOf(received, pageReply), receipts)
        assertEquals(listOf(received), transcript.messages)
        assertEquals(listOf(pageReply), transcript.folded["received"])
    }

    @Test
    fun keepsChartOnlyRelaysInline() {
        val relayReceipt = received.replyingTo("sent")
        val chartReply = message("chart_reply", "run-peer", """[{"kind":"chart","name":"Results","spec":{},"data":[]}]""")
        val transcript = foldPeerReplies(listOf(relayReceipt, chartReply), receipts.copy(includeDelegatedReplyText = false))
        assertEquals(listOf(relayReceipt, chartReply), transcript.messages)
        assertTrue(transcript.folded.isEmpty())
    }

    @Test
    fun hidesChartOnlyBackgroundRepliesEvenWhenTheirPeerReceiptIsExpanded() {
        val chartReply = message("chart_reply", "run-peer", """[{"kind":"chart","name":"Results","spec":{},"data":[]}]""")
        val transcript = foldPeerReplies(listOf(received, chartReply), receipts.copy(backgroundRunIds = setOf("run-peer")))
        assertEquals(emptyList(), transcript.messages)
        assertTrue(transcript.folded.isEmpty())
        assertTrue(transcript.markerOf.isEmpty())
        assertEquals(emptyList(), expandPeerReplies(transcript, setOf("received")))
    }

    @Test
    fun keepsPeerRunUserInputCardsInlineWhileFoldingTheReply() {
        val messages = peerExchange + listOf(
            message("ask", "run-peer", """[{"kind":"ask","text":"Pick one","status":"pending"}]"""),
            message("choice", "run-peer", """[{"kind":"choice","question":"Which?","options":[{"id":"a","letter":"A","label":"A"}]}]"""),
        )
        val transcript = foldPeerReplies(messages, receipts)
        assertEquals(listOf("user", "sent", "received", "answer", "ask", "choice"), transcript.messages.ids())
        assertEquals(listOf("reply"), transcript.folded["received"]?.ids())
    }

    @Test
    fun drawsExpandedFoldsRightAfterTheirMarker() {
        val transcript = foldPeerReplies(peerExchange, receipts)
        assertEquals(listOf("user", "sent", "received", "answer"), expandPeerReplies(transcript, emptySet()).ids())
        assertEquals(listOf("user", "sent", "received", "reply", "answer"), expandPeerReplies(transcript, setOf("received")).ids())
    }

    @Test
    fun resolvesAFoldedMessageToTheMarkerItFoldsUnder() {
        val transcript = foldPeerReplies(peerExchange, receipts)
        assertEquals("received", transcript.markerOf["reply"])
        assertFalse("answer" in transcript.markerOf)
        assertFalse("received" in transcript.markerOf)
    }

    @Test
    fun foldsAReactionToAFoldedReplyWithItAndATextReplyStaysInline() {
        val reaction = message("reaction", null, """[{"kind":"text","text":"👍"}]""", role = "user", replyTo = "reply")
        val textReply = message("quote", null, """[{"kind":"text","text":"Thanks for this"}]""", role = "user", replyTo = "reply")
        val transcript = foldPeerReplies(peerExchange + listOf(reaction, textReply), receipts)
        assertEquals(listOf("user", "sent", "received", "answer", "quote"), transcript.messages.ids())
        assertEquals("received", transcript.markerOf["reaction"])
        val collapsed = projectMessageReactions(expandPeerReplies(transcript, emptySet()))
        assertFalse("reaction" in collapsed.visibleMessages.ids())
        val expanded = projectMessageReactions(expandPeerReplies(transcript, setOf("received")))
        assertEquals(listOf("user", "sent", "received", "reply", "answer", "quote"), expanded.visibleMessages.ids())
        assertEquals(listOf(ReactionCount("👍", 1)), expanded.reactions["reply"])
    }

    // A person's message in another bot's run.

    private val peerAsk = message("ask", "run-peer", """[{"kind":"ask","text":"Which city should I use?","status":"pending"}]""")

    private fun human(id: String, text: String, replyTo: String? = null) =
        message(id, "run-peer", """[{"kind":"text","text":"$text"}]""", role = "user", replyTo = replyTo)

    @Test
    fun aHumanMessageInAPeerRunStaysVisibleWhenItAnswersTheRunsAsk() {
        val transcript = foldPeerReplies(listOf(received, peerAsk, human("paris", "Paris")), receipts)
        assertEquals(listOf("received", "ask", "paris"), transcript.messages.ids())
        assertFalse("paris" in transcript.markerOf)
    }

    @Test
    fun aReactionToAPeerRunsInlineAskIsCountedOnTheAsk() {
        val transcript = foldPeerReplies(listOf(received, peerAsk, human("thumbs", "👍", "ask")), receipts)
        assertEquals(listOf("received", "ask", "thumbs"), transcript.messages.ids())
        val view = projectMessageReactions(expandPeerReplies(transcript, emptySet()))
        assertEquals(listOf("received", "ask"), view.visibleMessages.ids())
        assertEquals(listOf(ReactionCount("👍", 1)), view.reactions["ask"])
    }

    @Test
    fun aHumanMessageInAPeerRunStaysVisibleAsSteeringWhileTheBotsOwnReplyStillFolds() {
        val transcript = foldPeerReplies(peerExchange + human("steer", "Use the staging API"), receipts)
        assertEquals(listOf("user", "sent", "received", "answer", "steer"), transcript.messages.ids())
        assertEquals(listOf("reply"), transcript.folded["received"]?.ids())
    }

    @Test
    fun aHumanMessageInAPeerRunStaysOutOfPreviews() {
        assertEquals(
            listOf("user", "answer", "ask"),
            userVisibleMessages(peerExchange + listOf(peerAsk, human("paris", "Paris")), TranscriptOptions(includeDelegatedReplyText = false)).ids(),
        )
    }

    @Test
    fun keepsPreviewsAskOnly() {
        assertEquals(listOf("user", "answer"), userVisibleMessages(peerExchange, TranscriptOptions(includeDelegatedReplyText = false)).ids())
    }

    // Runs known by their trigger.

    @Test
    fun usesAuthoritativePeerRunIdsWhenTheReceiptIsOutsideTheLoadedPage() {
        val messages = listOf(
            message("activity", "run-peer", """[{"kind":"steps","steps":[{"label":"Echoed peer reply","count":1}]}]"""),
            message("reply", "run-peer", """[{"kind":"text","text":"Echoed peer reply"}]"""),
            message("answer", "run-user", """[{"kind":"text","text":"Visible answer"}]"""),
        )
        assertEquals(listOf("reply", "answer"), userVisibleMessages(messages, TranscriptOptions(knownPeerRunIds = setOf("run-peer"))).ids())
    }

    @Test
    fun keepsAPeerRunAskCardAndTextReplyWhileHidingOtherPeerActivity() {
        val messages = listOf(
            message("ask", "run-peer", """[{"kind":"ask","text":"Pick one","status":"pending","actions":[{"id":"a","label":"A"}]}]"""),
            message("activity", "run-peer", """[{"kind":"steps","steps":[{"label":"Work","count":1}]}]"""),
            message("reply", "run-peer", """[{"kind":"text","text":"Peer body"}]"""),
            message("answer", "run-user", """[{"kind":"text","text":"Visible answer"}]"""),
        )
        assertEquals(listOf("ask", "reply", "answer"), userVisibleMessages(messages, TranscriptOptions(knownPeerRunIds = setOf("run-peer"))).ids())
    }

    @Test
    fun hidesBackgroundTicketRunOutputExceptUserInputCards() {
        val background = listOf(
            message("wake", "run-ticket", """[{"kind":"text","text":"Ticket check prompt"}]"""),
            message("steps", "run-ticket", """[{"kind":"steps","steps":[{"label":"Ticket comment","count":2}]}]"""),
            message("progress", "run-ticket", """[{"kind":"text","text":"Working on it"}]"""),
            message("ask", "run-ticket", """[{"kind":"ask","text":"Choose"}]"""),
            message("computer", "run-ticket", """[{"kind":"computer","state":"Needs you","text":"Sign in"}]"""),
            message("approval", "run-ticket", """[{"kind":"mcp_approval","serverId":"server-1","name":"Test","transport":"streamable_http","endpoint":"https://example.com/mcp","needsOAuth":true,"status":"pending"}]"""),
            message("connect", "run-ticket", """[{"kind":"app_connect","provider":"gmail","name":"Gmail","description":"","logo":null,"status":"pending"}]"""),
            message("final", "run-ticket", """[{"kind":"text","text":"Done, closed the ticket."}]"""),
            message("user", "run-user", """[{"kind":"text","text":"Visible answer"}]"""),
        )
        assertEquals(listOf("ask", "computer", "approval", "connect", "user"), userVisibleMessages(background, TranscriptOptions(backgroundRunIds = setOf("run-ticket"))).ids())
    }

    @Test
    fun theChatReadsWhichRunsAreBackgroundAndWhichAreAnotherBotsFromTheirTriggers() {
        val messages = listOf(
            message("ticket", "run-ticket", """[{"kind":"text","text":"Ticket check prompt"}]"""),
            message("routine", "run-routine", """[{"kind":"text","text":"Your morning summary."}]"""),
            message("peer", "run-peer", """[{"kind":"text","text":"Echoed peer reply"}]"""),
        )
        val triggers = mapOf("run-ticket" to "tickets", "run-routine" to "routine", "run-peer" to "bot_message")
        // A routine's reply is the bot speaking to the person; another bot's reply without its line still shows.
        assertEquals(listOf("routine", "peer"), transcriptView(messages, triggers).messages.ids())
    }

    // Reactions.

    private fun person(id: String, text: String, replyTo: String? = null) = message(id, null, """[{"kind":"text","text":"$text"}]""", role = "user", replyTo = replyTo)

    @Test
    fun keepsDistinctAndRepeatedReactionsWithoutReplacingEarlierMessages() {
        val parent = person("parent", "Hello")
        val messages = listOf(parent, person("one", "❤️", "parent"), person("two", "👍", "parent"), person("three", "❤️", "parent"))
        val result = projectMessageReactions(messages)
        assertEquals(listOf(parent), result.visibleMessages)
        assertEquals(listOf(ReactionCount("❤️", 2), ReactionCount("👍", 1)), result.reactions["parent"])
        assertEquals(4, messages.size)
    }

    @Test
    fun thePersonsOwnReactionsAreMarkedAndCountOnceEach() {
        val parent = person("parent", "Hello")
        val messages = listOf(
            parent,
            person("a", "👍", "parent").copy(authorId = "me"),
            // Sent twice before the server kept one each: it counts once.
            person("b", "👍", "parent").copy(authorId = "me"),
            person("c", "👍", "parent").copy(authorId = "someone"),
            person("d", "🎉", "parent").copy(authorId = "someone"),
        )
        assertEquals(listOf(ReactionCount("👍", 2, mine = true), ReactionCount("🎉", 1)), projectMessageReactions(messages, me = "me").reactions["parent"])
        // Without knowing who is signed in, none is theirs and every one counts.
        assertEquals(listOf(ReactionCount("👍", 3), ReactionCount("🎉", 1)), projectMessageReactions(messages).reactions["parent"])
    }

    @Test
    fun reactionsBeingSentShowAtOnce() {
        val parent = person("parent", "Hello")
        val messages = listOf(parent, person("a", "👍", "parent").copy(authorId = "me"), person("d", "🎉", "parent").copy(authorId = "someone"))
        val pending = mapOf(
            ReactionKey("parent", "👍") to false,
            ReactionKey("parent", "🎉") to true,
            ReactionKey("parent", "❤️") to true,
            ReactionKey("gone", "👍") to true,
        )
        assertEquals(
            listOf(ReactionCount("🎉", 2, mine = true), ReactionCount("❤️", 1, mine = true)),
            projectMessageReactions(messages, me = "me", pending = pending).reactions["parent"],
        )
        assertEquals(null, projectMessageReactions(listOf(parent, person("a", "👍", "parent").copy(authorId = "me")), "me", mapOf(ReactionKey("parent", "👍") to false)).reactions["parent"])
    }

    @Test
    fun keepsAQuotingReplyWhoseSavedTextIsOneEmojiAsAMessage() {
        val reply = message("quotes", null, """[{"kind":"text","text":"👍"}]""", role = "user", replyTo = "parent", quotes = true)
        assertNull(messageReaction(reply))
    }

    @Test
    fun keepsRepliesVisibleWhenTheirParentIsOutsideTheLoadedPage() {
        val reply = person("reply", "❤️", "old-parent")
        assertEquals(listOf(reply), projectMessageReactions(listOf(reply)).visibleMessages)
    }

    @Test
    fun doesNotCollapseOrdinaryRepliesStandaloneEmojiOrBotMessages() {
        assertNull(messageReaction(person("one", "❤️")))
        assertNull(messageReaction(person("two", "❤️ thank you", "parent")))
        assertNull(messageReaction(message("three", null, """[{"kind":"text","text":"❤️"}]""", role = "bot", replyTo = "parent")))
    }

    @Test
    fun keepsALinkedEmojiAnswerVisibleWithoutDuplicatingItAsAReactionOrInlineAnswer() {
        val question = message("question", null, """[{"kind":"ask","text":"Does that work?","status":"answered","answer":"👍","answerMessageId":"answer"}]""")
        val answer = person("answer", "👍", "question")
        val reaction = person("reaction", "❤️", "answer")
        val result = projectMessageReactions(listOf(question, answer, reaction))
        assertEquals(listOf(question, answer), result.visibleMessages)
        assertFalse("question" in result.reactions)
        assertEquals(listOf(ReactionCount("❤️", 1)), result.reactions["answer"])
        // Its answer is a message of its own, so the question does not repeat it.
        assertTrue((question.parts.single() as MessagePart.Ask).answeredByMessage)
    }

    @Test
    fun aReactionToAReactionStaysAMessage() {
        val parent = person("parent", "Hello")
        val first = person("first", "👍", "parent")
        val second = person("second", "❤️", "first")
        val result = projectMessageReactions(listOf(parent, first, second))
        assertEquals(listOf(parent, second), result.visibleMessages)
        assertEquals(listOf(ReactionCount("👍", 1)), result.reactions["parent"])
    }

    @Test
    fun aMessageOfAnEmojiAndAnotherBlockIsNotAReaction() {
        val parent = person("parent", "Hello")
        val withFile = message("with-file", null, """[{"kind":"text","text":"👍"},{"kind":"image","artifactId":"a","mimeType":"image/png","name":"p.png"}]""", role = "user", replyTo = "parent")
        val notAllowed = person("other", "🙂", "parent")
        assertEquals(listOf(parent, withFile, notAllowed), projectMessageReactions(listOf(parent, withFile, notAllowed)).visibleMessages)
    }

    @Test
    fun aDeliveryKeepsItsBlockKindsThoughTheChatDrawsNoneOfThem() {
        val delivery = message("delivery", "run-1", """[{"kind":"delivery"},{"kind":"text","text":"Run routine"}]""", role = "user")
        assertTrue(delivery.isDelivery)
        assertEquals(listOf("delivery", "text"), delivery.blocks.kinds)
    }

    private fun said(id: String, seq: Long, role: MessageRole = MessageRole.BOT, author: String? = null, delivery: Delivery = Delivery.SENT, facts: BlockFacts = BlockFacts()) =
        ChatMessage(id, seq, role, listOf(MessagePart.Text(id)), null, authorId = author, delivery = delivery, blocks = facts)

    @Test
    fun theNewLineGoesAboveTheFirstUnreadMessageOfSomeoneElse() {
        val chat = listOf(said("m1", 1, MessageRole.USER), said("m2", 2), said("m3", 3, MessageRole.USER), said("m4", 4))
        assertEquals("m4", unreadDividerId(chat, 2, null))
        assertEquals("m2", unreadDividerId(chat, 1, null))
        assertEquals(null, unreadDividerId(chat, null, null))
        assertEquals(null, unreadDividerId(chat, 4, null))
        // Another member's message is new; your own and one with an unknown author are not.
        val group = listOf(said("m1", 1), said("m2", 2, MessageRole.USER, author = "me"), said("m3", 3, MessageRole.USER, author = "her"))
        assertEquals("m3", unreadDividerId(group, 1, null, me = "me"))
        assertEquals(null, unreadDividerId(group, 1, null, me = null))
    }

    @Test
    fun theNewLineIsNeverAboveTheStartOfTheChatNorWithTheReadPlaceUnloaded() {
        val chat = listOf(said("m5", 5), said("m6", 6))
        assertEquals(null, unreadDividerId(chat, 0, null))
        // Older messages are loaded no further than 5, and 4 is the last one read: the line fits.
        assertEquals("m5", unreadDividerId(chat, 4, 5))
        assertEquals(null, unreadDividerId(chat, 2, 5))
        val receipt = said("m7", 7, facts = BlockFacts(kinds = listOf("bot_message_sent"), markUnread = true))
        assertEquals("m7", unreadDividerId(listOf(said("m6", 6, MessageRole.USER), receipt), 2, 5))
    }
}
