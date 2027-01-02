import Foundation
@testable import WatchCode

/// An iPhone that answers as a test says.
@MainActor
final class FakePhone: WatchPhone {
    var reachable = true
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

    static func row(_ id: String, _ name: String, kind: WatchChat.Kind = .bot) -> WatchChatRow {
        WatchChatRow(chat: WatchChat(kind: kind, id: id, name: name, spaceId: "s1"), preview: "", updatedAt: "2027-01-01T02:00:00Z", picture: "k\(id.dropFirst())")
    }

    func count(_ action: WatchRequest.Action) -> Int { asked.filter { $0.action == action }.count }

    func request(_ request: WatchRequest) async throws -> WatchReply {
        asked.append(request)
        if let delay = delays[request.action] { try await Task.sleep(for: delay) }
        guard reachable else { throw WatchFailure.unavailable }
        if var left = refusals[request.action], !left.isEmpty {
            let refusal = left.removeFirst()
            refusals[request.action] = left
            throw refusal
        }
        if request.action != .chats, request.scope != scope { throw WatchFailure.reload }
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

    init() {
        folder = FileManager.default.temporaryDirectory.appending(path: "watch-\(UUID())")
        try! FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        shelf = WatchShelf(folder: folder)
        let taps = taps
        home = WatchHome(phone: phone, shelf: shelf, kept: kept) { taps.all.append($0) }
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
