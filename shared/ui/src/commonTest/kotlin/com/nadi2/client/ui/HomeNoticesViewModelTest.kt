package com.nadi2.client.ui

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HomeNoticesViewModelTest {
    private var person: Nadi2Result<NoticePerson> = Nadi2Result.Success(NoticePerson("aina@example.com", emailVerified = true, timeZone = "Asia/Kuala_Lumpur"))
    private var device = "Asia/Kuala_Lumpur"
    private var answer: Nadi2Result<Unit> = Nadi2Result.Success(Unit)
    private var reads = 0
    private val resent = mutableListOf<String>()
    private val saved = mutableListOf<String>()
    private val preferences = InMemoryLocalPreferences()

    private fun TestScope.model() = HomeNoticesViewModel(
        loadPerson = { person.also { reads++ } },
        resendEmail = { answer.also { _ -> resent += it } },
        saveZone = { answer.also { _ -> saved += it } },
        deviceZone = { device },
        preferences = preferences,
        scope = TestScope(UnconfinedTestDispatcher(testScheduler)),
    )

    private fun unverified() {
        person = Nadi2Result.Success(NoticePerson("aina@example.com", emailVerified = false, timeZone = device))
    }

    @Test
    fun nothingShowsForAVerifiedPersonAtHome() = runTest { assertEquals(HomeNotices(), model().state.value) }

    @Test
    fun aServerThatDoesNotSayIsNotTakenAsUnverified() = runTest {
        person = Nadi2Result.Success(NoticePerson("a@example.com", emailVerified = null, timeZone = device))
        assertNull(model().state.value.email)
    }

    @Test
    fun anUnverifiedEmailCanBeSentItsLinkAgain() = runTest {
        unverified()
        val model = model()
        assertEquals(EmailNotice.UNVERIFIED, model.state.value.email)
        model.resend()
        assertEquals(listOf("aina@example.com"), resent)
        assertEquals(EmailNotice.SENT, model.state.value.email)
        model.resend()
        assertEquals(1, resent.size)
    }

    @Test
    fun aLinkThatCouldNotBeSentSaysWhyAndCanBeTriedAgain() = runTest {
        unverified()
        answer = Nadi2Result.Failure(Nadi2Error.Network("x"))
        val model = model()
        model.resend()
        assertEquals(EmailNotice.UNVERIFIED, model.state.value.email)
        assertEquals(answer, Nadi2Result.Failure(model.state.value.emailError!!))
        assertFalse(model.state.value.sending)
    }

    @Test
    fun aDismissedBannerStaysAway() = runTest {
        unverified()
        val model = model()
        model.dismissEmail()
        model.returned()
        assertNull(model.state.value.email)
    }

    @Test
    fun comingBackFromTheLinkTakesTheBannerAway() = runTest {
        unverified()
        val model = model()
        model.resend()
        model.returned()
        assertEquals(EmailNotice.SENT, model.state.value.email)
        person = Nadi2Result.Success(NoticePerson("aina@example.com", emailVerified = true, timeZone = device))
        model.returned()
        assertNull(model.state.value.email)
    }

    @Test
    fun comingBackAsksTheServerNothingWhenNothingCanHaveChanged() = runTest {
        val model = model()
        model.returned()
        assertEquals(1, reads)
    }

    @Test
    fun anAccountWithNoZoneTakesTheDevices() = runTest {
        person = Nadi2Result.Success(NoticePerson("a@example.com", emailVerified = true, timeZone = null))
        assertNull(model().state.value.place)
        assertEquals(listOf("Asia/Kuala_Lumpur"), saved)
    }

    @Test
    fun arrivingInAnotherZoneAsksToSwitch() = runTest {
        val model = model()
        device = "Asia/Tokyo"
        model.returned()
        assertEquals("Tokyo", model.state.value.place)
        model.switchZone()
        assertEquals(listOf("Asia/Tokyo"), saved)
        assertNull(model.state.value.place)
    }

    @Test
    fun keepingIsRememberedForThatPairOfZones() = runTest {
        device = "Asia/Tokyo"
        val model = model()
        model.keepZone()
        assertNull(model.state.value.place)
        assertNull(model().state.value.place)
        assertTrue(saved.isEmpty())
        device = "Europe/London"
        assertEquals("London", model().state.value.place)
    }

    @Test
    fun aSwitchThatFailedKeepsTheQuestionOpen() = runTest {
        device = "Asia/Tokyo"
        answer = Nadi2Result.Failure(Nadi2Error.Network("x"))
        val model = model()
        model.switchZone()
        assertEquals("Tokyo", model.state.value.place)
        assertTrue(model.state.value.zoneFailed)
        assertFalse(model.state.value.switching)
    }
}
