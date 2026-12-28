package com.nadi2.client.ui

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.onboarding.OnboardingApi
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The id a store purchase carries, which ties it to the workspace that pays. It never changes, so it
 * can be asked for before the tap that needs it. It is kept only while [owner], the sign-in and the
 * organization in use, stays the same.
 */
internal class StoreAccount(private val api: OnboardingApi, private val owner: () -> Any?) {
    private class Known(val owner: Any?, val token: String)

    private var known: Known? = null
    private val asking = Mutex()

    /** Asks the server only when it has not answered for this owner yet. A second caller waits for the first one's answer. */
    suspend fun token(): Nadi2Result<String> = asking.withLock {
        val asked = owner()
        known?.takeIf { it.owner == asked }?.let { return@withLock Nadi2Result.Success(it.token) }
        known = null
        val answer = api.storeAccountToken()
        // Someone else is here by now, and the answer may be for either of them.
        if (owner() != asked) return@withLock Nadi2Result.Failure(Nadi2Error.Unexpected(""))
        if (answer is Nadi2Result.Success) known = Known(asked, answer.value)
        answer
    }
}
