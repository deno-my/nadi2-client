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
    "page-card" to CardScreen(FakeBots.TRAVEL, "Put the plan on a page.", listOf(said("The page is ready. I can change the times if you like."), PAGE), status = null),
    "video-card" to CardScreen(FakeBots.TRAVEL, "Make a short clip of the jetty walk.", listOf(said("Here it is. It runs 42 seconds."), VIDEO), status = null),
)

/** A long paste, more than the composer keeps without asking. */
internal val PASTED = "George Town, day by day. ".repeat(200)

/** Three replies, the last two not read yet. */
internal val NEW_LINE = CardScreen(
    FakeBots.TRAVEL, "Watch the ferry times for me.",
    listOf(said("I will tell you when they change."), said("The 6:30 ferry now leaves at 6:45."), said("The last one back is at 23:10 on weekends.")), status = null,
)
