#if DEBUG
import Foundation
import Observation
import SwiftUI

/// Made-up chats, to look at every screen in the simulator without an iPhone: see docs/development.md.
/// `WATCH_DEMO` names the scene, and `WATCH_DEMO_PICTURES` a folder with the bots' pictures.
@MainActor
final class WatchDemo: WatchPhone {
    static let chosen: WatchDemo? = ProcessInfo.processInfo.environment["WATCH_DEMO"].map(WatchDemo.init)

    /// Large text, when `WATCH_DEMO_TEXT` is set.
    static let textSize: DynamicTypeSize? = ProcessInfo.processInfo.environment["WATCH_DEMO_TEXT"] == nil ? nil : .accessibility1

    let scene: String
    private(set) var home: WatchHome!
    let ear: WatchEar
    let reachable = true
    private let scope = UUID()
    private var said: [WatchMessage] = []
    private let malay = Locale.current.language.languageCode?.identifier == "ms"

    private init(_ scene: String) {
        self.scene = scene
        ear = DemoEar(scene)
        home = WatchHome(phone: self, shelf: WatchShelf(folder: nil), kept: UserDefaults(suiteName: "watch.demo.\(UUID())")!)
        said = messages
        let chat = open
        Task {
            await home.load()
            guard let row = home.rows.first(where: { $0.id == chat }) else { return }
            home.open(row, listens: ["recording", "microphone"].contains(scene))
            switch scene {
            case "slow", "failed", "note", "no-voice", "no-plan", "busy": home.talk?.send(Data([1]), seconds: 4)
            default: break
            }
        }
    }

    private var open: String? {
        switch scene {
        case "list", "spaces", "picker", "unreachable", "signed-out", "empty", "locked": nil
        case "question", "question-voice", "check", "answered": "travel"
        case "phone", "phone-long", "phone-secret", "phone-general": "budget"
        case "group": "trip"
        default: "writer"
        }
    }

    private func words(_ english: String, _ inMalay: String) -> String { malay ? inMalay : english }

    private func row(_ id: String, _ name: String, _ minutes: Int, _ bubble: String, _ ink: String = "#FFFFFF", doing: WatchChatRow.Doing = .quiet, unread: Bool = false, kind: WatchChat.Kind = .bot) -> WatchChatRow {
        var row = WatchChatRow(chat: WatchChat(kind: kind, id: id, name: name, spaceId: "s1"), preview: "", updatedAt: Date.now.addingTimeInterval(TimeInterval(-60 * minutes)).ISO8601Format())
        row.doing = doing
        row.unread = unread
        row.color = bubble
        row.bubble = bubble
        row.bubbleText = ink
        row.picture = id
        row.avatar = picture("\(id).png")
        return row
    }

    private func picture(_ name: String) -> Data? {
        ProcessInfo.processInfo.environment["WATCH_DEMO_PICTURES"].flatMap { try? Data(contentsOf: URL(fileURLWithPath: $0).appending(path: name)) }
    }

    private var rows: [WatchChatRow] {
        switch scene {
        case "empty": []
        case "spaces", "picker": [
            row("researcher", "Sources", 28, "#2677CC", unread: true),
            row("budget", "Invoices", 39, "#43AF62", "#0B0B0F"),
        ]
        default: [
            row("nadi", "Nadi", 1, "#D86C2A", "#0B0B0F", doing: .working),
            row("travel", "Travel", 11, "#8463C8", doing: .needsYou),
            row("writer", "Writer", 57, "#8A694A", unread: true),
            row("budget", "Budget", 90, "#43AF62", "#0B0B0F"),
            row("trip", words("Trip", "Percutian"), 120, "#5C5C5C", kind: .group),
        ]
        }
    }

