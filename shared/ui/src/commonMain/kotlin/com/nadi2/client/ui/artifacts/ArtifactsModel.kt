package com.nadi2.client.ui.artifacts

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nadi2.client.data.artifacts.Artifact
import com.nadi2.client.data.artifacts.ArtifactFilters
import com.nadi2.client.data.artifacts.ArtifactsApi
import com.nadi2.client.data.artifacts.ArtifactsStore
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.ui.ChatTimeLabels
import com.nadi2.client.ui.chatTimeLabels
import com.nadi2.client.ui.files.namesOtherThanText
import com.nadi2.client.ui.files.tableTabs
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.artifact_day_time
import com.nadi2.client.ui.resources.artifact_hours_ago
import com.nadi2.client.ui.resources.artifact_just_now
import com.nadi2.client.ui.resources.artifact_minutes_ago
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock
import kotlin.time.Instant

/** The first day of the week where the person lives. */
internal expect fun localeFirstDayOfWeek(): DayOfWeek

/**
 * The Space's files for the Artifacts page, or one bot's when [botId] is given, as the bot
 * profile opens them. Work outlives the page that asked for it, so a delete still finishes.
 */
class ArtifactsViewModel(
    api: ArtifactsApi,
    botId: String? = null,
    /** Where the work runs; the view model's own scope unless a test gives one. */
    scope: CoroutineScope? = null,
    weekStart: () -> DayOfWeek = ::localeFirstDayOfWeek,
) : ViewModel() {
    private val work: CoroutineScope = scope ?: viewModelScope
    val store = ArtifactsStore(api, ArtifactFilters(botId = botId), weekStart = weekStart)
    val state = store.state

    private val mutableOpen = MutableStateFlow<String?>(null)

    /** The file shown, by [Artifact.id]. */
    val open: StateFlow<String?> = mutableOpen.asStateFlow()

    fun refresh() {
        work.launch { store.refresh() }
    }

    fun loadMore() {
        work.launch { store.loadMore() }
    }

    fun filter(filters: ArtifactFilters) {
        work.launch { store.filter(filters) }
    }

    private val mutableResets = MutableStateFlow(0)

    /** Goes up when the filters are set from outside the list, so its search field empties. */
    val resets: StateFlow<Int> = mutableResets.asStateFlow()

    /** Shows only [botId]'s files, from the bot profile. */
    fun showBot(botId: String) {
        mutableResets.value++
        filter(ArtifactFilters(botId = botId))
    }

    fun open(id: String?) {
        mutableOpen.value = id
    }

    fun remove(id: String, onRemoved: () -> Unit = {}) {
        work.launch {
            if (store.remove(id)) {
                if (mutableOpen.value == id) mutableOpen.value = null
                onRemoved()
            }
        }
    }

    /** Deletes the files [ids]. [onDone] is told whether the server did. */
    fun removeMany(ids: Set<String>, onDone: (Boolean) -> Unit) {
        work.launch { onDone(store.removeMany(ids)) }
    }

    fun dismissNotice() = store.dismissNotice()
}

/** How a file can be shown in the app. */
enum class ArtifactKind { MARKDOWN, TEXT, TABLE, HTML, IMAGE, VIDEO, PDF, OTHER }

private val TEXT_ENDINGS = setOf("json", "xml", "yaml", "yml", "txt", "log", "js", "ts", "kt", "py", "sql", "css", "sh")

/** The types that are text and do not say so, as upstream has them. */
private val TEXT_TYPES = setOf("json", "xml", "yaml", "x-yaml", "javascript", "x-sh", "sql").mapTo(HashSet()) { "application/$it" }

fun artifactKind(mimeType: String, name: String): ArtifactKind {
    val mime = mimeType.substringBefore(';').trim().lowercase()
    val ext = name.substringAfterLast('.', "").lowercase()
    // A wrong type does not make these a page or a PDF.
    val plain = ext == "txt" || ext == "log"
    return when {
        mime == "text/markdown" || mime == "text/x-markdown" || ext == "md" || ext == "markdown" -> ArtifactKind.MARKDOWN
        mime == "text/html" && !plain || ext == "html" || ext == "htm" -> ArtifactKind.HTML
        mime == "application/pdf" && !plain || ext == "pdf" -> ArtifactKind.PDF
        mime in setOf("image/png", "image/jpeg", "image/gif", "image/webp") -> ArtifactKind.IMAGE
        mime.startsWith("video/") -> ArtifactKind.VIDEO
        tableTabs(name, mimeType) != null -> ArtifactKind.TABLE
        mime.startsWith("text/") || mime in TEXT_TYPES || ext in TEXT_ENDINGS -> ArtifactKind.TEXT
        else -> ArtifactKind.OTHER
    }
}

/** Whether a chat's file opens in the app as words. One whose name says it is something else, such as "trip.zip", does not. */
internal fun opensAsWords(name: String, mimeType: String): Boolean =
    artifactKind(mimeType, name).let { it == ArtifactKind.MARKDOWN || it == ArtifactKind.TEXT } &&
        (name.substringAfterLast('.', "").lowercase() in TEXT_ENDINGS || !namesOtherThanText(name))

