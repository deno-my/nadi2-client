package com.nadi2.client.desktop.screenshots

import com.nadi2.client.desktop.fake.FakeBots
import com.nadi2.client.desktop.fake.Showcase
import kotlin.time.Clock

private const val NARROW = """Here are the three, cheapest first:

| Hotel | Nights | Price |
|:--|:-:|--:|
| **Areca** | 2 | RM 560 |
| **Seven Terraces** | 2 | RM 640 |
| **Blue Mansion** | 2 | RM 700 |

Prices are for two people."""

private const val WIDE = """Here is the full comparison:

| Hotel | Area | Price a night | Breakfast | Walk to the sea | Check in | Notes |
|:--|:--|--:|:-:|--:|:-:|:--|
| **Areca** | George Town | RM 280 | Yes | 12 min | 15:00 | Quiet street, and the rooms at the back face a small garden |
| **Seven Terraces** | George Town | RM 320 | Yes | 9 min | 14:00 | Book with code `STAY2` |
| **Blue Mansion** | George Town | RM 350 | No | 15 min | 15:00 | See [their site](https://example.com) |"""

private const val NOTE = """Hi team,

Thank you for all the hard work on the launch this month. You stayed calm, helped each other, and shipped something we can all be proud of.

Lunch is on me this Friday."""

private const val CODE = """This adds up the fares. Save it as `fares.py`:

```python
# Fares for one day, in RM
def total(fares):
    return sum(fares.values())

print(total({"ferry": 2, "bus": 4}))
```

> Children under 5 ride free.

The fares are on [the ferry's page](https://example.com/ferry)."""

internal const val PAGE = """{"kind":"page","pageId":"page-penang","version":1,"title":"Penang weekend"}"""

private val VIDEO = """{"kind":"file","artifactId":"art_video","name":"Jetty walk.mp4","mimeType":"video/mp4","size":${Showcase.video().size}}"""

private const val INVITED = "Mei sent three links: [the market](https://example.test/invite/q7Yw2dLk), [the bakery](https://example.test/join/i1) and [an old one](https://example.test/invite/old)."

private const val PAGE_LINKS = """The plan is in [Penang weekend](page:page-penang), and what it costs is in [Two nights in George Town for four, with breakfast and the late ferry back](page:page-costs).

## From [Penang weekend](page:page-penang)

> Start at [the jetties](page:page-jetties) at eight.

| Day | Page |
|:--|:--|
| Saturday | [Old houses](page:page-houses) |
| Sunday | [Penang Hill](page:page-hill) |

The ferry has [a page on the web](https://example.com/ferry)."""

/** Replies with a table, a saved page and a video, and a plain one for the message menu and the "Copied" line. */
internal val MESSAGE_SCREENS = linkedMapOf(
    "2i-bots-paused" to CardScreen(
        FakeBots.TRAVEL, "Can you add a lunch stop?", emptyList(), status = "failed",
        error = "Your subscription has ended, so your bots are paused. Resubscribe to keep running bots.",
    ),
    "table-narrow" to CardScreen(FakeBots.TRAVEL, "Compare three hotels in Penang for two nights.", listOf(said(NARROW)), status = null),
    "table-wide" to CardScreen(FakeBots.TRAVEL, "Now with everything you know about them.", listOf(said(WIDE)), status = null),
    "message-code" to CardScreen(FakeBots.TRAVEL, "Write a small script that adds up our fares.", listOf(said(CODE)), status = null),
    "message-menu" to CardScreen(FakeBots.WRITER, "Draft a short thank you note to my team", listOf(said(NOTE)), status = null),
    "message-menu-yours" to CardScreen(FakeBots.WRITER, "Draft a short thank you note to my team", listOf(said(NOTE)), status = null),
    "message-copied" to CardScreen(FakeBots.WRITER, "Draft a short thank you note to my team", listOf(said(NOTE)), status = null),
    "message-read" to CardScreen(FakeBots.WRITER, "Draft a short thank you note to my team", listOf(said(NOTE)), status = null),
    "link-question" to CardScreen(
        FakeBots.TRAVEL, "Where can I book it?",
        listOf(said("The hotel takes bookings on [its own page](https://www.penanghotels.example/areca/rooms?from=19-dec&to=21-dec). Breakfast is not included.")), status = null,
    ),
    "7d-join-space" to CardScreen(FakeBots.TRAVEL, "What did Mei send?", listOf(said(INVITED)), status = null),
    "7d-join-organization" to CardScreen(FakeBots.TRAVEL, "What did Mei send?", listOf(said(INVITED)), status = null),
    "7d-join-gone" to CardScreen(FakeBots.TRAVEL, "What did Mei send?", listOf(said(INVITED)), status = null),
    "page-card" to CardScreen(FakeBots.TRAVEL, "Put the plan on a page.", listOf(said("The page is ready. I can change the times if you like."), PAGE), status = null),
    "page-links" to CardScreen(FakeBots.TRAVEL, "Put [Penang weekend](page:page-penang) in order, and add the costs.", listOf(said(PAGE_LINKS)), status = null),
    "video-card" to CardScreen(FakeBots.TRAVEL, "Make a short clip of the jetty walk.", listOf(said("Here it is. It runs 42 seconds."), VIDEO), status = null),
)

