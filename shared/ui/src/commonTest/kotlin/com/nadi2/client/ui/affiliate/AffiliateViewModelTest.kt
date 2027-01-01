package com.nadi2.client.ui.affiliate

import kotlin.test.assertNotSame
import kotlin.test.assertSame
import com.nadi2.client.data.affiliate.BankAccount
import androidx.lifecycle.ViewModelStore
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.affiliate.AffiliateApi
import com.nadi2.client.data.affiliate.AffiliatePage
import com.nadi2.client.data.affiliate.AffiliateRefusal
import com.nadi2.client.data.affiliate.DUITNOW
import com.nadi2.client.data.onboarding.PlanStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest

class AffiliateViewModelTest {
    private val server = FakeAffiliate()
    private var creditAdded = 0
    private var plan: Nadi2Result<PlanStatus> = Nadi2Result.Success(PlanStatus(true, "active", affiliate = true))

    private fun TestScope.scope() = TestScope(UnconfinedTestDispatcher(testScheduler))

    private fun TestScope.model(api: AffiliateApi = server, forms: PayoutForms = PayoutForms(api, scope())) = AffiliateViewModel(api, { plan }, { creditAdded++ }, scope(), forms)

    /** The form that shows, which has to be for [kind]. */
    private fun AffiliateViewModel.form(kind: PayoutKind) = assertIs<AffiliatePlace.Payout>(state.value.place).form.also { assertEquals(kind, it.kind) }

    /** The form for [kind], filled in, as the page opens it. */
    private fun AffiliateViewModel.opened(kind: PayoutKind, amount: String? = null): PayoutForm {
        load()
        openPayout(kind)
        return form(kind).apply {
            amount?.let { this.amount.setTextAndPlaceCursorAtEnd(it) }
            if (kind == PayoutKind.BANK) {
                chooseBank("maybank")
                accountName.setTextAndPlaceCursorAtEnd("Aina Rahman")
                accountNumber.setTextAndPlaceCursorAtEnd("0012345678")
            }
        }
    }

    private fun AffiliateViewModel.send(kind: PayoutKind) = form(kind).send(state.value.overview!!)

    @Test
    fun thePageIsOfferedOnlyWhenThePlanSaysSo() = runTest {
        val model = model()
        assertFalse(model.state.value.offered)
        model.check()
        assertTrue(model.state.value.offered)
        // No answer changes nothing.
        plan = Nadi2Result.Failure(Nadi2Error.Network("gone"))
        model.check()
        assertTrue(model.state.value.offered)
        plan = Nadi2Result.Success(PlanStatus(true, "active"))
        model.check()
        assertFalse(model.state.value.offered)
        assertEquals(0, server.overviews)
    }

    @Test
    fun convertingTakesTheWholeBalanceUnlessChangedAndReadsAllAgain() = runTest {
        val model = model()
        val form = model.opened(PayoutKind.CREDIT)
        assertEquals("$42.50", form.amount.text.toString())
        val (overviews, lists) = server.overviews to server.lists
        model.send(PayoutKind.CREDIT)
        assertEquals(4_250, server.taken.values.single())
        assertEquals(0, model.state.value.overview?.availableCents)
        assertEquals(AffiliateNotice.CONVERTED, model.state.value.notice)
        assertNull(model.state.value.place)
        assertEquals(1, creditAdded)
        assertEquals(overviews + 1 to lists + 3, server.overviews to server.lists)
    }

    @Test
    fun anUnknownResultIsSentAgainAsItWasAndMovesOnce() = runTest {
        val model = model()
        val form = model.opened(PayoutKind.BANK, "25")
        server.lost = true
        server.failures += listOf(Nadi2Error.Network("gone"), Nadi2Error.Http(502, "Bad gateway"), Nadi2Error.Unexpected("<html>"))
        repeat(3) {
            model.send(PayoutKind.BANK)
            assertEquals(2_500, form.state.value.unconfirmedCents)
        }
        // What is typed or chosen meanwhile changes nothing, and neither does reading the smaller balance.
        form.amount.setTextAndPlaceCursorAtEnd("30")
        form.accountNumber.setTextAndPlaceCursorAtEnd("99999999")
        form.chooseBank("cimb")
        model.loadOverview()
        assertEquals(1_750, model.state.value.overview?.availableCents)
        model.send(PayoutKind.BANK)
        assertEquals(4, server.moves.size)
        assertEquals(1, server.moves.distinct().size)
        assertEquals("maybank Aina Rahman 0012345678", server.moves[0].third)
        assertEquals(mapOf(server.moves[0].first to 2_500L), server.taken)
        assertEquals(AffiliateNotice.CASH_OUT_REQUESTED, model.state.value.notice)
        assertEquals(0, creditAdded)
    }

