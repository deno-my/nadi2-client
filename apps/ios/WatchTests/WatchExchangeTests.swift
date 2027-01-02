import XCTest
@testable import WatchCode

final class WatchExchangeTests: XCTestCase {
    private let scope = UUID(uuidString: "0E3A54B1-63A7-4B6E-9C0E-6D9F8B1C2A11")!
    private let nonce = UUID(uuidString: "5B2B7C7E-8B8C-4B77-8F5B-0D6B8A2E9F42")!
    private let writer = WatchChat(kind: .bot, id: "b1", name: "Writer", spaceId: "s1")

    private func written(_ request: WatchRequest) throws -> String {
        let encoder = JSONEncoder()
        encoder.outputFormatting = [.sortedKeys, .withoutEscapingSlashes]
        return String(decoding: try encoder.encode(request), as: UTF8.self)
    }

    private func said(_ name: String) throws -> String {
        String(decoding: try sample(name), as: UTF8.self).trimmingCharacters(in: .whitespacesAndNewlines)
    }

    func testWhatTheWatchAsksIsWrittenAsTheIPhoneReadsIt() throws {
        XCTAssertEqual(try written(WatchRequest(action: .chats, space: "s2", known: ["ab12"])), try said("request-chats"))
        XCTAssertEqual(
            try written(WatchRequest(action: .send, scope: scope, chat: writer, text: "Make it a little warmer, please.", nonce: nonce)),
            try said("request-send"))
        XCTAssertEqual(
            try written(WatchRequest(action: .picture, scope: scope, bot: "b1", pictureKey: "ab12", pictureUse: .moving)),
            try said("request-picture"))
    }

    func testAnswersOfTheIPhoneAreRead() throws {
        let list = try JSONDecoder().decode(WatchReply.self, from: sample("reply-chats"))
        XCTAssertEqual(list.scope, scope)
        XCTAssertEqual(list.chats?.first?.chat, writer)
        XCTAssertEqual(list.chats?.first?.avatar, Data([0, 1, 2, 250, 251]))
        XCTAssertEqual(list.chats?.map(\.doing), [.quiet, .needsYou])
        XCTAssertEqual(list.spaces?.map(\.unread), [nil, 2])
        let chat = try JSONDecoder().decode(WatchReply.self, from: sample("reply-thread"))
        XCTAssertEqual(
            chat.messages?.compactMap(\.prompt),
            [
                // A permission of an iPhone app before this one is not answered here, and nothing of it shows.
                WatchPrompt(kind: .phone, title: "", options: []), WatchPrompt(kind: .phone, title: "", options: []),
                WatchPrompt(kind: .phone, title: "Allow Notes add?", options: []), WatchPrompt(kind: .phone, title: "", options: [], secret: true),
            ])
        XCTAssertEqual(chat.messages?[1].bot, "Writer")
        XCTAssertEqual(try JSONDecoder().decode(WatchReply.self, from: sample("reply-no-plan")).error, .choosePlan)
    }

    func testAWordOfANewerIPhoneDoesNotSpoilItsAnswer() throws {
        let reply = try JSONDecoder().decode(WatchReply.self, from: Data(#"{"error":"tomorrow","later":1}"#.utf8))
        XCTAssertEqual(reply.error, .unavailable)
        let prompt = try JSONDecoder().decode(WatchPrompt.self, from: Data(#"{"kind":"dance","title":"My password?","detail":"x","steps":[1]}"#.utf8))
        XCTAssertEqual(prompt, WatchPrompt(kind: .phone, title: "", options: []), "nobody knows whether its words may show")
    }

    func testTheWatchAppBeforeThisOneReadsTheSameAnswers() throws {
        let list = try JSONDecoder().decode(WatchBefore.Reply.self, from: sample("reply-chats"))
        XCTAssertEqual(list.chats?.map(\.chat.name), ["Writer", "Trip"])
        XCTAssertEqual(list.bots?.first?.spaceId, "s1")
        XCTAssertEqual(list.liveSpace, "", "it offers no calls, and forgets its key")
        let chat = try JSONDecoder().decode(WatchBefore.Reply.self, from: sample("reply-thread"))
        XCTAssertEqual(chat.messages?.count, 7)
        XCTAssertEqual(chat.messages?.compactMap(\.prompt?.kind), [.approval, .phone, .phone, .phone])
    }

    /// The iPhone compares what comes back with an answer to what it sent.
    func testAQuestionGoesBackAsItCame() throws {
        let sent = #"{"detail":"Two nights","kind":"question","options":[{"id":"a","label":"Sea view"}],"title":"Which hotel?"}"#
        let encoder = JSONEncoder()
        encoder.outputFormatting = .sortedKeys
        XCTAssertEqual(String(decoding: try encoder.encode(try JSONDecoder().decode(WatchPrompt.self, from: Data(sent.utf8))), as: UTF8.self), sent)
    }
}
