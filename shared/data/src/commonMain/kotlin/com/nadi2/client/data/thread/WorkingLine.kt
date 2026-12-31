package com.nadi2.client.data.thread

import kotlin.time.Instant

/** Why a bot's model request waits, which matters more than what any other bot in the chat is doing. */
sealed interface ModelWait {
    /** The request failed and is being sent again. */
    data object Retry : ModelWait

    /** The model's usage limit was reached. The request is sent again at [until]. */
    data class Quota(val until: Instant) : ModelWait
}

/** What the row under an open chat says while bots work there. The app writes each in its own language. */
sealed interface WorkingLine {
    /** The bot's own words, on one line, such as "Searching the web: injury news". */
    data class Activity(val text: String) : WorkingLine

    data class Waiting(val wait: ModelWait) : WorkingLine

    data class Routine(val name: String) : WorkingLine

    /** The last tool it called. A call is told of when it starts, so this does not say that it went well. */
    data class Step(val kind: StepKind) : WorkingLine

    data object Thinking : WorkingLine
}

/** The kinds of tool the working row has words for. */
enum class StepKind {
    WEB_SEARCH, WEB_PAGE, BROWSER, FILE_READ, FILE_WRITE, COMMAND, OTHER;

    companion object {
        /** The kind of the tool a step is labelled with, such as "Web search" for `web_search`. */
        fun of(label: String): StepKind = when (label.trim().replace(SPACES, "_").lowercase()) {
            "web_search" -> WEB_SEARCH
            "web_fetch" -> WEB_PAGE
            "browser_navigate", "browser_snapshot", "browser_act" -> BROWSER
            "read_file", "list_files" -> FILE_READ
            "write_file" -> FILE_WRITE
            "shell", "user_computer_shell" -> COMMAND
            else -> OTHER
        }
    }
}

private val SPACES = Regex("\\s+")

/**
 * What the one row for all of [runs], the bots at work in a chat, says. As in the web app, the run
 * heard from last speaks, except that a model request that waits is told of whichever run it is.
 *
 * Null when there is no row: the reply one of them is writing says enough. Only a request that
 * waits is told of then too. With [streamed] off the reply is not shown as it is written, and the
 * row stays.
 */
fun workingLine(runs: List<LiveRun>, streamed: Boolean = true): WorkingLine? {
    val heard = runs.filter { it.heardSeq >= 0 }.sortedByDescending { it.heardSeq }
    heard.firstNotNullOfOrNull { it.wait }?.let { return WorkingLine.Waiting(it) }
    if (streamed && runs.any { it.composing || it.justSaved }) return null
    val speaker = heard.firstOrNull()
    speaker?.activity?.trim()?.replace(SPACES, " ")?.takeIf { it.isNotEmpty() }?.let { return WorkingLine.Activity(it) }
    routineAtWork(runs)?.let { return WorkingLine.Routine(it) }
    return speaker?.steps?.lastOrNull()?.let { WorkingLine.Step(StepKind.of(it.label)) } ?: WorkingLine.Thinking
}

/** The [runs] that share one line under a chat, and what it says. */
data class BotAtWork(val runs: List<LiveRun>, val line: WorkingLine)

/**
 * The lines under a chat where [runs] go on: in a [group] one for each bot, as each does its own
 * part, and in a bot's own chat one for all, as a helper works for that bot. Each says what
 * [workingLine] does, and a bot without words there has no line.
 */
fun botsAtWork(runs: List<LiveRun>, group: Boolean, streamed: Boolean = true): List<BotAtWork> =
    (if (group) runs.groupBy { it.botId ?: it.runId }.values else listOf(runs).filter { it.isNotEmpty() })
        .mapNotNull { of -> workingLine(of, streamed)?.let { BotAtWork(of, it) } }

/** The routine's name when its run is the only one going on, and no other bot is about to start. */
private fun routineAtWork(runs: List<LiveRun>): String? {
    val run = runs.singleOrNull { !it.queued } ?: return null
    if (runs.any { it.botId != run.botId }) return null
    return run.routineName?.trim()?.takeIf { it.isNotEmpty() }
}
