package com.nadi2.client.data.billing

import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Result
import kotlinx.serialization.Serializable

/**
 * `GET /billing/status`, read leniently: a server from before `canManage` and
 * `creditPurchasesEnabled` were added still answers, with neither known.
 */
@Serializable
data class CreditBalance(
    val balanceUsd: Double? = null,
    val access: Boolean = false,
    val canManage: Boolean? = null,
    val creditPurchasesEnabled: Boolean? = null,
)

suspend fun AppApiTransport.creditBalance(): Nadi2Result<CreditBalance> = get("/billing/status", emptyList(), CreditBalance.serializer())
