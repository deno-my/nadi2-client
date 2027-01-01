import AppIntents
import Foundation
import ImageIO
import SwiftUI

/// A bot the watch face can offer, as the Watch app last listed it. Saved lists of older versions
/// must still be read, so every new field is optional.
struct WatchShelfChat: Codable, Hashable, Identifiable {
    let kind: String
    let id: String
    let name: String
    var color: String?
    /// The small picture of the list, for a face that has no sharp one yet.
    var avatar: Data?
    /// The bot's Space, named when the account has several.
    var space: String?
    var spaceId: String?
    /// Names the bot's look. A sharp picture for the face is saved under it.
    var picture: String?
}

/// The bots the Watch app saves for its complications, in the App Group both can read.
final class WatchShelf {
    /// Saved with each complication on a watch face, so it never changes.
    static let complicationKind = "WatchChatComplication"
    static let scheme = "nadi2-watch"

    /// The one in the App Group. The Watch app is `<app>.watchkitapp` and its complications `<app>.watchkitapp.complications`.
    static let shared = WatchShelf(
        folder: Bundle.main.bundleIdentifier?.components(separatedBy: ".watchkitapp").first
            .flatMap { FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: "group.\($0)") })

    private let folder: URL?
    /// Called when the watch face has something else to show. `bots` is false when only a picture came.
    var changed: (_ bots: Bool) -> Void = { _ in }

    init(folder: URL?) { self.folder = folder }

    private var file: URL? { folder?.appending(path: "watch-chats.json") }
    private var pictures: URL? { folder?.appending(path: "face-pictures") }

    private func pictureFile(_ id: String, _ key: String) -> URL? {
        // Ids and keys are letters, digits and dashes. Anything else never names a file.
        guard !id.isEmpty, (id + key).allSatisfy({ $0.isASCII && ($0.isLetter || $0.isNumber || $0 == "-" || $0 == "_") }) else { return nil }
        return pictures?.appending(path: "\(id)-\(key).jpg")
    }

    func load() -> [WatchShelfChat] {
        guard let file, let data = try? Data(contentsOf: file) else { return [] }
        return (try? JSONDecoder().decode([WatchShelfChat].self, from: data)) ?? []
    }

    /// The sharp picture, or nothing for a file that is not whole.
    func face(_ chat: WatchShelfChat) -> Data? {
        guard let key = chat.picture, let file = pictureFile(chat.id, key), let data = try? Data(contentsOf: file),
            let source = CGImageSourceCreateWithData(data as CFData, nil), CGImageSourceGetStatusAtIndex(source, 0) == .statusComplete
        else { return nil }
        return data
    }

    /// Offers `bots` from now on.
    func show(_ bots: [WatchBot], rows: [WatchChatRow], pictures: [String: Data]) {
        let before = load()
        let next = bots.map { bot in
            WatchShelfChat(
                kind: WatchChat.Kind.bot.rawValue, id: bot.id, name: bot.name, color: bot.color,
                // A list that came without a picture must not take it off the watch face.
                avatar: bot.picture.flatMap { pictures[$0] } ?? before.first { $0.id == bot.id && $0.color == bot.color }?.avatar,
                space: bot.space, spaceId: bot.spaceId, picture: bot.picture)
        }
        if next != before { write(next) }
    }

    /// The bots whose sharp picture is not here yet, those with the latest news first. The others get theirs as they have news.
    func missing() -> [WatchShelfChat] { load().prefix(24).filter { $0.picture != nil && face($0) == nil } }

    func save(_ picture: Data, of chat: WatchShelfChat) {
        guard let key = chat.picture, let pictures, let file = pictureFile(chat.id, key), load().contains(where: { $0.id == chat.id && $0.picture == key }) else { return }
        try? FileManager.default.createDirectory(at: pictures, withIntermediateDirectories: true)
        guard (try? picture.write(to: file, options: Self.writing)) != nil else { return }
        changed(false)
    }

    /// Nobody is signed in: no bot of theirs stays on the watch face.
    func clear() {
        guard !load().isEmpty || (try? FileManager.default.contentsOfDirectory(atPath: pictures?.path() ?? ""))?.isEmpty == false else { return }
        write([])
    }

    private func write(_ chats: [WatchShelfChat]) {
        guard let file, let data = try? JSONEncoder().encode(chats), (try? data.write(to: file, options: Self.writing)) != nil else { return }
        let used = Set(chats.compactMap { chat in chat.picture.flatMap { pictureFile(chat.id, $0)?.lastPathComponent } })
        if let pictures {
            for name in (try? FileManager.default.contentsOfDirectory(atPath: pictures.path())) ?? [] where !used.contains(name) {
                try? FileManager.default.removeItem(at: pictures.appending(path: name))
            }
        }
        changed(true)
    }

    private static let writing: Data.WritingOptions = [.atomic, .completeFileProtectionUntilFirstUserAuthentication]

    /// Opens the chat and starts listening.
    static func voiceURL(for chat: WatchShelfChat) -> URL? {
        var parts = URLComponents()
        parts.scheme = scheme
        parts.host = "voice"
        parts.queryItems = [.init(name: "kind", value: chat.kind), .init(name: "id", value: chat.id)]
        return parts.url
    }

    /// The chat a link names.
    static func voiceTarget(_ url: URL) -> WatchChat? {
        guard url.scheme == scheme, url.host == "voice", let items = URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems,
            let kind = items.first(where: { $0.name == "kind" })?.value.flatMap(WatchChat.Kind.init(rawValue:)),
            let id = items.first(where: { $0.name == "id" })?.value, !id.isEmpty
        else { return nil }
        return WatchChat(kind: kind, id: id, name: "")
    }
}

/// Saved in watch faces and shortcuts by its name and by the bot's id alone.
struct ChatEntity: AppEntity {
    static let typeDisplayRepresentation: TypeDisplayRepresentation = "Bot"
    static let defaultQuery = ChatEntityQuery()
    let chat: WatchShelfChat

    var id: String { chat.id }
    var displayRepresentation: DisplayRepresentation {
        DisplayRepresentation(title: "\(chat.name)", subtitle: chat.space.map { "\($0)" })
    }
}

struct ChatEntityQuery: EntityQuery {
    func entities(for identifiers: [String]) async throws -> [ChatEntity] {
        WatchShelf.shared.load().filter { identifiers.contains($0.id) }.map(ChatEntity.init)
    }

    func suggestedEntities() async throws -> [ChatEntity] {
        WatchShelf.shared.load().map(ChatEntity.init)
    }
}

extension Color {
    /// `#RRGGBB`, as the iPhone sends it.
    init?(hex: String) {
        guard hex.count == 7, let value = UInt32(hex.dropFirst(), radix: 16) else { return nil }
        self.init(red: Double((value >> 16) & 0xFF) / 255, green: Double((value >> 8) & 0xFF) / 255, blue: Double(value & 0xFF) / 255)
    }
}
