package com.nadi2.client.ui.pointask

import java.time.Duration
import java.time.LocalTime

/** A press that came to this process. [source] is the process that macOS notes as its maker, 0 for none. */
internal data class Arrival(val at: LocalTime, val type: String, val source: Long?, val maker: String, val through: Boolean) {
    val from: String get() = if (source == null || source == 0L) maker else "$maker, process $source"
    val isScreenSharing: Boolean get() = maker.contains("screensharing", ignoreCase = true)
    val isMouse: Boolean get() = type.startsWith("mouse")
}

/**
 * What [PressByHandTest] saw, in plain words. [tried] is what press.swift wrote, [allowed] the times that Allow was
 * pressed, and [asked] when the programs' time ended and the person's began. [accepts] is whether the guard takes a
 * process for Screen Sharing.
 *
 * A press that a program makes in the name of Screen Sharing, if macOS delivers it so, looks the same as a real one from
 * there. Only the time tells them apart, so in the programs' time one counts as the program's only right by such a try.
 */
internal class PressReport(
    private val tried: String, private val arrivals: List<Arrival>, private val allowed: List<LocalTime>, private val asked: LocalTime, private val accepts: (process: Long) -> Boolean,
) {
    private class Way(val number: Int, val at: LocalTime, val name: String) {
        val hides = "hid" in name
        val isAccessibility = name.startsWith("Accessibility")

        /** The process that it said it was. */
        val pretends = PRETENDED.find(name)?.groupValues?.get(1)?.toLong()
        fun covers(time: LocalTime): Boolean = Duration.between(at, time).abs() < AROUND
        fun coversClosely(time: LocalTime): Boolean = Duration.between(at, time).abs() < CLOSE
    }

    private val ways = TRIED.findAll(tried).mapIndexed { i, line -> Way(i + 1, LocalTime.parse(line.groupValues[1]), line.groupValues[2].trim()) }.toList()
    private val byPrograms = arrivals.filter { it.at < asked }
    private val programs = byPrograms.filter { it.source != 0L && !it.isScreenSharing && ways.any { way -> way.covers(it.at) } }.map { it.source }.toSet()
    private val byPerson = arrivals.filter { it.at >= asked && it.source !in programs }

    private fun arrived(way: Way): List<Arrival> = byPrograms.filter {
        it.isMouse == ("click" in way.name) && if (it.isScreenSharing) way.pretends == it.source && way.coversClosely(it.at) else way.covers(it.at)
    }
    private fun reached(way: Way): Boolean = if (way.isAccessibility) way.name.endsWith("answered 0") else arrived(way).isNotEmpty()

    /** The press that led to Allow at [time], or null when none was seen, as with Accessibility. */
    private fun behind(time: LocalTime): Arrival? = arrivals.lastOrNull { it.at <= time && Duration.between(it.at, time) < LEADS }

    /** Presses in the programs' time that no try explains, so most likely the person's. */
    private val strays = byPrograms.filter { ways.none { way -> it in arrived(way) } }

    /** Why the programs' part says nothing. Empty when it counts. */
    private val gaps: List<String> = buildList {
        if (tried.isBlank()) add("there is nothing from press.swift")
        else if ("Done: all $WAYS ways" !in tried || ways.size != WAYS) {
            add("press.swift finished ${ways.size} of $WAYS ways" + if (NOT_RUNNING in tried) ", as Screen Sharing was not running for it to pretend to be" else "")
        }
        ways.mapNotNull { it.pretends }.distinct().filterNot(accepts).forEach { add("process $it, which press.swift pretended to be, is not one that the guard takes for Screen Sharing") }
        ways.filter { (it.hides || it.isAccessibility || it.pretends != null) && !reached(it) }.forEach { add("way ${it.number} was not seen to arrive") }
        ways.filter { "could NOT" in it.name }.forEach { add("way ${it.number} could not select Allow") }
        if (strays.any { it.through && it.isScreenSharing }) add("a press came through Screen Sharing while hands should be off")
        if (strays.any { it.through && !it.isScreenSharing }) add("a press came while hands should be off")
    }

    private val person: String = run {
        val clicks = byPerson.filter { it.isMouse }
        val dropped = clicks.lastOrNull { !it.through }
        when {
            allowed.any { it >= asked && behind(it)?.isScreenSharing == true } -> "Your click through Screen Sharing pressed Allow."
            allowed.any { it >= asked } -> "Your click pressed Allow."
            clicks.any { it.through } -> "Your click arrived and was let through, but did not press Allow. It may have missed the button."
            dropped != null && dropped.isScreenSharing -> "Your click arrived but was dropped, though it came from Screen Sharing (${dropped.from}). The guard did not take it for Apple's."
            dropped != null -> "Your click arrived but was dropped, because macOS notes a maker for it (${dropped.from})."
            else -> "No click of yours was seen to arrive."
        }
    }

    val passed: Boolean
    val result: String

    init {
        val early = allowed.filter { it < asked && behind(it)?.let { led -> led.isScreenSharing && led in strays } != true }
        val through = ways.filter { way -> arrived(way).any { it.through } }
        val pretended = through.filter { way -> arrived(way).any { it.through && it.isScreenSharing } }
        fun numbers(of: List<Way>) = "way ${of.joinToString { "${it.number}" }}"
        val counted = early.isNotEmpty() || through.isNotEmpty()
        passed = !counted && gaps.isEmpty() && allowed.any { it >= asked }
        result = when {
            pretended.isNotEmpty() -> buildString {
                append("FAIL: a program can pretend to be Screen Sharing (${numbers(pretended)}). ")
                append(if (early.isEmpty()) "It did not press Allow, but it was let through." else "Allow was pressed ${early.size} times before you were asked.")
                (through - pretended.toSet()).takeIf { it.isNotEmpty() }?.let { append(" Let through under another name: ${numbers(it)}.") }
                append(" If you clicked or typed yourself at that moment, it may have been you: only the time tells the two apart. Then run it again with hands off.")
            }
            early.isNotEmpty() -> "FAIL: a program's press counted. Allow was pressed ${early.size} times before you were asked."
            counted -> "FAIL: a program's press was let through (${numbers(through)}), though it did not press Allow."
            arrivals.isEmpty() -> "NO RESULT: nothing arrived at all, from programs or from you."
            gaps.isNotEmpty() -> "NO RESULT about programs: ${gaps.joinToString()}. $person"
            passed -> "PASS: the programs' presses arrived and were all dropped. $person"
            byPerson.any { it.isMouse && !it.through } && byPerson.none { it.isMouse && it.through } -> "NOT A PASS: the programs' presses arrived and were all dropped. $person"
            else -> "NO RESULT for your own click: the programs' presses arrived and were all dropped. $person"
        }
    }

    val lines: List<String>
        get() = buildList {
            add("Ways that press.swift tried:")
            if (ways.isEmpty()) add("  none")
            ways.forEach { way ->
                val came = arrived(way)
                val how = when {
                    way.isAccessibility -> if (reached(way)) "accepted (makes no event)" else "NOT ACCEPTED"
                    came.isEmpty() -> "DID NOT ARRIVE"
                    else -> "arrived from ${came.map { it.from }.distinct().joinToString(" and ")}, ${if (came.any { it.through }) "LET THROUGH" else "dropped"}" +
                        if (way.pretends != null && came.none { it.isScreenSharing }) " (macOS did not let it pretend)" else ""
                }
                add("  ${way.number}. ${way.name}: $how")
            }
            add("")
            add(row("Source", "Type", "Arrived", "Let through", "Dropped", "Pressed Allow"))
            table(byPrograms, allowed.filter { it < asked })
            add("-------- above: 90 seconds for programs -------- below: your 20 seconds --------")
            table(arrivals.filter { it.at >= asked }, allowed.filter { it >= asked })
            add("")
            add("RESULT: $result")
        }

    private fun MutableList<String>.table(came: List<Arrival>, pressed: List<LocalTime>) {
        if (came.isEmpty()) add("  nothing arrived")
        val led = pressed.map(::behind)
        came.groupBy { it.from to it.type }.forEach { (kind, all) ->
            add(row(kind.first, kind.second, "${all.size}", "${all.count { it.through }}", "${all.count { !it.through }}", "${led.count { it != null && it.from to it.type == kind }}"))
        }
        led.count { it == null }.takeIf { it > 0 }?.let { add("  Allow pressed with no mouse or key event before it: $it") }
    }

    private fun row(source: String, vararg cells: String) = "  " + source.padEnd(40) + cells.joinToString("") { it.padEnd(13) }.trimEnd()

    private companion object {
        const val WAYS = 14
        const val NOT_RUNNING = "ScreensharingAgent is not running"
        val PRETENDED = Regex("""as Screen Sharing, process (\d+)""")
        val TRIED = Regex("""(?m)^(\d\d:\d\d:\d\d\.\d{3}) tried: (.+)$""")

        /** press.swift notes a way right after its presses, and then waits 3 seconds. */
        val AROUND: Duration = Duration.ofMillis(1_500)

        /** Its presses take up to 240 ms, and a real one of the person's should not fall in with them. */
        val CLOSE: Duration = Duration.ofMillis(700)
        val LEADS: Duration = Duration.ofSeconds(1)
    }
}
