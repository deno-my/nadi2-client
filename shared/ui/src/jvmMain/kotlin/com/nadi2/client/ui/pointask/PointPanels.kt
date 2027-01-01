package com.nadi2.client.ui.pointask

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.awt.awtEventOrNull
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.AppInfo
import com.nadi2.client.data.point.PointWords
import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.data.point.ScreenPlace
import com.nadi2.client.data.settings.AppSettingsStore
import com.nadi2.client.ui.ProvideAppLanguage
import com.nadi2.client.ui.files.MacSharePicker
import com.nadi2.client.ui.files.NSRect
import com.nadi2.client.ui.files.isDeviceInDarkTheme
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.pointask_area
import com.nadi2.client.ui.resources.pointask_screen
import com.nadi2.client.ui.speech.Dictation
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import com.sun.jna.Pointer
import java.awt.Dimension
import java.awt.GraphicsConfiguration
import java.awt.GraphicsEnvironment
import java.awt.Point
import java.awt.Rectangle
import java.awt.Toolkit
import java.awt.Window
import java.awt.event.FocusEvent
import java.awt.event.KeyEvent
import java.awt.event.WindowEvent
import java.awt.image.BufferedImage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.skia.Image

/**
 * A clear window over each screen that takes the mouse and the keyboard while the app behind stays the one in
 * front. Java makes such a window, a panel that does not activate its app, for the type `POPUP`; a test holds it
 * to that. The windows are made ahead and kept, so an opening is quick. [onKey] has the keys first, and [content]
 * draws the window over one screen.
 */
@OptIn(ExperimentalComposeUiApi::class)
internal class ClearPanels(private val keys: KeyGuard, private val onKey: (KeyEvent) -> Boolean, private val content: @Composable (screen: ScreenBox) -> Unit) {
    private class Panel(val window: ComposeWindow, val screen: ScreenBox)

    private var panels = emptyList<Panel>()
    private var keyboard: Panel? = null

    /** The screen with the keyboard, also while the pointer is on none: what the person writes in has to be there. */
    var at: ScreenBox? by mutableStateOf(null)
        private set

    /** Changes each time they are shown or closed, so that [makeWay] brings back only what is still wanted. */
    private var turn = 0

    fun prepare() {
        if (!changed()) return
        panels.forEach { it.window.dispose() }
        panels = screens().map(::panel)
    }

    /** Shows them, with the keyboard on the one at [pointer], and answers their window numbers. */
    suspend fun open(pointer: ScreenPlace?): List<Long> {
        prepare()
        turn++
        return show(pointer?.let(::panelAt) ?: panels.first())
    }

    private suspend fun show(first: Panel): List<Long> {
        keys.keep { it.keptFromApp }
        at = first.screen
        for (panel in panels) {
            panel.window.isAutoRequestFocus = panel === first
            panel.window.isVisible = true
        }
        val numbers = onMain {
            // Java sets the level each time it shows a window, so this comes after.
            panels.map { it.window.native }.onEach { overEverything(it, clearParts = true) }.map { number(send(it, "windowNumber")) }
        }
        takeKeyboard(first)
        return numbers.orEmpty()
    }

    fun pointerAt(place: ScreenPlace) {
        val panel = panelAt(place) ?: return
        if (panel !== keyboard) takeKeyboard(panel)
    }

    /** [place], or the nearest to it on [screen] when it is on none, as at the end of a drag over the edge. */
    fun inSight(place: ScreenPlace, screen: ScreenBox): ScreenPlace = if (panelAt(place) != null) place else {
        ScreenPlace(place.x.coerceIn(screen.x.toDouble(), screen.x + screen.width - 1.0), place.y.coerceIn(screen.y.toDouble(), screen.y + screen.height - 1.0))
    }

    fun changed() = panels.map { it.screen } != screens().map { it.bounds.toScreenBox() }

    /** Leaves the screen, as they are over all of it, until [Way.back]. */
    suspend fun makeWay(): Way? {
        val first = keyboard ?: return null
        val now = ++turn
        keys.keep(null)
        val way = Way(hadKeyboard = true) { if (turn == now) show(first) }
        way.unlessItFails { panels.forEach { it.window.leaveNow() } }
        return way
    }

    /** Under what the system asks the person meanwhile, or over all of it again. */
    suspend fun goUnder(under: Boolean) {
        val before = turn
        onMain { panels.forEach { it.window.native.goUnder(under) } }
        // The system's question had the keyboard.
        if (!under && turn == before) keyboard?.takeIf { it.window.isVisible }?.let(::takeKeyboard)
    }

    fun close() {
        turn++
        keys.keep(null)
        keyboard = null
        panels.forEach { it.window.leaveScreen() }
    }

    private fun panelAt(place: ScreenPlace) = panels.firstOrNull { place in it.screen }

    private fun panel(screen: GraphicsConfiguration): Panel {
        val box = screen.bounds.toScreenBox()
        return Panel(pointWindow(screen, onKey = onKey) { content(box) }, box)
    }

    private fun takeKeyboard(panel: Panel) {
        keyboard?.window?.loseKeyboard()
        keyboard = panel
        at = panel.screen
        panel.window.takeKeyboard()
    }
}