    @Test
    fun goingAwayDoesNotForgetWhatMayHaveBeenSent() = runTest {
        val model = model()
        model.opened(PayoutKind.CREDIT, "10")
        server.failures += Nadi2Error.Network("gone")
        model.send(PayoutKind.CREDIT)
        model.back()
        model.leave()
        model.openPayout(PayoutKind.CREDIT)
        model.send(PayoutKind.CREDIT)
        assertEquals(1, server.moves.distinct().size)
        assertEquals(1_000, server.taken.values.single())
    }

    @Test
    fun aSessionThatEndedSettlesOnlyWhatWasNotInDoubt() = runTest {
        val model = model()
        val form = model.opened(PayoutKind.CREDIT, "10")
        server.failures += listOf(Nadi2Error.Network("gone"), Nadi2Error.Unauthorized("old"))
        model.send(PayoutKind.CREDIT)
        model.send(PayoutKind.CREDIT)
        assertEquals(1_000, form.state.value.unconfirmedCents)
        model.send(PayoutKind.CREDIT)
        assertEquals(1, server.moves.distinct().size)
    }

    @Test
    fun aRefusalIsFinalAndTheNextPressIsAnotherRequest() = runTest {
        val model = model()
        val form = model.opened(PayoutKind.BANK, "25")
        server.failures += Nadi2Error.Http(400, "No", AffiliateRefusal.ACCOUNT_INVALID)
        model.send(PayoutKind.BANK)
        assertEquals(AffiliateRefusal.ACCOUNT_INVALID, (form.state.value.refused as Nadi2Error.Http).code)
        assertFalse(form.state.value.locked)
        assertEquals(form, model.form(PayoutKind.BANK))
        form.accountNumber.setTextAndPlaceCursorAtEnd("0012345679")
        model.send(PayoutKind.BANK)
        assertNotEquals(server.moves[0].first, server.moves[1].first)
        assertEquals("maybank Aina Rahman 0012345679", server.moves[1].third)
        assertEquals(1, server.taken.size)
    }

    @Test
    fun twoPressesAreOneRequest() = runTest {
        val gate = CompletableDeferred<Unit>()
        val slow = object : AffiliateApi by server {
            override suspend fun convert(amountCents: Long, requestId: String) = gate.await().let { server.convert(amountCents, requestId) }
        }
        val model = model(slow)
        val form = model.opened(PayoutKind.CREDIT, "10")
        model.send(PayoutKind.CREDIT)
        assertTrue(form.state.value.sending)
        model.send(PayoutKind.CREDIT)
        // It cannot be closed while it is sent, and Settings closing does not lose it.
        assertTrue(model.back())
        assertEquals(form, model.form(PayoutKind.CREDIT))
        gate.complete(Unit)
        assertEquals(1, server.moves.size)
    }

    @Test
    fun anotherPageOfTheSameOrganizationGoesOnWithWhatWasSent() = runTest {
        val forms = PayoutForms(server, scope())
        val first = model(forms = forms)
        first.opened(PayoutKind.BANK, "25")
        server.failures += Nadi2Error.Network("gone")
        first.send(PayoutKind.BANK)
        // The home starts over in another organization and comes back, and the next page is there before the first ends.
        val next = model(forms = forms)
        ViewModelStore().apply { put("affiliate", first) }.clear()
        assertEquals(setOf(PayoutKind.BANK), next.state.value.unsettled)
        next.load()
        next.openPayout(PayoutKind.BANK)
        next.send(PayoutKind.BANK)
        assertEquals(2, server.moves.size)
        assertEquals(1, server.moves.distinct().size)
        assertEquals(AffiliateNotice.CASH_OUT_REQUESTED, next.state.value.notice)
        assertEquals(emptySet(), next.state.value.unsettled)
    }

    @Test
    fun whatIsSentWhileNoPageShowsIsSettledAllTheSame() = runTest {
        for (refuses in listOf(false, true)) {
            server.overview = someOverview
            val gate = CompletableDeferred<Unit>()
            val slow = object : AffiliateApi by server {
                override suspend fun cashOut(amountCents: Long, requestId: String, to: BankAccount) = gate.await().let { server.cashOut(amountCents, requestId, to) }
            }
            val forms = PayoutForms(slow, scope())
            val model = model(slow, forms)
            model.opened(PayoutKind.BANK, "25")
            model.send(PayoutKind.BANK)
            ViewModelStore().apply { put("affiliate", model) }.clear()
            assertEquals(setOf(PayoutKind.BANK), forms.unsettled)
            if (refuses) server.failures += Nadi2Error.Http(400, "No", AffiliateRefusal.ACCOUNT_INVALID)
            val before = server.taken.size
            gate.complete(Unit)
            assertEquals(if (refuses) before else before + 1, server.taken.size)
            // Nothing of the account is left for the next page.
            assertEquals(emptySet(), forms.unsettled)
            assertEquals("", forms.open(PayoutKind.BANK, "$1.00").accountNumber.text.toString())
        }
    }

