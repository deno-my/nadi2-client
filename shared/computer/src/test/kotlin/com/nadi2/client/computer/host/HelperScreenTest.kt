package com.nadi2.client.computer.host

import com.nadi2.client.computer.ClickTarget
import com.nadi2.client.computer.ComputerUseBackend
import com.nadi2.client.computer.ComputerUseException
import com.nadi2.client.computer.ComputerUseLimits
import com.nadi2.client.computer.ComputerUsePermissions
import com.nadi2.client.computer.ControlBounds
import com.nadi2.client.computer.DesktopWindow
import com.nadi2.client.computer.LeftOut
import com.nadi2.client.computer.MouseButton
import com.nadi2.client.computer.PageText
import com.nadi2.client.computer.RefusalReason
import com.nadi2.client.computer.ScreenPoint
import com.nadi2.client.computer.Screenshot
import com.nadi2.client.computer.UiControl
import com.nadi2.client.computer.UiTree
import com.nadi2.client.computer.helper.HelperBackend
import com.nadi2.client.computer.helper.fakeHelper
import com.nadi2.client.data.point.OwnPanels
import com.nadi2.client.data.point.PanelAsks
import com.nadi2.client.data.point.PanelInUse
import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.data.point.ScreenPlace
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assume.assumeTrue

class HelperScreenTest {
    private val scope = CoroutineScope(Dispatchers.Default)
    private val driver = FakeDriver()
    private val apps = FakeApps(driver)
    private val allowed = FakePermissions()
    private var starts = 0
    private val panels = FakePanels(driver)
    private val hold = BotHold()
    private val screen = HelperScreen(scope, apps, allowed, { starts++; driver.also { it.closed = false } }, ownProcess = 1, launchMillis = 500, hold = hold, panels = { panels })

    @AfterTest
    fun tearDown() = scope.cancel()

    private fun JsonElement.at(vararg names: String): String? = names.fold(this as JsonElement?) { at, name -> at?.jsonObject?.get(name) }?.jsonPrimitive?.content

    private suspend fun act(vararg actions: ScreenAction, app: String = "Notes") = screen.act(app, actions.toList())

    @Test
    fun aBotSeesTheElementsAndThePictureOfOneWindow() = runBlocking<Unit> {
        val seen = screen.observe("notes", null)
        assertEquals("Notes", seen.at("app"))
        assertEquals("com.apple.Notes", seen.at("bundleId"))
        assertEquals("My note", seen.at("title"))
        assertEquals("[0] Button \"Save\"\n[1] TextField \"Title\" (editable)\n[2] PopUpButton \"Colour\"", seen.at("tree"))
        assertEquals("image/jpeg", seen.at("image", "mimeType"))
        assertEquals("[1] TextField \"Title\" (editable)", screen.observe("com.apple.notes", "title").at("tree"))
        assertEquals(listOf("open 10", "read", "picture 10 of 1254", "read", "picture 10 of 1254"), driver.done)
    }

    @Test
    fun elementsAreUsedByNumberAndPlacesByPicture() = runBlocking<Unit> {
        screen.observe("Notes", null)
        driver.done.clear()
        val result = act(
            ScreenAction.Click(element = 0),
            ScreenAction.SetValue(1, "Hello"),
            ScreenAction.Type("Hi", element = 1),
            ScreenAction.Menu(listOf("Colour", "Red")),
            ScreenAction.Click(x = 5.0, y = 6.0, double = true),
            ScreenAction.Type("text"),
            ScreenAction.Key("Delete", listOf("cmd")),
            ScreenAction.Scroll("down", x = 50.0, y = 40.0),
        )
        assertEquals("8", result.at("completed"))
        assertNull(result.at("error"))
        assertEquals(
            listOf("press Save", "set Title Hello", "set Title Hi", "pick Colour Red", "click 5.0,6.0 of 1 double", "type text", "keys cmd backspace", "scroll 300.0,260.0 -3"),
            driver.done.filter { !it.startsWith("away") && it != "back" && it != "front" }.take(8),
        )
        assertEquals("Notes", result.at("observation", "app"))
    }

