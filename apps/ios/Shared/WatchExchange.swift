import Foundation

// What the Watch asks the iPhone, and what it answers. The iPhone's side is WatchExchange.kt in
// shared/data, and tests on both sides read the same samples. Every field that an older Watch or
// iPhone does not send is optional.

struct WatchChat: Codable, Identifiable, Hashable {
    enum Kind: String, Codable { case bot, group }

    let kind: Kind
    let id: String
    let name: String
    /// The Space the chat is in, where its requests go.
    var spaceId: String?
}

/// A chat as the list shows it. Requests name the chat alone, so they stay small.
struct WatchChatRow: Codable, Identifiable, Equatable {
    enum Doing: String, Codable {
        case needsYou, working, quiet

        /// A newer iPhone app can have a word this Watch does not know.
        init(from decoder: Decoder) throws {
            self = Self(rawValue: try decoder.singleValueContainer().decode(String.self)) ?? .quiet
        }
    }

    let chat: WatchChat
    /// Not shown: an iPhone app before this one may send the words of a permission here.
    let preview: String
    let updatedAt: String
    var color: String?
    var avatar: Data?
    var space: String?
    var doing: Doing?
    var unread: Bool?
    /// Names the bot's look, so the Watch keeps its picture until it changes.
    var picture: String?
    var bubble: String?
    var bubbleText: String?

    var id: String { chat.id }
}

struct WatchBot: Codable, Equatable {
    let id: String
    let name: String
    var color: String?
    /// The name of the bot's Space, to tell bots of the same name apart on the watch face.
    var space: String?
    var spaceId: String?
    var picture: String?
}

struct WatchSpace: Codable, Identifiable, Equatable {
    let id: String
    let name: String
    var unread: Int?
    var personal: Bool?
}

struct WatchRequest: Codable {
    /// `wait` answers once the chat may have changed, so the Watch hears of replies while the
    /// iPhone app sleeps.
    enum Action: String, Codable { case chats, thread, wait, send, answer, transcribe, picture }
    enum PictureUse: String, Codable { case face, row, moving }

    static let currentVersion = 2

    let action: Action
    var scope: UUID?
    var chat: WatchChat?
    var text: String?
    /// The same number on a retry, so the server takes a message once.
    var nonce: UUID?
    var messageId: String?
    var prompt: WatchPrompt?
    /// A recording goes in parts that each fit one message; the nonce names the recording.
    var audio: Data?
    var part: Int?
    var parts: Int?
    var bot: String?
    var pictureKey: String?
    var pictureUse: PictureUse?
    var version: Int? = currentVersion
    var space: String?
    var known: [String]?
    /// Which try of a message or an answer this is, for the iPhone's log alone.
    var attempt: Int?
}

struct WatchReply: Codable {
    var scope: UUID?
    var chats: [WatchChatRow]?
    /// The bots of every Space, for the watch face and Shortcuts.
    var bots: [WatchBot]?
    var messages: [WatchMessage]?
    var botWorking: Bool?
    var text: String?
    /// For `wait`: the chat may have changed. Absent when the wait ran out first.
    var changed: Bool?
    var picture: Data?
    var error: WatchFailure?
    var space: String?
    /// Every Space, when there are several.
    var spaces: [WatchSpace]?
    var seq: Int?
}

/// How many pictures `moving` holds, from left to right.
let watchFrames = 12

/// Keys of the context the iPhone leaves for the Watch.
enum WatchContext {
    static let chatRevision = "chatRevision"
    static let rosterRevision = "rosterRevision"
    static let identityRevision = "identityRevision"
    /// Read only by the app before this one. Empty means that no call is possible, and it forgets its key.
    static let callIdentity = "callIdentity"
    /// False once nobody is signed in on the iPhone; absent while it cannot tell.
    static let signedIn = "signedIn"
    /// When the iPhone wrote this, in seconds since 1970. What comes by two ways can come in the wrong order.
    static let writtenAt = "writtenAt"
}

enum WatchFailure: String, Codable, Error {
    case unlockPhone, signIn, consent, unavailable, reload, rejected, sendRejected
    case sendUnconfirmed, answerUnconfirmed, noVoice, voiceFailed, voiceAccount, choosePlan, voiceBusy
    /// Raised on the Watch itself.
    case microphone, nothingHeard

    init(from decoder: Decoder) throws {
        self = WatchFailure(rawValue: try decoder.singleValueContainer().decode(String.self)) ?? .unavailable
    }
}

struct WatchMessage: Codable, Identifiable, Equatable {
    let id: String
    let fromUser: Bool
    /// The other person who wrote it, in a group.
    var author: String?
    let text: String
    var prompt: WatchPrompt?
    /// The bot that wrote it, in a group.
    var bot: String?
    var seq: Int?
}

struct WatchPrompt: Codable, Equatable, Hashable {
    struct Option: Codable, Identifiable, Equatable, Hashable {
        let id: String
        let label: String
        var outcome: String?
    }

    enum Kind: String, Codable {
        case question, phone
    }

    let kind: Kind
    /// For `phone`, the title of a permission, or empty when the iPhone says no more.
    let title: String
    var detail: String?
    let options: [Option]
    /// The bot asks for something secret, which the iPhone does not name.
    var secret: Bool?
}

extension WatchPrompt {
    /// What this Watch does not know is for the iPhone, and nothing of it shows. So is a permission as an iPhone app before this one sends it.
    init(from decoder: Decoder) throws {
        let values = try decoder.container(keyedBy: CodingKeys.self)
        guard let kind = Kind(rawValue: try values.decode(String.self, forKey: .kind)) else {
            self.init(kind: .phone, title: "", options: [])
            return
        }
        self.init(
            kind: kind, title: try values.decode(String.self, forKey: .title), detail: try values.decodeIfPresent(String.self, forKey: .detail),
            options: try values.decode([Option].self, forKey: .options), secret: try values.decodeIfPresent(Bool.self, forKey: .secret))
    }
}
