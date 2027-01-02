import Foundation

/// What the iPhone leaves for the Watch: who is signed in, and that something changed. Never a sign-in, a key or a chat.
struct WatchNote {
    /// Nil while the iPhone cannot tell, as before its first unlock.
    var signedIn: Bool?
    var identity: String?
    var roster: String
    var change: String

    func context(at time: Date) -> [String: Any] {
        var context: [String: Any] = [
            WatchContext.rosterRevision: roster, WatchContext.chatRevision: change, WatchContext.callIdentity: "", WatchContext.writtenAt: time.timeIntervalSince1970,
        ]
        if let signedIn { context[WatchContext.signedIn] = signedIn }
        if let identity { context[WatchContext.identityRevision] = identity }
        return context
    }
}

/// The ways from the iPhone to the Watch. Tests put made-up ones in their place.
protocol WatchLine: AnyObject {
    /// Whether there is a Watch with the app on it, and the connection is ready.
    var ready: Bool { get }
    /// Leaves `context` for the next time the Watch's app runs. Only the last is kept.
    func leave(_ context: [String: Any]) throws
    /// Also wakes the Watch's app, which iOS allows a few times a day.
    func wake(_ context: [String: Any])
}

/// Keeps the last note until the Watch has it, and wakes the Watch when somebody signed out or another person signed in, so their bots leave the watch face.
final class WatchNotes {
    private let line: WatchLine
    private var waiting: WatchNote?
    private var told: WatchNote?

    init(line: WatchLine) { self.line = line }

    func leave(_ note: WatchNote, at time: Date = .now) {
        waiting = note
        retry(at: time)
    }

    /// Call when the line gets ready.
    func retry(at time: Date = .now) {
        guard let note = waiting, line.ready else { return }
        let context = note.context(at: time)
        do { try line.leave(context) } catch { return }
        waiting = nil
        guard note.signedIn != nil else { return }
        if told?.signedIn == true, note.identity != told?.identity { line.wake(context) }
        told = note
    }
}
