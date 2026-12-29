package com.nadi2.client.ui.approvals

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.approvals.ApprovalMode
import com.nadi2.client.data.approvals.ApprovalReview
import com.nadi2.client.data.approvals.ApprovalRule
import com.nadi2.client.data.approvals.ApprovalsApi
import com.nadi2.client.data.approvals.RuleReading
import com.nadi2.client.data.approvals.RuleUse
import com.nadi2.client.data.approvals.RuleUsePage
import com.nadi2.client.data.approvals.SpendingLimit
import com.nadi2.client.data.approvals.SpendingPayment
import com.nadi2.client.data.approvals.SpendingPeriod
import com.nadi2.client.data.approvals.SpendingStatus
import com.nadi2.client.data.prefs.InMemoryLocalPreferences
import com.nadi2.client.data.thread.ChatTarget
import com.nadi2.client.data.thread.RuleDraft
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun rule(id: String, kind: String = "sentence", broad: Boolean = false) =
    ApprovalRule(id, kind, "Always allow $id", effect = ApprovalRule.ALLOW, broad = broad, deviceId = "d1", createdAt = "2026-12-10T07:12:00Z", appliesIn = listOf("auto"))

private class FakeApprovalsApi(vararg rules: ApprovalRule) : ApprovalsApi {
    var mode = ApprovalMode.AUTO
    var checker = true
    var refuse: Nadi2Error? = null
    var reading = RuleReading(checked = true, interpretation = "Allow it")
    val held = rules.toMutableList()
    val did = mutableListOf<String>()
    var limit: SpendingLimit? = null

    private fun <T> answer(value: T): Nadi2Result<T> = refuse?.let { Nadi2Result.Failure(it) } ?: Nadi2Result.Success(value)

    override suspend fun review() = answer(ApprovalReview(mode, checker))
    override suspend fun setMode(mode: ApprovalMode): Nadi2Result<ApprovalReview> {
        if (refuse == null) this.mode = mode
        return review()
    }
    override suspend fun rules() = answer(held.toList())
    override suspend fun create(sentence: String, deviceId: String?) = answer(false).also { did += "create $sentence $deviceId" }
    override suspend fun update(id: String, sentence: String) = answer(Unit).also { did += "update $id $sentence" }
    override suspend fun remove(rule: ApprovalRule) = answer(Unit).also {
        did += "remove ${rule.id}"
        if (refuse == null) held -= rule
    }
    override suspend fun preview(sentence: String, deviceId: String?) = answer(reading).also { did += "read $sentence" }
    override suspend fun draft(from: RuleDraft) = answer("")
    override suspend fun saveAndAllow(chat: ChatTarget, runId: String, messageId: String, sentence: String, deviceId: String?) = answer(false)
    override suspend fun uses(cursor: String?) = answer(RuleUsePage(listOf(RuleUse(cursor ?: "u1", "r", "s", "s", "allow", createdAt = "x"), RuleUse("no$cursor", "r", "s", "s", "deny", createdAt = "x")), if (cursor == null) "u2" else null))
    override suspend fun spending() = answer(SpendingStatus(limit, 0, shown = true))
    override suspend fun setSpendingLimit(limit: SpendingLimit?): Nadi2Result<SpendingStatus> {
        if (refuse == null) this.limit = limit
        return spending()
    }
    override suspend fun payments() = answer(emptyList<SpendingPayment>())
}

class ApprovalsViewModelTest {
    private fun TestScope.model(api: FakeApprovalsApi, preferences: InMemoryLocalPreferences = InMemoryLocalPreferences()) = ApprovalsViewModel(api, preferences, this).also {
        it.load()
        advanceUntilIdle()
    }

    @Test
    fun aModeThatCannotBeSavedGoesBack() = runTest {
        val api = FakeApprovalsApi()
        val vm = model(api)
        api.refuse = Nadi2Error.Network("offline")
        vm.setMode(ApprovalMode.ASK)
        assertEquals(ApprovalMode.ASK, vm.state.value.mode)
        advanceUntilIdle()
        assertEquals(ApprovalMode.AUTO, vm.state.value.mode)
        assertNotNull(vm.state.value.problem)
    }

