package com.nadi2.client.ui.spaces

import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.spaces.SpacePolicy
import com.nadi2.client.data.spaces.SpacesApi
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers

class SpaceRulesTest {
    /** Keeps the rules of one space, and holds each save until it is let go. */
    private class HeldSpaces(others: SpacesApi) : SpacesApi by others {
        var kept = SpacePolicy(canEdit = true)
        val saves = mutableListOf<Boolean>()
        val hold = CompletableDeferred<Unit>()

        override suspend fun policy(spaceId: String) = Nadi2Result.Success(kept)

        override suspend fun savePolicy(spaceId: String, policy: SpacePolicy): Nadi2Result<SpacePolicy> {
            saves += policy.membersCreateBots
            hold.await()
            kept = policy
            return Nadi2Result.Success(policy)
        }
    }

    @Test
    fun aSaveFromBeforeThePageWasOpenedAgainIsNotUndone() {
        val none = Proxy.newProxyInstance(SpacesApi::class.java.classLoader, arrayOf(SpacesApi::class.java)) { _, method, _ -> error("${method.name} was not expected") } as SpacesApi
        val spaces = HeldSpaces(none)
        val rules = SpaceRules(spaces, { null }, CoroutineScope(Dispatchers.Unconfined))
        rules.open("s1")
        rules.letCreate(false)
        rules.close()
        rules.open("s1")
        assertEquals(true, rules.state.value.policy?.membersCreateBots)

        spaces.hold.complete(Unit)

        assertEquals(listOf(false), spaces.saves)
        assertEquals(false, spaces.kept.membersCreateBots)
        assertEquals(false, rules.state.value.policy?.membersCreateBots)
    }
}
