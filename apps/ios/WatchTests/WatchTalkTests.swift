import XCTest
@testable import WatchCode

@MainActor
final class WatchTalkTests: XCTestCase {
    private let voice = Data(repeating: 1, count: 90_000)
    private let event = WatchPrompt(
        kind: .approval, title: "Add this event?", detail: "Dinner", options: [.init(id: "allow", label: "Allow"), .init(id: "deny", label: "Deny")], approvalEffectId: "e1")

    // Voice notes

    func testAVoiceNoteShowsAtOnceAndIsSentAsWords() async {
        let watch = Watch()
        let talk = await watch.talk()
        talk.send(voice, seconds: 4)
        XCTAssertEqual(talk.outgoing.map(\.seconds), [4])
        await talk.settled()
        XCTAssertEqual(watch.phone.asked.filter { $0.action == .transcribe }.map(\.part), [0, 1, 2])
        XCTAssertEqual(watch.phone.asked.last { $0.action == .send }?.text, "Hello")
        XCTAssertEqual(talk.messages.map(\.text), ["Hello"])
        XCTAssertTrue(talk.outgoing.isEmpty, "the chat has it now")
        XCTAssertEqual(watch.taps.all, [.sent])
    }

    /// The app waits 3 seconds. Here time runs about ten times as fast.
    func testTheLineComesOnlyWhenSendingIsSlow() async {
        XCTAssertEqual(WatchTalk.slow, .seconds(3))
        let watch = Watch()
        let talk = await watch.talk(slowAfter: .milliseconds(300))
        var states: [WatchTalk.Outgoing.State] = []
        func watchStates(_ time: Duration) async {
            watch.phone.delays[.send] = time
            states = []
            talk.send(Data([1]), seconds: 1)
            while let state = talk.outgoing.first?.state {
                if states.last != state { states.append(state) }
                try? await Task.sleep(for: .milliseconds(5))
            }
        }
        await watchStates(.milliseconds(100))
        XCTAssertFalse(states.contains(.slow))
        await watchStates(.milliseconds(450))
        XCTAssertEqual(states.prefix(2), [.sending, .slow])
        XCTAssertTrue(talk.outgoing.isEmpty, "the line is gone")
    }

    func testAFailedVoiceNoteIsSentOnceByARetry() async {
        let watch = Watch()
        let talk = await watch.talk()
        // The server took it, and the answer was lost.
        watch.phone.refusals[.send] = [.sendUnconfirmed]
        talk.send(voice, seconds: 2)
        await talk.settled()
        XCTAssertEqual(talk.outgoing.first?.state, .failed(.sendUnconfirmed))
        XCTAssertEqual(talk.outgoing.first?.text, "Hello")
        XCTAssertEqual(watch.taps.all, [.failed])
        let id = talk.outgoing[0].id
        talk.retry(id)
        talk.retry(id)
        await talk.settled()
        let sent = watch.phone.asked.filter { $0.action == .send }
        XCTAssertEqual(sent.map(\.nonce), [id, id], "the same number, so it is one message")
        XCTAssertEqual(watch.phone.count(.transcribe), 3, "its words are known")
        XCTAssertEqual(talk.messages.map(\.text), ["Hello"])
        XCTAssertTrue(talk.outgoing.isEmpty)
    }

    func testARecordingThatCouldNotBeReadIsKeptForARetry() async {
        let watch = Watch()
        let talk = await watch.talk()
        watch.phone.refusals[.transcribe] = [.voiceFailed]
        talk.send(Data([1]), seconds: 2)
        await talk.settled()
        XCTAssertEqual(talk.outgoing.first?.state, .failed(.voiceFailed))
        XCTAssertNil(talk.obstacle)
        talk.retry(talk.outgoing[0].id)
        await talk.settled()
        XCTAssertEqual(talk.messages.map(\.text), ["Hello"])
    }

    func testTwoVoiceNotesInARowArriveInOrder() async {
        let watch = Watch()
        let talk = await watch.talk()
        watch.phone.words = ["First", "Second", "Third"]
        watch.phone.delays[.transcribe] = .milliseconds(60)
        talk.send(Data([1]), seconds: 1)
        talk.send(Data([2]), seconds: 1)
        talk.send(Data([3]), seconds: 1)
        XCTAssertEqual(talk.outgoing.count, 3, "Speak stays usable meanwhile")
        await talk.settled()
        XCTAssertEqual(watch.phone.messages.map(\.text), ["First", "Second", "Third"])
        XCTAssertTrue(talk.outgoing.isEmpty)
    }

    func testAVoiceThatCannotBeUsedIsToldAndKeepsTheRecording() async {
        for failure in [WatchFailure.noVoice, .voiceAccount, .choosePlan, .consent] {
            let watch = Watch()
            let talk = await watch.talk()
            watch.phone.refusals[.transcribe] = [failure]
            talk.send(Data([1]), seconds: 1)
            await talk.settled()
            XCTAssertEqual(talk.obstacle, failure)
            XCTAssertEqual(talk.outgoing.first?.state, .failed(failure))
        }
    }

    func testARecordingWithoutWordsSendsNothing() async {
        let watch = Watch()
        let talk = await watch.talk()
        watch.phone.words = [" "]
        talk.send(Data([1]), seconds: 1)
        await talk.settled()
        XCTAssertEqual(talk.obstacle, .nothingHeard)
        XCTAssertTrue(talk.outgoing.isEmpty)
        XCTAssertEqual(watch.phone.count(.send), 0)
    }

    func testAListOutOfDateIsReadAgainAndTheMessageStillGoes() async {
        let watch = Watch()
        let talk = await watch.talk()
        watch.phone.scope = UUID()
        talk.send(Data([1]), seconds: 1)
        await talk.settled()
        XCTAssertEqual(watch.phone.messages.map(\.text), ["Hello"])
        XCTAssertTrue(talk.outgoing.isEmpty)
    }