/** A chat longer than the screen, so messages run on behind the message box. */
internal val LONG_CHAT: String = run {
    val texts = listOf(
        "Plan two days in Penang for my parents. They walk slowly and like old houses.",
        "Here is a calm plan.\n\n**Saturday.** Start at the Khoo Kongsi at 9, before it gets hot. It has shade and benches. Lunch is five minutes away on Armenian Street.\n\n**Sunday.** Take the funicular up Penang Hill at 8. The queue is short then, and there is a buggy at the top.",
        "Will it be crowded on Saturday?",
        "Yes, from about 10:00. Start early and you will have the courtyard almost to yourselves. A cafe next door opens at 08:30.",
        "And how do we get to the hotel from the airport on Friday?",
        "The airport is on the island already, so a taxi to George Town takes about 30 minutes and costs around RM 45.",
        "What about the ferry? I would love to take it once.",
        "The ferry goes to Butterworth and back every 30 minutes, and the ride takes 15. Go on Sunday before lunch: the light is good and it is quiet.",
        "Add that. Where should we eat on Saturday night?",
        "Try the hawker centre on Gurney Drive and go before 19:00, as the best char kway teow stall sells out by 20:00. I put it in the plan with the ferry on Sunday.",
        "Perfect. Can you book the funicular tickets?",
        "I can. The fast lane costs more, but nobody has to stand in line. Shall I book it for four people?",
    )
    val now = Clock.System.now()
    val messages = texts.mapIndexed { i, text ->
        """{"id":"l$i","threadId":"t","seq":${i + 1},"role":"${if (i % 2 == 0) "user" else "bot"}","botId":"${FakeBots.TRAVEL}","runId":"r$i","createdAt":"$now","blocks":[${said(text)}]}"""
    }
    """{"threadId":"t","botId":"${FakeBots.TRAVEL}","cursor":${texts.size},"olderCursor":null,"messages":[${messages.joinToString(",")}],"activeRuns":[]}"""
}

/** The same chat with the bot at work on the next reply. */
internal val LONG_CHAT_WORKING: String = LONG_CHAT.replace(
    "\"activeRuns\":[]",
    """"activeRuns":[{"id":"run-next","botId":"${FakeBots.TRAVEL}","threadId":"t","taskId":"k","status":"running","trigger":"user","createdAt":"${Clock.System.now()}","updatedAt":"${Clock.System.now()}"}]""",
)

/** A message of many lines, still being written. */
internal const val TALL_DRAFT = "Yes, book the fast lane.\n\nMy mother needs a seat on the way up, so please ask for one.\n\nAlso find a place for dinner on Saturday, not too loud, near the hotel."

/** A long paste, more than the composer keeps without asking. */
internal val PASTED = "George Town, day by day. ".repeat(200)

