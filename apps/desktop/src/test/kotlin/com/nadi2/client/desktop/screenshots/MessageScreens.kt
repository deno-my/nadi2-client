package com.nadi2.client.desktop.screenshots

import com.nadi2.client.desktop.fake.FakeBots
import com.nadi2.client.desktop.fake.Showcase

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

private const val PAGE = """{"kind":"page","pageId":"page-penang","version":1,"title":"Penang weekend"}"""

private val VIDEO = """{"kind":"file","artifactId":"art_video","name":"Jetty walk.mp4","mimeType":"video/mp4","size":${Showcase.video().size}}"""

private const val INVITED = "Mei sent three links: [the market](https://example.test/invite/q7Yw2dLk), [the bakery](https://example.test/join/i1) and [an old one](https://example.test/invite/old)."

/** Replies with a table, a saved page and a video, and a plain one for the message menu and the "Copied" line. */
internal val MESSAGE_SCREENS = linkedMapOf(
    "2i-bots-paused" to CardScreen(
        FakeBots.TRAVEL, "Can you add a lunch stop?", emptyList(), status = "failed",
        error = "Your subscription has ended, so your bots are paused. Resubscribe to keep running bots.",
    ),
    "table-narrow" to CardScreen(FakeBots.TRAVEL, "Compare three hotels in Penang for two nights.", listOf(said(NARROW)), status = null),
    "table-wide" to CardScreen(FakeBots.TRAVEL, "Now with everything you know about them.", listOf(said(WIDE)), status = null),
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
    "video-card" to CardScreen(FakeBots.TRAVEL, "Make a short clip of the jetty walk.", listOf(said("Here it is. It runs 42 seconds."), VIDEO), status = null),
)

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