    func testARecordingEndsAfterAPauseWithoutSpeechOrAfterAMinute() {
        func end(_ power: (TimeInterval) -> Float) -> (at: TimeInterval, heard: Bool) {
            var listening = WatchListening()
            var time = 0.0
            while listening.goesOn(power: power(time), at: time) { time += 0.1 }
            return (time, listening.heard)
        }
        let silence = end { _ in -60 }
        XCTAssertEqual(silence.at, 8, accuracy: 0.2)
        XCTAssertFalse(silence.heard)
        let words = end { $0 > 1 && $0 < 4 ? -20 : -60 }
        XCTAssertEqual(words.at, 5.5, accuracy: 0.2)
        XCTAssertTrue(words.heard)
        XCTAssertEqual(end { Int($0 * 10) % 10 == 0 ? -20 : -60 }.at, 60, accuracy: 0.2)
    }

    // Following

    func testTheChatIsReadAgainWhenItChanges() async {
        let watch = Watch()
        let talk = await watch.talk()
        watch.phone.changed = [false, true]
        let follow = Task { await talk.follow() }
        let read = await soon { watch.phone.count(.wait) == 3 }
        XCTAssertTrue(read)
        follow.cancel()
        XCTAssertEqual(watch.phone.count(.thread), 3, "opened, followed, and once for the change")
    }

    func testABotAtWorkMovesAndNewsOfARequestIsFelt() async {
        let watch = Watch()
        let talk = await watch.talk()
        watch.phone.working = true
        await talk.refresh()
        XCTAssertTrue(talk.botWorking)
        let moves = await soon { watch.home.moving["k1"] != nil }
        XCTAssertTrue(moves)
        watch.phone.messages = [WatchMessage(id: "m5", fromUser: false, text: "", prompt: event)]
        await talk.refresh()
        await talk.refresh()
        XCTAssertEqual(watch.taps.all, [.news])
    }

    func testAChatThatCannotBeReadSaysSoAndASignOutEmptiesIt() async {
        let watch = Watch()
        let talk = await watch.talk()
        watch.phone.reachable = false
        await talk.refresh()
        XCTAssertEqual(talk.failure, .unavailable)
        watch.phone.reachable = true
        await talk.refresh()
        XCTAssertNil(talk.failure)
        watch.phone.refusals[.thread] = [.signIn]
        await talk.refresh()
        XCTAssertEqual(watch.home.failure, .signIn)
        XCTAssertNil(watch.home.open)
    }

    // Requests

    private func asked() async -> (Watch, WatchTalk, WatchMessage) {
        let watch = Watch()
        watch.phone.messages = [WatchMessage(id: "m5", fromUser: false, text: "", prompt: event)]
        let talk = await watch.talk()
        return (watch, talk, talk.request!)
    }

    func testARequestIsAnsweredOnceHoweverOftenItIsTapped() async {
        let (watch, talk, request) = await asked()
        watch.phone.delays[.answer] = .milliseconds(80)
        async let first = talk.answer(request, "allow")
        async let second = talk.answer(request, "allow")
        async let third = talk.answer(request, "deny")
        let took = await [first, second, third]
        XCTAssertEqual(took.filter { $0 }.count, 1)
        XCTAssertEqual(watch.phone.count(.answer), 1)
        XCTAssertNil(talk.request)
        let after = await talk.answer(request, "deny")
        XCTAssertFalse(after)
        XCTAssertEqual(watch.phone.count(.answer), 1)
    }

    func testARequestThatChangedMeanwhileIsReadAgain() async {
        let (watch, talk, request) = await asked()
        var other = event
        other.detail = "Lunch"
        watch.phone.messages = [WatchMessage(id: "m5", fromUser: false, text: "", prompt: other)]
        watch.phone.refusals[.answer] = [.rejected]
        let took = await talk.answer(request, "allow")
        XCTAssertFalse(took)
        XCTAssertEqual(talk.answering, .failed("allow", .rejected))
        XCTAssertEqual(talk.request?.prompt?.detail, "Lunch")
    }

    func testAnIPhoneLostWhileSendingAllowsOnlyTheSameAnswerAgain() async {
        let (watch, talk, request) = await asked()
        watch.phone.refusals[.answer] = [.answerUnconfirmed]
        let lost = await talk.answer(request, "allow")
        XCTAssertFalse(lost)
        XCTAssertEqual(talk.answering, .failed("allow", .answerUnconfirmed))
        let other = await talk.answer(request, "deny")
        XCTAssertFalse(other)
        XCTAssertEqual(watch.phone.count(.answer), 1)
        let same = await talk.answer(request, "allow")
        XCTAssertTrue(same)
        XCTAssertEqual(watch.phone.asked.last { $0.action == .answer }?.prompt, event, "what was shown goes along")
    }

    func testARequestForTheIPhoneIsNeverAnswered() async {
        let watch = Watch()
        watch.phone.messages = [WatchMessage(id: "m5", fromUser: false, text: "", prompt: WatchPrompt(kind: .phone, title: "", options: []))]
        let talk = await watch.talk()
        let took = await talk.answer(talk.request!, "allow")
        XCTAssertFalse(took)
        XCTAssertEqual(watch.phone.count(.answer), 0)
    }

    func testASpokenAnswerIsOnlyReadBackFirst() async throws {
        let (watch, talk, _) = await asked()
        let words = try await talk.words(of: Data([1]))
        XCTAssertEqual(words, "Hello")
        XCTAssertEqual(watch.phone.count(.answer), 0)
        XCTAssertEqual(watch.phone.count(.send), 0)
    }
}