/** A panel that made way for a bot. [back] puts it where it was, with the keyboard if it is told so, unless it was closed or shown again since. */
internal class Way(val hadKeyboard: Boolean, val back: suspend (withKeyboard: Boolean) -> Unit) {
    /** Does [leave], and is back when that fails or is stopped halfway. */
    suspend fun unlessItFails(leave: suspend () -> Unit) = try {
        leave()
    } catch (e: Throwable) {
        withContext(NonCancellable) { back(hadKeyboard) }
        throw e
    }
}

/** The icons of the apps that are pointed at, each read once. */
internal class AppIcons {
    private val icons = mutableMapOf<Long, ImageBitmap?>()

    suspend fun of(processId: Long): ImageBitmap? = icons.getOrPut(processId) {
        onMain { iconPng(processId) }?.let { runCatching { Image.makeFromEncoded(it).toComposeImageBitmap() }.getOrNull() }
    }

    fun clear() = icons.clear()
}

/** The windows of [ClearPanels] with the layer of Point and Ask in them. */
internal class PointPanels(private val settings: AppSettingsStore, keys: KeyGuard) : PointScreens {
    private val panels = ClearPanels(keys, onKey = { event -> view?.press(event) == true }) { screen -> view?.let { Layer(it, screen) } }
    private var view by mutableStateOf<PointView?>(null)
    private val icons = AppIcons()

    override fun prepare() = panels.prepare()

    override suspend fun open(view: PointView): List<Long> {
        panels.prepare()
        this.view = view
        return panels.open(view.pointer)
    }

    override fun pointerAt(place: ScreenPlace) = panels.pointerAt(place)

    override fun changed() = panels.changed()

    override suspend fun makeWay(): Way? = panels.makeWay()

    override fun close() {
        view = null
        icons.clear()
        panels.close()
    }

    @Composable
    private fun Layer(view: PointView, screen: ScreenBox) {
        val chosen by settings.settings.collectAsState()
        val state by view.pointing.state.collectAsState()
        val here by remember(view) { derivedStateOf { panels.at == screen } }
        val density = LocalDensity.current
        val mouse = remember(view, density) {
            fun placeOf(at: Offset) = panels.inSight(ScreenPlace(screen.x + (at.x / density.density).toDouble(), screen.y + (at.y / density.density).toDouble()), screen)
            val pointing = view.pointing
            PointMouse({ at, more -> pointing.click(placeOf(at), more) }, { from, to -> pointing.drag(placeOf(from), placeOf(to)) }, { at, more -> pointing.drop(placeOf(at), more) }, pointing::letGo)
        }
        val need = remember(view) { PictureNeed(systemVersion, view.openSettings, view.pointing::leaveNote) }
        if (here) LetsSystemAsk(view.box.writing, panels::goUnder)
        ProvideAppLanguage(chosen.language.tag) {
            val words = PointWords(stringResource(Res.string.pointask_area), stringResource(Res.string.pointask_screen))
            SideEffect { view.words = words }
            Nadi2Theme(darkTheme = chosen.appearance.isDark(isDeviceInDarkTheme()), formFactor = Nadi2FormFactor.DESKTOP) {
                Box(Modifier.fillMaxSize().then(if (view.box.writing.open) Modifier else Modifier.pointerHoverIcon(noCursor).onPick(mouse))) {
                    PointLayer(state, screen, pointer = { view.pointer?.takeIf { it in screen }?.let { DpOffset((it.x - screen.x).dp, (it.y - screen.y).dp) } }, here, view.manyBots, icons::of, view.box, need)
                }
            }
        }
    }
}

/** Has the window [goUnder] what the system may ask about the microphone, which takes longer than to open it. */
@Composable
internal fun LetsSystemAsk(writing: PointWriting, goUnder: suspend (Boolean) -> Unit) {
    val voice = writing.voice ?: return
    val asked by voice.consent.questions.collectAsState()
    val starting = voice.dictation.status == Dictation.Status.STARTING && asked.isEmpty()
    LaunchedEffect(starting) {
        if (!starting) return@LaunchedEffect
        delay(ASKED_MILLIS)
        try {
            goUnder(true)
            awaitCancellation()
        } finally {
            withContext(NonCancellable) { goUnder(false) }
        }
    }
}

private const val ASKED_MILLIS = 600L
private const val MAIN_MILLIS = 1_000L

internal val systemVersion = System.getProperty("os.version").substringBefore('.').toIntOrNull() ?: 0

/** For where the bot's own pointer is drawn. */
internal val noCursor by lazy { PointerIcon(Toolkit.getDefaultToolkit().createCustomCursor(BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB), Point(0, 0), "none")) }

/** What [work] answers on AppKit's thread; null when it fails or takes too long. */
internal suspend fun <T : Any> onMain(work: () -> T?): T? = withTimeoutOrNull(MAIN_MILLIS) {
    val answer = CompletableDeferred<T?>()
    if (!MacSharePicker.runOnMain { answer.complete(runCatching(work).getOrNull()) }) return@withTimeoutOrNull null
    answer.await()
}