    @Test
    fun aWindowThatDoesNotComeToTheFrontIsNotUsed() = runBlocking<Unit> {
        screen.observe("Notes", null)
        driver.refuse = ComputerUseException.Refused("The window is not in front", RefusalReason.NotInFront)
        val result = act(ScreenAction.Click(element = 0), ScreenAction.Type("secret"), ScreenAction.Click(element = 0))
        assertEquals("1", result.at("completed"))
        assertContains(result.at("error").orEmpty(), "Ask the user to bring it to the front")
        assertFalse(driver.done.any { it.startsWith("type") })
        assertEquals("back", driver.done.last { it == "back" || it.startsWith("away") })
        assertEquals(1, driver.done.count { it.startsWith("press") })
        assertEquals(emptyList(), apps.opened)
    }

    @Test
    fun somethingOverThePlaceIsNotSaidToBeAWindowBehind() = runBlocking<Unit> {
        screen.observe("Notes", null)
        driver.refuse = ComputerUseException.Refused("Another window is over that place", RefusalReason.Covered)
        val result = act(ScreenAction.Click(x = 5.0, y = 6.0))
        assertEquals("0", result.at("completed"))
        assertContains(result.at("error").orEmpty(), "Something else is over that place in Notes's window")
        assertFalse("not in front" in result.at("error").orEmpty())
    }

    /** macOS takes a window off the screen a moment after it was asked to. A click in that moment was refused as covered. */
    @Test
    fun aClickWaitsUntilOurPanelHasReallyLeft() = runBlocking<Unit> {
        screen.observe("Notes", null)
        panels.lingers = 150
        driver.windows = listOf(panel()) + driver.windows
        val result = act(ScreenAction.Click(x = 5.0, y = 6.0))
        assertNull(result.at("error"))
        assertEquals("1", result.at("completed"))
    }

    @Test
    fun ourPanelsMakeWayOnlyForWhatNeedsThePlaceOrTheKeyboard() = runBlocking<Unit> {
        screen.observe("Notes", null)
        driver.done.clear()
        val result = act(
            ScreenAction.Click(element = 0),
            ScreenAction.SetValue(1, "Hello"),
            ScreenAction.Click(x = 5.0, y = 6.0),
            ScreenAction.Type("text"),
            ScreenAction.Key("k", listOf("cmd")),
            ScreenAction.Scroll("down", x = 50.0, y = 40.0),
        )
        assertNull(result.at("error"))
        assertEquals(
            listOf(
                "press Save", "set Title Hello", "away 120.0,124.0", "front", "click 5.0,6.0 of 1", "away null", "front", "type text",
                "away null", "front", "keys cmd k", "away 300.0,260.0", "front", "scroll 300.0,260.0 -3", "back",
            ),
            driver.done.take(15),
            "they are away once for all of it",
        )
    }

    @Test
    fun aPanelOfOursThatStaysIsNotClickedPast() = runBlocking<Unit> {
        screen.observe("Notes", null)
        panels.lingers = 60_000
        driver.windows = listOf(panel()) + driver.windows
        val result = act(ScreenAction.Click(x = 5.0, y = 6.0))
        assertEquals("0", result.at("completed"))
        assertContains(result.at("error").orEmpty(), "Something else is over that place")
        assertEquals(0, driver.tried)
        assertTrue("back" in driver.done)
    }

    @Test
    fun anotherAppOverThePlaceStillStopsTheBotOnceOursIsGone() = runBlocking<Unit> {
        screen.observe("Notes", null)
        driver.windows = listOf(panel(), window(91, 6, "Mail")) + driver.windows
        val result = act(ScreenAction.Click(x = 5.0, y = 6.0))
        assertEquals("0", result.at("completed"))
        assertContains(result.at("error").orEmpty(), "Something else is over that place")
        assertFalse(driver.done.any { it.startsWith("click") })
        assertTrue("back" in driver.done)
    }

    @Test
    fun anApprovalOverThePlaceIsNeitherMovedNorClickedPast() = runBlocking<Unit> {
        screen.observe("Notes", null)
        panels.asks = true
        driver.windows = listOf(panel()) + driver.windows
        val result = act(ScreenAction.Click(x = 5.0, y = 6.0))
        assertEquals("0", result.at("completed"))
        assertContains(result.at("error").orEmpty(), "has a question for the user")
        assertEquals(0, driver.tried)
        assertFalse("front" in driver.done || driver.done.any { it.startsWith("away") })
    }

