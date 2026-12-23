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

    private fun TestScope.model() = HomeNoticesViewModel(
        loadPerson = { Nadi2Result.Success(NoticePerson("aina@example.com", emailVerified = true, timeZone = "Asia/Kuala_Lumpur")) },
        resendEmail = { Nadi2Result.Success(Unit) },
        saveZone = { Nadi2Result.Success(Unit) },
        deviceZone = { "Asia/Kuala_Lumpur" },
        preferences = InMemoryLocalPreferences(),
        loadCredit = { credit },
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
    fun aFailedReadKeepsWhatWasShown() = runTest {
        val model = model()
        credit = Nadi2Result.Failure(Nadi2Error.Network("offline"))
        model.returned()
        assertEquals(LowCredit(canManage = true), model.state.value.lowCredit)
    }
}
