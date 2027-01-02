import SwiftUI
import WatchConnectivity
import WatchKit
import WidgetKit

@main
struct Nadi2Watch: App {
    @WKApplicationDelegateAdaptor(WatchDelegate.self) private var delegate
    @Environment(\.scenePhase) private var phase
    #if DEBUG
    @Environment(\.dynamicTypeSize) private var systemTextSize
    #endif

    var body: some Scene {
        WindowGroup {
            #if DEBUG
            // The simulator has no setting for the text size.
            ChatsScreen(home: delegate.home, ear: delegate.ear).dynamicTypeSize(WatchDemo.textSize ?? systemTextSize)
            #else
            ChatsScreen(home: delegate.home, ear: delegate.ear)
            #endif
        }
            .onChange(of: phase) { delegate.active = phase == .active }
    }
}

/// Starts the link to the iPhone, also when watchOS starts the app in the background for news of a sign-out.
@MainActor
final class WatchDelegate: NSObject, WKApplicationDelegate {
    let home: WatchHome
    let ear: WatchEar
    private let connection: WatchConnection?
    private var held: [WKRefreshBackgroundTask] = []

    /// Reads what may have changed while nobody looked.
    var active = false {
        didSet {
            home.tries.active = active
            if active, !oldValue { Task { await home.load() } }
        }
    }

    override init() {
        #if DEBUG
        if let demo = WatchDemo.chosen {
            connection = nil
            home = demo.home
            ear = demo.ear
            super.init()
            return
        }
        #endif
        let connection = WatchConnection()
        self.connection = connection
        let shelf = WatchShelf.shared
        shelf.changed = { bots in
            WidgetCenter.shared.reloadTimelines(ofKind: WatchShelf.complicationKind)
            guard bots else { return }
            WidgetCenter.shared.invalidateConfigurationRecommendations()
            Nadi2Shortcuts.updateAppShortcutParameters()
        }
        home = WatchHome(phone: connection, shelf: shelf) { WKInterfaceDevice.current().play($0.haptic) }
        home.tries.stayAwake = { Awake.hold() }
        ear = WatchRecorder()
        super.init()
    }

    func applicationDidFinishLaunching() {
        OldCallKey.forget()
        WatchRecordings.clear()
        guard let connection else { return }
        follow(connection)
    }

    /// watchOS started the app for news from the iPhone, and lets it run until the news is taken in.
    func handle(_ backgroundTasks: Set<WKRefreshBackgroundTask>) {
        for task in backgroundTasks {
            guard task is WKWatchConnectivityRefreshBackgroundTask else {
                task.setTaskCompletedWithSnapshot(false)
                continue
            }
            held.append(task)
            Task {
                try? await Task.sleep(for: .seconds(5))
                finish()
            }
        }
    }

    private func finish() {
        for task in held { task.setTaskCompletedWithSnapshot(false) }
        held = []
    }

    /// Hands each change of the iPhone's to the chats, for as long as the app lives.
    private func follow(_ connection: WatchConnection) {
        let (news, reachable) = withObservationTracking {
            (connection.news, connection.reachable)
        } onChange: { [weak self] in
            Task { @MainActor in self?.follow(connection) }
        }
        Task {
            if reachable { home.tries.goOn() }
            await home.heard(news, active: active)
            // More may be on its way, such as a sign-out. `handle` ends the wait for it.
            let session = WCSession.default
            if session.activationState == .activated, !session.hasContentPending { finish() }
            if reachable, active, home.scope == nil || home.failure != nil { await home.load() }
        }
    }
}

/// Keeps watchOS from putting the app to sleep while the iPhone is asked, as when the wrist drops. watchOS says when it must sleep all
/// the same. What was asked then counts as lost once the app is awake again, and is tried anew.
private enum Awake {
    static func hold() -> () -> Void {
        let over = DispatchSemaphore(value: 0)
        ProcessInfo.processInfo.performExpiringActivity(withReason: "Sending to the iPhone") { expired in
            if expired { over.signal() } else { over.wait() }
        }
        return { over.signal() }
    }
}

/// The app before this one kept a key for calls. There are no calls on the Watch any more, so it goes.
private enum OldCallKey {
    static func forget() {
        SecItemDelete([kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: "nadi2.watch-call", kSecAttrAccount as String: "access"] as CFDictionary)
    }
}

private extension WatchTap {
    var haptic: WKHapticType {
        switch self {
        case .started: .start
        case .stopped: .stop
        case .sent: .success
        case .failed: .failure
        case .news: .notification
        }
    }
}