/** What a side chat beside the hotels holds. */
internal val SIDE_CHAT = CardScreen(
    FakeBots.TRAVEL, "Is breakfast worth it at Areca?",
    listOf(said("Yes. It is a small spread with kaya toast, fruit and eggs, and it is included in the RM 280. A kopitiam nearby costs about RM 12 each.")), status = null,
)

/** Three replies, the last two not read yet. */
internal val NEW_LINE = CardScreen(
    FakeBots.TRAVEL, "Watch the ferry times for me.",
    listOf(said("I will tell you when they change."), said("The 6:30 ferry now leaves at 6:45."), said("The last one back is at 23:10 on weekends.")), status = null,
)

private fun failed(asked: String, error: String) = CardScreen(FakeBots.TRAVEL, asked, emptyList(), status = "failed", error = error)

/** Replies that failed at a limit, and what each offers. */
internal val LIMIT_SCREENS = mapOf(
    "chat-limit-credit" to failed("Find a flight for Friday.", """402: {'error':{'message':'Insufficient credits. Your monthly credit limit resets 2099-01-01','metadata':{'provider_name':'OpenAI'}}}""".replace('\'', '"')),
    "chat-limit-key" to failed("Find a flight for Friday.", """403: {'message':'Key limit exceeded (weekly limit).','metadata':{'limit_source':'openrouter_key_limit'}}""".replace('\'', '"')),
    "chat-limit-connect" to failed("Find a flight for Friday.", "Not enough model credits. Add credits in Billing or connect your own API key."),
    "chat-limit-busy" to failed("Find a flight for Friday.", "503: The model is overloaded"),
)

/** The same replies, with a message that quotes two of them. */
internal val QUOTES_SENT = CardScreen(
    FakeBots.TRAVEL, "Watch the ferry times for me.", NEW_LINE.blocks, status = null,
    after = """"replyToMessageId":"c3","replyQuotes":[{"messageId":"c3","quote":"The 6:30 ferry now leaves at 6:45, and the one after it at 7:20 from the same pier.","comment":"Is there an earlier one?"},""" +
        """{"messageId":"c4","quote":"The last one back is at 23:10 on weekends."}],"blocks":[{"kind":"text","text":"Is there an earlier one?\n\nThanks, book both for me."}]""",
)

private const val FLOW = """Here is how the refund goes:

```mermaid
graph TD
  A[Customer asks] --> B{Within 14 days?}
  B -->|Yes| C[Refund in full]
  B -->|No| D[Offer credit]
  C --> E[Send receipt]
  D --> E
```

The shop replies within a day."""

private const val CHATTER = """```mermaid
sequenceDiagram
  participant You
  participant Bot
  participant Bank
  You->>Bot: Pay the invoice
  Bot->>Bank: Send RM 120
  Bank-->>Bot: Paid
  Bot-->>You: Receipt attached
```"""

private const val BROKEN = """This one has a mistake in it:

```mermaid
graph TD
  A[Start --> B
```"""

private val MATHS = """The area under the curve ~y = x^2~ from ~0~ to ~a~ is ~\frac{a^3}{3}~, which costs \~5 to print.

~~\int_0^{a} x^2\,dx = \left[\frac{x^3}{3}\right]_0^{a} = \frac{a^3}{3}~~

- The sum ~\sum_{i=1}^{n} i = \frac{n(n+1)}{2}~ grows fast
- **Euler:** \(e^{i\pi} + 1 = 0\)

\[
A = \begin{pmatrix} 1 & 2 \\ 3 & 4 \end{pmatrix}, \quad \det A = -2
\]

This is not maths I can read: ~\notacommand{x}~.""".replace('~', '$')

/** Replies with diagrams and maths. */
internal val DRAWING_SCREENS = linkedMapOf(
    "chat-diagram" to CardScreen(FakeBots.TRAVEL, "Draw the refund steps.", listOf(said(FLOW)), status = null),
    "chat-diagram-sequence" to CardScreen(FakeBots.TRAVEL, "And who talks to whom?", listOf(said(CHATTER), said(BROKEN)), status = null),
    "chat-maths" to CardScreen(FakeBots.TRAVEL, "Show me the maths.", listOf(said(MATHS)), status = null),
)
