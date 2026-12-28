package com.nadi2.client.ui

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.bots.BotRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class BotEmailViewModelTest {
    private class Emails(var email: Nadi2Result<String?>) : BotRepository by FakeBots() {
        override suspend fun email(botId: String): Nadi2Result<String?> = email
    }

    @Test
    fun anAddressGivenSinceShowsAtTheNextRead() = runTest {
        val bots = Emails(Nadi2Result.Success(null))
        val vm = BotEmailViewModel(bots, "b1", this)
        vm.load()
        advanceUntilIdle()
        assertNull(vm.address.value)
        bots.email = Nadi2Result.Success("writer@example.test")
        vm.load()
        advanceUntilIdle()
        assertEquals("writer@example.test", vm.address.value)
    }

    @Test
    fun aFailedReadKeepsTheAddress() = runTest {
        val bots = Emails(Nadi2Result.Success("writer@example.test"))
        val vm = BotEmailViewModel(bots, "b1", this)
        vm.load()
        advanceUntilIdle()
        bots.email = Nadi2Result.Failure(Nadi2Error.Network("no server"))
        vm.load()
        advanceUntilIdle()
        assertEquals("writer@example.test", vm.address.value)
    }
}
