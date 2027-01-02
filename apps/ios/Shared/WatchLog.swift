import Foundation
import os

/// Why something between the Watch and the iPhone failed, for the system log of each. It can hold no words, names, ids or answers:
/// it is made of fixed words and numbers only.
struct WatchTrouble: CustomStringConvertible {
    let action: WatchRequest.Action
    /// Counts the tries of one message or answer, from 1.
    let attempt: Int
    /// Nil when it came through after others that failed.
    var failure: WatchFailure?
    var reachable: Bool
    var seconds: Double
    /// Nothing tries again by itself after this.
    var last = false

    var description: String {
        let end = failure.map { "failed: \($0.rawValue)\(last ? ", gave up" : "")" } ?? "came through"
        return "\(action.rawValue) try \(attempt) \(end), reachable \(reachable ? "yes" : "no"), \(String(format: "%.1f", seconds)) s"
    }
}

/// In Console, or a sysdiagnose: `subsystem:com.nadi2.watch`. The same on both sides.
enum WatchLog {
    private static let logger = Logger(subsystem: "com.nadi2.watch", category: "link")

    /// Notices are kept on the device. Only what cannot hold a person's words comes here.
    static func write(_ trouble: WatchTrouble, _ more: String = "") { logger.notice("\(trouble.description, privacy: .public)\(more, privacy: .public)") }

    /// The system's own number for a message that WatchConnectivity could not bring.
    static func write(_ action: WatchRequest.Action, code: Int, reachable: Bool) {
        logger.notice("\(action.rawValue, privacy: .public) not brought: code \(code, privacy: .public), reachable \(reachable ? "yes" : "no", privacy: .public)")
    }
}
