import Foundation
import Nadi2UI
import UIKit
import WatchConnectivity

/// The iPhone's side of the Apple Watch app. The shared code answers the Watch with the app's own session, so no sign-in or key leaves the iPhone.
final class WatchLink: NSObject, WCSessionDelegate, WatchLine {
    static let shared = WatchLink()

    private lazy var notes = WatchNotes(line: self)
    private let started = ContinuousClock.now

    /// Also when iOS started the app in the background because the Watch asked something.
    func start() {
        guard WCSession.isSupported() else { return }
        WCSession.default.delegate = self
        WCSession.default.activate()
        WatchBridge.shared.start { notice in
            let note = WatchNote(signedIn: notice.signedIn?.boolValue, identity: notice.identity, roster: notice.roster, change: notice.change)
            DispatchQueue.main.async { self.notes.leave(note) }
        }
    }

    var ready: Bool {
        let session = WCSession.default
        return session.activationState == .activated && session.isPaired && session.isWatchAppInstalled
    }

    func leave(_ context: [String: Any]) throws { try WCSession.default.updateApplicationContext(context) }

    func wake(_ context: [String: Any]) {
        if WCSession.default.isComplicationEnabled { WCSession.default.transferCurrentComplicationUserInfo(context) }
    }

    func session(_ session: WCSession, activationDidCompleteWith state: WCSessionActivationState, error: Error?) { retry() }
    func sessionWatchStateDidChange(_ session: WCSession) { retry() }
    func sessionDidBecomeInactive(_ session: WCSession) {}

    /// The person took another Watch.
    func sessionDidDeactivate(_ session: WCSession) { session.activate() }

    private func retry() { DispatchQueue.main.async { self.notes.retry() } }

    func session(_ session: WCSession, didReceiveMessageData message: Data, replyHandler: @escaping (Data) -> Void) {
        // iOS gives an app in the background a few seconds. This asks for the time a request takes.
        let time = BackgroundTime()
        let came = ContinuousClock.now
        WatchBridge.shared.handle(message: message) { reply in
            replyHandler(reply)
            self.log(message, reply, came)
            time.end()
        }
    }

    /// Writes down what failed, and what the Watch had to ask more than once, with what iOS let the app do then.
    private func log(_ message: Data, _ reply: Data, _ came: ContinuousClock.Instant) {
        guard let asked = try? JSONDecoder().decode(Asked.self, from: message) else { return }
        let failure = (try? JSONDecoder().decode(Answered.self, from: reply))?.error
        let attempt = asked.attempt ?? 1
        guard failure != nil || attempt > 1 else { return }
        let seconds = (ContinuousClock.now - came) / .seconds(1)
        let age = (came - started) / .seconds(1)
        let reachable = WCSession.default.isReachable
        DispatchQueue.main.async {
            let app = UIApplication.shared
            let place = switch app.applicationState {
            case .active: "open"
            case .inactive: "inactive"
            default: "in the background, \(Int(min(app.backgroundTimeRemaining, 999))) s left"
            }
            WatchLog.write(
                WatchTrouble(action: asked.action, attempt: attempt, failure: failure, reachable: reachable, seconds: seconds),
                ", app \(place), \(app.isProtectedDataAvailable ? "unlocked" : "locked"), came \(String(format: "%.1f", age)) s after the start")
        }
    }

    /// The fixed words and the number of a request and its answer, and nothing else of them.
    private struct Asked: Decodable {
        let action: WatchRequest.Action
        let attempt: Int?
    }

    private struct Answered: Decodable { let error: WatchFailure? }
}

/// Keeps iOS from putting the app to sleep until `end`. When iOS runs out of patience, a wait for news ends, and the Watch asks again.
private final class BackgroundTime {
    private let lock = NSLock()
    private var task = UIBackgroundTaskIdentifier.invalid

    init() {
        let task = UIApplication.shared.beginBackgroundTask(withName: "watch") {
            WatchBridge.shared.endWait()
            // The reply of that wait ends this. It goes first, or the Watch would wait for it in vain.
            DispatchQueue.main.asyncAfter(deadline: .now() + 1) { self.end() }
        }
        lock.withLock { self.task = task }
    }

    func end() {
        let task = lock.withLock {
            defer { self.task = .invalid }
            return self.task
        }
        if task != .invalid { UIApplication.shared.endBackgroundTask(task) }
    }
}
