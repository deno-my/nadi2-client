package com.nadi2.client.desktop.fake

/**
 * The files of the demo's Personal space, one of each kind the app shows. As on the real server a
 * file belongs to its Space: another one does not find it.
 */
internal object FakeArtifacts {
    private class File(val id: String, val botId: String, val name: String, val mimeType: String, val bytes: () -> ByteArray)

    private val files = listOf(
        File("art_harbour", FakeBots.TRAVEL, "Harbour at sunrise.jpg", "image/jpeg") { Showcase.photo(1) },
        File("art_weekend", FakeBots.TRAVEL, "Penang weekend.html", "text/html") { checkNotNull(Showcase::class.java.getResourceAsStream("/penang-weekend.html")).use { it.readBytes() } },
        File("art_notes", FakeBots.WRITER, "Meeting notes.txt", "text/plain") { "Ferry at nine.\nLunch at the jetty.\nBack by six.".encodeToByteArray() },
        File("art_budget", FakeBots.RESEARCHER, "Trip budget.pdf", "application/pdf") { pdf("Trip budget") },
    )

    /** The Spaces of the made-up account; the server refuses any other. */
    fun has(space: String?, spaces: List<FakeSpace>): Boolean = space.isNullOrEmpty() || spaces.any { it.id == space }

    fun page(space: String?, botId: String?): String {
        val made = java.time.Instant.now()
        return files.filter { space.isNullOrEmpty() || space == HOME }.filter { botId == null || it.botId == botId }
            .mapIndexed { n, it -> """{"id":"${it.id}","botId":"${it.botId}","name":"${it.name}","mimeType":"${it.mimeType}","size":${it.bytes().size},"version":1,"createdAt":"${made.minusSeconds(900L + n * 3600)}","versionCount":1,"latestId":"${it.id}"}""" }
            .joinToString(",", """{"items":[""", """],"nextCursor":null}""")
    }

    /** The bytes and kind of the file [id] in [space]; null when it is not there. */
    fun file(id: String, space: String?): Pair<ByteArray, String>? =
        files.firstOrNull { it.id == id && (space.isNullOrEmpty() || space == HOME) }?.let { it.bytes() to it.mimeType }

    fun isOne(id: String): Boolean = files.any { it.id == id }

    private const val HOME = "personal"

    /** One page that says [title]. */
    private fun pdf(title: String): ByteArray {
        val words = "BT /F1 28 Tf 72 720 Td ($title) Tj ET"
        val objects = listOf(
            "<< /Type /Catalog /Pages 2 0 R >>",
            "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
            "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents 4 0 R /Resources << /Font << /F1 5 0 R >> >> >>",
            "<< /Length ${words.length} >>\nstream\n$words\nendstream",
            "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>",
        )
        val out = StringBuilder("%PDF-1.4\n")
        val at = objects.mapIndexed { n, body -> out.length.also { out.append("${n + 1} 0 obj\n$body\nendobj\n") } }
        val table = out.length
        out.append("xref\n0 ${objects.size + 1}\n0000000000 65535 f \n")
        at.forEach { out.append("${it.toString().padStart(10, '0')} 00000 n \n") }
        out.append("trailer\n<< /Size ${objects.size + 1} /Root 1 0 R >>\nstartxref\n$table\n%%EOF\n")
        return out.toString().encodeToByteArray()
    }
}
