import Foundation
import Observation

/// One chat on the Watch: what was said, what is being sent, and the request that waits.
@MainActor @Observable
final class WatchTalk {
    /// A message of the person's that the chat does not have yet.
    struct Outgoing: Identifiable, Equatable {
        enum State: Equatable { case sending, slow, sent, failed(WatchFailure) }

        /// Also its number for the server, which takes a message once however often it is sent.
        let id: UUID
        /// How long they spoke, to show until their words are known.
        var seconds: Int
        var audio: Data?
        var text: String?
        var state = State.sending
        var seq: Int?

        var failed: Bool { if case .failed = state { true } else { false } }
    }

    enum Answering: Equatable { case no, sending(String), slow(String), failed(String, WatchFailure) }

    let chat: WatchChat
    private(set) var messages: [WatchMessage] = []
    private(set) var outgoing: [Outgoing] = []
    private(set) var botWorking = false
    private(set) var loaded = false
    /// Why the chat cannot be read.
    private(set) var failure: WatchFailure?
    private var answering = Answering.no
    /// The request that `answering` is about.
    private var answered: WatchMessage?
    /// The person left a request whose answer was lost. Another answer may be given once the chat is read anew and still asks.
    @ObservationIgnored private var leftUnsure = false
    /// What the person has to see to before their voice can be used. Shown over the chat until closed.
    var obstacle: WatchFailure?

    /// It lives as long as the app.
    @ObservationIgnored private let home: WatchHome
    /// The sign-in this chat was opened under. What was said here is never sent under another.
    @ObservationIgnored private let scope: UUID?
    @ObservationIgnored private var dropped = false
    @ObservationIgnored private var line: Task<Void, Never>?
    @ObservationIgnored private var reading = false
    @ObservationIgnored private var readAgain = false
    /// The screens that keep this up to date, the newest last.
    @ObservationIgnored private var followers: [UUID] = []
    /// Requests that are answered, so that a read from before does not bring them back. One message can ask twice.
    private var closed: [WatchMessage] = []
    @ObservationIgnored private let slowAfter: Duration
    nonisolated static let slow: Duration = .seconds(3)
    private static let turn: Duration = .milliseconds(500)

    init(chat: WatchChat, home: WatchHome, slowAfter: Duration = WatchTalk.slow) {
        self.chat = chat
        self.home = home
        scope = home.scope
        self.slowAfter = slowAfter
    }

    var row: WatchChatRow? { home.row(chat) }

    /// The request that waits for the person: the oldest, as on the iPhone.
    var request: WatchMessage? { messages.first(where: waits) }

    /// Whether `message` is the request that waits, and not one before or after it.
    func asksFor(_ message: WatchMessage) -> Bool { request?.asks(message) == true }

    private func waits(_ message: WatchMessage) -> Bool { message.prompt != nil && !closed.contains { $0.asks(message) } }

    // Reading

    func refresh() async {
        guard !reading else {
            readAgain = true
            return
        }
        reading = true
        defer { reading = false }
        repeat {
            readAgain = false
            await read()
        } while readAgain  // Also when the one who asked first is gone: another may wait for this.
    }

    private func read() async {
        guard let scope = home.scope else { return }
        let left = leftUnsure
        do {
            let reply = try await home.tries.ask(WatchRequest(action: .thread, scope: scope, chat: chat))
            let next = reply.messages ?? []
            if loaded, let asked = next.first(where: waits), asked.id != request?.id { home.tap(.news) }
            messages = next
            if left, leftUnsure {
                leftUnsure = false
                if lost { answering = .no }
            }
            botWorking = reply.botWorking == true
            loaded = true
            failure = nil
            let last = next.compactMap(\.seq).max() ?? 0
            outgoing.removeAll { $0.state == .sent && ($0.seq ?? 0) <= last }
            if botWorking, let row { Task { await home.fetchMoving(row) } }
        } catch {
            guard !dropped else { return }
            let reason = error as? WatchFailure ?? .unavailable
            if reason == .signIn { return home.signedOut() }
            failure = reason
        }
    }

    /// Keeps the chat up to date while it shows. Cancel it when it does not.
    /// Of two screens only the newest asks, and the other goes on after it: the iPhone ends a wait when another comes.
    func follow() async {
        let me = UUID()
        followers.append(me)
        // At once, as a wait that is cancelled ends only when the iPhone answers it.
        await withTaskCancellationHandler { await keepUp(as: me) } onCancel: { Task { @MainActor in self.followers.removeAll { $0 == me } } }
        followers.removeAll { $0 == me }
    }

