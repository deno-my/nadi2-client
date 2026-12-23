package com.nadi2.client.ui

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.bots.BotEmail
import com.nadi2.client.data.bots.BotRepository
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.bot_email_characters
import com.nadi2.client.ui.resources.bot_email_taken
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class BotEmailViewModelTest {
    private class Emails(var email: BotEmail?, var claim: Nadi2Result<String>) : BotRepository by FakeBots() {
        val claimed = mutableListOf<String>()

        override suspend fun email(botId: String): Nadi2Result<BotEmail?> = Nadi2Result.Success(email)

        override suspend fun claimEmail(botId: String, name: String): Nadi2Result<String> {
            claimed += name
            return claim
        }
    }

    @Test
    fun aClaimedNameBecomesTheAddress() = runTest {
        val bots = Emails(BotEmail("example.test", null), Nadi2Result.Success("writer@example.test"))
        val vm = BotEmailViewModel(bots, "b1", "Writer", this)
        vm.load()
        advanceUntilIdle()
        assertEquals("writer", vm.name.text.toString())
        vm.claim()
        advanceUntilIdle()
        assertEquals(listOf("writer"), bots.claimed)
        assertEquals("writer@example.test", vm.state.value.email?.address)
    }

    @Test
    fun aNameThatCannotBeOneIsNotSent() = runTest {
        val bots = Emails(BotEmail("example.test", null), Nadi2Result.Success(""))
        val vm = BotEmailViewModel(bots, "b1", "Writer", this)
        vm.load()
        advanceUntilIdle()
        vm.name.setTextAndPlaceCursorAtEnd("my bot")
        vm.claim()
        assertEquals(BotMessage.Known(Res.string.bot_email_characters), vm.state.value.problem)
        vm.name.setTextAndPlaceCursorAtEnd("support")
        vm.claim()
        assertEquals(BotMessage.Known(Res.string.bot_email_taken), vm.state.value.problem)
        vm.typing()
        assertNull(vm.state.value.problem)
        assertEquals(emptyList(), bots.claimed)
    }

    @Test
    fun aTakenNameSaysSoInTheServersWords() = runTest {
        val bots = Emails(BotEmail("example.test", null), Nadi2Result.Failure(Nadi2Error.Http(409, "That address isn't available")))
        val vm = BotEmailViewModel(bots, "b1", "Writer", this)
        vm.load()
        advanceUntilIdle()
        vm.claim()
        advanceUntilIdle()
        assertEquals(BotMessage.Server("That address isn't available"), vm.state.value.problem)
        assertNull(vm.state.value.email?.address)
    }

    @Test
    fun nothingIsClaimedBeforeThePersonsOwnEmailIsVerified() = runTest {
        val bots = Emails(BotEmail("example.test", null, canClaim = false), Nadi2Result.Success(""))
        val vm = BotEmailViewModel(bots, "b1", "Writer", this)
        vm.load()
        advanceUntilIdle()
        vm.claim()
        advanceUntilIdle()
        assertEquals(emptyList(), bots.claimed)
    }
}
