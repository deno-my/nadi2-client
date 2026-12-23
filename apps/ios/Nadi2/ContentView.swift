import SwiftUI
import UIKit
import Nadi2UI

/// Hosts the shared Compose UI from the Kotlin framework Nadi2UI.
struct ComposeView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController(shop: StoreKitShop())
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}

struct ContentView: View {
    var body: some View {
        ComposeView()
            .ignoresSafeArea()
            .onOpenURL { IosLinks.shared.open(url: $0.absoluteString) }
            // The launch screen's colour, so nothing flashes between it and the first frame.
            .background(Color("LaunchBackground"))
    }
}
