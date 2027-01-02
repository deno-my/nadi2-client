import XCTest
@testable import WatchCode

@MainActor
final class WatchHomeTests: XCTestCase {
    private func news(_ identity: String, roster: String = "1", chats: String = "1", signedIn: Bool? = true) -> WatchNews {
        var context: [String: Any] = [WatchContext.identityRevision: identity, WatchContext.rosterRevision: roster, WatchContext.chatRevision: chats]
        context[WatchContext.signedIn] = signedIn
        return WatchNews(context)
    }

    func testTheListAndItsPictures() async {
        let watch = Watch()
        await watch.home.load()
        XCTAssertEqual(watch.home.rows.map(\.chat.name), ["Writer", "Travel"])
        XCTAssertNil(watch.home.failure)
        let drawn = await soon { watch.home.pictures.count == 2 && watch.shelf.missing().isEmpty }
        XCTAssertTrue(drawn)
        await watch.home.load()
        XCTAssertEqual(watch.phone.asked.last { $0.action == .chats }?.known?.sorted(), ["k1", "k2"])
        try? await Task.sleep(for: .milliseconds(50))
        XCTAssertEqual(watch.phone.count(.picture), 4, "each once: for the list and for the watch face")
    }

    func testEachPlainStateIsTold() async {
        let watch = Watch()
        for failure in [WatchFailure.unavailable, .unlockPhone, .signIn] {
            watch.phone.refusals[.chats] = [failure]
            await watch.home.load()
            XCTAssertEqual(watch.home.failure, failure)
        }
        watch.phone.rows = []
        await watch.home.load()
        XCTAssertNil(watch.home.failure)
        XCTAssertNotNil(watch.home.scope)
    }

    func testAnotherSpaceIsReadAndRemembered() async {
        let watch = Watch()
        watch.phone.spaces = [WatchSpace(id: "s1", name: "Work"), WatchSpace(id: "s2", name: "Personal", unread: 2, personal: true)]
        await watch.home.load()
        XCTAssertEqual(watch.home.spaceName, "Work")
        await watch.home.choose(watch.home.spaces[1])
        XCTAssertEqual(watch.phone.asked.last { $0.action == .chats }?.space, "s2")
        XCTAssertEqual(watch.home.spaceName, "Personal")
    }

    func testTheSpaceThatWasChosenIsReadAlsoWhenTheOneWhoAskedFirstIsGone() async {
        let watch = Watch()
        watch.phone.spaces = [WatchSpace(id: "s1", name: "Work"), WatchSpace(id: "s2", name: "Personal")]
        await watch.home.load()
        watch.phone.delays[.chats] = .milliseconds(80)
        let first = Task { await watch.home.load() }
        _ = await soon { watch.home.loading }
        await watch.home.choose(watch.home.spaces[1])
        watch.phone.delays[.chats] = nil
        first.cancel()
        await first.value
        XCTAssertEqual(watch.phone.asked.last { $0.action == .chats }?.space, "s2")
        XCTAssertEqual(watch.home.rows.count, 2)
    }

    func testSigningOutEmptiesTheWatchAndItsFace() async {
        let watch = Watch()
        await watch.home.heard(news("a"), active: true)
        watch.home.open(watch.home.rows[0])
        _ = await soon { watch.shelf.missing().isEmpty }
        XCTAssertEqual(watch.shelf.load().count, 2)
        // Also while nobody looks at it.
        await watch.home.heard(news("", signedIn: false), active: false)
        XCTAssertEqual(watch.home.failure, .signIn)
        XCTAssertTrue(watch.home.rows.isEmpty)
        XCTAssertNil(watch.home.open)
        XCTAssertTrue(watch.home.pictures.isEmpty)
        XCTAssertTrue(watch.shelf.load().isEmpty)
        XCTAssertEqual(try FileManager.default.contentsOfDirectory(atPath: watch.folder.appending(path: "face-pictures").path()), [])
        await watch.home.heard(news("b"), active: true)
        XCTAssertNil(watch.home.failure)
        XCTAssertEqual(watch.home.rows.count, 2)
    }

    func testAnAnswerFromBeforeASignOutIsDropped() async {
        let watch = Watch()
        watch.phone.delays[.chats] = .milliseconds(80)
        async let load: Void = watch.home.load()
        try? await Task.sleep(for: .milliseconds(20))
        watch.home.signedOut()
        await load
        XCTAssertTrue(watch.home.rows.isEmpty)
        XCTAssertTrue(watch.shelf.load().isEmpty)
    }

    func testAnIPhoneThatCannotTellChangesNothing() async {
        let watch = Watch()
        await watch.home.heard(news("a"), active: true)
        await watch.home.heard(WatchNews([WatchContext.chatRevision: "9", WatchContext.rosterRevision: "1"]), active: true)
        XCTAssertEqual(watch.home.rows.count, 2)
        XCTAssertEqual(watch.shelf.load().count, 2)
    }

    func testATapOnTheWatchFaceOpensTheChatAndListens() async {
        let watch = Watch()
        await watch.home.talk(to: WatchChat(kind: .bot, id: "b2", name: ""))
        XCTAssertEqual(watch.phone.asked.first?.chat?.id, "b2", "the iPhone keeps it in the list")
        XCTAssertEqual(watch.home.open?.id, "b2")
        XCTAssertEqual(watch.home.listensIn, "b2")
    }

