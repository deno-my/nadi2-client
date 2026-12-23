package com.nadi2.client.ui.audit

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.audit.ActivityLogApi
import com.nadi2.client.data.audit.AuditActor
import com.nadi2.client.data.audit.AuditActorType
import com.nadi2.client.data.audit.AuditChoices
import com.nadi2.client.data.audit.AuditEvent
import com.nadi2.client.data.audit.AuditFilter
import com.nadi2.client.data.audit.AuditPage
import com.nadi2.client.data.audit.AuditRange
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.audit_org_role
import com.nadi2.client.ui.resources.audit_org_role_of
import com.nadi2.client.ui.resources.audit_other
import com.nadi2.client.ui.resources.audit_other_of
import com.nadi2.client.ui.resources.audit_space_added_in
import com.nadi2.client.ui.resources.audit_space_added_of
import com.nadi2.client.ui.resources.audit_space_joined_space
import com.nadi2.client.ui.resources.audit_team_size_of
import com.nadi2.client.ui.resources.audit_tool
import com.nadi2.client.ui.resources.audit_tool_of
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun event(id: String, action: String = "tool.call", target: String? = null, name: String? = null, space: String? = null, type: String? = null) =
    AuditEvent(id, "2026-12-10T01:20:00Z", spaceName = space, actorType = AuditActorType.USER, action = action, targetType = type, targetName = name, targetLabel = target)

private class FakeLog : ActivityLogApi {
    val asked = mutableListOf<Pair<AuditFilter, String?>>()
    var refuse: Nadi2Error? = null

    override suspend fun events(filter: AuditFilter, cursor: String?): Nadi2Result<AuditPage> {
        asked += filter to cursor
        refuse?.let { return Nadi2Result.Failure(it) }
        return Nadi2Result.Success(
            if (cursor == null) AuditPage(listOf(event("e1"), event("e2")), "next", AuditChoices(listOf(AuditActor(AuditActorType.USER, "u", "Aina")), listOf("tool.call")))
            else AuditPage(listOf(event("e3"))),
        )
    }

    override suspend fun export(): Nadi2Result<ByteArray> = refuse?.let { Nadi2Result.Failure(it) } ?: Nadi2Result.Success(byteArrayOf(1))
}

class ActivityLogViewModelTest {
    private val api = FakeLog()

    private fun TestScope.model() = ActivityLogViewModel(api, TestScope(UnconfinedTestDispatcher(testScheduler))).also { it.load() }

    @Test
    fun pagesAddUpAndTheChoicesStay() = runTest {
        val vm = model()
        assertEquals(AuditRange.THIS_MONTH, api.asked.single().first.range)
        vm.more()
        assertEquals(listOf("e1", "e2", "e3"), vm.state.value.events?.map { it.id })
        assertNull(vm.state.value.cursor)
        assertEquals("Aina", vm.state.value.choices?.actors?.single()?.name)
        vm.more()
        assertEquals(2, api.asked.size)
    }

    @Test
    fun aPageThatFailedIsAskedForAgainAndTheRestStays() = runTest {
        val vm = model()
        api.refuse = Nadi2Error.Network("offline")
        vm.more()
        assertTrue(vm.state.value.failed)
        assertEquals(2, vm.state.value.events?.size)
        api.refuse = null
        vm.retry()
        assertEquals(3, vm.state.value.events?.size)
        assertEquals("next", api.asked.last().second)
    }

    @Test
    fun anotherFilterStartsOverAndShowsNoOtherEventsWhenItFails() = runTest {
        val vm = model()
        vm.open(vm.state.value.events!!.first())
        assertTrue(vm.back())
        assertFalse(vm.back())
        api.refuse = Nadi2Error.Network("offline")
        vm.narrow(AuditFilter(actorId = "u", range = AuditRange.ALL))
        assertNull(vm.state.value.events)
        assertTrue(vm.state.value.failed)
        api.refuse = null
        vm.retry()
        assertEquals(AuditFilter("u", range = AuditRange.ALL) to null, api.asked.last())
        assertTrue(vm.state.value.filtered)
        assertFalse(vm.state.value.copy(filter = AuditFilter(range = AuditRange.ALL)).filtered)
    }

    @Test
    fun aPersonNoLongerLetInSeesNoEvents() = runTest {
        val vm = model()
        api.refuse = Nadi2Error.Http(403, "")
        var saved = false
        vm.export { saved = true }
        assertFalse(saved)
        assertTrue(vm.state.value.refused)
        assertNull(vm.state.value.events)
        assertNull(vm.state.value.choices)
    }

    @Test
    fun nothingIsKeptOnceTheSectionCloses() = runTest {
        val vm = model()
        var saved: ByteArray? = null
        vm.export { saved = it }
        assertEquals(1, saved?.size)
        vm.leave()
        assertEquals(ActivityLogState(), vm.state.value)
    }

    @Test
    fun anEventReadsAsASentence() {
        fun words(event: AuditEvent) = event.phrase { "<$it>" }
        assertEquals(AuditPhrase(Res.string.audit_tool), words(event("e")))
        assertEquals(AuditPhrase(Res.string.audit_tool_of, listOf("Gmail")), words(event("e", target = "Gmail")))
        assertEquals(AuditPhrase(Res.string.audit_space_added_of, listOf("Ben")), words(event("e", "space.member.added", name = "Ben", type = "user")))
        assertEquals(AuditPhrase(Res.string.audit_space_added_in, listOf("Ben", "Work")), words(event("e", "space.member.added", name = "Ben", type = "user", space = "Work")))
        assertEquals(AuditPhrase(Res.string.audit_space_joined_space, listOf("Work")), words(event("e", "space.member.joined", space = "Work")))
        assertEquals(AuditPhrase(Res.string.audit_org_role_of, listOf("Ben", "<admin>")), words(event("e", "organization.member.role_changed", target = "admin", name = "Ben", type = "user")))
        assertEquals(AuditPhrase(Res.string.audit_org_role), words(event("e", "organization.member.role_changed")))
        assertEquals(AuditPhrase(Res.string.audit_team_size_of, listOf("XL")), words(event("e", "space.team_computer_size_changed", target = "xl")))
        assertEquals(AuditPhrase(Res.string.audit_other), words(event("e", "new.thing")))
        assertEquals(AuditPhrase(Res.string.audit_other_of, listOf("Door")), words(event("e", "new.thing", target = "Door")))
    }
}
