package com.nadi2.client.desktop.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.nadi2.client.desktop.fake.FakeBots
import com.nadi2.client.desktop.fake.FakeNadi2Server
import com.nadi2.client.desktop.fake.OffscreenWebs
import com.nadi2.client.ui.Destination
import com.nadi2.client.ui.HomeStart
import com.nadi2.client.ui.pages.LocalPageWeb
import com.nadi2.client.ui.pages.PagePaper

/** Stands for the system's printer, so the menu offers what it does. */
private object Printer : PagePaper {
    override val makesPdf = true

    override suspend fun pdf(): ByteArray? = null

    override fun print(name: String) = Unit
}

/** The page in the picture being made. */
private class ShownPage {
    var web: OffscreenWebs.TalkingPage? = null

    fun open(): OffscreenWebs.TalkingPage = checkNotNull(web) { "no page is open" }
}

/**
 * What is done with a page: sharing it (3a), comments (3b), what others shared (3c), quoting from
 * it (3d), its own buttons, a routine it asks for, a reply made into one, and sharing a pinned one
 * (4b). The page is drawn by the system's WebKit in the app's own frame, and pressed there.
 */
internal fun pageShots(
    server: FakeNadi2Server,
    phone: Boolean,
    dark: Boolean,
    home: @Composable (HomeStart, Destination) -> Unit,
    shot: (ChatFilesShot) -> Unit,
) {
    val webs = OffscreenWebs.shared ?: return

    fun picture(
        name: String,
        first: Boolean = false,
        malay: Boolean = first,
        setup: () -> Unit = {},
        start: HomeStart = HomeStart(chatWithBot = FakeBots.TRAVEL),
        destination: Destination = Destination.CHATS,
        opens: Boolean = true,
        pinned: Boolean = false,
        interact: (ImageComposeScene, ShownPage, say: (String, String) -> String) -> Unit = { _, _, _ -> },
    ) {
        fun one(ms: Boolean) {
            val shown = ShownPage()
            shot(
                ChatFilesShot(
                    if (ms) "n2-$name-malay" else "n2-$name", ms,
                    setup = {
                        server.chatFiles.shown = pinned
                        server.chatFiles.malay = ms
                        server.pages.malay = ms
                        server.thread = chat(ms)
                        setup()
                    },
                    interact = { scene ->
                        val say = { en: String, malay: String -> if (ms) malay else en }
                        scene.settle(millis = 900)
                        if (opens) {
                            scene.click(scene.words("Penang weekend").center)
                            scene.settle(millis = 1_200)
                            // The app answers what the page asked as it opened.
                            shown.open().turn(300)
                            scene.settle(millis = 500)
                            shown.open().turn()
                        }
                        interact(scene, shown, say)
                        shown.web?.turn()
                        scene.settle(millis = 700)
                    },
                ) {
                    CompositionLocalProvider(LocalPageWeb provides { html, modifier, bridge, onPaper ->
                        SideEffect { onPaper(Printer) }
                        webs.Page(html, modifier, bridge) { shown.web = it }
                    }) { home(start, destination) }
                },
            )
        }
        if (!dark || first) one(ms = false)
        if (!dark && malay) one(ms = true)
    }

    fun ImageComposeScene.share(say: (String, String) -> String) {
        if (phone) {
            pressNamed(say("More", "Lagi"))
            press(say("Share…", "Kongsi…"))
            // A finger leaves nothing shaded where it was.
            sendPointerEvent(PointerEventType.Move, Offset(4f, 4f))
        } else {
            pressNamed(say("Share page", "Kongsi halaman"))
        }
        settle(millis = 900)
    }

    // 3a. Who can open it
    picture("3a-share", first = true, setup = { server.pages.shareWithTwo() }) { scene, _, say -> scene.share(say) }
    picture("3a-share-only-you") { scene, _, say -> scene.share(say) }
    picture("3a-share-link", setup = { server.pages.visibility = "link" }) { scene, _, say -> scene.share(say) }
    picture("3a-more") { scene, _, _ -> scene.pressNamed("More") }

    // 3b. Comments
    val commented = { server.pages.commented = true }
    picture("3b-comments", first = true, setup = commented) { scene, shown, say ->
        scene.pressNamed(say("Comments", "Komen"))
        scene.settle(millis = 900)
        shown.open().turn(400)
    }
    fun ImageComposeScene.chooseSection(shown: ShownPage, say: (String, String) -> String) {
        pressNamed(say("Comments", "Komen"))
        // The page names its headings when asked, and the app hears it then.
        shown.open().turn(400)
        settle(millis = 900)
        press(say("Section", "Bahagian"))
    }
    picture("3b-section-choices", malay = true) { scene, shown, say -> scene.chooseSection(shown, say) }
    picture("3b-section-chosen", malay = true) { scene, shown, say ->
        scene.chooseSection(shown, say)
        scene.press(say("Saturday", "Sabtu"))
        scene.typeInto(say("Write a comment", "Tulis komen"), say("Can we start at 10?", "Boleh mula pukul 10?"))
    }
    picture("3b-no-sections", malay = true, setup = { server.pages.headings = false }) { scene, _, say ->
        scene.pressNamed(say("Comments", "Komen"))
        scene.settle(millis = 900)
    }
    picture("3b-new-version", setup = commented) { scene, _, say ->
        scene.pressNamed(say("Comments", "Komen"))
        scene.settle(millis = 900)
        scene.press("Preview")
        scene.settle(millis = 900)
    }

    // Who gets the page is asked before its bot changes it.
    picture("3b-sharing-ask", first = true, setup = {
        commented()
        server.voice.asks = true
    }) { scene, _, say ->
        scene.pressNamed(say("Comments", "Komen"))
        scene.settle(millis = 900)
        scene.press(say("Ask bot to revise", "Minta bot semak semula"))
        scene.settle(millis = 900)
        server.voice.reset()
    }

    // 3c. Shared with me, in Artifacts on a phone and a place of its own on a computer, where the first one opens
    fun ImageComposeScene.shared(say: (String, String) -> String) {
        if (phone) press(say("Shared with me", "Dikongsi"))
        settle(millis = 1_500)
    }
    val artifacts = if (phone) Destination.ARTIFACTS else Destination.SHARED_PAGES
    picture("3c-shared-with-me", first = true, start = HomeStart(), destination = artifacts, opens = false) { scene, _, say -> scene.shared(say) }
    if (phone) picture("3c-shared-page", start = HomeStart(), destination = artifacts, opens = false) { scene, _, say ->
        scene.shared(say)
        scene.click(scene.words("Kitchen plan").center)
        scene.settle(millis = 1_500)
    }

    // 3d. Quoting from it
    fun quote(web: OffscreenWebs.TalkingPage, say: (String, String) -> String): Pair<Float, Float> {
        web.inside("document.querySelector('main').children[4].scrollIntoView({ block: 'center' }); 1")
        return web.select(say("Walk along Armenian Street", "Berjalan di Armenian Street"))
    }
    picture("3d-quote", first = true) { _, shown, say -> quote(shown.open(), say) }
    picture("3d-quote-in-message-box") { scene, shown, say ->
        val (x, top) = quote(shown.open(), say)
        shown.open().turn()
        shown.open().press(x - 45, top - 22)
        shown.open().turn()
        scene.settle(millis = 700)
    }

    // 14. A live value, ticks and buttons
    val toolsInSight = "document.getElementById('todo').scrollIntoView({ block: 'end' }); 1"
    picture("14-page-buttons", first = true) { _, shown, _ -> shown.open().inside(toolsInSight) }
    picture("14-page-reply") { scene, shown, _ ->
        shown.open().inside(toolsInSight)
        shown.open().press("Move it a week")
        shown.open().turn()
        scene.settle(millis = 700)
        if (phone) scene.pressNamed("Close page")
    }

    // 15. A routine its button runs
    picture("15-run-routine", first = true) { scene, shown, say ->
        shown.open().inside(toolsInSight)
        shown.open().press(say("Check the weather now", "Semak cuaca sekarang"))
        shown.open().turn()
        scene.settle(millis = 900)
    }

    // 13. A reply made into a page
    picture("13-reply-menu", first = true, opens = false) { scene, _, say -> scene.openMenuAt(scene.words(say("The page is ready", "Halaman sudah siap")).center, phone) }
    picture("13-reply-question", opens = false) { scene, _, _ ->
        scene.openMenuAt(scene.words("The page is ready").center, phone)
        scene.press("Share as page")
        scene.settle(millis = 700)
    }

    // 4b. Share in the menu of a pinned page
    val list = HomeStart(chatWithBot = if (phone) null else FakeBots.TRAVEL)
    picture("4b-pinned-menu", first = true, start = list, opens = false, pinned = true) { scene, _, _ -> scene.openMenuAt(scene.words("Weekly plan").let { Offset(it.left + 120f, it.center.y) }, phone) }
    picture("4b-pinned-share", start = list, opens = false, pinned = true) { scene, _, _ ->
        scene.openMenuAt(scene.words("Weekly plan").let { Offset(it.left + 120f, it.center.y) }, phone)
        scene.press("Share…")
        scene.settle(millis = 900)
    }
}

