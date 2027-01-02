import Foundation
import Observation

/// The chats of one Space, and what the iPhone last said about all of them.
@MainActor @Observable
final class WatchHome {
    private(set) var rows: [WatchChatRow] = []
    /// Every Space, when there are several.
    private(set) var spaces: [WatchSpace] = []
    private(set) var space: String?
    private(set) var failure: WatchFailure?
    private(set) var loading = false
    /// Names the sign-in that requests are for. Nil until the iPhone answered.
    private(set) var scope: UUID?
    /// The open chat.
    var open: WatchChat? {
        didSet {
            guard open != oldValue else { return }
            // A voice note that is not sent yet, or an answer nobody knows the fate of, waits for the person to come back to its chat.
            if let talk, !talk.outgoing.isEmpty || talk.unsure { unsent[talk.chat.key] = talk }
            talk = open.map { chat in unsent.removeValue(forKey: chat.key) ?? WatchTalk(chat: chat, home: self) }
            if let talk { last = talk }
        }
    }
    private(set) var talk: WatchTalk?
    /// The chat that was open last, for its screens to show while they close.
    private(set) var last: WatchTalk?
    /// The pictures of chats, by the name of their look.
    private(set) var pictures: [String: Data] = [:]
    /// Bots at work, by the same name: `watchFrames` pictures side by side.
    private(set) var moving: [String: Data] = [:]
    /// Starts a recording as soon as this chat shows, for a tap on the watch face.
    var listensIn: String?

    /// The way to the iPhone.
    @ObservationIgnored let tries: WatchTries
    @ObservationIgnored let shelf: WatchShelf
    @ObservationIgnored let tap: (WatchTap) -> Void
    @ObservationIgnored private let kept: UserDefaults
    @ObservationIgnored private var news: WatchNews?
    @ObservationIgnored private var again = false
    @ObservationIgnored private var asked: Set<String> = []
    /// The chat the watch face asked for, until the list has it or `patience` is over: nobody wants the Watch to listen much later.
    @ObservationIgnored private var wanted: (chat: WatchChat, until: ContinuousClock.Instant)?
    @ObservationIgnored var patience: Duration = .seconds(12)
    /// Closed chats with something that is not sent, or not known to be.
    @ObservationIgnored private var unsent: [String: WatchTalk] = [:]
    @ObservationIgnored private var voices: Task<Void, Never>?
    /// Goes up with each sign-in and sign-out, so an answer that was under way is dropped.
    @ObservationIgnored private var turn = 0
    private static let spaceKey = "watch.space"
    /// The sign-in that what is kept here, and the bots on the watch face, belong to.
    private static let ownerKey = "watch.owner"

    init(
        phone: WatchPhone, shelf: WatchShelf, kept: UserDefaults = .standard, time: WatchTime = RealTime(),
        note: @escaping (WatchTrouble) -> Void = { WatchLog.write($0) }, tap: @escaping (WatchTap) -> Void = { _ in }
    ) {
        tries = WatchTries(phone: phone, time: time, note: note)
        self.shelf = shelf
        self.kept = kept
        self.tap = tap
        space = kept.string(forKey: Self.spaceKey)
    }

    var spaceName: String? { spaces.first { $0.id == space }?.name }

    /// The request that the screen of `talk` may open by itself: none unless `talk` is the open chat.
    /// As the next chat opens, watchOS first draws the one before it anew, with its request still waiting.
    func request(for talk: WatchTalk) -> WatchMessage? { self.talk === talk ? talk.request : nil }

    /// Opens the same chat with another wait before the line. Only for tests.
    func slowLine(after: Duration) { talk = open.map { WatchTalk(chat: $0, home: self, slowAfter: after) } }

    func row(_ chat: WatchChat) -> WatchChatRow? { rows.first { $0.chat.kind == chat.kind && $0.id == chat.id } }

    func picture(_ row: WatchChatRow) -> Data? { row.picture.flatMap { pictures[$0] } ?? row.avatar }

    /// Reads the list. While one is read, another call reads it once more after.
    func load() async {
        guard !loading else {
            again = true
            return
        }
        loading = true
        defer { loading = false }
        repeat {
            again = false
            await read()
        } while again  // Also when the screen that asked first is gone: another may wait for this.
    }

