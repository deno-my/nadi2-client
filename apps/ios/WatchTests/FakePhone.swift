import Foundation
@testable import WatchCode

/// An iPhone that answers as a test says.
@MainActor
final class FakePhone: WatchPhone {
    var reachable = true
    /// Counts the time of `delays`.
    var time: WatchTime = RealTime()
    /// Nobody knows what becomes of these actions. They do not arrive.
    var unsure: Set<WatchRequest.Action> = []
    /// The next requests of an action arrive and their answers are lost.
    var losses: [WatchRequest.Action: Int] = [:]
    /// The next requests of an action arrive, and nothing ever says so.
    var hangs: [WatchRequest.Action: Int] = [:]
    private(set) var askedAt: [Duration] = []
    private(set) var asked: [WatchRequest] = []
    var scope = UUID()
    var rows = [FakePhone.row("b1", "Writer"), FakePhone.row("b2", "Travel")]
    var spaces: [WatchSpace]?
    var space = "s1"
    var bots = [WatchBot(id: "b1", name: "Writer", color: "#8A694A", picture: "k1"), WatchBot(id: "b2", name: "Travel", picture: "k2")]
    var messages: [WatchMessage] = []
    var working = false
    /// Refuses the next requests of an action, one after the other.
    var refusals: [WatchRequest.Action: [WatchFailure]] = [:]
    /// Waits before it answers an action.
    var delays: [WatchRequest.Action: Duration] = [:]
    var words = ["Hello"]
    var changed: [Bool] = []
    /// A wait goes on when whoever asked is gone, as the Watch's own does.
    var holdsWaits = false
    private var nextSeq = 100
    private var taken: [UUID: Int] = [:]
    /// The answers that arrived, by request.
    private(set) var answers: [String: String] = [:]

    static func row(_ id: String, _ name: String, kind: WatchChat.Kind = .bot) -> WatchChatRow {
        WatchChatRow(chat: WatchChat(kind: kind, id: id, name: name, spaceId: "s1"), preview: "", updatedAt: "2027-01-01T02:00:00Z", picture: "k\(id.dropFirst())")
    }

    func count(_ action: WatchRequest.Action) -> Int { asked.filter { $0.action == action }.count }

    func request(_ request: WatchRequest) async throws -> WatchReply {
        asked.append(request)
        askedAt.append(time.now)
        if let delay = delays[request.action] {
            await time.sleep(for: delay)
            try Task.checkCancellation()
        }
        guard reachable else { throw WatchFailure.unavailable }
        if var left = refusals[request.action], !left.isEmpty {
            let refusal = left.removeFirst()
            refusals[request.action] = left
            throw refusal
        }
        if unsure.contains(request.action) { throw request.action.lost }
        if request.action != .chats, request.scope != scope { throw WatchFailure.reload }
        let reply = try await answer(request)
        if let left = hangs[request.action], left > 0 {
            hangs[request.action] = left - 1
            await withCheckedContinuation { held.append($0) }
        }
        if let left = losses[request.action], left > 0 {
            losses[request.action] = left - 1
            throw request.action.lost
        }
        return reply
    }

    private var held: [CheckedContinuation<Void, Never>] = []

    /// Lets go of what hangs, so that no test leaves it behind.
    func letGo() {
        held.forEach { $0.resume() }
        held = []
    }

    private func answer(_ request: WatchRequest) async throws -> WatchReply {
        switch request.action {
        case .chats:
            space = request.space.flatMap { asked in spaces?.first { $0.id == asked }?.id } ?? space
            return WatchReply(scope: scope, chats: rows, bots: bots, space: space, spaces: spaces)
        case .thread:
            return WatchReply(messages: messages, botWorking: working)
        case .wait:
            if changed.isEmpty, holdsWaits { await Task { try? await Task.sleep(for: .seconds(20)) }.value }
            if changed.isEmpty { try await Task.sleep(for: .seconds(60)) }
            return WatchReply(changed: changed.removeFirst())
        case .send:
            // As the server does: one number is one message.
            if let seq = taken[request.nonce!] { return WatchReply(seq: seq) }
            nextSeq += 1
            taken[request.nonce!] = nextSeq
            messages.append(WatchMessage(id: "m\(nextSeq)", fromUser: true, text: request.text!, seq: nextSeq))
            return WatchReply(seq: nextSeq)
        case .answer:
            // As the iPhone does: the answer it took before is fine, and another one is not.
            guard messages.contains(where: { $0.id == request.messageId && $0.prompt == request.prompt }) else {
                guard answers[request.messageId!] == request.text else { throw WatchFailure.rejected }
                return WatchReply()
            }
            answers[request.messageId!] = request.text
            messages.removeAll { $0.id == request.messageId }
            return WatchReply()
        case .transcribe:
            guard request.part == request.parts! - 1 else { return WatchReply() }
            return WatchReply(text: words.count > 1 ? words.removeFirst() : words[0])
        case .picture:
            return WatchReply(picture: onePixel)
        }
    }
}

/// A whole picture.
let onePixel = Data(base64Encoded: "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==")!

@MainActor
struct Watch {
    let phone = FakePhone()
    let home: WatchHome
    let shelf: WatchShelf
    let folder: URL
    let taps = Taps()
    let kept = UserDefaults(suiteName: "watch-\(UUID())")!

    final class Taps { var all: [WatchTap] = [] }
    final class Log { var all: [WatchTrouble] = [] }
    let log = Log()

    init(time: WatchTime = RealTime()) {
        folder = FileManager.default.temporaryDirectory.appending(path: "watch-\(UUID())")
        try! FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        shelf = WatchShelf(folder: folder)
        let taps = taps
        phone.time = time
        let log = log
        home = WatchHome(phone: phone, shelf: shelf, kept: kept, time: time, note: { log.all.append($0) }) { taps.all.append($0) }
    }

    /// Opens a chat whose slow line comes after a fraction of the real time.
    func talk(slowAfter: Duration = .milliseconds(150)) async -> WatchTalk {
        await home.load()
        home.open = home.rows[0].chat
        home.slowLine(after: slowAfter)
        await home.talk!.refresh()
        return home.talk!
    }
}

/// Waits for what comes soon.
@MainActor
func soon(_ what: () -> Bool) async -> Bool {
    for _ in 0..<200 {
        if what() { return true }
        try? await Task.sleep(for: .milliseconds(10))
    }
    return what()
}

/// Time that stands still until a test lets it pass.
@MainActor
final class FakeTime: WatchTime {
    private(set) var now = Duration.zero
    private var sleepers: [UUID: (until: Duration, wake: CheckedContinuation<Void, Never>)] = [:]

    func sleep(for time: Duration) async {
        let id = UUID()
        await withTaskCancellationHandler {
            await withCheckedContinuation { wake in
                if Task.isCancelled { wake.resume() } else { sleepers[id] = (now + time, wake) }
            }
        } onCancel: {
            Task { @MainActor in self.sleepers.removeValue(forKey: id)?.wake.resume() }
        }
    }

    /// Lets `time` pass, and everything that waits for some of it go on in its turn.
    func pass(_ time: Duration) async {
        let end = now + time
        await settle()
        while let next = sleepers.values.map(\.until).min(), next <= end {
            now = max(now, next)
            for (id, sleeper) in sleepers where sleeper.until <= now {
                sleepers[id] = nil
                sleeper.wake.resume()
            }
            await settle()
        }
        now = end
    }

    /// Everything here runs on the main actor, so it is done once it had enough turns. No real time counts.
    func settle() async { for _ in 0..<300 { await Task.yield() } }
}