    private var messages: [WatchMessage] {
        func message(_ seq: Int, mine: Bool = false, _ text: String, author: String? = nil, bot: String? = nil, prompt: WatchPrompt? = nil) -> WatchMessage {
            WatchMessage(id: "m\(seq)", fromUser: mine, author: author, text: text, prompt: prompt, bot: bot, seq: seq)
        }
        let thanks = words("Thank you all for a great week.", "Terima kasih semua atas minggu yang hebat.")
        switch scene {
        case "question":
            return [message(1, "", prompt: WatchPrompt(kind: .question, title: words("Which hotel?", "Hotel yang mana?"), options: [
                .init(id: "a", label: words("Sea view", "Pemandangan laut")), .init(id: "b", label: words("Near the station", "Dekat stesen")), .init(id: "c", label: words("The cheapest", "Paling murah")),
            ]))]
        case "question-voice", "check":
            return [message(1, "", prompt: WatchPrompt(kind: .question, title: words("What time do you leave on Friday?", "Pukul berapa anda bertolak pada hari Jumaat?"), options: []))]
        case "answered":
            return [message(1, words("What time do you leave on Friday?", "Pukul berapa anda bertolak pada hari Jumaat?")), message(2, mine: true, words("After lunch, about two.", "Selepas makan tengah hari, dalam pukul dua."))]
        // The server writes the titles of permissions, in English.
        case "phone": return [message(1, "", prompt: WatchPrompt(kind: .phone, title: "Allow Notes add?", options: []))]
        case "phone-long":
            return [message(1, "", prompt: WatchPrompt(kind: .phone, title: "Allow Calendar create event → Dinner with Aina, Farid and everybody from the office who can come, on the last Friday of the month, at the place by the river?", options: []))]
        case "phone-secret": return [message(1, "", prompt: WatchPrompt(kind: .phone, title: "", options: [], secret: true))]
        case "phone-general": return [message(1, "", prompt: WatchPrompt(kind: .phone, title: "", options: []))]
        case "working": return [message(1, mine: true, words("Make it a little warmer, please.", "Buat lebih mesra sedikit."))]
        case "slow", "failed", "note", "busy", "large": return [message(1, thanks)]
        case "long":
            return (1...8).map { message($0, mine: $0 % 2 == 1, $0 % 2 == 1 ? words("Make it a little warmer, please.", "Buat lebih mesra sedikit.") : thanks + " \($0)") }
        case "group":
            return [
                message(1, words("Shall we go by train?", "Kita naik kereta api?"), author: "Aina"), message(2, mine: true, words("Yes, in the morning.", "Ya, waktu pagi.")),
                message(3, words("The 8:15 has seats.", "Yang 8:15 ada tempat."), bot: "Travel"),
            ]
        default: return [message(1, mine: true, words("Write a thank you note.", "Tulis nota terima kasih.")), message(2, thanks)]
        }
    }

    func request(_ request: WatchRequest) async throws -> WatchReply {
        switch request.action {
        case .chats:
            switch scene {
            case "unreachable": throw WatchFailure.unavailable
            case "signed-out": throw WatchFailure.signIn
            case "locked": throw WatchFailure.unlockPhone
            default: break
            }
            let spaces = [
                WatchSpace(id: "s2", name: words("Personal", "Peribadi"), unread: 2, personal: true), WatchSpace(id: "s1", name: words("Work", "Kerja")),
                WatchSpace(id: "s3", name: words("School", "Sekolah"), unread: 1),
            ]
            return WatchReply(scope: scope, chats: rows, bots: [], space: ["spaces", "picker"].contains(scene) ? "s1" : nil, spaces: ["spaces", "picker"].contains(scene) ? spaces : nil)
        case .thread: return WatchReply(messages: said, botWorking: scene == "working")
        case .wait:
            try await Task.sleep(for: .seconds(600))
            return WatchReply()
        case .transcribe:
            if scene == "no-voice" { throw WatchFailure.noVoice }
            if scene == "no-plan" { throw WatchFailure.choosePlan }
            if scene == "busy" { throw WatchFailure.voiceBusy }
            if scene == "note" { try await Task.sleep(for: .seconds(600)) }
            return WatchReply(text: scene == "check" ? words("After lunch, about two.", "Selepas makan tengah hari, dalam pukul dua.") : words("Make it a little warmer, please.", "Buat lebih mesra sedikit."))
        case .send:
            if scene == "slow" { try await Task.sleep(for: .seconds(600)) }
            if scene == "failed" { throw WatchFailure.sendUnconfirmed }
            said.append(WatchMessage(id: "m9", fromUser: true, text: request.text ?? "", seq: 9))
            return WatchReply(seq: 9)
        case .answer:
            let answer = request.prompt?.options.first { $0.id == request.text }?.label ?? request.text ?? ""
            said = [WatchMessage(id: "m1", fromUser: false, text: request.prompt?.title ?? "", seq: 1), WatchMessage(id: "m2", fromUser: true, text: answer, seq: 2)]
            return WatchReply()
        case .picture: return WatchReply(picture: request.pictureUse == .moving ? request.bot.flatMap { picture("\($0)-moving.jpg") } : nil)
        }
    }
}

/// Hears a made-up voice.
@MainActor @Observable
private final class DemoEar: WatchEar {
    let level = 0.75
    private(set) var seconds = 0
    @ObservationIgnored private let scene: String
    @ObservationIgnored private var stopped = false

    init(_ scene: String) { self.scene = scene }

    func listen() async -> WatchHeard {
        if scene == "microphone" { return .refused }
        stopped = false
        seconds = scene == "recording" ? 4 : 0
        while !stopped, !Task.isCancelled { try? await Task.sleep(for: .milliseconds(50)) }
        return .voice(Data([1]), seconds: 4)
    }

    func stop() { stopped = true }
    func cancel() { stopped = true }
}
#endif
