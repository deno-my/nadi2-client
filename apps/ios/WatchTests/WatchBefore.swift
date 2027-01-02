import Foundation

/// How the Watch app before this one reads an answer. It stays on a Watch until the Watch updates, so
/// do not change this.
enum WatchBefore {
    struct Chat: Codable {
        enum Kind: String, Codable { case bot, group }
        let kind: Kind
        let id: String
        let name: String
        var spaceId: String?
    }

    struct Row: Codable {
        let chat: Chat
        let preview: String
        let updatedAt: String
        var color: String?
        var avatar: Data?
        var space: String?
    }

    struct Bot: Codable {
        let id: String
        let name: String
        var color: String?
        var space: String?
        var spaceId: String?
        var picture: String?
    }

    struct Prompt: Codable {
        struct Option: Codable {
            let id: String
            let label: String
            let outcome: String?
        }
        enum Kind: String, Codable { case question, approval, phone }
        let kind: Kind
        let title: String
        let detail: String?
        let options: [Option]
        var approvalEffectId: String?
    }

    struct Message: Codable {
        let id: String
        let fromUser: Bool
        var author: String?
        let text: String
        let prompt: Prompt?
    }

    enum Failure: String, Codable {
        case unlockPhone, signIn, consent, unavailable, reload, rejected, sendRejected
        case sendUnconfirmed, answerUnconfirmed, noVoice, voiceFailed, voiceAccount, microphone
    }

    struct Reply: Codable {
        var scope: UUID?
        var chats: [Row]?
        var bots: [Bot]?
        var messages: [Message]?
        var botWorking: Bool?
        var transcribe: Bool?
        var liveSpace: String?
        var text: String?
        var changed: Bool?
        var picture: Data?
        var error: Failure?
    }
}
