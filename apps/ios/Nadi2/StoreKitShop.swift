import Foundation
import Nadi2UI
import StoreKit

/// The App Store, for the shared app. Only transactions the App Store signed are handed over, and
/// none is finished until the shared app says the server has it.
final class StoreKitShop: StoreKitBridge {
    /// The products whose prices were shown last, so that buying one does not ask the App Store for it again.
    @MainActor private var shown: [String: Product] = [:]

    func items(productIds: [String], done: @escaping ([StoreItem]) -> Void) {
        Task { @MainActor in
            let products = (try? await Product.products(for: productIds)) ?? []
            for product in products { shown[product.id] = product }
            done(products.map { StoreItem(productId: $0.id, price: $0.displayPrice, amount: NSDecimalNumber(decimal: $0.price).doubleValue) })
        }
    }

    func buy(productId: String, accountToken: String, done: @escaping (StoreAnswer) -> Void) {
        let failed = StoreAnswer(receipt: nil, pending: false, cancelled: false)
        Task { @MainActor in
            guard let account = UUID(uuidString: accountToken), let product = await product(productId) else { return done(failed) }
            guard let result = try? await product.purchase(options: [.appAccountToken(account)]) else {
                // The product itself may be out of date, so the next try reads it again.
                shown[productId] = nil
                return done(failed)
            }
            switch result {
            case .success(let signed): done(StoreAnswer(receipt: Self.receipt(signed), pending: false, cancelled: false))
            case .pending: done(StoreAnswer(receipt: nil, pending: true, cancelled: false))
            case .userCancelled: done(StoreAnswer(receipt: nil, pending: false, cancelled: true))
            @unknown default: done(failed)
            }
        }
    }

    @MainActor private func product(_ id: String) async -> Product? {
        if let product = shown[id] { return product }
        let product = try? await Product.products(for: [id]).first
        shown[id] = product
        return product
    }

    func restore(productIds: [String], done: @escaping ([StoreReceipt]) -> Void) {
        Task {
            // Asks the person to sign in to the App Store when it has to; what is already known still counts if they do not.
            try? await AppStore.sync()
            var owned: [StoreReceipt] = []
            for await signed in Transaction.currentEntitlements {
                if case .verified(let transaction) = signed, productIds.contains(transaction.productID), let receipt = Self.receipt(signed) {
                    owned.append(receipt)
                }
            }
            done(owned)
        }
    }

    func finish(id: String, done: @escaping () -> Void) {
        Task {
            for await signed in Transaction.unfinished {
                if case .verified(let transaction) = signed, String(transaction.id) == id { await transaction.finish() }
            }
            done()
        }
    }

    func watch(productIds: [String], each: @escaping (StoreReceipt) -> Void) -> () -> Void {
        let hand: (VerificationResult<Transaction>) -> Void = { signed in
            if case .verified(let transaction) = signed, productIds.contains(transaction.productID), let receipt = Self.receipt(signed) { each(receipt) }
        }
        let task = Task {
            // Those the server never got the last time, then each new one.
            for await signed in Transaction.unfinished { hand(signed) }
            for await signed in Transaction.updates { hand(signed) }
        }
        return { task.cancel() }
    }

    private static func receipt(_ signed: VerificationResult<Transaction>) -> StoreReceipt? {
        guard case .verified(let transaction) = signed else { return nil }
        return StoreReceipt(id: String(transaction.id), signed: signed.jwsRepresentation)
    }
}
