package com.nadi2.client.ui.appcards

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.nadi2.client.data.appcards.AppCardActions
import com.nadi2.client.data.appcards.AppCardDomains
import com.nadi2.client.data.appcards.AppCardHost
import com.nadi2.client.data.appcards.appCardHeight
import com.nadi2.client.data.thread.MessagePart
import io.ktor.http.Url
import kotlinx.coroutines.CoroutineScope
import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** One run of a connected app's card, from its document being shown to the view going away. */
@Stable
internal class RunningCard(
    card: MessagePart.AppCard,
    html: String,
    title: String,
    ground: AppCardGround,
    context: JsonObject,
    /** The app's own server, which no card may reach. */
    ownHosts: List<String>,
    scope: CoroutineScope,
    actions: AppCardActions,
    onStarted: () -> Unit,
    onEnded: () -> Unit,
) {
    /** In dp. */
    var height by mutableIntStateOf(FIRST_HEIGHT)
        private set

    private val domains = AppCardDomains.of(card.csp, ownHosts)

    val shell = AppCardShell(onHeard = { host.receive(it) }, onEnded = onEnded, onGoing = { host.close() })

    val host: AppCardHost = AppCardHost(
        input = card.arguments,
        result = card.result,
        context = context,
        toolInfo = card.toolInfo,
        domains = domains,
        actions = actions,
        scope = scope,
        onStarted = {
            shell.started()
            onStarted()
        },
        onHeight = { height = appCardHeight(it, MIN_HEIGHT, APP_CARD_MAX_HEIGHT) },
        send = shell::tell,
    )

    val document: String = shell.document(html, domains, title, ground)

    fun paint(ground: AppCardGround) = shell.paint(ground)

    companion object {
        /** The tallest an app's drawing gets in the chat, in dp. What is taller scrolls inside. */
        const val APP_CARD_MAX_HEIGHT = 320

        /** The room for a card until it says how high it is. */
        const val FIRST_HEIGHT = 120

        /** So low, a card that says it is empty can still be found. */
        private const val MIN_HEIGHT = 44
    }
}

/** What a card is told about where it is shown. */
internal fun appCardContext(dark: Boolean, language: String, desktop: Boolean): JsonObject = JsonObject(
    mapOf(
        "theme" to JsonPrimitive(if (dark) "dark" else "light"),
        "displayMode" to JsonPrimitive("inline"),
        "availableDisplayModes" to JsonArray(listOf(JsonPrimitive("inline"))),
        "containerDimensions" to JsonObject(mapOf("maxHeight" to JsonPrimitive(RunningCard.APP_CARD_MAX_HEIGHT))),
        "locale" to JsonPrimitive(language),
        "timeZone" to JsonPrimitive(TimeZone.currentSystemDefault().id),
        "platform" to JsonPrimitive(if (desktop) "desktop" else "mobile"),
        "deviceCapabilities" to JsonObject(mapOf("touch" to JsonPrimitive(!desktop), "hover" to JsonPrimitive(desktop))),
    ),
)

/** The name of the server at [address]. */
internal fun serverHost(address: String): String? = runCatching { Url(address).host }.getOrNull()?.ifEmpty { null }