val Artifact.kind: ArtifactKind get() = artifactKind(mimeType, name)

/** Kinds whose words can be copied. */
val ArtifactKind.copies: Boolean get() = this == ArtifactKind.MARKDOWN || this == ArtifactKind.TEXT || this == ArtifactKind.TABLE

/** The short type on a row's badge: `MD`, `PDF`, `HTML`, from the name's ending or else the type. */
fun typeBadge(mimeType: String, name: String): String {
    val ext = name.substringAfterLast('.', "").takeIf { it.length in 1..5 && it.all(Char::isLetterOrDigit) }
    if (ext != null) return (if (ext.equals("markdown", true)) "md" else ext).uppercase()
    val sub = mimeType.substringAfter('/').substringBefore(';').substringAfterLast('+').substringAfterLast('.').lowercase()
    return when (sub) {
        "markdown", "x-markdown" -> "MD"
        "plain" -> "TXT"
        "jpeg" -> "JPG"
        "octet-stream", "" -> "FILE"
        else -> sub.take(5).uppercase()
    }
}

fun ArtifactKind.icon(): ImageVector = when (this) {
    ArtifactKind.HTML -> Nadi2Icons.FileCode
    ArtifactKind.IMAGE -> Nadi2Icons.Image
    ArtifactKind.VIDEO -> Nadi2Icons.FilePlay
    ArtifactKind.OTHER -> Nadi2Icons.File
    else -> Nadi2Icons.FileText
}

/** The bots of the shown space, to name a file's bot and filter by it. */
@Immutable
class ArtifactBots(val rows: List<ChatRow>) {
    private val byId = rows.associateBy { it.id }

    operator fun get(id: String?): ChatRow? = id?.let(byId::get)
}

internal fun parseInstant(iso: String?): Instant? = iso?.let { runCatching { Instant.parse(it) }.getOrNull() }

/** The words for when something happened that are not dates: "Just now", "10 min ago", "2 hours ago". */
data class AgoWords(val justNow: String, val minutes: (Int) -> String, val hours: (Int) -> String)

/**
 * When a file was made, as a row says it: "Just now", "10 min ago" and "2 hours ago" today, then
 * "Yesterday", the weekday within a week, and the date after that.
 */
fun artifactTime(at: Instant, now: Instant, zone: TimeZone, labels: ChatTimeLabels, ago: AgoWords): String {
    val local = at.toLocalDateTime(zone)
    val today = now.toLocalDateTime(zone).date
    val minutes = (now - at).inWholeMinutes
    val daysAgo = local.date.daysUntil(today)
    return when {
        daysAgo <= 0 && minutes < 1 -> ago.justNow
        daysAgo <= 0 && minutes < 60 -> ago.minutes(minutes.toInt())
        daysAgo <= 0 -> ago.hours((minutes / 60).toInt())
        daysAgo == 1 -> labels.yesterday
        daysAgo in 2..6 -> labels.weekday(local.date.dayOfWeek)
        else -> labels.date(local.date, withYear = local.date.year != today.year)
    }
}

/** When a version was made, in the version list: as [artifactTime] today, else the day and the time, "Yesterday, 9:12 PM". */
fun versionTime(at: Instant, now: Instant, zone: TimeZone, labels: ChatTimeLabels, ago: AgoWords, dayTime: (String, String) -> String): String {
    val local = at.toLocalDateTime(zone)
    val daysAgo = local.date.daysUntil(now.toLocalDateTime(zone).date)
    if (daysAgo <= 0) return artifactTime(at, now, zone, labels, ago)
    return dayTime(artifactTime(at, now, zone, labels, ago), labels.time(local.time))
}

@Composable
internal fun agoWords(): AgoWords {
    val justNow = stringResource(Res.string.artifact_just_now)
    val minutes = stringResource(Res.string.artifact_minutes_ago, "%1\$d")
    // Read with the number left in place, as the words are put together outside composition.
    val hourOne = pluralStringResource(Res.plurals.artifact_hours_ago, 1, "%1\$d")
    val hourMany = pluralStringResource(Res.plurals.artifact_hours_ago, 2, "%1\$d")
    return AgoWords(justNow, { minutes.replace("%1\$d", "$it") }, { (if (it == 1) hourOne else hourMany).replace("%1\$d", "$it") })
}

/** [createdAt] as a row says it; the time as it came when it cannot be read. */
@Composable
internal fun rowTime(createdAt: String): String {
    val at = parseInstant(createdAt) ?: return createdAt
    return artifactTime(at, Clock.System.now(), TimeZone.currentSystemDefault(), chatTimeLabels(), agoWords())
}

@Composable
internal fun versionTimeText(createdAt: String): String {
    val at = parseInstant(createdAt) ?: return createdAt
    val pattern = stringResource(Res.string.artifact_day_time, "%1\$s", "%2\$s")
    return versionTime(at, Clock.System.now(), TimeZone.currentSystemDefault(), chatTimeLabels(), agoWords()) { day, time ->
        pattern.replace("%1\$s", day).replace("%2\$s", time)
    }
}
