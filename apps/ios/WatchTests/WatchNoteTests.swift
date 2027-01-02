import XCTest
@testable import WatchCode

@MainActor
final class WatchNoteTests: XCTestCase {
    private final class FakeLine: WatchLine {
        var ready = true
        var refuses = false
        var left: [[String: Any]] = []
        var woken: [[String: Any]] = []

        func leave(_ context: [String: Any]) throws {
            if refuses { throw WatchFailure.unavailable }
            left.append(context)
        }

        func wake(_ context: [String: Any]) { woken.append(context) }
    }

    private func note(_ signedIn: Bool?, _ identity: String?) -> WatchNote { WatchNote(signedIn: signedIn, identity: identity, roster: "1", change: "1") }

    func testTheWatchIsToldOnceItIsThere() {
        let line = FakeLine()
        line.ready = false
        let notes = WatchNotes(line: line)
        notes.leave(note(true, "a"))
        notes.leave(note(true, "b"))
        XCTAssertTrue(line.left.isEmpty)
        line.ready = true
        line.refuses = true
        notes.retry()
        line.refuses = false
        notes.retry()
        notes.retry()
        XCTAssertEqual(line.left.map { $0[WatchContext.identityRevision] as? String }, ["b"])
        XCTAssertEqual(line.left[0][WatchContext.callIdentity] as? String, "", "the app before this one forgets its key for calls")
    }

    func testASignOutWakesTheWatchAndEmptiesIt() async {
        let line = FakeLine()
        let notes = WatchNotes(line: line)
        let watch = Watch()
        notes.leave(note(true, "a"), at: Date(timeIntervalSince1970: 1))
        await watch.home.heard(WatchNews(line.left[0]), active: true)
        XCTAssertEqual(watch.shelf.load().count, 2)
        notes.leave(note(nil, nil), at: Date(timeIntervalSince1970: 2))
        XCTAssertTrue(line.woken.isEmpty)
        XCTAssertNil(line.left[1][WatchContext.signedIn])
        await watch.home.heard(WatchNews(line.left[1]), active: false)
        XCTAssertEqual(watch.shelf.load().count, 2, "a locked iPhone is no sign-out")
        notes.leave(note(false, ""), at: Date(timeIntervalSince1970: 3))
        XCTAssertEqual(line.woken.count, 1)
        await watch.home.heard(WatchNews(line.woken[0]), active: false)
        XCTAssertTrue(watch.shelf.load().isEmpty)
        XCTAssertTrue(watch.home.rows.isEmpty)
        notes.leave(note(false, ""), at: Date(timeIntervalSince1970: 4))
        XCTAssertEqual(line.woken.count, 1, "once is enough")
        notes.leave(note(true, "b"), at: Date(timeIntervalSince1970: 5))
        XCTAssertEqual(line.woken.count, 1)
        notes.leave(note(true, "c"), at: Date(timeIntervalSince1970: 6))
        XCTAssertEqual(line.woken.count, 2, "another person took over")
    }

    func testAnOldSignOutDoesNotUndoALaterSignIn() {
        let out = WatchNews(note(false, "").context(at: Date(timeIntervalSince1970: 10)))
        let back = WatchNews(note(true, "b").context(at: Date(timeIntervalSince1970: 11)))
        XCTAssertEqual(WatchNews.latest(back, out).signedIn, true)
        XCTAssertEqual(WatchNews.latest(out, back).signedIn, true)
    }
}

final class WatchRecordingsTests: XCTestCase {
    func testARecordingThatWasLeftGoesAtTheStart() throws {
        let folder = FileManager.default.temporaryDirectory.appending(path: "recordings-\(UUID())")
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        for name in [WatchRecordings.name(3), "other.txt"] { try Data([1]).write(to: folder.appending(path: name)) }
        WatchRecordings.clear(in: folder)
        XCTAssertEqual(try FileManager.default.contentsOfDirectory(atPath: folder.path()), ["other.txt"])
    }
}
