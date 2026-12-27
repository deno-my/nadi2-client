package com.nadi2.client.desktop.screenshots

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.renderComposeScene
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.nadi2.client.data.computer.BotComputerState
import com.nadi2.client.data.computer.ComputerPermission
import com.nadi2.client.data.computers.ScreenPageState
import com.nadi2.client.desktop.fake.FakeBots
import com.nadi2.client.desktop.fake.FakeNadi2Server
import com.nadi2.client.ui.Destination
import com.nadi2.client.ui.HomeStart
import com.nadi2.client.ui.computers.LocalScreenDrawing
import com.nadi2.client.ui.computers.ScreenFrame
import java.util.Base64
import org.jetbrains.skia.EncodedImageFormat

/** One picture of [botComputerShots]. */
internal class BotComputerShot(val name: String, val malay: Boolean, val setup: () -> Unit, val interact: (ImageComposeScene) -> Unit, val content: @Composable () -> Unit)

/**
 * A bot's computer: beside the chat and over the window on a Mac, a page on an iPhone, and Settings,
 * Computers. The live screen itself is a web page, so [PretendScreen] stands in for it.
 */
internal fun botComputerShots(
    server: FakeNadi2Server,
    phone: Boolean,
    dark: Boolean,
    home: @Composable (HomeStart, Destination) -> Unit,
    shot: (BotComputerShot) -> Unit,
) {
    var page = ScreenPage.HOTELS
    fun picture(
        name: String,
        first: Boolean = false,
        /** In both languages, in light and in dark. */
        everyLook: Boolean = false,
        working: Boolean = true,
        asks: Boolean = false,
        setup: () -> Unit = {},
        start: HomeStart = HomeStart(chatWithBot = FakeBots.TRAVEL, profileOfBot = if (phone) FakeBots.TRAVEL else null),
        destination: Destination = Destination.CHATS,
        interact: (ImageComposeScene, say: (String, String) -> String) -> Unit = { _, _ -> },
    ) {
        fun one(ms: Boolean) = shot(
            BotComputerShot(
                if (ms) "n3-$name-malay" else "n3-$name", ms,
                setup = {
                    page = if (asks) ScreenPage.SIGN_IN else ScreenPage.HOTELS
                    server.computers.shown = true
                    server.computers.picture = hotels
                    server.computers.asks = asks
                    server.thread = hotelThread(ms, asks)
                    if (working) server.working = setOf(FakeBots.TRAVEL)
                    setup()
                },
                interact = { scene ->
                    scene.settle(millis = 1_200)
                    interact(scene) { en, malay -> if (ms) malay else en }
                    scene.settle(millis = 900)
                },
            ) {
                CompositionLocalProvider(LocalScreenDrawing provides { frame, modifier -> Drawn(frame, page, modifier) }) { home(start, destination) }
            },
        )
        if (!dark || first || everyLook) one(ms = false)
        if (!dark && first || everyLook) one(ms = true)
    }

    /** Opens the computer: by the button at the chat's name, or by its row in the profile. */
    fun ImageComposeScene.openIt(say: (String, String) -> String) {
        if (phone) {
            reveal(say("Bot’s computer", "Komputer bot"))
            click(nodes().last { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == say("Bot’s computer", "Komputer bot") } }.boundsInRoot.center)
        } else {
            pressNamed(say("Bot’s computer", "Komputer bot"))
        }
        settle(millis = 1_300)
    }

    picture("1a-computer", first = true) { scene, say -> scene.openIt(say) }
    if (phone) picture("1c-computer-in-profile") { scene, say -> scene.reveal(say("Bot’s computer", "Komputer bot")) }
    else picture("1b-computer-full-window") { scene, say ->
        scene.openIt(say)
        scene.pressNamed("Full window")
    }
    picture("1e-computer-in-control", working = false, asks = true) { scene, say ->
        scene.openIt(say)
        if (!phone) scene.pressNamed("Full window")
        scene.press("Take control")
        scene.settle(millis = 900)
    }
    picture("1e2-computer-in-control-not-asked", working = false) { scene, say ->
        scene.openIt(say)
        scene.press("Take control")
        scene.settle(millis = 900)
    }
    picture("1f-computer-starting", setup = { server.computers.state = "booting" }) { scene, say -> scene.openIt(say) }
    picture("1g-computer-stopped", working = false, setup = { server.computers.state = "stopped" }) { scene, say -> scene.openIt(say) }
    picture("1h-computer-disk-nearly-full", setup = { server.computers.diskFull = 92 }) { scene, say -> scene.openIt(say) }
    picture("1i-computer-menu", first = !phone) { scene, say ->
        scene.openIt(say)
        if (!phone) scene.pressNamed(say("More for this computer", "Lagi untuk komputer ini"))
        scene.press(say("Keep awake", "Kekal berjaga"))
    }
    picture("1j-force-restart") { scene, say ->
        scene.openIt(say)
        if (!phone) scene.pressNamed("More for this computer")
        scene.press(if (phone) "Force restart" else "Force restart…")
    }
    picture("1k-restore-last-save") { scene, say ->
        scene.openIt(say)
        if (!phone) scene.pressNamed("More for this computer")
        scene.press(if (phone) "Restore last save" else "Restore last save…")
    }

    // A computer of its own, from the bot's profile
    val profile = HomeStart(chatWithBot = FakeBots.WRITER, profileOfBot = FakeBots.WRITER)
    picture("1l-own-computer", first = true, working = false, start = profile, setup = { server.thread = null }) { scene, say ->
        scene.press(say("Give its own…", "Beri sendiri…"))
    }

    // 2. Settings, Computers
    fun settings(name: String, first: Boolean = false, everyLook: Boolean = false, setup: () -> Unit = {}, interact: (ImageComposeScene, (String, String) -> String) -> Unit = { _, _ -> }) = picture(name, first, everyLook, working = false, setup = setup, start = HomeStart(), destination = Destination.SETTINGS) { scene, say ->
        scene.press(say("Computers", "Komputer"))
        scene.settle(millis = 700)
        interact(scene, say)
    }
    settings("2a-settings-computers", first = true)
    if (!phone) settings("2a2-settings-computers-end") { scene, _ -> scene.reveal("Your computers") }
    val three = { server.computers.threeDevices = true }
    settings("2g-settings-default-star", first = true, setup = three) { scene, say -> scene.reveal(say("Your computers", "Komputer anda")) }
    if (!phone) settings("2h-settings-make-default", first = true, setup = three) { scene, say ->
        scene.reveal(say("Your computers", "Komputer anda"))
        scene.pointAtNamed(say("Make default Office iMac", "Jadikan Office iMac lalai"))
    }
    val access = { scene: ImageComposeScene, say: (String, String) -> String -> if (phone) scene.press("Aina’s MacBook Pro") else scene.pressNth(say("Bot access", "Akses bot"), 0) }
    settings("2b-settings-bot-access", first = true, interact = access)
    settings("2c-settings-bot-access-changed") { scene, say ->
        access(scene, say)
        scene.press("Always ask")
        scene.press("Never allow")
    }
    settings("2d-settings-remove") { scene, say ->
        if (phone) {
            access(scene, say)
            scene.press("Remove this computer")
        } else {
            scene.pressNamed("More for Studio Mac mini")
            scene.press("Remove…")
        }
    }
    val size = { scene: ImageComposeScene, say: (String, String) -> String ->
        if (phone) scene.press(say("Team Computer", "Komputer Pasukan")) else scene.pressNamed(say("More for Team Computer", "Lagi untuk Komputer Pasukan"))
        scene.press(say("Change size…", "Tukar saiz…"))
    }
    settings("2e-settings-cloud-size", everyLook = true, interact = size)
    settings("2e2-settings-cloud-size-no-promo", everyLook = true, setup = { server.computers.promo = false }, interact = size)
    if (phone) settings("2f-settings-cloud-computer") { scene, _ -> scene.press("Team Computer") }
}