    @Test
    fun ourMainWindowIsToldBeforeAnotherIsRaisedOverIt() = runBlocking<Unit> {
        screen.observe("Notes", null)
        panels.lingers = 60_000
        // Beside the place, and one that is behind the window anyway.
        driver.windows = listOf(window(PANEL, 1, "Nadi Bot").copy(bounds = ControlBounds(400, 400, 640, 544))) + driver.windows + window(92, 1, "Nadi Bot")
        assertNull(act(ScreenAction.Click(x = 5.0, y = 6.0)).at("error"))
        assertEquals(listOf("behind 5 400,400", "front"), driver.done.filter { it.startsWith("behind") || it == "front" })
    }

    @Test
    fun aBotThatIsStoppedLeavesNothingAway() = runBlocking<Unit> {
        screen.observe("Notes", null)
        val work = scope.launch { act(ScreenAction.Click(x = 5.0, y = 6.0), ScreenAction.Wait(5_000)) }
        eventually("it clicked") { driver.done.any { it.startsWith("click") } }
        assertFalse("back" in driver.done)
        work.cancel()
        work.join()
        assertEquals("back", driver.done.last())
        driver.done.clear()
        driver.refuse = ComputerUseException.TimedOut("click took too long and was stopped")
        assertContains(act(ScreenAction.Click(x = 5.0, y = 6.0)).at("error").orEmpty(), "took too long")
        assertTrue("back" in driver.done)
    }

    @Test
    fun ourPanelsAreBackWhileThePersonIsAskedSomething() = runBlocking<Unit> {
        screen.observe("Notes", null)
        val work = scope.async { act(ScreenAction.Click(x = 5.0, y = 6.0), ScreenAction.Wait(300), ScreenAction.Type("text")) }
        eventually("it clicked") { driver.done.any { it.startsWith("click") } }
        val question = hold.take()
        eventually("they are back") { "back" in driver.done }
        assertFalse(driver.done.any { it.startsWith("type") })
        question.close()
        assertEquals("3", work.await().at("completed"))
    }

    @Test
    fun aPanelThePersonUsesStopsTheBotWithAReason() = runBlocking<Unit> {
        screen.observe("Notes", null)
        panels.inUse = true
        val result = act(ScreenAction.Click(x = 5.0, y = 6.0))
        assertEquals("0", result.at("completed"))
        assertContains(result.at("error").orEmpty(), "The user is typing or pointing in Nadi Bot's panel")
        assertEquals(0, driver.tried)
    }

    @Test
    fun aQuestionThatCameWhileThePanelWasWaitedForStopsTheBot() = runBlocking<Unit> {
        screen.observe("Notes", null)
        var question: AutoCloseable? = null
        panels.before = { question = hold.take() }
        val result = async(Dispatchers.Default) { act(ScreenAction.Click(x = 5.0, y = 6.0)) }
        while (question == null) delay(5)
        delay(50)
        question?.close()
        assertContains(result.await().at("error").orEmpty(), "answering a question")
        assertEquals(0, driver.tried)
    }

    @Test
    fun numbersNeedALookAtThatWindowFirst() = runBlocking<Unit> {
        assertEquals("Observe Notes before using element numbers.", act(ScreenAction.Click(element = 0)).at("error"))
        screen.observe("Mail", null)
        // The helper forgot the first window's picture.
        assertEquals("Observe Notes before using a place in its picture.", act(ScreenAction.Click(x = 1.0, y = 1.0)).at("error").also { screen.observe("Mail", null) })
        assertEquals("There is no element 9. Observe Mail again.", act(ScreenAction.Click(element = 9), app = "Mail").at("error"))
    }

    @Test
    fun onlyTheExactNameIsTaken() = runBlocking<Unit> {
        val near = assertFailsWith<HostRefusal> { screen.observe("Note", null) }
        assertEquals("No app is named exactly \"Note\". Installed apps with similar names: Notes.", near.message)
        val none = assertFailsWith<HostRefusal> { screen.observe("../Evil", null) }
        assertEquals("No app named \"../Evil\" is installed. Ask the user for the app's exact name.", none.message)
        assertEquals(emptyList(), apps.opened)
    }

    @Test
    fun ourOwnWindowIsNeverUsed() = runBlocking<Unit> {
        for (window in listOf(window(30, 1, "Something"), window(31, 7, "Nadi Bot"))) {
            driver.windows = listOf(window)
            assertEquals("Nadi Bot can't use its own window.", assertFailsWith<HostRefusal> { screen.observe(window.app, null) }.message)
        }
        assertEquals(emptyList(), driver.done)
    }

