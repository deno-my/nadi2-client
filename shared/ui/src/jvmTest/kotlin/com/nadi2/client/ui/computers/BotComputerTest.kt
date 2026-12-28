package com.nadi2.client.ui.computers

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.computers.ScreenPageState
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.data.prefs.LocalPreferences
import com.nadi2.client.ui.AppCommands
import com.nadi2.client.ui.FakeHome
import com.nadi2.client.ui.HomeStart
import com.nadi2.client.ui.ProvideAppLanguage
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.waitFor
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

/** The app with a made-up bot's computer in it. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
internal abstract class BotComputerTest {
    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    private val language = Locale.getDefault()

    @AfterTest
    fun resetMain() {
        Dispatchers.resetMain()
        // A test in Malay changes it for the ones after it.
        Locale.setDefault(language)
    }

    protected val base = "/bots/a/computer"

    /** How the made-up computer stands. */
    protected var state = "running"
    protected var held = false
    protected var asks = false
    protected var more = ""
    protected var busy: String? = null

    /** The server does not give control. */
    protected var refuses = false

    /** How wide the screen was each time it was placed. */
    protected val drawnWidths = CopyOnWriteArrayList<Int>()

    protected fun status() =
        """{"botId":"a","computerId":"c1","mode":"dedicated","kind":"k","state":"$state","controlHolder":"${if (held) "user" else "bot"}","controlBotId":null,"takeoverRequested":$asks,"screenAvailable":${state == "running"},"screenWidth":1280,"screenHeight":800,"homeRevision":null,"busyBotName":${busy?.let { "\"$it\"" }},"canUpdate":false,"terminalAvailable":true,"awakeUntil":null$more}"""

    protected fun server(without: Set<ServerRoute> = emptySet()) = FakeHome(without).apply {
        fun on(action: String, change: (String) -> Unit = {}) {
            answers["$base$action"] = { body ->
                change(body)
                200 to status()
            }
        }
        // The bot's profile, which has the way in on a phone.
        answer(
            "/bots/a",
            """{"id":"a","spaceId":"home","name":"Writer","title":"","description":"","instructions":"","color":"#2A92FE","pinned":false,"sectionId":null,"archivedAt":null,"unread":false,
                "parentBotId":null,"memoryScope":null,"threadId":"t","preview":"","status":"idle","updatedAt":"2026-12-10T08:15:00Z","createdAt":"2026-12-01T08:15:00Z","voiceId":null,"computerMode":"dedicated","canEdit":true,"autoSpeak":false,"notifyOnFinish":true,
                "modelProvider":null,"modelId":null,"thinkingLevel":null,"teamChatAmbientEnabled":false,"teamChatRules":"","webhookConfigured":false}""",
        )
        on("")
        on("/start") { state = "running" }
        on("/stop") { state = "stopped" }
        on("/keep-awake")
        on("/restart")
        on("/reset")
        answer("$base/heartbeat", OK)
        answers["$base/screen"] = { body -> 200 to """{"url":"https://example.test/novnc/session/${if ("\"viewOnly\":false" in body) "control" else "view"}/1.sealed/vnc.html"}""" }
        answers["$base/takeover"] = {
            if (!refuses) held = true
            if (refuses) 409 to """{"code":"CONFLICT","status":409,"message":"Someone else is in control"}""" else 200 to """{"leaseId":"l1","expiresAt":"2099-01-01T00:00:00.000Z"}"""
        }
        answers["$base/release"] = {
            held = false
            asks = false
            200 to OK
        }
        answers["$base/disk-warning/dismiss"] = {
            more = ""
            200 to OK
        }
    }

    protected fun FakeHome.openHome(form: Nadi2FormFactor, live: Boolean = true, size: DpSize = DpSize(1000.dp, 700.dp), preferences: LocalPreferences = InMemoryLocalPreferences(), commands: AppCommands = AppCommands(), malay: Boolean = false, start: HomeStart? = null, shown: String? = null, around: @Composable (@Composable () -> Unit) -> Unit = { it() }, test: ComposeUiTest.() -> Unit) = open(
        form,
        start = start ?: HomeStart(chatWithBot = "a", profileOfBot = if (form == Nadi2FormFactor.TOUCH) "a" else null),
        shown = shown ?: if (form == Nadi2FormFactor.TOUCH) "Bot’s computer" else "Here is the plan",
        size = size,
        preferences = preferences,
        commands = commands,
        around = { home ->
            val content: @Composable () -> Unit = { around { if (malay) ProvideAppLanguage("ms", home) else home() } }
            if (!live) content() else CompositionLocalProvider(
                LocalScreenDrawing provides { frame, modifier ->
                    LaunchedEffect(frame) { frame.onSay(ScreenPageState.CONNECTED) }
                    Box(modifier.onGloballyPositioned { drawnWidths += it.size.width }) { Text(if (frame.control) "screen to use" else "screen to see") }
                },
                content = content,
            )
        },
        test = test,
    )

    protected fun ComposeUiTest.openPanel() {
        waitFor("Bot’s computer")
        onNodeWithContentDescription("Bot’s computer").performClick()
        waitFor("Writer’s computer")
    }

    /** The chat with a card of the bot's that asks for the person. */
    protected fun FakeHome.asksInChat() {
        asks = true
        answer("/thread", FakeHome.thread("""{"kind":"text","text":"Here is the plan"},{"kind":"computer","text":"$REQUEST","state":"Needs you"}""").replace("\"activeRuns\":[]", """"activeRuns":[{"id":"r","botId":"a","userId":"me","threadId":"t","taskId":"k","status":"waiting_takeover","trigger":"user","createdAt":"2026-12-24T01:10:00.000Z"}]"""))
    }

    protected companion object {
        const val OK = """{"ok":true}"""
        const val REQUEST = "Sign in, please."
    }
}
