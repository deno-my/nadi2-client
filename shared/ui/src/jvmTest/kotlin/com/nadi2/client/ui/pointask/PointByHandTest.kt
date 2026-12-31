package com.nadi2.client.ui.pointask

import com.nadi2.client.data.point.PointAnswer
import com.nadi2.client.data.point.PointBot
import com.nadi2.client.data.point.PointPicture
import com.nadi2.client.data.point.PointReader
import com.nadi2.client.data.point.PointRefusal
import com.nadi2.client.data.point.PointTaken
import com.nadi2.client.data.point.PointedAt
import com.nadi2.client.data.point.PointedElement
import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.data.point.ScreenPlace
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.data.settings.AppSettingsStore
import com.nadi2.client.ui.files.MacSharePicker
import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import java.awt.EventQueue
import java.awt.GraphicsEnvironment
import java.awt.Toolkit
import java.awt.Window
import java.awt.event.InputEvent
import java.awt.event.MouseEvent
import java.io.File
import javax.imageio.ImageIO
import javax.swing.SwingUtilities
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.Assume.assumeTrue

/**
 * Whether the question opens after an area was marked, in the real windows over the real screen. It covers the screen
 * for about 15 seconds, so it only runs when asked for: `NADI2_POINT_BY_HAND` is a folder for the pictures of the layer.
 * Over SSH it also needs `AWT_FORCE_HEADFUL=true`. The mouse and the keys go only to its own window, and what it points at is made up.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PointByHandTest {
    /** Java's drawing thread, as the app's main dispatcher is. These tests have none of their own. */
    private object DrawingThread : CoroutineDispatcher() {
        override fun isDispatchNeeded(context: CoroutineContext) = !EventQueue.isDispatchThread()
        override fun dispatch(context: CoroutineContext, block: Runnable) = EventQueue.invokeLater(block)
    }

    private class Case(val name: String, val area: ScreenBox, val refuse: PointRefusal? = null, val hangs: Boolean = false, val released: Boolean = true)

    private var place = ScreenPlace(0.0, 0.0)
    private var down = false
    private var now: Case? = null
    private var view: PointView? = null
    private var layers = emptyList<Long>()

    private val reader = object : PointReader {
        override suspend fun begin(): PointRefusal? = null
        override suspend fun at(place: ScreenPlace, layers: List<Long>) =
            PointAnswer.Seen(PointedAt(1, "Notes", "Plan", ScreenBox(0, 0, 5_000, 5_000), listOf(PointedElement("AXRow", "Milk", box = ScreenBox(300, 300, 400, 60)))))

        override suspend fun take(area: ScreenBox, layers: List<Long>): PointTaken {
            if (now!!.hangs) awaitCancellation()
            return now!!.refuse?.let(PointTaken::Refused) ?: PointTaken.Picture(PointPicture(pngOf(200, 100), 200, 100), "Notes", 1, "Plan")
        }

        override suspend fun restore() = Unit
        override suspend fun end() = Unit
    }

    private val answers = object : AnswerScreen {
        override fun prepare() = Unit
        override fun open(panel: AnswerPanel, about: ScreenBox) = Unit
        override fun hide() = Unit
        override fun show() = Unit
        override suspend fun hasKeyboard() = false
        override suspend fun isInTheWay(at: ScreenPlace?) = false
        override suspend fun makeWay(at: ScreenPlace?): Way? = null
        override fun stayInSight() = Unit
        override fun close() = Unit
    }

    @Test
    fun theQuestionOpensWhateverHappensToThePicture() {
        val folder = System.getenv("NADI2_POINT_BY_HAND")?.let(::File)
        assumeTrue(folder != null)
        assertTrue(MacSharePicker.available, "this needs a Mac")
        assertFalse(GraphicsEnvironment.isHeadless(), "this process has no desktop")
        folder!!.mkdirs()
        Dispatchers.setMain(DrawingThread)
        try {
            runBlocking { withContext(Dispatchers.Main) { markAreas(folder) } }
        } finally {
            EventQueue.invokeAndWait { Window.getWindows().forEach { it.dispose() } }
            Dispatchers.resetMain()
        }
    }

    private suspend fun markAreas(folder: File) {
        val screen = screens().first().bounds.toScreenBox()
        val (width, height) = screen.width to screen.height
        val panels = PointPanels(AppSettingsStore(InMemoryLocalPreferences(), "en"), CarbonKeys)
        val seen = object : PointScreens by panels {
            override suspend fun open(view: PointView): List<Long> {
                this@PointByHandTest.view = view
                return panels.open(view).also { layers = it }
            }
        }
        val pointing = MacPointing(
            CoroutineScope(SupervisorJob() + Dispatchers.Main), reader, MutableStateFlow(listOf(PointBot("a", "Shop helper", "s"))), seen, answers, { place }, { false },
            chats = { { null } }, faceOf = { null }, openApp = {}, openSettings = {}, missing = {}, held = { down },
        )
        val plain = ScreenBox(300, 250, 400, 200)
        for (case in listOf(
            Case("plain", plain),
            Case("large", ScreenBox(60, 60, width - 120, height - 120)),
            Case("full-screen", ScreenBox(0, 0, width - 1, height - 1)),
            Case("over-the-edge", ScreenBox(300, 250, width - 295, height - 245)),
            Case("low", ScreenBox(300, height - 200, 500, 180)),
            Case("hangs", plain, hangs = true),
            Case("failed", plain, refuse = PointRefusal.UNREADABLE),
            Case("failed-over-the-edge", ScreenBox(300, 250, width - 295, height - 245), refuse = PointRefusal.UNREADABLE),
            Case("not-allowed", plain, refuse = PointRefusal.NO_RECORDING),
            Case("release-not-seen", plain, released = false),
        )) {
            now = case
            place = ScreenPlace(case.area.x.toDouble(), case.area.y.toDouble())
            pointing.toggle()
            delay(400)
            mark(case)
            delay(600)
            val writing = view!!.box.writing
            val state = view!!.pointing.state.value
            assertTrue(writing.open, "${case.name}: the box is open")
            assertEquals(case.refuse, state.note?.why, case.name)
            assertEquals(case.hangs, state.taking != null, case.name)
            val picture = File(folder, "${case.name}.png")
            assertNotNull(pictureOfOwn(layers.first()), "macOS gives a picture of our own window").let(picture::writeBytes)
            // The outline is clear, and a label has less than half of this.
            assertTrue(ImageIO.read(picture).let { image -> (0 until image.height).sumOf { y -> (0 until image.width).count { x -> image.getRGB(x, y) ushr 24 == 0xFF } } } > SOLID, "${case.name}: the box is drawn")
            type(4, "h")
            type(34, "i")
            delay(200)
            assertEquals("hi", writing.text.text.toString(), "${case.name}: the box has the keyboard")
            type(53, "\u001b")
            delay(300)
            assertFalse(Window.getWindows().any { it.isVisible }, "${case.name}: Esc closes it")
        }
    }

    /** Java's own events: macOS knows that no button is really down, and Java would take that from it. */
    private suspend fun mark(case: Case) {
        val window = Window.getWindows().first { it.isVisible }
        val target = SwingUtilities.getDeepestComponentAt(window, 200, 200)
        fun mouse(id: Int, step: Int) {
            val (x, y) = case.area.x + case.area.width * step / STEPS to case.area.y + case.area.height * step / STEPS
            place = ScreenPlace(x.toDouble(), y.toDouble())
            val held = if (id == MouseEvent.MOUSE_RELEASED) 0 else InputEvent.BUTTON1_DOWN_MASK
            Toolkit.getDefaultToolkit().systemEventQueue.postEvent(MouseEvent(target, id, System.currentTimeMillis(), held, x, y, x, y, 1, false, if (id == MouseEvent.MOUSE_DRAGGED) MouseEvent.NOBUTTON else MouseEvent.BUTTON1))
        }
        down = true
        mouse(MouseEvent.MOUSE_PRESSED, 0)
        for (step in 1..STEPS) delay(16).also { mouse(MouseEvent.MOUSE_DRAGGED, step) }
        delay(16)
        down = false
        if (case.released) mouse(MouseEvent.MOUSE_RELEASED, STEPS)
    }

    @Structure.FieldOrder("x", "y")
    open class Place : Structure() {
        @JvmField var x = 0.0
        @JvmField var y = 0.0

        class Value : Place(), Structure.ByValue
    }

    @Structure.FieldOrder("x", "y", "width", "height")
    open class Area : Structure() {
        @JvmField var x = Double.POSITIVE_INFINITY
        @JvmField var y = Double.POSITIVE_INFINITY
        @JvmField var width = 0.0
        @JvmField var height = 0.0

        /** `CGRectNull`: all of the window. */
        class Value : Area(), Structure.ByValue
    }

    @Suppress("FunctionName")
    private interface Keys : Library {
        fun sel_registerName(name: String): Pointer
        fun objc_msgSend(receiver: Pointer?, selector: Pointer, type: Long, at: Place.Value, flags: Long, time: Double, window: Long, context: Pointer?, letters: Pointer?, plain: Pointer?, repeats: Byte, code: Short): Pointer?
        fun objc_msgSend(receiver: Pointer?, selector: Pointer, event: Pointer?, start: Byte): Pointer?
    }

    @Suppress("FunctionName")
    private interface Pictures : Library {
        fun CGWindowListCreateImage(area: Area.Value, which: Int, window: Int, how: Int): Pointer?
    }

    private val keys by lazy { Native.load("objc", Keys::class.java) }
    private val pictures by lazy { Native.load("CoreGraphics", Pictures::class.java) }

    /** Into this app's own queue, as macOS would put it there for the window with the keyboard. */
    private fun type(code: Int, letters: String) = MacSharePicker.runOnMain {
        val app = send(cls("NSApplication"), "sharedApplication")
        val window = number(send(send(app, "keyWindow"), "windowNumber"))
        val bytes = letters.encodeToByteArray()
        val text = send(cls("NSString"), "stringWithUTF8String:", Memory(bytes.size + 1L).apply { clear(); write(0, bytes, 0, bytes.size) })
        for (type in listOf(KEY_DOWN, KEY_UP)) {
            val event = keys.objc_msgSend(cls("NSEvent"), keys.sel_registerName("keyEventWithType:location:modifierFlags:timestamp:windowNumber:context:characters:charactersIgnoringModifiers:isARepeat:keyCode:"), type, Place.Value(), 0, 0.0, window, null, text, text, 0, code.toShort())
            keys.objc_msgSend(app, keys.sel_registerName("postEvent:atStart:"), event, 0)
        }
    }

    /** What macOS has of it, so also whether the newest frame got there. Our own window needs no permission. */
    private suspend fun pictureOfOwn(window: Long): ByteArray? = onMain {
        val image = pictures.CGWindowListCreateImage(Area.Value(), ONLY_THIS_WINDOW, window.toInt(), WITHOUT_FRAME) ?: return@onMain null
        val png = send(send(send(cls("NSBitmapImageRep"), "alloc"), "initWithCGImage:", image), "representationUsingType:properties:", Pointer(PNG), send(cls("NSDictionary"), "dictionary"))
        png?.let { send(it, "bytes")?.getByteArray(0, number(send(it, "length")).toInt()) }
    }

    private companion object {
        const val STEPS = 12
        const val SOLID = 18_000
        const val KEY_DOWN = 10L
        const val KEY_UP = 11L
        const val ONLY_THIS_WINDOW = 8
        const val WITHOUT_FRAME = 1
        const val PNG = 4L
    }
}