internal fun screens(): List<GraphicsConfiguration> = GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices.map { it.defaultConfiguration }

internal fun Rectangle.toScreenBox() = ScreenBox(x, y, width, height)

/**
 * A clear window with a panel's manners over all of [screen], or as large as [size], not shown yet. [onKey] has the
 * keys before what is drawn in it, and [onKeyLeft] those that nothing there took.
 */
@OptIn(ExperimentalComposeUiApi::class)
internal fun pointWindow(screen: GraphicsConfiguration, size: Dimension? = null, onKey: (KeyEvent) -> Boolean = { false }, onKeyLeft: (KeyEvent) -> Boolean = { false }, content: @Composable () -> Unit) = ComposeWindow(screen).apply {
    // Before it is made, as it decides what Java makes.
    type = Window.Type.POPUP
    title = AppInfo.NAME
    isUndecorated = true
    isTransparent = true
    isResizable = false
    isAlwaysOnTop = true
    preferredSize = size ?: screen.bounds.size
    setContent(onPreviewKeyEvent = { event -> event.awtEventOrNull?.let(onKey) == true }, onKeyEvent = { event -> event.awtEventOrNull?.let(onKeyLeft) == true }) { content() }
    pack()
    if (size == null) bounds = screen.bounds
}

/** Has the keyboard go to it and, as Java takes no notice of that while its app is not the active one, tells it so. */
internal fun ComposeWindow.takeKeyboard() {
    MacSharePicker.runOnMain { send(native, "makeKeyWindow") }
    val content = mostRecentFocusOwner?.takeIf { it !== this } ?: focusTraversalPolicy.getDefaultComponent(this)
    dispatchEvent(WindowEvent(this, WindowEvent.WINDOW_GAINED_FOCUS))
    // Java refuses any other cause here.
    content?.requestFocus(FocusEvent.Cause.MOUSE_EVENT)
}

/** Whether macOS sends the keys to it. */
internal suspend fun ComposeWindow.hasKeyboard(): Boolean = isVisible && onMain { native.isKey() } == true

/** AppKit's thread. */
internal fun Pointer.isKey(): Boolean = number(send(this, "isKeyWindow")) and 0xFF != 0L

private fun ComposeWindow.loseKeyboard() {
    if (isFocused) dispatchEvent(WindowEvent(this, WindowEvent.WINDOW_LOST_FOCUS))
}

/** Takes it off the screen. What it draws by then is what it begins with the next time. */
@OptIn(ExperimentalComposeUiApi::class)
internal fun ComposeWindow.leaveScreen() {
    loseKeyboard()
    renderImmediately()
    isVisible = false
}

/**
 * [leaveScreen], and returns once AppKit has done it. Java only asks for it, and what [overEverything] asked for just
 * before goes another way and may come after, which would put the window back in front.
 */
internal suspend fun ComposeWindow.leaveNow() {
    leaveScreen()
    val native = native
    onMain {
        send(native, "orderOut:", null)
    }
}

/** Its window on the Mac. */
internal val ComposeWindow.native: Pointer get() = Pointer(windowHandle)

/** Above the menu bar and full screen apps, on every desktop, with the clicks on its [clearParts] too. AppKit's thread. */
internal fun overEverything(window: Pointer, clearParts: Boolean) {
    send(window, "setLevel:", Pointer(STATUS_LEVEL))
    send(window, "setCollectionBehavior:", Pointer(EVERYWHERE))
    if (clearParts) send(window, "setIgnoresMouseEvents:", false)
    send(window, "orderFrontRegardless")
}

/** Still over other apps, but [under] the system's own questions, or back over everything. AppKit's thread. */
internal fun Pointer.goUnder(under: Boolean) = send(this, "setLevel:", Pointer(if (under) FLOATING_LEVEL else STATUS_LEVEL))

/** The app's icon at twice [ICON_POINTS], as a PNG. AppKit's thread. */
private fun iconPng(processId: Long): ByteArray? {
    val app = send(cls("NSRunningApplication"), "runningApplicationWithProcessIdentifier:", Pointer(processId)) ?: return null
    val size = NSRect(0.0, 0.0, ICON_POINTS * 2, ICON_POINTS * 2).apply { write() }
    val picture = send(send(app, "icon"), "CGImageForProposedRect:context:hints:", size.pointer, null, null) ?: return null
    val bitmap = send(send(cls("NSBitmapImageRep"), "alloc"), "initWithCGImage:", picture) ?: return null
    val png = send(bitmap, "representationUsingType:properties:", Pointer(PNG), send(cls("NSDictionary"), "dictionary"))
    return png?.let { send(it, "bytes")?.getByteArray(0, number(send(it, "length")).toInt()) }.also { send(bitmap, "release") }
}

/** `NSStatusWindowLevel`. */
private const val STATUS_LEVEL = 25L

/** `NSFloatingWindowLevel`. */
private const val FLOATING_LEVEL = 3L

/** Can join all desktops, stationary, not in Command `, beside a full screen app. */
private const val EVERYWHERE = 0x151L
private const val ICON_POINTS = 18.0

/** `NSBitmapImageFileTypePNG`. */
private const val PNG = 4L
