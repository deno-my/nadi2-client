package com.nadi2.client.data.onboarding

import kotlinx.coroutines.flow.Flow

/** A plan as the app store sells it: [price] is the store's own text, in the person's currency. */
class StorePlan(val interval: PlanInterval, val price: String, val amount: Double)

/** An amount of credit as the app store sells it, at the store's own [price]. */
class StoreCredit(val dollars: Int, val price: String)

/** A purchase the store signed. It stays in the store's queue until [PlanStore.finish]. */
class StorePurchase(val id: String, val signedTransaction: String)

sealed interface PurchaseOutcome {
    class Bought(val purchase: StorePurchase) : PurchaseOutcome

    /** Someone else must approve it first, such as a parent. It arrives in [PlanStore.updates]. */
    data object Pending : PurchaseOutcome
    data object Cancelled : PurchaseOutcome
    data object Failed : PurchaseOutcome
}

/** The device's app store. */
interface PlanStore {
    /** Both plans with their prices, or an empty list when the store could not give them. */
    suspend fun plans(): List<StorePlan>

    /** Shows the store's own purchase sheet. [accountToken] ties the purchase to the workspace. */
    suspend fun buy(interval: PlanInterval, accountToken: String): PurchaseOutcome

    /** The amounts of credit on sale, the smallest first, or an empty list when the store could not give them. */
    suspend fun credits(): List<StoreCredit>

    suspend fun buyCredit(dollars: Int, accountToken: String): PurchaseOutcome

    /** The live purchases of this store account. May ask the person to sign in to the store. */
    suspend fun restore(): List<StorePurchase>

    suspend fun finish(id: String)

    /** Purchases that arrive by themselves: approved later, renewed, or not delivered last time. */
    val updates: Flow<StorePurchase>
}
