import SwiftUI
import UIKit
import Nadi2UI

/// Hosts the shared Compose UI from the Kotlin framework Nadi2UI.
struct ComposeView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController(shop: StoreKitShop(), callSound: { CallSoundLink() })
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}

struct ContentView: View {
    #if DEBUG
    @State private var checksSound = false
    #endif

    var body: some View {
        ComposeView()
            .ignoresSafeArea()
            #if DEBUG
            .sheet(isPresented: $checksSound) { SoundCheckView() }
            #endif
            .onOpenURL { url in
                #if DEBUG
                if SoundCheckView.opens(url) { return checksSound = true }
                #endif
                IosLinks.shared.open(url: url.absoluteString)
            }
            // The launch screen's colour, so nothing flashes between it and the first frame.
            .background(Color("LaunchBackground"))
    }
}