    @Test
    fun aRefusalAfterSettingsClosedLeavesNothingOfTheAccount() = runTest {
        val gate = CompletableDeferred<Unit>()
        val slow = object : AffiliateApi by server {
            override suspend fun cashOut(amountCents: Long, requestId: String, to: BankAccount) = gate.await().let { server.cashOut(amountCents, requestId, to) }
        }
        val model = model(slow)
        val form = model.opened(PayoutKind.BANK, "25")
        server.failures += Nadi2Error.Http(400, "No", AffiliateRefusal.ACCOUNT_INVALID)
        model.send(PayoutKind.BANK)
        model.leave()
        gate.complete(Unit)
        model.openPayout(PayoutKind.BANK)
        assertNotSame(form, model.form(PayoutKind.BANK))
        assertEquals("", model.form(PayoutKind.BANK).accountNumber.text.toString())
    }

    @Test
    fun aPageSlidingOutSendsNothingMore() = runTest {
        val model = model()
        val sent = model.opened(PayoutKind.CREDIT, "10")
        val seen = model.state.value.overview!!
        sent.send(seen)
        // The second tap lands on the page that is going, which still knows the balance of before.
        sent.send(seen)
        assertEquals(1, server.moves.size)
        val closed = model.opened(PayoutKind.BANK, "25")
        model.back()
        closed.send(seen)
        assertEquals(1, server.moves.size)
        assertEquals("", closed.accountNumber.text.toString())
    }

    @Test
    fun eachOpeningIsAPlaceOfItsOwn() = runTest {
        val model = model()
        model.opened(PayoutKind.BANK)
        val first = model.state.value.place
        model.back()
        model.openPayout(PayoutKind.BANK)
        // The page that slides out keeps its own form, and the one that comes in is the one that is kept track of.
        assertNotEquals(first, model.state.value.place)
        val form = model.form(PayoutKind.BANK)
        server.failures += Nadi2Error.Network("gone")
        form.amount.setTextAndPlaceCursorAtEnd("25")
        form.chooseBank("maybank")
        form.accountName.setTextAndPlaceCursorAtEnd("Aina Rahman")
        form.accountNumber.setTextAndPlaceCursorAtEnd("0012345678")
        model.send(PayoutKind.BANK)
        model.back()
        model.openPayout(PayoutKind.BANK)
        assertSame(form, model.form(PayoutKind.BANK))
    }

    @Test
    fun allOfTheBalanceInDoubtCanStillBeOpenedAndTheCreditIsReadAgain() = runTest {
        val model = model()
        model.opened(PayoutKind.CREDIT)
        server.lost = true
        server.failures += Nadi2Error.Network("gone")
        model.send(PayoutKind.CREDIT)
        model.back()
        assertEquals(0, model.state.value.overview?.availableCents)
        assertEquals(1, creditAdded)
        assertEquals(setOf(PayoutKind.CREDIT), model.state.value.unsettled)
        model.openPayout(PayoutKind.CREDIT)
        model.send(PayoutKind.CREDIT)
        assertEquals(emptySet(), model.state.value.unsettled)
        assertEquals(mapOf(server.moves[0].first to 4_250L), server.taken)
    }

    @Test
    fun aFormLetGoForgetsTheAccount() = runTest {
        val model = model()
        model.opened(PayoutKind.BANK)
        model.back()
        model.openPayout(PayoutKind.BANK)
        assertEquals("", model.form(PayoutKind.BANK).accountNumber.text.toString())
        assertEquals("", model.form(PayoutKind.BANK).state.value.bankId)
    }

    @Test
    fun onlyAnAmountTheBalanceHasCanBeSent() = runTest {
        val model = model()
        val form = model.opened(PayoutKind.CREDIT)
        val overview = model.state.value.overview!!
        for ((typed, cents) in listOf("" to null, "4.99" to null, "5" to 500L, "42.50" to 4_250L, "42.51" to null, "25,50" to 2_550L, "25,5" to 2_550L, "25,505" to null, "0,042" to null, "1,0,42" to null, "5.005" to null, "-5" to null, "1e2" to null, "$ 10.5" to 1_050L)) {
            form.amount.setTextAndPlaceCursorAtEnd(typed)
            assertEquals(cents, form.cents(overview), typed)
            assertEquals(cents != null, form.ready(overview), typed)
        }
        assertEquals(AmountCheck.Takes(123_456), checkAmount("1,234.56", 200_000, 500))
        // Below zero nothing can be used.
        server.overview = someOverview.copy(availableCents = -500)
        model.load()
        model.openPayout(PayoutKind.CREDIT)
        assertEquals("$0.00", model.form(PayoutKind.CREDIT).amount.text.toString())
        assertFalse(model.form(PayoutKind.CREDIT).ready(model.state.value.overview!!))
        assertEquals("−$5.00", money(-500))
    }