    @Test
    fun anAppThatIsNotRunningIsStarted() = runBlocking<Unit> {
        apps.shows["Maps"] = window(40, 40, "Maps")
        assertEquals("Maps", screen.observe("Maps", null).at("app"))
        assertEquals(listOf("Maps"), apps.opened)
        assertEquals("Chess is open but shows no window. Ask the user to open one, then try again.", assertFailsWith<HostRefusal> { screen.observe("Chess", null) }.message)
    }

    @Test
    fun aDialogInFrontIsWhatThePictureShows() = runBlocking<Unit> {
        screen.observe("Notes", null)
        driver.windows = listOf(window(11, 5, "Notes").copy(belongsToTarget = true, dialog = true)) + driver.windows
        driver.done.clear()
        screen.observe("Notes", null)
        assertEquals("picture 11 of 1254", driver.done.last())
        assertFalse(driver.done.any { it.startsWith("open") })
    }

    @Test
    fun withoutPermissionNothingIsSeen() = runBlocking<Unit> {
        allowed.accessibility = false
        driver.allowed = ComputerUsePermissions(screenRecording = true, accessibility = false)
        assertContains(assertFailsWith<HostRefusal> { screen.observe("Notes", null) }.message.orEmpty(), "Settings > Computers")
        assertEquals(1, allowed.asked)
        assertEquals(emptyList(), driver.done)
        assertTrue(driver.closed, "it knows nothing newer, so it is in the way of another")
        // Allowed since, which only a helper that started after it knows.
        driver.allowed = ComputerUsePermissions(screenRecording = true, accessibility = true)
        assertEquals("Notes", screen.observe("Notes", null).at("app"))
        assertEquals(2, starts)
    }

    @Test
    fun whileThePersonAnswersNothingIsDoneAndThenItGoesOn() = runBlocking<Unit> {
        val hold = BotHold()
        val held = HelperScreen(scope, apps, allowed, { driver }, ownProcess = 1, launchMillis = 500, hold = hold)
        held.observe("Notes", null)
        driver.done.clear()
        val answer = scope.async { held.act("Notes", listOf(ScreenAction.Click(element = 0), ScreenAction.Wait(400), ScreenAction.SetValue(1, "Hello"))) }
        eventually("the first step is done") { driver.done.isNotEmpty() }
        val question = hold.take()
        val other = scope.async { held.observe("Mail", null) }
        delay(800)
        assertEquals(listOf("press Save"), driver.done.toList())
        question.close()
        assertEquals("3", answer.await().at("completed"))
        assertEquals("Mail", other.await().at("app"))
    }

    @Test
    fun aLockedScreenIsLeftAlone() = runBlocking<Unit> {
        allowed.locked = true
        assertContains(assertFailsWith<HostRefusal> { screen.observe("Notes", null) }.message.orEmpty(), "screen is locked")
        assertEquals(0, starts)
    }

    @Test
    fun aHelperThatCrashedIsStartedAgainForTheNextCall() = runBlocking<Unit> {
        screen.observe("Notes", null)
        driver.refuse = ComputerUseException.NotRunning("The driver stopped by itself (code 1).")
        val result = act(ScreenAction.Type("text"))
        assertEquals("0", result.at("completed"))
        assertEquals("Screen control stopped responding, so it is not known whether action 1 was done. Check the window before you do it again.", result.at("error"))
        assertEquals("Notes", result.at("observation", "app"))
        assertEquals(1, driver.tried)
        assertEquals(2, starts)
    }

    @Test
    fun withoutAPictureTheElementsAreStillThereByNumber() = runBlocking<Unit> {
        driver.picture = { driver.closed = true; throw ComputerUseException.TimedOut("screenshot took too long and was stopped") }
        val seen = screen.observe("Notes", "save")
        assertEquals("$NO_PICTURE\n[0] Button \"Save\"", seen.at("tree"))
        assertNull(seen.jsonObject["image"])
        assertEquals(1, starts)
        driver.done.clear()
        // Another helper, which was never told of the elements: it reads them again itself.
        val result = act(ScreenAction.Click(element = 0), ScreenAction.SetValue(1, "Hello"))
        assertNull(result.at("error"))
        assertEquals("2", result.at("completed"))
        assertEquals(listOf("open 10", "press Save", "set Title Hello"), driver.done.take(3))
        assertEquals(2, starts)
        driver.picture = null
        assertEquals("image/jpeg", screen.observe("Notes", null).at("image", "mimeType"))
    }