    private func keepUp(as me: UUID) async {
        var failures = 0
        await refresh()
        while !Task.isCancelled {
            guard followers.last == me else {
                try? await Task.sleep(for: Self.turn)
                continue
            }
            if failure == nil, let scope = home.scope {
                do {
                    let reply = try await home.tries.ask(WatchRequest(action: .wait, scope: scope, chat: chat))
                    guard !Task.isCancelled else { return }
                    failures = 0
                    if reply.changed == true { await refresh() }
                    continue
                } catch {
                    guard !Task.isCancelled, !dropped else { return }
                    let reason = error as? WatchFailure ?? .unavailable
                    if reason == .signIn { return home.signedOut() }
                    // The list, or the sign-in it was for, is out of date.
                    if reason == .reload { await home.load() }
                }
            } else if failure == .reload {
                await home.load()
            }
            failures += 1
            // Away from the iPhone this tries ever less often. `reachable` starts it anew.
            try? await Task.sleep(for: .seconds(min(1 << min(failures, 5), 30)))
            guard !Task.isCancelled else { return }
            await refresh()
        }
    }

    /// Somebody signed out, or another person signed in: nothing more of this goes out, and a request that is open closes.
    func drop() {
        dropped = true
        line?.cancel()
        outgoing = []
        messages = []
    }

    // Sending

    /// Sends what was spoken. It shows at once, and waits its turn behind those before it.
    func send(_ audio: Data, seconds: Int) {
        outgoing.append(Outgoing(id: UUID(), seconds: seconds, audio: audio))
        sendNext(outgoing[outgoing.count - 1].id)
    }

    func retry(_ id: UUID) {
        guard let index = outgoing.firstIndex(where: { $0.id == id }), outgoing[index].failed else { return }
        outgoing[index].state = .sending
        sendNext(id)
    }

    private func sendNext(_ id: UUID) {
        line = Task { [line] in
            let slow = Task { [slowAfter] in
                await home.tries.time.sleep(for: slowAfter)
                if !Task.isCancelled { self.change(id) { if $0.state == .sending { $0.state = .slow } } }
            }
            await line?.value
            await deliver(id)
            slow.cancel()
        }
    }

    /// Until everything under way is sent or failed.
    func settled() async { await line?.value }

    private func change(_ id: UUID, _ change: (inout Outgoing) -> Void) {
        if let index = outgoing.firstIndex(where: { $0.id == id }) { change(&outgoing[index]) }
    }

    /// Tries for a while by itself. Its words are asked for until they are known, and then it is sent under one number.
    private func deliver(_ id: UUID) async {
        guard let message = outgoing.first(where: { $0.id == id }) else { return }
        let spell = home.tries.begin()
        do {
            let text: String
            if let known = message.text {
                text = known
            } else {
                text = try await words(of: message.audio ?? Data(), spell)
                if text.isEmpty { throw WatchFailure.nothingHeard }
                change(id) { $0.text = text }
            }
            let seq = try await home.tries.keep(spell, .send, while: { !dropped }) { attempt in
                try await request { WatchRequest(action: .send, scope: $0, chat: self.chat, text: text, nonce: id, attempt: attempt) }
            }.seq
            change(id) {
                $0.state = .sent
                $0.seq = seq
                $0.audio = nil
            }
            home.tap(.sent)
            await refresh()
        } catch {
            guard !dropped else { return }
            let reason = error as? WatchFailure ?? .sendUnconfirmed
            if reason == .signIn { return home.signedOut() }
            home.tap(.failed)
            if reason == .nothingHeard {
                outgoing.removeAll { $0.id == id }
            } else {
                change(id) { $0.state = .failed(reason) }
            }
            if reason.isObstacle { obstacle = reason }
        }
    }

    /// The words in `audio`, for a message or for an answer to be looked at first.
    func words(of audio: Data) async throws -> String { try await words(of: audio, home.tries.begin()) }

    /// Each try sends the whole recording, as the iPhone may have lost the parts before.
    private func words(of audio: Data, _ spell: WatchTries.Spell) async throws -> String {
        try await home.tries.keep(spell, .transcribe, while: { !dropped }) { attempt in
            try await home.alone { try await self.again { try await self.home.tries.words(of: audio, scope: $0, chat: self.chat, attempt: attempt) } }
        }
    }

    private func request(_ make: @escaping (UUID) -> WatchRequest) async throws -> WatchReply {
        try await again { try await self.home.tries.ask(make($0)) }
    }

