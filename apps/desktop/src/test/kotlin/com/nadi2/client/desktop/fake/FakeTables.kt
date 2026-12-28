package com.nadi2.client.desktop.fake

import kotlin.time.Clock

/** Made-up CSV and TSV files: in the chat, and with [listed] on the Artifacts page too. */
object FakeTables {
    @Volatile
    var listed = false

    class Table(val id: String, val name: String, val mimeType: String, val bytes: ByteArray) {
        /** Its card in a message. */
        val block: String get() = """{"kind":"file","artifactId":"$id","name":"$name","mimeType":"$mimeType","size":${bytes.size}}"""
    }

    private fun text(rows: List<List<String>>, separator: String) =
        rows.joinToString("\n") { row -> row.joinToString(separator) { if (separator in it) "\"$it\"" else it } }.encodeToByteArray()

    val ferries = Table("table-ferries", "Ferry times.csv", "text/csv", text(listOf(listOf("From", "To", "Leaves", "Arrives", "Fare (RM)")) + ferryRows(), ","))
    val hotels = Table("table-hotels", "Hotel comparison.tsv", "text/tab-separated-values", text(hotelRows(), "\t"))
    val bookings = Table("table-bookings", "Bookings 2026.csv", "text/csv", text(listOf(listOf("Date", "Guest", "Room", "Nights", "Total (RM)")) + bookingRows(), ","))
    val broken = Table("table-broken", "Old bookings.csv", "text/csv", byteArrayOf(0x50, 0x4B, 3, 4) + ByteArray(96_000))

    /** The file whose id ends [path], below `/api/app/files/`. */
    fun file(path: String): Table? = listOf(ferries, hotels, bookings, broken).firstOrNull { it.id == path }

    /** The Artifacts page's list. */
    fun page(): String? = if (!listed) null else listOf(ferries, hotels).joinToString(",", """{"items":[""", """],"nextCursor":null}""") {
        """{"id":"${it.id}","botId":"${FakeBots.TRAVEL}","name":"${it.name}","mimeType":"${it.mimeType}","size":${it.bytes.size},"version":1,"createdAt":"${Clock.System.now()}","versionCount":1,"latestId":"${it.id}"}"""
    }

    private fun ferryRows() = listOf("06:30", "07:15", "08:00", "08:45", "09:30", "11:00", "12:30", "14:00", "16:15", "18:00").mapIndexed { i, leaves ->
        val (hour, minute) = leaves.split(":").map(String::toInt)
        val arrives = hour * 60 + minute + 20
        val ends = listOf("Butterworth", "George Town").let { if (i % 2 == 0) it else it.reversed() }
        ends + listOf(leaves, "${(arrives / 60).toString().padStart(2, '0')}:${(arrives % 60).toString().padStart(2, '0')}", "2.00")
    }

    private fun hotelRows() = listOf(
        listOf("Hotel", "Area", "Price a night (RM)", "Rating", "Breakfast", "Walk to the jetty", "Pool", "Parking", "Check-in", "Check-out", "Free to cancel until", "Phone", "Notes"),
        listOf("Armenian Street House", "George Town", "320", "8.9", "Included", "4 minutes", "No", "Street", "14:00", "11:00", "17 Dec", "04-000 0101", "Closest to the jetty"),
        listOf("The Shophouse Rooms", "George Town", "285", "8.4", "RM 18", "9 minutes", "No", "None", "15:00", "12:00", "18 Dec", "04-000 0102", "Lends bicycles for free"),
        listOf("Jetty View Hotel", "Weld Quay", "390", "9.1", "Included", "2 minutes", "Roof", "Free", "15:00", "12:00", "12 Dec", "04-000 0103", "Ask for a room on the sea side"),
        listOf("Lebuh Chulia Inn", "George Town", "210", "7.8", "None", "12 minutes", "No", "None", "14:00", "11:00", "19 Dec", "04-000 0104", "Noisy on Saturday nights"),
        listOf("Gurney Bay Suites", "Gurney Drive", "365", "8.7", "Included", "15 minutes by car", "Yes", "Free", "15:00", "12:00", "16 Dec", "04-000 0105", "Large family rooms"),
        listOf("Hillside Lodge", "Air Itam", "240", "8.2", "RM 15", "20 minutes by car", "No", "Free", "14:00", "12:00", "18 Dec", "04-000 0106", "Near the Penang Hill train"),
    )

    /** More rows than the table shows. */
    private fun bookingRows() = List(2_600) { i ->
        val names = listOf("Aina Rashid", "Farid Hamzah", "Tan Mei Ling", "Kavitha Nair", "Hafiz Osman", "Siti Zulaikha", "Jason Lim", "Priya Raj")
        val nights = 1 + i * 5 % 4
        val total = (nights * (210 + i * 35 % 180)).toString().let { if (it.length > 3) "${it.dropLast(3)},${it.takeLast(3)}" else it }
        listOf("${1 + i / 3 % 28} ${listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")[i / 84 % 12]} 2026", names[i * 5 % 8], "${101 + i * 7 % 24}", "$nights", total)
    }
}