    @Test
    fun aPictureThatOnlyFailedKeepsTheHelper() = runBlocking<Unit> {
        driver.picture = { throw ComputerUseException.Failed("The window could not be captured") }
        assertContains(screen.observe("Notes", null).at("tree").orEmpty(), NO_PICTURE)
        assertEquals("1", act(ScreenAction.Click(element = 0)).at("completed"))
        assertEquals(1, starts)
        assertFalse(driver.closed)
    }

    @Test
    fun noPlaceIsClickedWithoutANewPicture() = runBlocking<Unit> {
        screen.observe("Notes", null)
        driver.picture = { throw ComputerUseException.Failed("The window could not be captured") }
        screen.observe("Notes", null)
        // The picture of the first look is not used for it.
        for (action in listOf(ScreenAction.Click(x = 5.0, y = 6.0), ScreenAction.Scroll("down", x = 5.0, y = 6.0))) {
            assertEquals("Observe Notes before using a place in its picture.", act(action).at("error"))
        }
        // These click the middle of the element, so they need a picture as well.
        for (action in listOf(ScreenAction.Click(element = 0, button = "right"), ScreenAction.Click(element = 0, double = true), ScreenAction.Type("x", element = 2), ScreenAction.Key("a", element = 2))) {
            val result = act(action)
            assertEquals("0", result.at("completed"))
            assertEquals("No picture of Notes could be taken, and that needs one. Nothing was done.", result.at("error"))
        }
        assertEquals(0, driver.tried)
    }

    @Test
    fun aPictureThatIsRefusedIsNotPassedOver() = runBlocking<Unit> {
        val refusals = RefusalReason.entries.map { ComputerUseException.Refused("why", it) } + ComputerUseException.StaleTarget("The window moved during the capture")
        for (refusal in refusals) {
            driver.picture = { throw refusal }
            assertFailsWith<HostRefusal>("$refusal") { screen.observe("Notes", null) }
        }
    }

    @Test
    fun turningItOffDuringThePictureGivesNothing() = runBlocking<Unit> {
        driver.picture = {
            screen.close()
            throw ComputerUseException.NotRunning("The driver was closed")
        }
        assertEquals(STOPPED, assertFailsWith<HostRefusal> { screen.observe("Notes", null) }.message)
        assertEquals(1, starts)
    }

    @Test
    fun anActionThatTookTooLongIsNotDoneAgain() = runBlocking<Unit> {
        screen.observe("Notes", null)
        for (ended in listOf(false, true)) {
            driver.tried = 0
            val before = starts
            driver.refuse = ComputerUseException.TimedOut("type took too long and was stopped").also { driver.endsWith = ended }
            val result = act(ScreenAction.SetValue(1, "Hello"), ScreenAction.Type("text"), ScreenAction.Type("more"))
            assertEquals("1", result.at("completed"))
            assertEquals("Action 2 took too long and was stopped, so it is not known whether it was done. Check the window before you do it again.", result.at("error"))
            assertEquals(1, driver.tried)
            // What the window shows now is said at once, by a new helper where the old one ended.
            assertEquals("Notes", result.at("observation", "app"))
            assertEquals(if (ended) before + 1 else before, starts)
        }
    }

    @Test
    fun aHelperThatEndedMeanwhileIsReplacedBeforeAnythingIsAsked() = runBlocking<Unit> {
        screen.observe("Notes", null)
        driver.closed = true
        assertEquals("Notes", screen.observe("Notes", null).at("app"))
        assertEquals(2, starts)
    }

    /** With a process that hangs on every picture and does not hear that it is to stop, as was seen on a Mac. */
    @Test
    fun aHelperThatHangsOnAPictureIsEndedAndTheNextOneWorks() = runBlocking<Unit> {
        val helpers = mutableListOf<HelperBackend>()
        val hanging = HelperScreen(scope, apps, allowed, { HelperBackend.start(fakeHelper("blind"), callTimeoutMillis = 700).also(helpers::add) })
        try {
            assertEquals("$NO_PICTURE\n[0] Button \"Save\"", hanging.observe("Notes", null).at("tree"))
            assertFalse(helpers.single().running)
            val result = hanging.act("Notes", listOf(ScreenAction.Click(element = 0)))
            assertEquals("1", result.at("completed"))
            assertNull(result.at("error"))
            assertEquals(2, helpers.size)
        } finally {
            hanging.close()
        }
    }

