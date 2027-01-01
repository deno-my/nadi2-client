package com.nadi2.client.data.affiliate

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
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
    private val code = SignUpCode(preferences)

    private fun refused(code: String, status: Int = 400) = Nadi2Result.Failure(Nadi2Error.Http(status, "No", code))

    @Test
    fun aKeptCodeIsAddedOnceAndForgotten() = runTest {
        val server = Server()
        code.keep(" FARID20 ", 30)
        // As after a restart, when the address was verified.
        assertEquals(SignUpCodeAnswer.Added, SignUpCode(preferences).add(server))
        assertEquals(listOf("farid20"), server.added)
        assertEquals("", code.typed)
        assertNull(code.add(server))
        assertEquals(1, server.added.size)
    }

    @Test
    fun aRefusalIsToldOnceWithTheDaysThatAreLeft() = runTest {
        val server = Server(refused(AffiliateRefusal.CODE_INVALID))
        code.keep("nobody99", 30)
        assertEquals(SignUpCodeAnswer.Refused((server.claim as Nadi2Result.Failure).error, 30), code.add(server))
        assertEquals("", code.typed)
        assertNull(code.add(server))
    }

    @Test
    fun withoutAnAnswerTheCodeIsKept() = runTest {
        code.keep("farid20", 30)
        for (error in listOf(Nadi2Error.Network("gone"), Nadi2Error.Http(503, "Busy"), Nadi2Error.Unauthorized("old"))) {
            assertEquals(SignUpCodeAnswer.Later, code.add(Server(Nadi2Result.Failure(error))))
            assertEquals("farid20", code.typed)
        }
    }

    @Test
    fun anAccountFromBeforeAndAServerWithoutTheProgramAreToldNothing() = runTest {
        for (said in listOf(AffiliateRefusal.CODE_WINDOW_CLOSED, AffiliateRefusal.CODE_ALREADY_ADDED, "NOT_FOUND", "FORBIDDEN")) {
            code.keep("farid20", 30)
            assertNull(code.add(Server(refused(said))), said)
            assertEquals("", code.typed)
        }
        // The server took it, and yet one can still be added: nothing was.
        code.keep("farid20", 30)
        assertNull(code.add(Server(until = Instant.parse("2027-02-01T00:00:00Z"))))
    }

    @Test
    fun whatCannotBeACodeIsToldWithoutSendingIt() = runTest {
        val server = Server(until = Instant.parse("2027-02-01T00:00:00Z"))
        code.keep("no!", 30)
        assertEquals("no!", code.typed)
        assertEquals(SignUpCodeAnswer.Refused(null, 30), code.add(server))
        assertEquals(emptyList(), server.added)
        assertEquals("", code.typed)
    }

    @Test
    fun anEmptyFieldForgetsTheOneBefore() = runTest {
        code.keep("farid20", 30)
        code.keep("  ", 30)
        assertNull(code.add(Server()))
    }
}
