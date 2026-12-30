import ActivityKit
import AppIntents
import UIKit

/// The folder the app and its extensions share. A Debug build has a group of its own, so it never
/// reads or changes what an installed release keeps there.
enum AppGroup {
    static let id = Bundle.main.object(forInfoDictionaryKey: "NadiAppGroup") as? String ?? ""

    /// Null in a build without the App Groups entitlement, such as an unsigned one.
    static var folder: URL? { FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: id) }

    /// What the share sheet leaves for the app, a folder for each time something is shared.
    static var shared: URL? { folder?.appending(path: "shared", directoryHint: .isDirectory) }
}

/// The app, also as seen from the extensions inside it, which have no words or links of their own.
enum ContainingApp {
    static let bundle: Bundle = {
        let own = Bundle.main.bundleURL
        guard own.pathExtension == "appex" else { return .main }
        return Bundle(url: own.deletingLastPathComponent().deletingLastPathComponent()) ?? .main
    }()

    /// The scheme of links into the app. A Debug build has one of its own.
    static let scheme: String = {
        let types = bundle.object(forInfoDictionaryKey: "CFBundleURLTypes") as? [[String: Any]]
        return (types?.first?["CFBundleURLSchemes"] as? [String])?.first ?? "nadi2"
    }()

    static func link(_ screen: String, _ query: [String: String]) -> URL? {
        var parts = URLComponents()
        parts.scheme = scheme
        parts.host = screen
        parts.queryItems = query.isEmpty ? nil : query.sorted { $0.key < $1.key }.map { URLQueryItem(name: $0.key, value: $0.value) }
        return parts.url
    }
}

/// The app's words in the language chosen in the app, or else the phone's.
struct Words {
    private let bundle: Bundle

    init(_ language: String?) {
        let folder = language.flatMap { ContainingApp.bundle.path(forResource: $0, ofType: "lproj") }
        bundle = folder.flatMap(Bundle.init(path:)) ?? ContainingApp.bundle
    }

    func callAsFunction(_ words: String, _ gaps: CVarArg...) -> String {
        let found = bundle.localizedString(forKey: words, value: nil, table: nil)
        return gaps.isEmpty ? found : String(format: found, arguments: gaps)
    }
}

/// The bots the app leaves for its widgets and its share sheet, as the shared code writes them in `HomeShelf.kt`.
struct HomeShelf: Decodable {
    let language: String
    let bots: [Bot]

    enum Doing: String, Decodable { case needsYou, working, unread, quiet }

    struct Bot: Decodable, Identifiable {
        let id: String
        let spaceId: String
        let spaceName: String
        let name: String
        let line: String
        let doing: Doing
        var snoozedUntil: Double?
        var updatedAt: Double?
        var picture: String?

        var wakes: Date? { snoozedUntil.map(Date.init(timeIntervalSince1970:)) }

        /// The app leaves the time. The chat comes back by itself, also while the app is closed.
        func snoozed(at date: Date) -> Bool { (wakes ?? .distantPast) > date }

        var link: URL? { ContainingApp.link("thread", ["botId": id, "spaceId": spaceId]) }
    }

    func bot(_ id: String?) -> Bot? { id.flatMap { id in bots.first { $0.id == id } } }

    /// Null when nobody is signed in, or before the app was first opened.
    static func load() -> HomeShelf? {
        guard let file = AppGroup.folder?.appending(path: "home-bots.json"), let data = try? Data(contentsOf: file) else { return nil }
        return try? JSONDecoder().decode(HomeShelf.self, from: data)
    }
}

extension HomeShelf.Bot {
    /// The bot as the chat list draws it.
    var pictureData: Data? {
        guard let picture, !picture.contains("/"), let folder = AppGroup.folder else { return nil }
        return try? Data(contentsOf: folder.appending(path: "home-bot-avatars/\(picture)"))
    }

    /// The same, no larger than it shows: a Live Activity leaves out a picture larger than its place.
    func image(_ side: CGFloat) -> UIImage? {
        pictureData.flatMap(UIImage.init(data:))?.preparingThumbnail(of: CGSize(width: side * 3, height: side * 3))
    }
}

/// The live card of the bots at work. The server's pushes name this type and write its state, so
/// neither may change without the server. `WorkCard` in the shared code writes the same state.
struct WorkActivityAttributes: ActivityAttributes {
    struct ContentState: Codable, Hashable {
        struct Row: Codable, Hashable {
            enum Status: String, Codable { case working, waiting }

            var status: Status
            var title: String
            var line: String
            var spaceId: String
            var botId: String?
            var groupId: String?
        }

        /// How many bots are at work or wait, which can be more than `rows`.
        var count: Int
        var waiting: Int
        var rows: [Row]
    }
}

/// What a message spoken to Siri shows while it records, which iOS asks for to record in the background.
struct VoiceMessageAttributes: ActivityAttributes {
    struct ContentState: Codable, Hashable {
        enum Status: String, Codable { case listening, sending, working, failed }

        var status: Status
        /// What was heard so far.
        var text: String
        /// Why it was not sent.
        var reason: String = ""
    }

    var botId: String
    var botName: String
}

/// What the Lock Screen shows while an in-person meeting is recorded. The clock runs by itself, so nothing updates it.
struct MeetingAttributes: ActivityAttributes {
    struct ContentState: Codable, Hashable {
        var startedAt: Date
    }

    var botId: String
    var spaceId: String
    var botName: String
}

/// The meeting's Stop button. It runs in the app, which sets `stop`: the recording ends and stays on the phone.
struct StopMeetingIntent: LiveActivityIntent {
    static let title: LocalizedStringResource = "Stop Recording"
    static let isDiscoverable = false
    @MainActor static var stop: (() async -> Void)?

    @MainActor
    func perform() async throws -> some IntentResult {
        await Self.stop?()
        // Also one that an earlier run of the app left.
        for shown in Activity<MeetingAttributes>.activities { await shown.end(nil, dismissalPolicy: .immediate) }
        return .result()
    }
}

/// The recording's send button. It runs in the app, which sets `send`.
struct SendVoiceMessageIntent: LiveActivityIntent {
    static let title: LocalizedStringResource = "Send Voice Message"
    static let isDiscoverable = false
    @MainActor static var send: (() async -> Void)?

    @MainActor
    func perform() async throws -> some IntentResult {
        if let send = Self.send {
            await send()
        } else {
            // iOS closed the app since, and what it heard is gone.
            for left in Activity<VoiceMessageAttributes>.activities where left.content.state.status != .failed {
                await left.end(nil, dismissalPolicy: .immediate)
            }
        }
        return .result()
    }
}

/// The recording's close button: it stops listening and sends nothing, or puts away a message that was not sent.
struct CancelVoiceMessageIntent: LiveActivityIntent {
    static let title: LocalizedStringResource = "Cancel Voice Message"
    static let isDiscoverable = false
    @MainActor static var cancel: ((_ activity: String) async -> Bool)?

    @Parameter(title: "Message")
    var activity: String

    init() {}

    init(activity: String) { self.activity = activity }

    @MainActor
    func perform() async throws -> some IntentResult {
        if await Self.cancel?(activity) == true { return .result() }
        // One an earlier run of the app left, or one that was not sent.
        for shown in Activity<VoiceMessageAttributes>.activities where shown.id == activity {
            await shown.end(nil, dismissalPolicy: .immediate)
        }
        return .result()
    }
}
