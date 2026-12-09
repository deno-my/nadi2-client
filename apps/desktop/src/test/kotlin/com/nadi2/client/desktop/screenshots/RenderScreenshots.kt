package com.nadi2.client.desktop.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.api.app.Nadi2AppApi
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.chats.ChatListStore
import com.nadi2.client.desktop.fake.FakeNadi2Server
import com.nadi2.client.ui.ChatListPane
import com.nadi2.client.ui.HomeScreen
import com.nadi2.client.ui.SignInScreen
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.jetbrains.skia.EncodedImageFormat
import java.io.File

/**
 * Renders the shared screens offscreen and writes PNGs. Everything runs against [FakeNadi2Server], an
 * in-memory server on a Ktor MockEngine, so no network and no real account is involved. Test scope only.
 *
 * Usage: `./gradlew :apps:desktop:renderScreenshots`, or run main with the output folder as argument.
 */
fun main(args: Array<String>) {
    System.setProperty("java.awt.headless", "true")
    val out = File(args.firstOrNull() ?: "build/screenshots").also { it.mkdirs() }
    val density = Density(2f)

    // 1. Sign-in, light, phone.
    render(out, "signin-light.png", 390, 844, density, dark = false, ready = { server.capabilitiesServed.get() > 0 }) {
        val session = server.session(signedIn = false)
        SignInScreen(session, session.config, browserSignInAvailable = true)
    }

    // 2 and 3. The chat list on its own, narrow, light and dark.
    for (dark in listOf(false, true)) {
        val name = if (dark) "chatlist-phone-dark.png" else "chatlist-phone-light.png"
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val store = ChatListStore(Nadi2AppApi(AppApiTransport(FakeNadi2Server.CONFIG, { FakeNadi2Server.TOKEN }, engine = server.engine())), scope)
        store.start()
        render(out, name, 390, 844, density, dark = dark, ready = { server.live.get() > 0 && server.spacesServed.get() > 0 }) {
            ChatListPane(store, openMenu = {}, wide = false)
        }
        store.stop()
        scope.cancel()
    }

    // 4. The menu shell open on a phone: the real home screen, with the menu button pressed.
    render(
        out, "menu-phone-light.png", 390, 844, density, dark = false,
        ready = { server.live.get() > 0 && server.spacesServed.get() > 0 },
        interact = { scene ->
            val button = Offset(
                (Nadi2Spacing.xs + Nadi2Layout.touchTarget / 2).value * density.density,
                ((Nadi2Layout.touchTarget + Nadi2Spacing.sm) / 2).value * density.density,
            )
            scene.click(button)
            scene.settle(millis = 700)
        },
    ) { HomeContent() }

    // 5. The wide layout: sidebar list next to the empty chat area.
    render(out, "home-mac-light.png", 1280, 800, density, dark = false, ready = { server.live.get() > 0 && server.spacesServed.get() > 0 }) {
        HomeContent()
    }

    println("Wrote screenshots to ${out.absolutePath}")
}

/** The fake server of the run. Each shot resets its counters before it renders. */
private val server = FakeNadi2Server()

@androidx.compose.runtime.Composable
private fun HomeContent() {
    val session = androidx.compose.runtime.remember { server.session(signedIn = true) }
    val signedIn = session.state.value as SessionState.SignedIn
    HomeScreen(session, signedIn)
}

private fun render(
    out: File,
    name: String,
    widthDp: Int,
    heightDp: Int,
    density: Density,
    dark: Boolean,
    ready: () -> Boolean,
    interact: (ImageComposeScene) -> Unit = {},
    content: @androidx.compose.runtime.Composable () -> Unit,
) {
    server.reset()
    val scene = ImageComposeScene(
        width = (widthDp * density.density).toInt(),
        height = (heightDp * density.density).toInt(),
        density = density,
    ) {
        Nadi2Theme(darkTheme = dark) {
            Box(Modifier.fillMaxSize().background(Nadi2Theme.colors.background)) { content() }
        }
    }
    try {
        // Wait for the fake server to answer, then give the UI a moment to settle.
        scene.settle(millis = 200)
        val deadline = System.currentTimeMillis() + 15_000
        while (!ready()) {
            check(System.currentTimeMillis() < deadline) { "$name: the fake server was not asked in time" }
            scene.settle(millis = 50)
        }
        scene.settle(millis = 600)
        interact(scene)
        val image = scene.render(scene.clock)
        val bytes = image.encodeToData(EncodedImageFormat.PNG)!!.bytes
        File(out, name).writeBytes(bytes)
        println("  $name  ${image.width}x${image.height}px  ${bytes.size / 1024} KiB")
    } finally {
        scene.close()
    }
}

// The scene is driven by hand: each render gets the current time, so animations advance in real time.
private val ImageComposeScene.clock: Long get() = System.nanoTime()

private fun ImageComposeScene.settle(millis: Long) {
    val end = System.currentTimeMillis() + millis
    while (System.currentTimeMillis() < end) {
        render(clock)
        Thread.sleep(16)
    }
}

private fun ImageComposeScene.click(at: Offset) {
    val primary = PointerButtons(isPrimaryPressed = true)
    sendPointerEvent(PointerEventType.Move, at)
    render(clock)
    sendPointerEvent(PointerEventType.Press, at, buttons = primary)
    render(clock)
    sendPointerEvent(PointerEventType.Release, at)
    render(clock)
}