/** The chat list makes room for a page beside the chat: closed, open and with the list brought back, and a window with room for all three. */
internal fun pageRoomShots(server: FakeNadi2Server, dark: Boolean, home: @Composable (HomeStart) -> Unit, shot: (ComputerPanelShot) -> Unit) {
    val webs = OffscreenWebs.shared ?: return

    fun picture(name: String, window: Pair<Int, Int> = 1280 to 800, opens: Boolean = true, interact: (ImageComposeScene) -> Unit = {}) {
        val shown = ShownPage()
        shot(
            ComputerPanelShot(
                "page-room-$name", malay = false, window,
                setup = { server.thread = chat(ms = false) },
                interact = { scene ->
                    scene.settle(millis = 900)
                    if (opens) {
                        scene.click(scene.words("Penang weekend").center)
                        scene.settle(millis = 1_500)
                    }
                    interact(scene)
                    scene.settle(millis = 700)
                    shown.web?.turn()
                    scene.settle(millis = 700)
                },
            ) {
                CompositionLocalProvider(LocalPageWeb provides { html, modifier, bridge, onPaper ->
                    SideEffect { onPaper(Printer) }
                    webs.Page(html, modifier, bridge) { shown.web = it }
                }) { home(HomeStart(chatWithBot = FakeBots.TRAVEL)) }
            },
        )
    }
    picture("2-open")
    if (!dark) return
    picture("1-closed", opens = false)
    picture("3-list-brought-back") { it.pressNamed("Expand sidebar") }
    picture("4-wide-window", window = 1920 to 1050)
}

private fun chat(ms: Boolean) = CardScreen(
    FakeBots.TRAVEL, if (ms) "Letakkan rancangan itu pada halaman." else "Put the plan on a page.",
    listOf(said(if (ms) "Halaman sudah siap. Saya boleh ubah waktunya jika mahu." else "The page is ready. I can change the times if you like."), PAGE), status = null,
).json()

internal fun ImageComposeScene.words(text: String): Rect = nodes().first { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text.startsWith(text) } }.boundsInRoot