    @Test
    fun anAccountNumberIsNotCarriedOverToDuitNow() = runTest {
        val model = model()
        val form = model.opened(PayoutKind.BANK, "25")
        form.chooseBank("cimb")
        assertEquals("0012345678", form.accountNumber.text.toString())
        form.chooseBank(DUITNOW)
        assertEquals("", form.accountNumber.text.toString())
        form.accountNumber.setTextAndPlaceCursorAtEnd("a@b")
        model.send(PayoutKind.BANK)
        assertTrue(form.state.value.wrongNumber)
        assertEquals(emptyList(), server.moves)
    }

    @Test
    fun aCodeIsChangedOrSaysWhyNot() = runTest {
        val model = model()
        model.load()
        model.customize()
        assertEquals("aina24", model.code.text.toString())
        model.code.setTextAndPlaceCursorAtEnd("a-b")
        model.saveCode()
        assertEquals(CodeProblem.Shape, model.state.value.codeProblem)
        assertEquals(emptyList(), server.codes)
        server.codeAnswer = Nadi2Error.Http(409, "Taken", AffiliateRefusal.CODE_TAKEN)
        model.code.setTextAndPlaceCursorAtEnd("Farid20")
        model.saveCode()
        assertIs<CodeProblem.Refused>(model.state.value.codeProblem)
        assertTrue(model.state.value.customizing)
        server.codeAnswer = null
        model.saveCode()
        assertEquals("farid20", model.state.value.overview?.code)
        assertFalse(model.state.value.customizing)
        // Within the days between two changes nothing is sent.
        model.customize()
        model.code.setTextAndPlaceCursorAtEnd("another1")
        model.saveCode()
        assertEquals(listOf("farid20", "farid20"), server.codes)
    }

    @Test
    fun theCodeOfWhoInvitedThemIsAddedOnce() = runTest {
        server.overview = someOverview.copy(addCodeUntil = Instant.parse("2027-02-01T00:00:00Z"))
        val model = model()
        model.load()
        server.codeAnswer = Nadi2Error.Http(400, "Own", AffiliateRefusal.CODE_OWN)
        model.theirCode.setTextAndPlaceCursorAtEnd("AINA24")
        model.addCode()
        assertIs<CodeProblem.Refused>(model.state.value.addProblem)
        server.codeAnswer = null
        model.theirCode.setTextAndPlaceCursorAtEnd("farid20")
        model.addCode()
        assertEquals(listOf("aina24", "farid20"), server.added)
        assertEquals(AffiliateNotice.CODE_ADDED, model.state.value.notice)
        assertNull(model.state.value.overview?.addCodeUntil)
    }

    @Test
    fun aProgramSwitchedOffIsSaidAndAFailureKeepsWhatWasRead() = runTest {
        val model = model()
        model.load()
        server.overviewFails = Nadi2Error.Network("gone")
        model.load()
        assertEquals("aina24", model.state.value.overview?.code)
        assertIs<Nadi2Error.Network>(model.state.value.error)
        server.overviewFails = Nadi2Error.Http(404, "Not found", "NOT_FOUND")
        model.load()
        assertNull(model.state.value.overview)
        assertTrue(model.state.value.gone)
    }

    @Test
    fun aListIsCountedOnlyOnceAllOfItWasRead() = runTest {
        val asked = mutableListOf<String?>()
        var fails = false
        val parts = mapOf(null to AffiliatePage(listOf("a", "b"), "2"), "2" to AffiliatePage(listOf("b", "c"), null))
        val list = PagedList(TestScope(UnconfinedTestDispatcher(testScheduler)), { it }) { cursor: String? ->
            asked += cursor
            if (fails) Nadi2Result.Failure(Nadi2Error.Network("gone")) else Nadi2Result.Success(parts.getValue(cursor))
        }
        assertNull(list.state.value.count)
        list.load()
        assertNull(list.state.value.count)
        fails = true
        list.more()
        assertEquals(listOf("a", "b"), list.state.value.items)
        fails = false
        list.retry()
        assertEquals(listOf("a", "b", "c"), list.state.value.items)
        assertEquals(3, list.state.value.count)
        list.more()
        assertEquals(listOf(null, "2", "2"), asked)
    }

    @Test
    fun amountsAndSharesReadAsPeopleWriteThem() {
        assertEquals(listOf("$0.05", "$5.00", "$1234.50"), listOf(5L, 500L, 123_450L).map(::money))
        assertEquals(listOf("$5", "$5.50"), listOf(500L, 550L).map(::shortMoney))
        assertEquals(listOf("20%", "2.5%", "0.25%"), listOf(2_000, 250, 25).map(::percent))
    }
}