    @Test
    fun autoIsOfferedOnlyWithAModelToApprove() = runTest {
        val api = FakeApprovalsApi().apply { checker = false; mode = ApprovalMode.ASK }
        assertFalse(ApprovalMode.AUTO in model(api).state.value.modes)
        api.mode = ApprovalMode.AUTO
        assertTrue(ApprovalMode.AUTO in model(api).state.value.modes)
    }

    @Test
    fun whatAskDoesToAllowingRulesIsSaidOnce() = runTest {
        val api = FakeApprovalsApi(rule("a")).apply { mode = ApprovalMode.ASK }
        val preferences = InMemoryLocalPreferences()
        val vm = model(api, preferences)
        assertTrue(vm.state.value.tellsOfWaiting)
        vm.noticeRead()
        assertFalse(vm.state.value.tellsOfWaiting)
        assertFalse(model(api, preferences).state.value.tellsOfWaiting)
    }

    @Test
    fun aRuleInWordsIsChangedAndABroadOlderOneIsWrittenAgainFirst() = runTest {
        val api = FakeApprovalsApi(rule("a"), rule("b", "shell_grant", broad = true))
        val vm = model(api)
        for (old in api.held.toList()) {
            vm.openRule(old)
            vm.state.value.editor!!.text.setTextAndPlaceCursorAtEnd("Always allow ls")
            vm.saveRule()
            advanceUntilIdle()
            assertNull(vm.state.value.page)
        }
        assertEquals(listOf("update a Always allow ls", "create Always allow ls d1", "remove b"), api.did)
    }

    @Test
    fun aRuleTheReadingStopsIsNotSaved() = runTest {
        val api = FakeApprovalsApi().apply { reading = RuleReading(checked = true, suggestedSentence = "Always allow ls") }
        val vm = model(api)
        vm.openRule(example = "ls is fine")
        vm.state.value.editor!!.check()
        advanceUntilIdle()
        vm.saveRule()
        advanceUntilIdle()
        assertEquals(listOf("read ls is fine"), api.did)
        // Other words are read again before that verdict holds for them.
        vm.state.value.editor!!.text.setTextAndPlaceCursorAtEnd("Always allow ls")
        vm.saveRule()
        advanceUntilIdle()
        assertEquals("create Always allow ls null", api.did.last())
    }

    @Test
    fun aDeletedRuleLeavesTheListAndAFailedDeleteKeepsItsPage() = runTest {
        val api = FakeApprovalsApi(rule("a"))
        val vm = model(api)
        vm.openRule(api.held.single())
        api.refuse = Nadi2Error.Network("offline")
        vm.deleteRule()
        advanceUntilIdle()
        assertEquals(ApprovalsPage.RULE, vm.state.value.page)
        assertNotNull(vm.state.value.problem)
        api.refuse = null
        vm.deleteRule()
        advanceUntilIdle()
        assertNull(vm.state.value.page)
        assertEquals(emptyList(), vm.state.value.rules)
    }

    @Test
    fun aLimitIsSetAndTakenAway() = runTest {
        val api = FakeApprovalsApi()
        val vm = model(api)
        vm.openLimit()
        vm.state.value.limit!!.text.setTextAndPlaceCursorAtEnd("12,50")
        vm.setCurrency("eur")
        vm.setPeriod(SpendingPeriod.DAY)
        vm.saveLimit()
        advanceUntilIdle()
        assertEquals(SpendingLimit(1250, "eur", SpendingPeriod.DAY), vm.state.value.spending?.limit)
        vm.openLimit()
        assertEquals("12.50", vm.state.value.limit!!.text.text.toString())
        vm.removeLimit()
        advanceUntilIdle()
        assertNull(vm.state.value.spending?.limit)
    }

    @Test
    fun theLogKeepsWhatWasAllowedAndReadsOn() = runTest {
        val vm = model(FakeApprovalsApi())
        vm.openLog()
        advanceUntilIdle()
        vm.moreLog()
        advanceUntilIdle()
        assertEquals(listOf("u1", "u2"), vm.state.value.log!!.uses.map { it.id })
        assertNull(vm.state.value.log!!.cursor)
    }
}