    func testATapOnTheWatchFaceWaitsForAnIPhoneThatIsFoundLater() async {
        let watch = Watch()
        watch.phone.reachable = false
        await watch.home.talk(to: WatchChat(kind: .bot, id: "b2", name: ""))
        XCTAssertEqual(watch.home.failure, .unavailable)
        watch.phone.reachable = true
        await watch.home.load()
        XCTAssertEqual(watch.home.listensIn, "b2")
        // But not for one that is found much later.
        watch.home.open = nil
        watch.home.listensIn = nil
        watch.phone.reachable = false
        watch.home.signedOut()
        watch.home.patience = .milliseconds(20)
        await watch.home.talk(to: WatchChat(kind: .bot, id: "b2", name: ""))
        try? await Task.sleep(for: .milliseconds(40))
        watch.phone.reachable = true
        await watch.home.load()
        XCTAssertNil(watch.home.open)
        XCTAssertEqual(watch.home.rows.count, 2)
    }

    func testTheBotsOfTheOneBeforeLeaveTheWatchFaceWhenAnotherSignsIn() async {
        let watch = Watch()
        await watch.home.load()
        XCTAssertEqual(watch.shelf.load().count, 2)
        // The Watch never heard of the sign-out, and its app was started anew.
        let next = WatchHome(phone: watch.phone, shelf: watch.shelf, kept: watch.kept)
        await next.heard(news(watch.phone.scope.uuidString), active: false)
        XCTAssertEqual(watch.shelf.load().count, 2, "the same person")
        await next.heard(news(UUID().uuidString), active: false)
        XCTAssertTrue(watch.shelf.load().isEmpty)
    }

    func testABotThatIsGoneOpensTheAppOnly() async {
        let watch = Watch()
        await watch.home.talk(to: WatchChat(kind: .bot, id: "gone", name: ""))
        XCTAssertNil(watch.home.open)
        XCTAssertNil(watch.home.listensIn)
        XCTAssertEqual(watch.home.rows.count, 2)
        watch.phone.rows.append(FakePhone.row("gone", "Back"))
        await watch.home.load()
        XCTAssertNil(watch.home.open, "a later list does not start to listen by itself")
    }
}

final class WatchShelfTests: XCTestCase {
    private func shelf(_ saved: String) throws -> WatchShelf {
        let folder = FileManager.default.temporaryDirectory.appending(path: "shelf-\(UUID())")
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        try Data(saved.utf8).write(to: folder.appending(path: "watch-chats.json"))
        return WatchShelf(folder: folder)
    }

    func testListsSavedByOlderVersionsStillOpen() throws {
        // The first version, and the one before this.
        let first = try shelf(##"[{"kind":"bot","id":"b1","name":"Writer"}]"##).load()
        XCTAssertEqual(first, [WatchShelfChat(kind: "bot", id: "b1", name: "Writer")])
        let last = try shelf(##"[{"kind":"bot","id":"b1","name":"Writer","color":"#8A694A","avatar":"AAEC","space":"Work","spaceId":"s1","picture":"ab-360-2"}]"##).load()
        XCTAssertEqual(last.first?.avatar, Data([0, 1, 2]))
        XCTAssertEqual(last.first?.picture, "ab-360-2")
    }

    func testAPictureStaysUntilAnotherComes() throws {
        let shelf = try shelf(##"[{"kind":"bot","id":"b1","name":"Writer","color":"#8A694A","avatar":"AAEC"}]"##)
        var told: [Bool] = []
        shelf.changed = { told.append($0) }
        shelf.show([WatchBot(id: "b1", name: "Writer", color: "#8A694A", picture: "k1")], rows: [], pictures: [:])
        XCTAssertEqual(shelf.load().first?.avatar, Data([0, 1, 2]))
        XCTAssertEqual(shelf.missing().map(\.id), ["b1"])
        shelf.save(onePixel, of: shelf.load()[0])
        XCTAssertEqual(shelf.face(shelf.load()[0]), onePixel)
        shelf.save(Data([1]), of: WatchShelfChat(kind: "bot", id: "b9", name: "Gone", picture: "k9"))
        XCTAssertEqual(told, [true, false])
        shelf.show([WatchBot(id: "b1", name: "Writer", color: "#8A694A", picture: "k2")], rows: [], pictures: [:])
        XCTAssertNil(shelf.face(WatchShelfChat(kind: "bot", id: "b1", name: "", picture: "k1")), "the old look is gone")
    }

    func testOnlyALinkToAChatIsFollowed() {
        let chat = WatchShelfChat(kind: "bot", id: "b1", name: "Writer")
        XCTAssertEqual(WatchShelf.voiceURL(for: chat)?.absoluteString, "nadi2-watch://voice?kind=bot&id=b1")
        XCTAssertEqual(WatchShelf.voiceTarget(WatchShelf.voiceURL(for: chat)!)?.id, "b1")
        for bad in ["nadi2-watch://voice?kind=dog&id=b1", "nadi2-watch://call?kind=bot&id=b1", "https://voice?kind=bot&id=b1", "nadi2-watch://voice?kind=bot&id="] {
            XCTAssertNil(WatchShelf.voiceTarget(URL(string: bad)!), bad)
        }
    }

    func testNothingNamesAFileOutsideTheFolder() throws {
        let shelf = try shelf(##"[{"kind":"bot","id":"../b1","name":"x","picture":"k"}]"##)
        shelf.save(onePixel, of: shelf.load()[0])
        XCTAssertNil(shelf.face(shelf.load()[0]))
    }
}
