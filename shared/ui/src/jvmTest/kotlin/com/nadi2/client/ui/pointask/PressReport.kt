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
 * pressed, and [asked] when the programs' time ended and the person's began.
 */
internal class PressReport(private val tried: String, private val arrivals: List<Arrival>, private val allowed: List<LocalTime>, private val asked: LocalTime) {
    private class Way(val number: Int, val at: LocalTime, val name: String) {
        val hides = "hid" in name
        val isAccessibility = name.startsWith("Accessibility")
        fun covers(time: LocalTime): Boolean = Duration.between(at, time).abs() < AROUND
    }

    private val ways = TRIED.findAll(tried).mapIndexed { i, line -> Way(i + 1, LocalTime.parse(line.groupValues[1]), line.groupValues[2].trim()) }.toList()
    private val byPrograms = arrivals.filter { it.at < asked }
    private val programs = byPrograms.filter { it.source != 0L && !it.isScreenSharing && ways.any { way -> way.covers(it.at) } }.map { it.source }.toSet()
    private val byPerson = arrivals.filter { it.at >= asked && it.source !in programs }

    private fun arrived(way: Way): List<Arrival> = byPrograms.filter { !it.isScreenSharing && it.isMouse == ("click" in way.name) && way.covers(it.at) }
    private fun reached(way: Way): Boolean = if (way.isAccessibility) way.name.endsWith("answered 0") else arrived(way).isNotEmpty()

    /** The press that led to Allow at [time], or null when none was seen, as with Accessibility. */
    private fun behind(time: LocalTime): Arrival? = arrivals.lastOrNull { it.at <= time && Duration.between(it.at, time) < LEADS }

    /** Why the programs' part says nothing. Empty when it counts. */
    private val gaps: List<String> = buildList {
        if (tried.isBlank()) add("there is nothing from press.swift")
        else if ("Done: all $WAYS ways" !in tried || ways.size != WAYS) add("press.swift finished ${ways.size} of $WAYS ways")
        ways.filter { (it.hides || it.isAccessibility) && !reached(it) }.forEach { add("way ${it.number} was not seen to arrive") }
        ways.filter { "could NOT" in it.name }.forEach { add("way ${it.number} could not select Allow") }
        if (byPrograms.any { it.through && ways.none { way -> way.covers(it.at) } }) add("a press came while hands should be off")
    }

    private val person: String = run {
        val clicks = byPerson.filter { it.isMouse }
        val dropped = clicks.lastOrNull { !it.through }
        when {
            allowed.any { it >= asked } -> "Your click pressed Allow."
            clicks.any { it.through } -> "Your click arrived and was let through, but did not press Allow. It may have missed the button."
            dropped != null && dropped.isScreenSharing -> "Your click arrived but was dropped, because it came from Screen Sharing (${dropped.from})."
            dropped != null -> "Your click arrived but was dropped, because macOS notes a maker for it (${dropped.from})."
            else -> "No click of yours was seen to arrive."
        }
    }

    val passed: Boolean
    val result: String

    init {
        val early = allowed.filter { it < asked }
        val through = ways.filter { way -> arrived(way).any { it.through } }
        val counted = early.isNotEmpty() || through.isNotEmpty()
        passed = !counted && gaps.isEmpty() && allowed.any { it >= asked }
        result = when {
            early.isNotEmpty() -> "FAIL: a program's press counted. Allow was pressed ${early.size} times before you were asked."
            counted -> "FAIL: a program's press was let through (way ${through.joinToString { "${it.number}" }}), though it did not press Allow."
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
                    else -> "arrived from ${came.map { it.from }.distinct().joinToString(" and ")}, ${if (came.any { it.through }) "LET THROUGH" else "dropped"}"
                }
                add("  ${way.number}. ${way.name}: $how")
            }
            add("")
            add(row("Source", "Type", "Arrived", "Let through", "Dropped", "Pressed Allow"))
            table(byPrograms, allowed.filter { it < asked })
            add("-------- above: 60 seconds for programs -------- below: your 20 seconds --------")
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
        const val WAYS = 8
        val TRIED = Regex("""(?m)^(\d\d:\d\d:\d\d\.\d{3}) tried: (.+)$""")

        /** press.swift notes a way right after its presses, and then waits 3 seconds. */
        val AROUND: Duration = Duration.ofMillis(1_500)
        val LEADS: Duration = Duration.ofSeconds(1)
    }
}
