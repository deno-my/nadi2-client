package com.nadi2.client.desktop.fake

/** Made-up Markdown and text files in the chat. */
object FakeTexts {
    /** Without [bytes] the server does not answer with the file. */
    class Text(val id: String, val name: String, val mimeType: String, val bytes: ByteArray?) {
        /** Its card in a message. */
        val block: String get() = """{"kind":"file","artifactId":"$id","name":"$name","mimeType":"$mimeType","size":${bytes?.size ?: 2_048}}"""
    }

    val plan = Text(
        "text-plan", "Penang day plan.md", "application/octet-stream",
        """
        # Penang day plan

        Two nights in **George Town**, with one early start. Prices are in RM.

        ## Saturday

        1. Ferry from Butterworth at 08:00
        2. Breakfast at a *kopitiam* on Lebuh Chulia
        3. Street art walk, about two hours

        > Bring cash. Small stalls do not take cards.

        ## What it costs

        | Item | Each | For two |
        |:--|--:|--:|
        | Ferry | 2 | 4 |
        | Hill train | 30 | 60 |
        | Food | 45 | 90 |

        Times are on [the ferry's page](https://example.com/ferry). To add them to a calendar:

        ```sh
        plan add --from "08:00" --title "Ferry"
        ```
        """.trimIndent().encodeToByteArray(),
    )

    val packing = Text(
        "text-packing", "Packing list.txt", "text/plain",
        "PACKING LIST\n============\n\n[x] Tickets\n[x] Hotel address\n[ ] Umbrella\n[ ] Walking shoes\n[ ] # of chargers: 2\n\nNote: *check the weather* on Friday evening.\n".encodeToByteArray(),
    )

    val log = Text("text-log", "Booking server.log", "text/plain", (1..90_000).joinToString("\n") { "08:${(it / 60 % 60).toString().padStart(2, '0')}:${(it % 60).toString().padStart(2, '0')} booking $it saved" }.encodeToByteArray())
    val old = Text("text-old", "Old notes.txt", "text/plain", "Ferry at eight".toByteArray(Charsets.UTF_16))
    val empty = Text("text-empty", "Empty.txt", "text/plain", ByteArray(0))
    val gone = Text("text-gone", "Trip notes.md", "text/markdown", null)

    /** The file whose id ends [path], below `/api/app/files/`. */
    fun file(path: String): Text? = listOf(plan, packing, log, old, empty, gone).firstOrNull { it.id == path }
}
