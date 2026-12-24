import Nadi2UI
import SwiftUI
import UIKit

@main
struct Nadi2App: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var delegate

    var body: some Scene {
        WindowGroup {
            ContentView()
        }
    }
}

/// Hands the shared app what iOS gives only to the app delegate: the push token, and the tap on a notification that started the app.
final class AppDelegate: NSObject, UIApplicationDelegate {
    func application(_ application: UIApplication, willFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil) -> Bool {
        IosPush.shared.start()
        return true
    }

    func application(_ application: UIApplication, didRegisterForRemoteNotificationsWithDeviceToken deviceToken: Data) {
        IosPush.shared.received(token: deviceToken.map { String(format: "%02x", $0) }.joined())
    }
}