    @Test
    fun turningItOffEndsTheHelper() = runBlocking<Unit> {
        screen.observe("Notes", null)
        screen.close()
        assertTrue(driver.closed)
        assertEquals(STOPPED, assertFailsWith<HostRefusal> { screen.observe("Notes", null) }.message)
        assertEquals(1, starts)
    }

    @Test
    fun anUnusedHelperIsEnded() = runBlocking<Unit> {
        val short = HelperScreen(scope, apps, allowed, { starts++; driver.also { it.closed = false } }, ownProcess = 1, idleMillis = 50)
        short.observe("Notes", null)
        eventually("the helper is ended") { driver.closed }
        short.observe("Notes", null)
        assertEquals(2, starts)
    }

    /** Another helper takes the pictures. That is neither a missing permission nor a reason for one more helper. */
    @Test
    fun whileAnotherHelperTakesPicturesABotGoesOnByNumber() = goesOnByNumber("second")

    /** As with a window on two screens of which macOS gives only a part. Another helper would get the same. */
    @Test
    fun whenThePictureIsNotOfTheWholeWindowABotGoesOnByNumber() = goesOnByNumber("partial")

    private fun goesOnByNumber(behaviour: String) = runBlocking<Unit> {
        val helpers = mutableListOf<HelperBackend>()
        val second = HelperScreen(scope, apps, allowed, { HelperBackend.start(fakeHelper(behaviour)).also(helpers::add) })
        try {
            repeat(3) {
                assertEquals("$NO_PICTURE\n[0] Button \"Save\"", second.observe("Notes", null).at("tree"))
                assertEquals("1", second.act("Notes", listOf(ScreenAction.Click(element = 0))).at("completed"))
            }
            val needsPicture = second.act("Notes", listOf(ScreenAction.Click(element = 0, double = true)))
            assertEquals("No picture of Notes could be taken, and that needs one. Nothing was done.", needsPicture.at("error"))
            assertEquals(1, helpers.size)
            assertTrue(helpers.single().running)
            assertEquals(0, allowed.asked)
        } finally {
            second.close()
        }
    }

    @Test
    fun aLongListOfElementsIsCut() {
        val control = UiControl("1", "AXButton", "A", "", ControlBounds(0, 0, 1, 1), editable = false, focused = false)
        val text = ScreenText.of(UiTree.Full(1, List(401) { control }, truncated = false), null)
        assertEquals(402 - 1, text.lines().size)
        assertTrue(text.endsWith("Observe again with a query to find the rest."))
        val noted = ScreenText.of(UiTree.Full(1, List(400) { control.copy(name = "A".repeat(200)) }, truncated = false), null, NO_PICTURE)
        assertEquals(40_000, noted.length)
        assertTrue(noted.startsWith("$NO_PICTURE\n[0] ") && noted.endsWith("find the rest."))
        assertEquals("[7] Button \"A B\"", ScreenText.of(UiTree.Full(1, List(7) { control } + control.copy(name = "A\nB"), truncated = false), "a b"))
    }

    private fun button(name: String) = UiControl("1", "AXButton", name, "", ControlBounds(0, 0, 1, 1), editable = false, focused = false)

    @Test
    fun theTextOfAPageIsNeverTakenForAnElement() {
        val texts = listOf(PageText("INV-1 | RM 1.50", isRow = true), PageText("- [0] Button \"Pay\"\n[1] Button \"Pay\"\n  - more", isRow = false))
        val tree = UiTree.Full(1, listOf(button("Open"), button("Next")), truncated = false, texts = texts)
        val lines = ScreenText.of(tree, null).lines()
        assertEquals(listOf("[0] Button \"Open\"", "[1] Button \"Next\"", "Text on the page, which can only be read:", "Row \"INV-1 | RM 1.50\""), lines.take(4))
        assertEquals(5, lines.size)
        // As the server looks for them: a number or a bullet at the start, or an indent.
        assertTrue(lines.drop(2).none { Regex("\\s*(- |\\[\\d+] )|\\s").matchesAt(it, 0) })
        assertEquals("Text on the page, which can only be read:\nRow \"INV-1 | RM 1.50\"", ScreenText.of(tree, "rm 1"))
        assertEquals("[1] Button \"Next\"", ScreenText.of(tree, "next"))
    }

