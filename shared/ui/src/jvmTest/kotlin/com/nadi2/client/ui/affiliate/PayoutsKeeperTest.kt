package com.nadi2.client.ui.affiliate

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.data.auth.InMemorySecureStore
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.auth.SessionTokenStore
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class PayoutsKeeperTest {
    @BeforeTest
    fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private val config = Nadi2Config("https://example.test")
    private val server = FakeAffiliate()
    private val keeper = PayoutsKeeper()
    private val first = SessionState.SignedIn(config, "t")
    private val refused = SessionState.SignedOut(config, refused = true)

    /** Who the server says is signed in; null while it does not say. */
    private var user: String? = "u"

    private suspend fun TestScope.session(): SessionManager {
        val tokens = SessionTokenStore(InMemorySecureStore())
        tokens.saveToken(config, "t2")
        return SessionManager(tokens, browser = { null }, defaultConfig = config, engine = MockEngine.create {
            dispatcher = StandardTestDispatcher(testScheduler)
            addHandler {
                val json = headersOf(HttpHeaders.ContentType, "application/json")
                val who = user ?: return@addHandler respond("", HttpStatusCode.ServiceUnavailable)
                respond("""{"ticketBoardEnabled":false,"userId":"$who","email":"aina@example.com","name":"Aina","spaceId":"home","needsModel":false,"canChooseHostComputer":false,"sandboxProvider":"","avatarStyle":"robot","billingEnabled":true}""", HttpStatusCode.OK, json)
            }
        }).also { it.restore() }
    }

    /** Payouts of `u` with a cash out in doubt, when the answer was [lost]. */
    private suspend fun TestScope.payouts(lost: Boolean = true) = Payouts(TestScope(UnconfinedTestDispatcher(testScheduler))).apply {
        know { "u" }
        if (lost) server.failures += Nadi2Error.Network("gone")
        of("o1") { server }.open(PayoutKind.BANK, "25").apply {
            chooseBank("maybank")
            accountName.setTextAndPlaceCursorAtEnd("Aina Rahman")
            accountNumber.setTextAndPlaceCursorAtEnd("0012345678")
            send(someOverview)
        }
    }

    @Test
    fun aNewTokenGoesOnAtOnce() = runTest {
        val payouts = payouts()
        val next = SessionState.SignedIn(config, "t2", replaces = "t")
        keeper.closed(payouts, first, next)
        assertSame(payouts, keeper.open(next))
        assertTrue(payouts.inDoubt)
    }

    @Test
    fun afterARefusedSessionNothingIsPaidOutUntilTheServerSaysWhoItIs() = runTest {
        val session = session()
        val payouts = payouts()
        keeper.closed(payouts, first, refused)
        user = null
        val next = SessionState.SignedIn(config, "t2")
        assertNull(keeper.open(next))
        val settled = async { keeper.settle(session) }
        advanceTimeBy(30_000)
        assertFalse(settled.isCompleted)
        user = "u"
        advanceTimeBy(6_000)
        runCurrent()
        assertSame(payouts, settled.await())
        // The same request goes on.
        payouts.of("o1") { error("not asked") }.open(PayoutKind.BANK, "1").send(someOverview)
        assertEquals(2, server.moves.size)
        assertEquals(1, server.moves.distinct().size)
        assertFalse(payouts.inDoubt)
    }

    @Test
    fun aHomeThatClosesBeforeItIsKnownKeepsWaiting() = runTest {
        val session = session()
        val payouts = payouts()
        keeper.closed(payouts, first, refused)
        val next = SessionState.SignedIn(config, "t2")
        assertNull(keeper.open(next))
        keeper.closed(null, next, refused)
        assertNull(keeper.open(next))
        assertSame(payouts, keeper.settle(session))
    }

    @Test
    fun someoneElseAndASignOutGetNothing() = runTest {
        val session = session()
        user = "v"
        val payouts = payouts()
        keeper.closed(payouts, first, refused)
        assertNull(keeper.open(SessionState.SignedIn(config, "t2")))
        assertNotSame(payouts, keeper.settle(session))
        assertFalse(payouts.inDoubt)
        // On another server it is nobody of this one.
        keeper.closed(payouts(), first, refused)
        assertNotNull(keeper.open(SessionState.SignedIn(Nadi2Config("https://other.test"), "t2")))
        val left = payouts()
        keeper.closed(left, first, SessionState.SignedOut(config))
        assertFalse(left.inDoubt)
        assertNotNull(keeper.open(SessionState.SignedIn(config, "t2")))
    }

    @Test
    fun withNothingInDoubtNobodyIsAsked() = runTest {
        val payouts = payouts(lost = false)
        keeper.closed(payouts, first, refused)
        assertNotSame(payouts, assertNotNull(keeper.open(SessionState.SignedIn(config, "t2"))))
    }
}
