import Foundation

/// The iPhone, as the Watch's screens ask it. Tests put a made-up one in its place.
@MainActor
protocol WatchPhone: AnyObject {
    var reachable: Bool { get }
    /// Throws a `WatchFailure` for a refusal and for a lost answer.
    func request(_ request: WatchRequest) async throws -> WatchReply
}

extension WatchPhone {
    /// Sends a recording in parts that each fit one message, and answers its words.
    func words(of audio: Data, scope: UUID, chat: WatchChat) async throws -> String {
        let id = UUID()
        let size = 40_000
        let parts = (audio.count + size - 1) / size
        var reply = WatchReply()
        for part in 0..<parts {
            try Task.checkCancellation()
            let start = audio.startIndex + part * size
            reply = try await request(
                WatchRequest(
                    action: .transcribe, scope: scope, chat: chat, nonce: id,
                    audio: Data(audio[start..<min(start + size, audio.endIndex)]), part: part, parts: parts))
        }
        return (reply.text ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
    }
}

/// What the wrist feels.
enum WatchTap { case started, stopped, sent, failed, news }

/// What the iPhone left for the Watch to read when it can.
struct WatchNews: Equatable {
    var identity: String?
    var roster: String?
    var chats: String?
    var signedIn: Bool?
    var writtenAt = 0.0

    init(_ context: [String: Any]) {
        identity = context[WatchContext.identityRevision] as? String
        roster = context[WatchContext.rosterRevision] as? String
        chats = context[WatchContext.chatRevision] as? String
        signedIn = context[WatchContext.signedIn] as? Bool
        writtenAt = context[WatchContext.writtenAt] as? Double ?? 0
    }

    /// The one written last. What the iPhone sends at a sign-out can come before or after what it left.
    static func latest(_ one: WatchNews, _ other: WatchNews) -> WatchNews { other.writtenAt > one.writtenAt ? other : one }
}
