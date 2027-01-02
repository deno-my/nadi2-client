package com.nadi2.client.data.affiliate

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest

class SignUpCodeTest {
    /** A server that says [claim] to a code, and then [until] when one can still be added. */
    private class Server(var claim: Nadi2Result<Unit> = Nadi2Result.Success(Unit), var until: Instant? = null, var overview: Nadi2Result<AffiliateOverview>? = null) : AffiliateApi {
        val added = mutableListOf<String>()
        override suspend fun overview() = overview ?: Nadi2Result.Success(AffiliateOverview("me24", "https://x.test", availableCents = 0, onHoldCents = 0, credit = AffiliateOverview.Credit(500), addCodeUntil = until))
        override suspend fun addCode(code: String) = claim.also { added += code }
        override suspend fun setCode(code: String) = error("not asked")
        override suspend fun referrals(cursor: String?) = error("not asked")
        override suspend fun earnings(cursor: String?) = error("not asked")
        override suspend fun payouts(cursor: String?) = error("not asked")
        override suspend fun convert(amountCents: Long, requestId: String) = error("not asked")
        override suspend fun cashOut(amountCents: Long, requestId: String, to: BankAccount) = error("not asked")
    }

    private val preferences = InMemoryLocalPreferences()
    private var now = Instant.parse("2027-01-02T00:00:00Z")
    private val code = SignUpCode(preferences, { now })
    private var me: Nadi2Result<String> = Nadi2Result.Success("Farah@x.test")

    private fun refused(code: String, status: Int = 400) = Nadi2Result.Failure(Nadi2Error.Http(status, "No", code))

    @Test
    fun aKeptCodeIsAddedOnceAndForgotten() = runTest {
        val server = Server()
        code.keep(" FARID20 ", 30, "farah@x.test")
        // As after a restart, when the address was verified.
        assertEquals(SignUpCodeAnswer.Added, SignUpCode(preferences, { now }).add(server) { me })
        assertEquals(listOf("farid20"), server.added)
        assertEquals("", code.typed)
        assertNull(code.add(server) { me })
        assertEquals(1, server.added.size)
    }

    @Test
    fun aRefusalIsToldOnceWithTheDaysThatAreLeft() = runTest {
        val server = Server(refused(AffiliateRefusal.CODE_INVALID))
        code.keep("nobody99", 30, "farah@x.test")
        assertEquals(SignUpCodeAnswer.Refused((server.claim as Nadi2Result.Failure).error, 30), code.add(server) { me })
        assertEquals("", code.typed)
        assertNull(code.add(server) { me })
    }

    @Test
    fun withoutAnAnswerTheCodeIsKept() = runTest {
        code.keep("farid20", 30, "farah@x.test")
        for (error in listOf(Nadi2Error.Network("gone"), Nadi2Error.Http(503, "Busy"), Nadi2Error.Unauthorized("old"))) {
            assertEquals(SignUpCodeAnswer.Later, code.add(Server(Nadi2Result.Failure(error))) { me })
            assertEquals("farid20", code.typed)
        }
    }

    @Test
    fun anAccountFromBeforeAndAServerWithoutTheProgramAreToldNothing() = runTest {
        for (said in listOf(AffiliateRefusal.CODE_WINDOW_CLOSED, AffiliateRefusal.CODE_ALREADY_ADDED, "NOT_FOUND", "FORBIDDEN")) {
            code.keep("farid20", 30, "farah@x.test")
            assertNull(code.add(Server(refused(said))) { me }, said)
            assertEquals("", code.typed)
        }
        // The server took it, and yet one can still be added: nothing was.
        code.keep("farid20", 30, "farah@x.test")
        assertNull(code.add(Server(until = Instant.parse("2027-02-01T00:00:00Z"))) { me })
    }

    @Test
    fun whatCannotBeACodeIsToldWithoutSendingIt() = runTest {
        val server = Server(until = Instant.parse("2027-02-01T00:00:00Z"))
        code.keep("no!", 30, "farah@x.test")
        assertEquals("no!", code.typed)
        assertEquals(SignUpCodeAnswer.Refused(null, 30), code.add(server) { me })
        assertEquals(emptyList(), server.added)
        assertEquals("", code.typed)
    }

    @Test
    fun anEmptyFieldForgetsTheOneBefore() = runTest {
        code.keep("farid20", 30, "farah@x.test")
        code.keep("  ", 30, "farah@x.test")
        assertNull(code.add(Server()) { me })
    }

    @Test
    fun aCodeIsOnlyForTheAccountItWasTypedFor() = runTest {
        val server = Server()
        code.keep("farid20", 30, "farah@x.test")
        me = Nadi2Result.Success("someone@x.test")
        assertNull(code.add(server) { me })
        assertEquals(emptyList(), server.added)
        // They sign out again, and it still waits for whom it is for.
        code.clearTheirs()
        assertEquals("farid20", code.typed)
        // The address is not kept as it is.
        assertEquals(false, preferences.string("affiliate.signup.for").orEmpty().let { it.isEmpty() || "farah" in it })
        me = Nadi2Result.Failure(Nadi2Error.Network("gone"))
        assertEquals(SignUpCodeAnswer.Later, code.add(server) { me })
        me = Nadi2Result.Success("farah@x.test")
        assertEquals(SignUpCodeAnswer.Added, code.add(server) { me })
    }

    @Test
    fun aCodeForAppleOrGoogleIsForTheFirstAccountThatComesBack() = runTest {
        code.keep("farid20", 30, null)
        assertEquals(SignUpCodeAnswer.Later, code.add(Server(Nadi2Result.Failure(Nadi2Error.Network("gone")))) { me })
        // Signed out by the server, and someone else signs in.
        code.clearUnclaimed()
        me = Nadi2Result.Success("someone@x.test")
        val server = Server()
        assertNull(code.add(server) { me })
        assertEquals(emptyList(), server.added)
        assertEquals("farid20", code.typed)
        code.keep("farid20", 30, null)
        code.clearUnclaimed()
        assertEquals("", code.typed)
    }

    @Test
    fun aCodeThatStillWaitsGoesWithItsAccount() = runTest {
        code.keep("farid20", 30, "farah@x.test")
        assertEquals(SignUpCodeAnswer.Later, code.add(Server(Nadi2Result.Failure(Nadi2Error.Network("gone")))) { me })
        code.clearTheirs()
        assertEquals("", code.typed)
    }

    @Test
    fun aCodeIsForgottenOnceNoAccountCouldTakeIt() = runTest {
        code.keep("farid20", 7, "farah@x.test")
        now += 6.days
        assertEquals("farid20", code.typed)
        now += 1.days
        assertEquals("", code.typed)
        assertNull(code.add(Server()) { me })
    }
}
