package com.nadi2.client.data.billing

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Config
import com.nadi2.client.core.Nadi2Result
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class CreditBalanceTest {
    private fun transport(body: String) = AppApiTransport(
        Nadi2Config("https://example.test"), { "t" },
        engine = MockEngine { respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json")) },
    )

    @Test
    fun readsWhoCanAddCredit() = runTest {
        assertEquals(
            Nadi2Result.Success(CreditBalance(0.12, access = true, canManage = true, creditPurchasesEnabled = true)),
            transport("""{"balanceUsd":0.12,"access":true,"canManage":true,"creditPurchasesEnabled":true}""").creditBalance(),
        )
    }

    @Test
    fun anOlderServerStillAnswersTheBalance() = runTest {
        assertEquals(Nadi2Result.Success(CreditBalance(18.4, access = true)), transport("""{"balanceUsd":18.4,"access":true}""").creditBalance())
    }
}
