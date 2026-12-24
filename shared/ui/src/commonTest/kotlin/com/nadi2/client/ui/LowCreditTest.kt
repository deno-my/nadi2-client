package com.nadi2.client.ui

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.onboarding.AllowanceUsage
import com.nadi2.client.data.onboarding.Allowances
import com.nadi2.client.data.onboarding.PlanStatus
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class LowCreditTest {
    private fun status(balance: Double?, access: Boolean = true, manage: Boolean = true, purchases: Boolean? = true) = CreditStatus(balance, access, manage, purchases)

    @Test
    fun lowIsUnderThirtyCentsWhereCreditCanBeBought() {
        assertEquals(LowCredit(canManage = true), lowCredit(status(0.0)))
        assertEquals(LowCredit(canManage = true), lowCredit(status(0.29)))
        assertEquals(LowCredit(canManage = false), lowCredit(status(0.1, manage = false)))
        // An older server does not say whether credit can be bought: it can.
        assertEquals(LowCredit(canManage = true), lowCredit(status(0.1, purchases = null)))
        assertNull(lowCredit(status(0.30)))
        assertNull(lowCredit(status(12.5)))
        assertNull(lowCredit(status(null)))
        assertNull(lowCredit(status(0.0, access = false)))
        assertNull(lowCredit(status(0.0, purchases = false)))
    }

    private var credit: Nadi2Result<CreditStatus> = Nadi2Result.Success(status(0.12))

    private fun plan(computerLeft: Double) = PlanStatus(
        access = true,
        allowances = Allowances(voice = AllowanceUsage(1.0, 1.0), computer = AllowanceUsage(computerLeft, 2.0), endsAt = Instant.parse("2027-01-16T00:00:00Z")),
    )

    /** Without an allowance, unless a test gives one. */
    private var planAnswer: Nadi2Result<PlanStatus> = Nadi2Result.Success(PlanStatus(access = true))
    private var planReads = 0

    private fun TestScope.model() = HomeNoticesViewModel(
        loadPerson = { Nadi2Result.Success(NoticePerson("aina@example.com", emailVerified = true, timeZone = "Asia/Kuala_Lumpur")) },
        resendEmail = { Nadi2Result.Success(Unit) },
        saveZone = { Nadi2Result.Success(Unit) },
        deviceZone = { "Asia/Kuala_Lumpur" },
        preferences = InMemoryLocalPreferences(),
        loadCredit = { credit },
        loadPlan = { planAnswer.also { planReads++ } },
        scope = TestScope(UnconfinedTestDispatcher(testScheduler)),
    )

    @Test
    fun theNoticeShowsAndGoesOnceCreditIsAdded() = runTest {
        val model = model()
        assertEquals(LowCredit(canManage = true), model.state.value.lowCredit)
        assertTrue(model.state.value.canAddCredit)
        credit = Nadi2Result.Success(status(20.0))
        model.checkCredit()
        assertNull(model.state.value.lowCredit)
    }

    @Test
    fun aMemberCannotAddCreditFromAChat() = runTest {
        credit = Nadi2Result.Success(status(0.12, manage = false))
        val model = model()
        assertEquals(LowCredit(canManage = false), model.state.value.lowCredit)
        assertFalse(model.state.value.canAddCredit)
        assertFalse(model.state.value.canManagePlan)
    }

    @Test
    fun aPlanThatEndedCanBeTakenAgainWhereCreditIsNotSold() = runTest {
        credit = Nadi2Result.Success(status(0.0, access = false, purchases = false))
        val model = model()
        assertFalse(model.state.value.canAddCredit)
        assertTrue(model.state.value.canManagePlan)
    }

    @Test
    fun noNoticeWhileComputerAllowanceIsLeft() = runTest {
        planAnswer = Nadi2Result.Success(plan(computerLeft = 0.01))
        val model = model()
        assertNull(model.state.value.lowCredit)
        // A chat's credit notice still adds credit.
        assertTrue(model.state.value.canAddCredit)
        // The voice allowance is not for computers.
        planAnswer = Nadi2Result.Success(plan(computerLeft = 0.0))
        model.checkCredit()
        assertEquals(LowCredit(canManage = true), model.state.value.lowCredit)
        planAnswer = Nadi2Result.Success(plan(computerLeft = 2.0))
        model.checkCredit()
        assertNull(model.state.value.lowCredit)
    }

    @Test
    fun thePlanIsReadOnlyWhenCreditIsLow() = runTest {
        credit = Nadi2Result.Success(status(12.5))
        model()
        assertEquals(0, planReads)
    }

    @Test
    fun aPlanThatCannotBeReadKeepsWhatWasShown() = runTest {
        planAnswer = Nadi2Result.Failure(Nadi2Error.Network("offline"))
        val model = model()
        assertNull(model.state.value.lowCredit)
        planAnswer = Nadi2Result.Success(plan(computerLeft = 0.0))
        model.checkCredit()
        planAnswer = Nadi2Result.Failure(Nadi2Error.Network("offline"))
        model.checkCredit()
        assertEquals(LowCredit(canManage = true), model.state.value.lowCredit)
    }

    @Test
    fun aServerWithoutAPlanStillSaysCreditIsLow() = runTest {
        planAnswer = Nadi2Result.Failure(Nadi2Error.Http(404, "Not found"))
        assertEquals(LowCredit(canManage = true), model().state.value.lowCredit)
    }

    @Test
    fun aFailedReadKeepsWhatWasShown() = runTest {
        val model = model()
        credit = Nadi2Result.Failure(Nadi2Error.Network("offline"))
        model.returned()
        assertEquals(LowCredit(canManage = true), model.state.value.lowCredit)
    }
}
