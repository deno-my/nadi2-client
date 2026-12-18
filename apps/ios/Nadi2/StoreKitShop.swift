import Foundation
import Nadi2UI
import StoreKit

/// The App Store, for the shared app. Only transactions the App Store signed are handed over, and
/// none is finished until the shared app says the server has it.
final class StoreKitShop: StoreKitBridge {
    func items(productIds: [String], done: @escaping ([StoreItem]) -> Void) {
        Task {
            let products = (try? await Product.products(for: productIds)) ?? []
            done(products.map { StoreItem(productId: $0.id, price: $0.displayPrice, amount: NSDecimalNumber(decimal: $0.price).doubleValue) })
        }
    }

    func buy(productId: String, accountToken: String, done: @escaping (StoreAnswer) -> Void) {
        let failed = StoreAnswer(receipt: nil, pending: false, cancelled: false)
        Task { @MainActor in
            guard let account = UUID(uuidString: accountToken),
                  let product = try? await Product.products(for: [productId]).first,
                  let result = try? await product.purchase(options: [.appAccountToken(account)])
            else { return done(failed) }
            switch result {
            case .success(let signed): done(StoreAnswer(receipt: Self.receipt(signed), pending: false, cancelled: false))
            case .pending: done(StoreAnswer(receipt: nil, pending: true, cancelled: false))
            case .userCancelled: done(StoreAnswer(receipt: nil, pending: false, cancelled: true))
            @unknown default: done(failed)
            }
        }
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