/** This Mac with everything allowed, as in the mockup of Settings, Computers. */
internal fun readyComputer() = shownComputer(BotComputerState(on = true, connected = true, allowed = ComputerPermission.entries.toSet()))

/** [PretendScreen] in the place of the live screen, close up when the page asks for that. */
@Composable
internal fun Drawn(frame: ScreenFrame, page: ScreenPage, modifier: Modifier) {
    LaunchedEffect(frame) { frame.onSay(ScreenPageState.CONNECTED) }
    BoxWithConstraints(modifier.clipToBounds(), contentAlignment = Alignment.Center) {
        val width = maxWidth * frame.scale
        PretendScreen(Modifier.requiredSize(width, width / SCREEN_SHAPE), page)
    }
}

private const val SCREEN_SHAPE = 1.6f

private fun ImageComposeScene.pressNth(text: String, index: Int) {
    nodes().filter { n -> SemanticsActions.OnClick in n.config && (n.config.getOrNull(SemanticsProperties.Text).orEmpty() + n.children.flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }).any { it.text == text } }[index]
        .config[SemanticsActions.OnClick].action?.invoke()
    settle(millis = 700)
}

/** Rests the pointer on the button whose name for screen readers is [name], until its tooltip shows. */
private fun ImageComposeScene.pointAtNamed(name: String) {
    val at = nodes().last { n -> name in n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }.boundsInRoot.center
    sendPointerEvent(PointerEventType.Move, at)
    settle(millis = 1_200)
}

/** What the server's picture of the screen shows. */
private val hotels: String by lazy {
    val png = renderComposeScene(1280, 800) { PretendScreen() }.encodeToData(EncodedImageFormat.PNG)!!.bytes
    "data:image/png;base64," + Base64.getEncoder().encodeToString(png)
}

private fun hotelThread(ms: Boolean, asks: Boolean) = CardScreen(
    FakeBots.TRAVEL, if (ms) "Cari hotel di George Town untuk dua malam, bawah RM 400 semalam." else "Find a hotel in George Town for two nights, under RM 400 a night.",
    listOf(
        said(if (ms) "Baik. Saya buka laman hotel pada komputer saya dan bandingkan harganya." else "Sure. I am opening a hotel site on my computer to compare the prices."),
        if (asks) """{"kind":"computer","text":"${if (ms) "Log masuk ke Penang Hotels, kemudian tekan Saya sudah siap." else "Sign in to Penang Hotels, then press I’m done."}","state":"Needs you"}"""
        else said(if (ms) "Saya jumpa tiga yang dekat dengan jeti." else "I found three that are close to the jetty."),
    ),
    status = if (asks) "waiting_takeover" else null,
).json()