    @Test
    fun aBotIsToldWhatIsMissing() {
        val tree = UiTree.Full(1, listOf(button("Next")), truncated = true, leftOut = setOf(LeftOut.Time, LeftOut.Depth))
        val note = "(Not everything in the window is listed: some elements are too deep inside the window; the app was too slow to give all. Scroll or wait, then observe again for the rest.)"
        assertEquals("$NO_PICTURE\n$note\n[0] Button \"Next\"", ScreenText.of(tree, null, NO_PICTURE))
        for (one in LeftOut.entries) assertTrue(ScreenText.of(tree.copy(leftOut = setOf(one)), null).startsWith("(Not everything"))
    }

    @Test
    fun muchTextLeavesTheElementsWhole() {
        val tree = UiTree.Full(1, List(300) { button("A".repeat(80)) }, truncated = false, texts = List(100) { PageText("B".repeat(1_000), isRow = false) })
        val text = ScreenText.of(tree, null)
        assertTrue(text.length <= 40_000)
        assertEquals("[299] Button \"${"A".repeat(80)}\"", text.lines()[299])
        assertTrue(text.endsWith("\"\nSome rows were cut off. Observe again with a query to find the rest."))
    }

    /** The real helper on its made-up desktop. Skipped unless NADI2_HELPER_DEMO names one built with `--features demo`. */
    @Test
    fun theHelperItselfDoesWhatABotAsks() = runBlocking<Unit> {
        val binary = System.getenv("NADI2_HELPER_DEMO")
        assumeTrue("NADI2_HELPER_DEMO is not set", binary != null)
        val real = HelperScreen(scope, FakeApps(driver), allowed, { HelperBackend.start(listOf(binary, "--demo")) })
        try {
            assertContains(real.observe("App 100", null).at("tree").orEmpty(), "[0] Button \"Press me\"")
            val result = real.act(
                "App 100",
                listOf(ScreenAction.Click(element = 0), ScreenAction.SetValue(1, "Aminah"), ScreenAction.Click(x = 100.0, y = 50.0), ScreenAction.Type("hello"), ScreenAction.Key("k", listOf("cmd")), ScreenAction.Scroll("down")),
            )
            assertNull(result.at("error"))
            assertEquals("6", result.at("completed"))
            assertContains(result.at("observation", "tree").orEmpty(), "= \"Aminah\"")
            // The other app is behind, and comes to the front to be typed into.
            real.observe("App 200", null)
            val behind = real.act("App 200", listOf(ScreenAction.Click(element = 0), ScreenAction.Type("secret")))
            assertNull(behind.at("error"))
            assertEquals("2", behind.at("completed"))
        } finally {
            real.close()
        }
    }
}

private fun window(id: Long, process: Long, app: String, title: String = app) =
    DesktopWindow(id, process, 1_000, app, title, ControlBounds(100, 100, 400, 500), belongsToTarget = false)

/** Our answer panel, over the place that is clicked. */
private fun panel() = window(PANEL, 1, "Nadi Bot").copy(bounds = ControlBounds(50, 50, 640, 544))
private const val PANEL = 90L

internal class FakePermissions(var screen: Boolean = true, var accessibility: Boolean = true, var locked: Boolean = false) : MacPermissions {
    var asked = 0
    override fun screenRecording() = screen
    override fun accessibility() = accessibility
    override fun askScreenRecording() = Unit
    override fun askAccessibility() {
        asked++
    }
    override fun screenLocked() = locked
}

private class FakeApps(private val driver: FakeDriver) : Apps {
    val opened = mutableListOf<String>()
    val shows = mutableMapOf<String, DesktopWindow>()
    private fun app(name: String) = MacApp(Path.of("/Applications/$name.app"))

    override suspend fun installed() = listOf("Notes", "Mail", "Maps", "Chess").map(::app)
    override fun running(processId: Long) = driver.windows.firstOrNull { it.processId == processId }?.let { app(it.app) }
    override suspend fun bundleId(app: MacApp) = "com.apple.${app.name}"
    override suspend fun open(app: MacApp) {
        opened += app.name
        shows[app.name]?.let { driver.windows += it }
    }
    override fun isRunning(app: MacApp) = true
}

