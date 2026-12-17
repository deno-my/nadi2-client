package com.nadi2.client.ui

import com.nadi2.client.data.onboarding.PlanInterval
import com.nadi2.client.data.onboarding.PlanStore
import com.nadi2.client.data.onboarding.PurchaseOutcome
import com.nadi2.client.data.onboarding.StoreCredit
import com.nadi2.client.data.onboarding.StorePlan
import com.nadi2.client.data.onboarding.StorePurchase
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** A product as StoreKit describes it. */
class StoreItem(val productId: String, val price: String, val amount: Double)

/** A verified StoreKit transaction: its id, and the signed text (JWS) the server checks. */
class StoreReceipt(val id: String, val signed: String)

/** What became of a purchase: [receipt] when bought, or one of the flags; none of them is a failure. */
class StoreAnswer(val receipt: StoreReceipt?, val pending: Boolean, val cancelled: Boolean)

/** StoreKit 2, which only Swift can call. The app's shell implements it (`StoreKitShop.swift`). Every answer may come on any thread. */
interface StoreKitBridge {
    fun items(productIds: List<String>, done: (List<StoreItem>) -> Unit)

    fun buy(productId: String, accountToken: String, done: (StoreAnswer) -> Unit)

    fun restore(productIds: List<String>, done: (List<StoreReceipt>) -> Unit)

    fun finish(id: String, done: () -> Unit)

    /** Hands over each transaction that arrives by itself, until the returned function is called. */
    fun watch(productIds: List<String>, each: (StoreReceipt) -> Unit): () -> Unit
}

/** The App Store's plans, with the prices it gives for the person's country. */
internal class AppStorePlans(private val shop: StoreKitBridge) : PlanStore {
    override suspend fun plans(): List<StorePlan> = ask { done -> shop.items(PRODUCTS.values.toList(), done) }.mapNotNull { item ->
        PRODUCTS.entries.firstOrNull { it.value == item.productId }?.let { StorePlan(it.key, item.price, item.amount) }
    }

    override suspend fun buy(interval: PlanInterval, accountToken: String) = buy(PRODUCTS.getValue(interval), accountToken)

    override suspend fun credits(): List<StoreCredit> {
        val sold = ask<List<StoreItem>> { done -> shop.items(CREDITS.values.toList(), done) }.associateBy { it.productId }
        return CREDITS.mapNotNull { (dollars, product) -> sold[product]?.let { StoreCredit(dollars, it.price) } }
    }

    override suspend fun buyCredit(dollars: Int, accountToken: String) = buy(CREDITS.getValue(dollars), accountToken)

    private suspend fun buy(productId: String, accountToken: String): PurchaseOutcome {
        val answer = ask { done -> shop.buy(productId, accountToken, done) }
        return when {
            answer.receipt != null -> PurchaseOutcome.Bought(answer.receipt.purchase())
            answer.pending -> PurchaseOutcome.Pending
            answer.cancelled -> PurchaseOutcome.Cancelled
            else -> PurchaseOutcome.Failed
        }
    }

    override suspend fun restore(): List<StorePurchase> = ask { done -> shop.restore(PRODUCTS.values.toList(), done) }.map { it.purchase() }

    override suspend fun finish(id: String) = ask { done -> shop.finish(id) { done(Unit) } }

    override val updates: Flow<StorePurchase> = callbackFlow {
        val stop = shop.watch(PRODUCTS.values + CREDITS.values) { trySend(it.purchase()) }
        awaitClose { stop() }
    }

    private fun StoreReceipt.purchase() = StorePurchase(id, signed)

    private suspend fun <T> ask(call: (done: (T) -> Unit) -> Unit): T = suspendCancellableCoroutine { continuation ->
        call { if (continuation.isActive) continuation.resume(it) }
    }

    private companion object {
        val PRODUCTS = mapOf(PlanInterval.MONTH to "com.nadi2.app.sub.monthly", PlanInterval.YEAR to "com.nadi2.app.sub.yearly")
        val CREDITS = listOf(5, 20, 50, 100).associateWith { "com.nadi2.app.credits.$it" }
    }
}