    /// A list that is out of date is read again, and then `work` is tried once more.
    private func again<T>(_ work: @escaping (UUID) async throws -> T) async throws -> T {
        guard let scope, !dropped else { throw WatchFailure.unavailable }
        do {
            return try await work(scope)
        } catch WatchFailure.reload {
            await home.load()
            guard home.scope == scope, !dropped else { throw WatchFailure.unavailable }
            return try await work(scope)
        }
    }

    // Answering

    /// How answering `message` goes. Another request in its place starts anew, but is told when it is a changed one.
    func answering(_ message: WatchMessage) -> Answering {
        guard let answered else { return .no }
        if case .failed(_, .rejected) = answering { return answered.id == message.id ? answering : .no }
        return answered.asks(message) ? answering : .no
    }

    /// An answer is on its way, so no other can be given.
    var busy: Bool {
        switch answering {
        case .sending, .slow: true
        default: false
        }
    }

    /// Nobody knows whether the last answer arrived.
    private var lost: Bool { if case .failed(_, .answerUnconfirmed) = answering { true } else { false } }

    /// An answer is on its way, or was lost there.
    var unsure: Bool { busy || lost }

    /// Answers the request once, however often it is tapped, and tries for a while by itself. True when the iPhone took it.
    @discardableResult
    func answer(_ message: WatchMessage, _ answer: String) async -> Bool {
        guard !busy else { return false }
        // After a lost answer only the same one may be tried again.
        var before: WatchFailure?
        if case .failed(let given, .answerUnconfirmed) = answering(message) {
            guard given == answer else { return false }
            before = .answerUnconfirmed
        }
        // Not one that is gone, as from a tap while its page closes.
        guard let prompt = message.prompt, prompt.kind != .phone, asksFor(message) else { return false }
        answered = message
        leftUnsure = false
        answering = .sending(answer)
        let slow = Task { [slowAfter] in
            await home.tries.time.sleep(for: slowAfter)
            if !Task.isCancelled, self.answering == .sending(answer) { self.answering = .slow(answer) }
        }
        defer { slow.cancel() }
        do {
            let nonce = UUID()
            _ = try await home.tries.keep(home.tries.begin(), .answer, lost: before, while: { !dropped && asksFor(message) }) { attempt in
                try await request {
                    WatchRequest(action: .answer, scope: $0, chat: self.chat, text: answer, nonce: nonce, messageId: message.id, prompt: prompt, attempt: attempt)
                }
            }
            closed.append(message)
            answering = .no
            home.tap(.sent)
            await refresh()
            return true
        } catch {
            guard !dropped else { return false }
            var reason = error as? WatchFailure ?? .answerUnconfirmed
            if reason != .signIn, !asksFor(message) {
                // Read meanwhile: it is answered, by a try that seemed lost or on the iPhone, or it asks for something else now.
                guard request?.id == message.id else {
                    answering = .no
                    return false
                }
                reason = .rejected
            }
            home.tap(.failed)
            if reason == .signIn {
                home.signedOut()
            } else {
                answering = .failed(answer, reason)
                // It is not the request that showed any more, so what it is now is read.
                if reason == .rejected { await refresh() }
            }
            return false
        }
    }

    /// The person has seen that an answer did not go through. One that was lost may have arrived, so it is kept until the chat is read anew.
    func forgetAnswer() {
        if lost {
            leftUnsure = true
            Task { await refresh() }
            return
        }
        if case .failed = answering { answering = .no }
    }
}

/// What the page of a request shows. It is never empty: a request that is gone stays there until the page has closed.
struct WatchRequestPage: Equatable {
    private(set) var message: WatchMessage
    /// The request is gone, so the page closes. One that comes meanwhile opens a page of its own.
    private(set) var closes = false

    init(_ message: WatchMessage) { self.message = message }

    /// Takes in the request that waits now.
    mutating func follow(_ request: WatchMessage?) {
        guard !closes else { return }
        if let request { message = request } else { closes = true }
    }
}

extension WatchMessage {
    /// Whether both are the same request. A message can change what it asks.
    func asks(_ other: WatchMessage) -> Bool { id == other.id && prompt == other.prompt }
}

extension WatchChat {
    /// Names the chat, whatever it is called.
    var key: String { "\(kind.rawValue)/\(id)" }
}

extension WatchFailure {
    /// Something to set right elsewhere before trying again can help.
    var isObstacle: Bool {
        switch self {
        case .noVoice, .voiceAccount, .choosePlan, .consent, .microphone, .unlockPhone, .nothingHeard: true
        default: false
        }
    }
}