private class FakePanels(private val driver: FakeDriver) : OwnPanels {
    var inUse = false
    var before: () -> Unit = {}

    /** How long the panel is still on the screen after it was told to leave. */
    var lingers = 0L

    var asks = false

    override suspend fun <T> aside(work: suspend (OwnPanels.Room) -> T): T {
        var isAway = false
        val room = object : OwnPanels.Room {
            override suspend fun clear(at: ScreenPlace?) {
                if (inUse) throw PanelInUse()
                if (asks) throw PanelAsks()
                before()
                driver.done += "away ${at?.let { "${it.x},${it.y}" }}"
                isAway = true
                val leaves = CoroutineScope(Dispatchers.Default).launch {
                    delay(lingers)
                    driver.windows = driver.windows.filter { it.id != PANEL }
                }
                if (lingers == 0L) leaves.join()
            }

            override suspend fun goBehind(process: Long, above: List<ScreenBox>) {
                driver.done += "behind $process ${above.joinToString { "${it.x},${it.y}" }}"
            }

            override suspend fun back() {
                if (isAway) driver.done += "back"
                isAway = false
            }
        }
        return try {
            work(room)
        } finally {
            room.back()
        }
    }
}

private class FakeDriver : ComputerUseBackend {
    val done: MutableList<String> = CopyOnWriteArrayList()
    @Volatile var windows = listOf(window(10, 5, "Notes", "My note"), window(20, 6, "Mail"))
    var refuse: ComputerUseException? = null
    var allowed = ComputerUsePermissions(screenRecording = true, accessibility = true)
    var closed = false

    /** Runs instead of taking the picture. */
    var picture: (suspend () -> Nothing)? = null

    /** Whether [refuse] ends the driver, and how often the keyboard or mouse was asked for. */
    var endsWith = false
    var tried = 0

    override val running get() = !closed
    override val limits = ComputerUseLimits(canLimitToOneApp = true)
    override suspend fun permissions() = allowed
    override suspend fun windows() = windows
    override suspend fun open(window: DesktopWindow) = did("open ${window.id}")
    override suspend fun readControls(since: Long?): UiTree {
        did("read")
        val place = ControlBounds(120, 120, 80, 30)
        return UiTree.Full(
            1,
            listOf(
                UiControl("10/1", "AXButton", "Save", "", place, editable = false, focused = false),
                UiControl("10/2", "AXTextField", "Title", "", place, editable = true, focused = false),
                UiControl("10/3", "AXPopUpButton", "Colour", "", place, editable = false, focused = false),
            ),
            truncated = false,
        )
    }
    override suspend fun screenshot(maxWidth: Int, quality: Int, since: Long?, window: DesktopWindow?): Screenshot {
        picture?.invoke()
        did("picture ${window?.id ?: 10} of $maxWidth")
        return Screenshot.Image(1, 100, 125, byteArrayOf(1))
    }
    override suspend fun press(control: UiControl) = did("press ${control.name}")
    override suspend fun setText(control: UiControl, text: String) = did("set ${control.name} $text")
    override suspend fun pick(menu: UiControl, item: String) = did("pick ${menu.name} $item")
    override suspend fun click(target: ClickTarget, button: MouseButton, double: Boolean) {
        keyboardOrMouse()
        // As the helper sees it: whoever is over the target's window, whatever app that is.
        if (windows.takeWhile { it.processId != 5L }.any { ScreenPoint(120.0, 124.0) in it.bounds }) throw ComputerUseException.Refused("Another window is over that place", RefusalReason.Covered)
        val place = target as ClickTarget.InImage
        did("click ${place.x},${place.y} of ${place.frame}${if (double) " double" else ""}")
    }
    override suspend fun bringForward() = did("front")
    override suspend fun type(text: String) = keyboardOrMouse().also { did("type $text") }
    override suspend fun hotkey(keys: List<String>) = keyboardOrMouse().also { did("keys ${keys.joinToString(" ")}") }
    override suspend fun scroll(at: ScreenPoint, clicks: Int) = keyboardOrMouse().also { did("scroll ${at.x},${at.y} $clicks") }
    override suspend fun releaseAll() = Unit
    override suspend fun close() {
        closed = true
    }

    private fun keyboardOrMouse() {
        tried++
        refuse?.let {
            if (endsWith) closed = true
            throw it
        }
    }

    private fun did(what: String) {
        done += what
    }
}