    private func read() async {
        let turn = turn
        if let until = wanted?.until, until < .now { wanted = nil }
        let wanted = wanted?.chat
        let chosen = space
        do {
            let reply = try await tries.ask(WatchRequest(action: .chats, chat: wanted ?? open, space: chosen, known: Array(pictures.keys.prefix(200))))
            guard turn == self.turn else { return }
            // Another Space was chosen, or another bot tapped, since this was asked.
            guard chosen == space, wanted == self.wanted?.chat else {
                again = true
                return
            }
            if let scope, scope != reply.scope {
                // Somebody else signed in, and the iPhone's word of it is still on its way.
                clear()
                keep(space: nil)
                again = true
                return
            }
            scope = reply.scope
            owned(by: reply.scope?.uuidString)
            failure = nil
            rows = reply.chats ?? []
            spaces = reply.spaces ?? []
            if let now = reply.space, now != space { keep(space: now) }
            for row in rows { if let look = row.picture, let picture = row.avatar { pictures[look] = picture } }
            shelf.show(reply.bots ?? [], rows: rows, pictures: pictures)
            if let wanted {
                self.wanted = nil
                // A bot that is gone opens the app and no more.
                if let row = row(wanted) { open(row, listens: true) }
            } else if let open, row(open) == nil {
                self.open = nil
            }
            Task { await fetchPictures(turn) }
        } catch {
            guard turn == self.turn else { return }
            let reason = error as? WatchFailure ?? .unavailable
            // At the start the iPhone is often found only a moment later. The list is then read again.
            if reason != .unavailable, wanted == self.wanted?.chat { self.wanted = nil }
            if reason == .signIn { return signedOut() }
            failure = reason
        }
    }

    private func keep(space id: String?) {
        space = id
        kept.set(id, forKey: Self.spaceKey)
    }

    func choose(_ next: WatchSpace) async {
        guard next.id != space else { return }
        keep(space: next.id)
        open = nil
        rows = []
        await load()
    }

    func open(_ row: WatchChatRow, listens: Bool = false) {
        open = row.chat
        listensIn = listens ? row.id : nil
    }

    /// A tap on the watch face, or Talk to Bot: opens the chat and listens.
    func talk(to chat: WatchChat) async {
        if scope != nil, let row = row(chat) { return open(row, listens: true) }
        wanted = (chat, .now + patience)
        await load()
    }

    /// Nobody is signed in on the iPhone: nothing of theirs stays here, nor on the watch face.
    func signedOut() {
        clear()
        keep(space: nil)
        shelf.clear()
        failure = .signIn
    }

    /// What was kept for another sign-in goes, also from the watch face.
    private func owned(by owner: String?) {
        guard let owner = owner?.lowercased(), !owner.isEmpty else { return }
        if let before = kept.string(forKey: Self.ownerKey), before != owner { shelf.clear() }
        kept.set(owner, forKey: Self.ownerKey)
    }

    private func clear() {
        turn += 1
        talk?.drop()
        last?.drop()
        for talk in unsent.values { talk.drop() }
        // What waits to try again sees that it is over.
        tries.goOn()
        open = nil
        unsent = [:]
        rows = []
        spaces = []
        scope = nil
        pictures = [:]
        moving = [:]
        asked = []
        wanted = nil
        listensIn = nil
    }

    /// The iPhone left word. Reads again what may have changed while `active`.
    func heard(_ next: WatchNews, active: Bool) async {
        let before = news
        guard next != before else { return }
        news = next
        if next.signedIn == false { return signedOut() }
        if let was = before?.identity, let now = next.identity, was != now {
            clear()
            keep(space: nil)
            failure = nil
        }
        owned(by: next.identity)
        guard active else { return }
        if next.roster != before?.roster || next.identity != before?.identity || failure != nil { await load() }
        if next.chats != before?.chats { await talk?.refresh() }
    }

    /// One recording goes to the iPhone at a time, whichever chat it is for: it puts the parts of one together.
    func alone<T>(_ work: @escaping () async throws -> T) async throws -> T {
        let task = Task { [voices] in
            await voices?.value
            try Task.checkCancellation()
            return try await work()
        }
        voices = Task { _ = try? await task.value }
        return try await withTaskCancellationHandler { try await task.value } onCancel: { task.cancel() }
    }

    private func fetchPictures(_ turn: Int) async {
        for row in rows {
            guard let look = row.picture, pictures[look] == nil else { continue }
            if let picture = await fetch(row.id, look, .row, turn) { pictures[look] = picture }
        }
        for bot in shelf.missing() {
            guard let look = bot.picture, let picture = await fetch(bot.id, look, .face, turn) else { continue }
            shelf.save(picture, of: bot)
        }
    }

    /// Asks for the pictures of a bot at work, once.
    func fetchMoving(_ row: WatchChatRow) async {
        guard row.chat.kind == .bot, let look = row.picture, moving[look] == nil else { return }
        if let strip = await fetch(row.id, look, .moving, turn) { moving[look] = strip }
    }

    /// Each picture is asked for once, however often the list is read. One the iPhone could not give is asked for again after the app was closed.
    private func fetch(_ id: String, _ look: String, _ use: WatchRequest.PictureUse, _ turn: Int) async -> Data? {
        guard turn == self.turn, let scope, asked.insert("\(use.rawValue) \(look)").inserted else { return nil }
        do {
            let picture = try await tries.ask(WatchRequest(action: .picture, scope: scope, bot: id, pictureKey: look, pictureUse: use)).picture
            return turn == self.turn ? picture : nil
        } catch {
            asked.remove("\(use.rawValue) \(look)")
            return nil
        }
    }
}
