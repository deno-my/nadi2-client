import Foundation

/// The time. Tests put a made-up one in its place.
@MainActor
protocol WatchTime: AnyObject {
    var now: Duration { get }
    /// Ends early when its task is cancelled.
    func sleep(for time: Duration) async
}

@MainActor
final class RealTime: WatchTime {
    private let start = ContinuousClock.now
    nonisolated init() {}
    var now: Duration { start.duration(to: .now) }
    func sleep(for time: Duration) async { try? await Task.sleep(for: time) }
}

/// Asks the iPhone, and tries again by itself what may only be in the way for a moment: a locked iPhone can take a while to answer.
@MainActor
final class WatchTries {
    /// How long one message or answer is tried. No try begins after it.
    nonisolated static let patience: Duration = .seconds(30)
    /// Between tries. The last one repeats.
    private static let pauses: [Duration] = [.milliseconds(500), .seconds(1), .seconds(2), .seconds(3), .seconds(5)]

    let time: WatchTime
    /// Keeps watchOS from putting the app to sleep until what it gives back is called.
    var stayAwake: () -> () -> Void = { {} }
    /// Whether the person looks at the app. When the wrist drops, watchOS lets it reach the iPhone no more and soon puts it to
    /// sleep. So nothing is given up then, and everything gets its whole time anew once the person is back.
    var active = true {
        didSet {
            guard active, !oldValue else { return }
            cameBack = time.now
            goOn()
        }
    }
    var reachable: Bool { phone.reachable }
    private let phone: WatchPhone
    private let note: (WatchTrouble) -> Void
    private var cameBack = Duration.zero
    private var pausing: [UUID: CheckedContinuation<Void, Never>] = [:]

    /// The tries of one message or answer, which share their time.
    struct Spell { fileprivate let began: Duration }

    init(phone: WatchPhone, time: WatchTime, note: @escaping (WatchTrouble) -> Void) {
        self.phone = phone
        self.time = time
        self.note = note
    }

    func begin() -> Spell { Spell(began: time.now) }

    /// Ends every pause: the iPhone can be reached now, or there is nothing to try for any more.
    func goOn() {
        let all = pausing.values
        pausing = [:]
        for pause in all { pause.resume() }
    }

    /// Runs `work` until it succeeds, is refused, or its time is over. `work` gets the number of the try.
    /// `lost` is what is known from before: a try that may have arrived. That stays so until the iPhone says otherwise.
    func keep<T>(
        _ spell: Spell, _ action: WatchRequest.Action, lost before: WatchFailure? = nil, while goes: () -> Bool, _ work: (Int) async throws -> T
    ) async throws -> T {
        var lost = before
        var attempt = 1
        while true {
            let began = time.now
            func tell(_ failure: WatchFailure?, last: Bool = false) {
                note(WatchTrouble(action: action, attempt: attempt, failure: failure, reachable: phone.reachable, seconds: (time.now - began) / .seconds(1), last: last))
            }
            do {
                let done = try await work(attempt)
                if attempt > 1 { tell(nil) }
                return done
            } catch let reason as WatchFailure {
                guard goes() else { throw reason }
                if reason.isLost { lost = reason }
                let left = Self.patience - (time.now - max(spell.began, cameBack))
                guard reason.mayPass, left > .zero || !active else {
                    tell(reason, last: true)
                    throw reason.saysNothing ? lost ?? reason : reason
                }
                tell(reason)
                let pause = Self.pauses[min(attempt, Self.pauses.count) - 1]
                await self.pause(left > .zero ? min(pause, left) : pause)
                try Task.checkCancellation()
                guard goes() else { throw reason }
                attempt += 1
            }
        }
    }

    private func pause(_ length: Duration) async {
        let id = UUID()
        var timer: Task<Void, Never>?
        await withTaskCancellationHandler {
            await withCheckedContinuation { done in
                guard !Task.isCancelled else { return done.resume() }
                pausing[id] = done
                timer = Task {
                    await time.sleep(for: length)
                    if !Task.isCancelled { end(id) }
                }
            }
        } onCancel: {
            Task { @MainActor in self.end(id) }
        }
        timer?.cancel()
    }

    private func end(_ id: UUID) { pausing.removeValue(forKey: id)?.resume() }

    /// Asks once. An iPhone that never answers counts as lost after a while, so nothing waits for it without end.
    /// Who asked may be gone meanwhile: the answer is still waited for, as others can need it too.
    func ask(_ request: WatchRequest) async throws -> WatchReply {
        let release = request.action.changes ? stayAwake() : {}
        defer { release() }
        var timer: Task<Void, Never>?
        defer { timer?.cancel() }
        return try await withCheckedThrowingContinuation { (waiting: CheckedContinuation<WatchReply, Error>) in
            var open: CheckedContinuation<WatchReply, Error>? = waiting
            func close(_ result: Result<WatchReply, Error>) {
                open?.resume(with: result)
                open = nil
            }
            Task {
                do { close(.success(try await phone.request(request))) } catch { close(.failure(error)) }
            }
            timer = Task {
                await time.sleep(for: request.longest)
                if !Task.isCancelled { close(.failure(request.action.lost)) }
            }
        }
    }

    /// Sends a recording in parts that each fit one message, and answers its words.
    func words(of audio: Data, scope: UUID, chat: WatchChat, attempt: Int = 1) async throws -> String {
        let id = UUID()
        let size = 40_000
        let parts = (audio.count + size - 1) / size
        var reply = WatchReply()
        for part in 0..<parts {
            try Task.checkCancellation()
            let start = audio.startIndex + part * size
            reply = try await ask(
                WatchRequest(
                    action: .transcribe, scope: scope, chat: chat, nonce: id,
                    audio: Data(audio[start..<min(start + size, audio.endIndex)]), part: part, parts: parts, attempt: attempt))
        }
        return (reply.text ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
    }
}

extension WatchRequest.Action {
    /// What a request without an answer means. A message may have gone out all the same.
    var lost: WatchFailure {
        switch self {
        case .send: .sendUnconfirmed
        case .answer: .answerUnconfirmed
        case .transcribe: .voiceFailed
        case .chats, .thread, .wait, .picture: .unavailable
        }
    }

    /// Something the person did, and not only reading.
    var changes: Bool {
        switch self {
        case .send, .answer, .transcribe: true
        case .chats, .thread, .wait, .picture: false
        }
    }
}

private extension WatchRequest {
    /// More than the iPhone takes at the most, where that is known to end. `WatchRelay` has its limits.
    var longest: Duration {
        switch action {
        case .send: .seconds(12)
        // The iPhone may still be at it after this. It takes the same answer once.
        case .answer: .seconds(15)
        // The last part waits for the words, for at most 25 seconds.
        case .transcribe: part == (parts ?? 1) - 1 ? .seconds(28) : .seconds(15)
        case .chats, .thread, .wait, .picture: .seconds(30)
        }
    }
}

extension WatchFailure {
    /// It can be gone in a moment. Anything else is a refusal, or needs the person.
    var mayPass: Bool {
        switch self {
        case .unavailable, .voiceFailed: true
        default: isLost
        }
    }

    /// It may have arrived all the same.
    var isLost: Bool { self == .sendUnconfirmed || self == .answerUnconfirmed }

    /// Tells nothing about a try before it, which may have arrived.
    fileprivate var saysNothing: Bool {
        switch self {
        case .unavailable, .unlockPhone, .reload: true
        default: false
        }
    }
}
