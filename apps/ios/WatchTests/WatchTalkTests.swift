import XCTest
@testable import WatchCode

@MainActor
final class WatchTalkTests: XCTestCase {
    private let voice = Data(repeating: 1, count: 90_000)
    private let event = WatchPrompt(
        kind: .question, title: "Add this event?", detail: "Dinner", options: [.init(id: "yes", label: "Yes"), .init(id: "no", label: "No")])

    /// An open chat in time that stands still.
    private func made(_ messages: [WatchMessage] = []) async -> (Watch, FakeTime, WatchTalk) {
        let time = FakeTime()
        let watch = Watch(time: time)
        watch.phone.messages = messages
        return (watch, time, await watch.talk(slowAfter: WatchTalk.slow))
    }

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
        let (watch, time, talk) = await made()
        // The server took it, and the answers were lost.
        watch.phone.losses[.send] = 99
        talk.send(voice, seconds: 2)
        await time.pass(WatchTries.patience)
        XCTAssertEqual(talk.outgoing.first?.state, .failed(.sendUnconfirmed))
        XCTAssertEqual(talk.outgoing.first?.text, "Hello")
        XCTAssertEqual(watch.taps.all, [.failed])
        let id = talk.outgoing[0].id
        let before = watch.phone.count(.send)
        watch.phone.losses = [:]
        talk.retry(id)
        talk.retry(id)
        await time.settle()
        XCTAssertEqual(watch.phone.count(.send), before + 1)
        XCTAssertEqual(Set(watch.phone.asked.filter { $0.action == .send }.map(\.nonce)), [id], "the same number, so it is one message")
        XCTAssertEqual(watch.phone.count(.transcribe), 3, "its words are known")
        XCTAssertEqual(talk.messages.map(\.text), ["Hello"])
        XCTAssertTrue(talk.outgoing.isEmpty)
    }

    func testARecordingThatCouldNotBeReadIsKeptForARetry() async {
        let (watch, time, talk) = await made()
        watch.phone.unsure = [.transcribe]
        talk.send(Data([1]), seconds: 2)
        await time.pass(WatchTries.patience)
        XCTAssertEqual(talk.outgoing.first?.state, .failed(.voiceFailed))
        XCTAssertNil(talk.obstacle)
        watch.phone.unsure = []
        talk.retry(talk.outgoing[0].id)
        await time.settle()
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
        watch.phone.refusals[.send] = [.reload]
        talk.send(Data([1]), seconds: 1)
        await talk.settled()
        XCTAssertEqual(watch.phone.messages.map(\.text), ["Hello"])
        XCTAssertTrue(talk.outgoing.isEmpty)
    }

    func testWhatOnePersonSaidIsNeverSentAsTheNext() async {
        let watch = Watch()
        let talk = await watch.talk()
        watch.phone.delays[.transcribe] = .milliseconds(60)
        talk.send(Data([1]), seconds: 1)
        talk.send(Data([2]), seconds: 1)
        watch.phone.scope = UUID()
        await talk.settled()
        XCTAssertEqual(watch.phone.count(.send), 0)
        XCTAssertNil(watch.home.open, "the chat of the one before is closed")
        XCTAssertEqual(watch.home.scope, watch.phone.scope)
        XCTAssertEqual(watch.home.rows.count, 2)
        watch.home.open(watch.home.rows[0])
        XCTAssertTrue(watch.home.talk!.outgoing.isEmpty)
    }

    func testAVoiceNoteThatFailedWaitsForThePersonToComeBack() async {
        let (watch, time, talk) = await made()
        watch.phone.unsure = [.transcribe]
        talk.send(Data([1]), seconds: 3)
        watch.home.open = nil
        await time.pass(WatchTries.patience)
        watch.phone.unsure = []
        watch.home.open(watch.home.rows[1])
        XCTAssertTrue(watch.home.talk!.outgoing.isEmpty, "another chat has nothing of it")
        watch.home.open(watch.home.rows[0])
        let again = watch.home.talk!
        XCTAssertEqual(again.outgoing.first?.state, .failed(.voiceFailed))
        again.retry(again.outgoing[0].id)
        await time.settle()
        XCTAssertEqual(watch.phone.messages.map(\.text), ["Hello"])
    }

    func testTheIPhoneGetsOneRecordingAtATime() async throws {
        let watch = Watch()
        let talk = await watch.talk()
        watch.phone.delays[.transcribe] = .milliseconds(20)
        talk.send(voice, seconds: 9)
        async let answer = talk.words(of: voice)
        _ = try await answer
        await talk.settled()
        XCTAssertEqual(watch.phone.asked.filter { $0.action == .transcribe }.map(\.part), [0, 1, 2, 0, 1, 2])
    }

    // Trying again by itself

    /// When each request of an action went, in seconds.
    private func times(_ watch: Watch, _ action: WatchRequest.Action) -> [Double] {
        zip(watch.phone.asked, watch.phone.askedAt).filter { $0.0.action == action }.map { $0.1 / .seconds(1) }
    }

    func testAMessageIsTriedForHalfAMinuteAndOnlyThenNotSent() async {
        let (watch, time, talk) = await made()
        watch.phone.reachable = false
        talk.send(Data([1]), seconds: 2)
        await time.settle()
        XCTAssertEqual(talk.outgoing.first?.state, .sending)
        await time.pass(.seconds(3))
        XCTAssertEqual(talk.outgoing.first?.state, .slow)
        await time.pass(.milliseconds(26900))
        XCTAssertEqual(talk.outgoing.first?.state, .slow)
        XCTAssertEqual(watch.taps.all, [])
        await time.pass(.milliseconds(100))
        XCTAssertEqual(talk.outgoing.first?.state, .failed(.unavailable))
        XCTAssertEqual(watch.taps.all, [.failed])
        XCTAssertEqual(times(watch, .transcribe), [0, 0.5, 1.5, 3.5, 6.5, 11.5, 16.5, 21.5, 26.5, 30])
        await time.pass(.seconds(600))
        XCTAssertEqual(watch.phone.count(.transcribe), 10, "and nothing more")
        // A tap then sends it once, and has its own half minute.
        talk.retry(talk.outgoing[0].id)
        await time.pass(.seconds(10))
        watch.phone.reachable = true
        await time.pass(.seconds(5))
        XCTAssertEqual(watch.phone.messages.map(\.text), ["Hello"])
        XCTAssertTrue(talk.outgoing.isEmpty)
    }

    func testAnIPhoneThatComesBackGetsTheMessageOnceAndAtOnce() async {
        let (watch, time, talk) = await made()
        watch.phone.reachable = false
        talk.send(Data([1]), seconds: 2)
        await time.pass(.seconds(12))
        XCTAssertEqual(talk.outgoing.first?.state, .slow)
        watch.phone.reachable = true
        watch.home.tries.goOn()
        await time.settle()
        XCTAssertEqual(watch.phone.messages.map(\.text), ["Hello"], "no time passed")
        XCTAssertTrue(talk.outgoing.isEmpty)
        XCTAssertEqual(watch.taps.all, [.sent])
        await time.pass(.seconds(60))
        XCTAssertEqual(watch.phone.count(.send), 1)
    }

    func testEveryTryOfAMessageHasItsNumberAndItsWordsAreAskedForOnce() async {
        let (watch, time, talk) = await made()
        watch.phone.losses[.transcribe] = 1
        watch.phone.losses[.send] = 3
        watch.phone.words = ["Hello", "Hello", "Something else"]
        talk.send(Data([1]), seconds: 2)
        let id = talk.outgoing[0].id
        await time.pass(.seconds(10))
        let sent = watch.phone.asked.filter { $0.action == .send }
        XCTAssertEqual(sent.map(\.nonce), [id, id, id, id])
        XCTAssertEqual(sent.map(\.text), ["Hello", "Hello", "Hello", "Hello"])
        XCTAssertEqual(sent.map(\.attempt), [1, 2, 3, 4])
        XCTAssertEqual(watch.phone.count(.transcribe), 2)
        XCTAssertEqual(watch.phone.messages.count, 1, "the server took it once")
        XCTAssertTrue(talk.outgoing.isEmpty)
    }

    func testTheWordsAndTheMessageShareTheirHalfMinute() async {
        let (watch, time, talk) = await made()
        watch.phone.unsure = [.transcribe]
        talk.send(Data([1]), seconds: 2)
        await time.pass(.seconds(20))
        watch.phone.unsure = [.send]
        await time.pass(.seconds(10))
        XCTAssertEqual(talk.outgoing.first?.state, .failed(.sendUnconfirmed))
        XCTAssertEqual(times(watch, .send).last, 30)
    }

    func testARefusalIsNotTriedAgain() async {
        let refusals: [WatchFailure] = [
            .unlockPhone, .signIn, .consent, .rejected, .sendRejected, .noVoice, .voiceAccount, .choosePlan, .voiceBusy, .microphone, .nothingHeard,
        ]
        for action in [WatchRequest.Action.transcribe, .send] {
            for refusal in refusals {
                let (watch, time, talk) = await made()
                watch.phone.refusals[action] = [refusal]
                talk.send(Data([1]), seconds: 2)
                await time.pass(.seconds(60))
                XCTAssertEqual(watch.phone.count(action), 1, "\(action) \(refusal)")
                XCTAssertTrue(watch.phone.messages.isEmpty)
            }
        }
        let (watch, time, talk) = await made()
        watch.phone.words = [""]
        talk.send(Data([1]), seconds: 2)
        await time.pass(.seconds(60))
        XCTAssertEqual(watch.phone.count(.transcribe), 1, "nobody spoke")
    }

    func testMessagesKeepTheirOrderWhileTheFirstIsTriedAgain() async {
        let (watch, time, talk) = await made()
        watch.phone.words = ["First", "Second"]
        watch.phone.losses[.send] = 2
        talk.send(voice, seconds: 1)
        talk.send(voice, seconds: 1)
        await time.pass(.seconds(1))
        XCTAssertEqual(watch.phone.count(.transcribe), 3, "the second recording waits")
        await time.pass(.seconds(5))
        XCTAssertEqual(watch.phone.messages.map(\.text), ["First", "Second"])
        XCTAssertEqual(watch.phone.asked.filter { $0.action == .transcribe }.map(\.part), [0, 1, 2, 0, 1, 2])
    }

    func testASignOutOrAnotherSignInEndsEveryTry() async {
        for other in [false, true] {
            let (watch, time, talk) = await made()
            await watch.home.heard(WatchNews([WatchContext.identityRevision: "a"]), active: false)
            watch.phone.reachable = false
            talk.send(Data([1]), seconds: 2)
            talk.send(Data([2]), seconds: 2)
            await time.pass(.seconds(4))
            let before = watch.phone.count(.transcribe)
            if other {
                await watch.home.heard(WatchNews([WatchContext.identityRevision: "b"]), active: false)
            } else {
                watch.home.signedOut()
            }
            watch.phone.reachable = true
            await time.pass(.seconds(60))
            XCTAssertEqual(watch.phone.count(.transcribe), before)
            XCTAssertEqual(watch.phone.count(.send), 0)
            XCTAssertEqual(watch.taps.all, [])
            await talk.settled()
        }
    }

    func testAnIPhoneThatNeverAnswersIsNotWaitedForWithoutEnd() async {
        let (watch, time, talk) = await made()
        watch.phone.hangs[.send] = 1
        talk.send(Data([1]), seconds: 2)
        talk.send(Data([2]), seconds: 2)
        await time.pass(.milliseconds(11900))
        XCTAssertEqual(watch.phone.count(.send), 1)
        await time.pass(.seconds(1))
        XCTAssertTrue(talk.outgoing.isEmpty)
        XCTAssertEqual(watch.phone.messages.count, 2, "the one that hung had arrived, and is there once")
        // Its answer comes after all.
        watch.phone.letGo()
        await time.settle()
        XCTAssertEqual(watch.phone.messages.count, 2)
    }

    /// The wrist drops: the iPhone cannot be reached from there, and the app sleeps.
    func testNothingIsGivenUpWhileNobodyLooksAndItGoesOnceThePersonIsBack() async {
        let (watch, time, talk) = await made()
        watch.phone.reachable = false
        talk.send(Data([1]), seconds: 2)
        await time.pass(.seconds(2))
        watch.home.tries.active = false
        await time.pass(.seconds(300))
        XCTAssertEqual(talk.outgoing.first?.state, .slow)
        XCTAssertEqual(watch.taps.all, [])
        // Back, and still without the iPhone: it is tried at once, and for the whole time.
        let before = watch.phone.count(.transcribe)
        watch.home.tries.active = true
        await time.settle()
        XCTAssertEqual(watch.phone.count(.transcribe), before + 1)
        await time.pass(.seconds(29))
        XCTAssertEqual(talk.outgoing.first?.state, .slow)
        watch.phone.reachable = true
        await time.pass(.seconds(1))
        XCTAssertEqual(watch.phone.messages.map(\.text), ["Hello"])
    }

    func testTheAppStaysAwakeOnlyWhileTheIPhoneIsAskedToDoSomething() async {
        let (watch, time, talk) = await made()
        var held = 0, most = 0
        watch.home.tries.stayAwake = {
            held += 1
            most = max(most, held)
            return { held -= 1 }
        }
        watch.phone.hangs[.send] = 1
        talk.send(Data([1]), seconds: 2)
        await time.pass(.seconds(5))
        XCTAssertEqual(held, 1)
        await time.pass(.milliseconds(7200))
        XCTAssertEqual(held, 0, "not in a pause")
        await time.pass(.seconds(5))
        XCTAssertEqual([held, most], [0, 1])
        XCTAssertTrue(talk.outgoing.isEmpty)
        watch.phone.letGo()
    }

    func testTheLogSaysWhyATryFailedAndHoldsNoWords() async {
        let (watch, time, talk) = await made([WatchMessage(id: "m5", fromUser: false, text: "", prompt: event)])
        watch.phone.reachable = false
        talk.send(Data([1]), seconds: 2)
        await time.pass(.seconds(1))
        watch.phone.reachable = true
        watch.phone.losses = [.send: 1, .answer: 1]
        await time.pass(.seconds(2))
        await talk.refresh()
        let given = Task { await talk.answer(talk.request!, "yes") }
        await time.pass(.seconds(2))
        _ = await given.value
        XCTAssertEqual(
            watch.log.all.map(\.description),
            [
                "transcribe try 1 failed: unavailable, reachable no, 0.0 s", "transcribe try 2 failed: unavailable, reachable no, 0.0 s",
                "transcribe try 3 came through, reachable yes, 0.0 s", "send try 1 failed: sendUnconfirmed, reachable yes, 0.0 s",
                "send try 2 came through, reachable yes, 0.0 s", "answer try 1 failed: answerUnconfirmed, reachable yes, 0.0 s",
                "answer try 2 came through, reachable yes, 0.0 s",
            ])
    }

    // The microphone

    private final class FakeEar: WatchEar {
        var level = 0.0
        var seconds = 0
        var hears = WatchHeard.nothing
        var cancelled = false
        func listen() async -> WatchHeard {
            try? await Task.sleep(for: .milliseconds(30))
            return hears
        }
        func stop() {}
        func cancel() { cancelled = true }
    }

    func testTheRecordingScreenTellsWhatCameOfIt() async {
        let ear = FakeEar()
        var taps: [WatchTap] = []
        let voice = WatchVoice(ear: ear) { taps.append($0) }
        let silence = await voice.listen()
        XCTAssertNil(silence)
        XCTAssertEqual(voice.failure, .nothingHeard)
        ear.hears = .refused
        let refused = await voice.listen()
        XCTAssertNil(refused)
        XCTAssertEqual(voice.failure, .microphone)
        ear.hears = .voice(Data([1]), seconds: 60)
        let minute = await voice.listen()
        XCTAssertEqual(minute?.seconds, 60)
        XCTAssertNil(voice.failure)
        XCTAssertEqual(taps, [.started, .stopped, .started, .started, .stopped])
    }

    func testAClosedRecordingSendsNothingAlsoNotLater() async {
        let ear = FakeEar()
        ear.hears = .voice(Data([1]), seconds: 2)
        let voice = WatchVoice(ear: ear) { _ in }
        async let heard = voice.listen()
        try? await Task.sleep(for: .milliseconds(5))
        voice.close()
        let audio = await heard?.audio
        XCTAssertNil(audio)
        XCTAssertTrue(ear.cancelled)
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

    /// The iPhone ends a wait when another comes, so two at once would end each other without end.
    func testOnlyTheNewestScreenAsksAndTheOneBeforeGoesOnAfterIt() async {
        let watch = Watch()
        let talk = await watch.talk()
        watch.phone.holdsWaits = true
        let sheet = Task {
            try? await Task.sleep(for: .milliseconds(100))
            await talk.follow()
        }
        watch.phone.delays[.wait] = .milliseconds(200)
        watch.phone.changed = [false]
        let chat = Task { await talk.follow() }
        var asks = await soon { watch.phone.count(.wait) == 2 }
        XCTAssertTrue(asks, "the chat, and then the sheet")
        try? await Task.sleep(for: .seconds(1))
        XCTAssertEqual(watch.phone.count(.wait), 2, "the chat's own ended and did not begin again")
        sheet.cancel()
        asks = await soon { watch.phone.count(.wait) == 3 }
        XCTAssertTrue(asks, "the chat goes on, though the wait of the sheet still runs")
        chat.cancel()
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
        async let first = talk.answer(request, "yes")
        async let second = talk.answer(request, "yes")
        async let third = talk.answer(request, "no")
        let took = await [first, second, third]
        XCTAssertEqual(took.filter { $0 }.count, 1)
        XCTAssertEqual(watch.phone.count(.answer), 1)
        XCTAssertNil(talk.request)
        let after = await talk.answer(request, "no")
        XCTAssertFalse(after)
        XCTAssertEqual(watch.phone.count(.answer), 1)
    }

    func testAnAnswerIsTriedAgainByItselfAndTakenOnce() async {
        let (watch, time, talk) = await made([WatchMessage(id: "m5", fromUser: false, text: "", prompt: event)])
        let request = talk.request!
        watch.phone.reachable = false
        let given = Task { await talk.answer(request, "yes") }
        await time.pass(.seconds(4))
        XCTAssertEqual(talk.answering(request), .slow("yes"))
        let other = await talk.answer(request, "no")
        XCTAssertFalse(other)
        // The first that arrives is taken, and its reply is lost.
        watch.phone.reachable = true
        watch.phone.losses[.answer] = 1
        await time.pass(.seconds(10))
        let took = await given.value
        XCTAssertTrue(took)
        let asked = watch.phone.asked.filter { $0.action == .answer }
        XCTAssertEqual(Set(asked.map(\.text)), ["yes"])
        XCTAssertEqual(Set(asked.map(\.nonce)).count, 1)
        XCTAssertEqual(watch.phone.answers, ["m5": "yes"])
        XCTAssertNil(talk.request)
        XCTAssertEqual(watch.taps.all, [.sent])
    }

    func testAnAnswerIsGivenUpAfterHalfAMinuteAndATapSendsIt() async {
        let (watch, time, talk) = await made([WatchMessage(id: "m5", fromUser: false, text: "", prompt: event)])
        let request = talk.request!
        watch.phone.reachable = false
        let given = Task { await talk.answer(request, "yes") }
        await time.pass(.milliseconds(29900))
        XCTAssertEqual(talk.answering(request), .slow("yes"))
        await time.pass(.milliseconds(100))
        XCTAssertEqual(talk.answering(request), .failed("yes", .unavailable))
        _ = await given.value
        watch.phone.reachable = true
        let took = await talk.answer(request, "yes")
        XCTAssertTrue(took)
        XCTAssertEqual(watch.phone.answers, ["m5": "yes"])
    }

    /// One try may have arrived. That the iPhone is out of reach after it does not change that.
    func testAfterALostTryNoOtherAnswerIsSentAlsoWhenTheIPhoneIsGoneLater() async {
        let (watch, time, talk) = await made([WatchMessage(id: "m5", fromUser: false, text: "", prompt: event)])
        let request = talk.request!
        watch.phone.unsure = [.answer]
        let given = Task { await talk.answer(request, "yes") }
        await time.settle()
        watch.phone.reachable = false
        await time.pass(.seconds(30))
        _ = await given.value
        XCTAssertEqual(talk.answering(request), .failed("yes", .answerUnconfirmed))
        // Nor after a tap that did not reach the iPhone at all.
        let again = Task { await talk.answer(request, "yes") }
        await time.pass(.seconds(30))
        _ = await again.value
        XCTAssertEqual(talk.answering(request), .failed("yes", .answerUnconfirmed))
        watch.phone.reachable = true
        watch.phone.unsure = []
        let other = await talk.answer(request, "no")
        XCTAssertFalse(other)
        XCTAssertEqual(Set(watch.phone.asked.filter { $0.action == .answer }.map(\.text)), ["yes"])
    }

    func testAnAnswerIsNotTriedForARequestThatIsGone() async {
        let (watch, time, talk) = await made([WatchMessage(id: "m5", fromUser: false, text: "", prompt: event)])
        let request = talk.request!
        watch.phone.unsure = [.answer]
        let given = Task { await talk.answer(request, "yes") }
        await time.pass(.seconds(2))
        // It is answered on the iPhone, and the bot asks the next thing.
        watch.phone.messages = [WatchMessage(id: "m6", fromUser: false, text: "", prompt: event)]
        await talk.refresh()
        let before = watch.phone.count(.answer)
        watch.phone.unsure = []
        await time.pass(.seconds(60))
        let took = await given.value
        XCTAssertFalse(took)
        XCTAssertEqual(watch.phone.count(.answer), before)
        XCTAssertEqual(talk.answering(talk.request!), .no)
        XCTAssertFalse(talk.busy)
        XCTAssertFalse(watch.taps.all.contains(.failed))
    }

    func testARefusedAnswerIsNotTriedAgain() async {
        for refusal in [WatchFailure.rejected, .unlockPhone, .signIn, .consent, .choosePlan] {
            let (watch, time, talk) = await made([WatchMessage(id: "m5", fromUser: false, text: "", prompt: event)])
            watch.phone.refusals[.answer] = [refusal]
            let request = talk.request!
            let given = Task { await talk.answer(request, "yes") }
            await time.pass(.seconds(60))
            _ = await given.value
            XCTAssertEqual(watch.phone.count(.answer), 1, "\(refusal)")
        }
    }

    func testASpokenAnswerIsTurnedIntoWordsAgainByItself() async throws {
        let (watch, time, talk) = await made()
        watch.phone.reachable = false
        let heard = Task { try await talk.words(of: voice) }
        await time.pass(.seconds(8))
        watch.phone.reachable = true
        await time.pass(.seconds(5))
        let words = try await heard.value
        XCTAssertEqual(words, "Hello")
        // Closing its page ends the tries.
        watch.phone.reachable = false
        let closed = Task { try await talk.words(of: voice) }
        await time.pass(.seconds(1))
        closed.cancel()
        await time.settle()
        let before = watch.phone.count(.transcribe)
        await time.pass(.seconds(60))
        XCTAssertEqual(watch.phone.count(.transcribe), before)
    }

    func testARequestThatChangedMeanwhileIsReadAgain() async {
        let (watch, talk, request) = await asked()
        var other = event
        other.detail = "Lunch"
        watch.phone.messages = [WatchMessage(id: "m5", fromUser: false, text: "", prompt: other)]
        watch.phone.refusals[.answer] = [.rejected]
        let took = await talk.answer(request, "yes")
        XCTAssertFalse(took)
        XCTAssertEqual(talk.answering(talk.request!), .failed("yes", .rejected), "told at the changed one")
        XCTAssertEqual(talk.request?.prompt?.detail, "Lunch")
    }

    /// "yes" was given, and nobody knows whether it arrived.
    private func lostAnswer() async -> (Watch, FakeTime, WatchTalk, WatchMessage) {
        let (watch, time, talk) = await made([WatchMessage(id: "m5", fromUser: false, text: "", prompt: event)])
        let request = talk.request!
        watch.phone.unsure = [.answer]
        let given = Task { await talk.answer(request, "yes") }
        await time.pass(WatchTries.patience)
        let took = await given.value
        XCTAssertFalse(took)
        watch.phone.unsure = []
        return (watch, time, talk, request)
    }

    func testAnIPhoneLostWhileSendingAllowsOnlyTheSameAnswerAgain() async {
        let (watch, _, talk, request) = await lostAnswer()
        let before = watch.phone.count(.answer)
        XCTAssertEqual(talk.answering(request), .failed("yes", .answerUnconfirmed))
        let other = await talk.answer(request, "no")
        XCTAssertFalse(other)
        XCTAssertEqual(watch.phone.count(.answer), before)
        let same = await talk.answer(request, "yes")
        XCTAssertTrue(same)
        XCTAssertEqual(watch.phone.asked.last { $0.action == .answer }?.prompt, event, "what was shown goes along")
    }

    func testALostAnswerIsNeverGivenToTheNextRequest() async {
        let (watch, _, talk, _) = await lostAnswer()
        let before = watch.phone.count(.answer)
        // The server had it, and the bot asks for something else now.
        var other = event
        other.detail = "Delete all events"
        for next in [WatchMessage(id: "m6", fromUser: false, text: "", prompt: other), WatchMessage(id: "m5", fromUser: false, text: "", prompt: other)] {
            watch.phone.messages = [next]
            await talk.refresh()
            XCTAssertEqual(talk.answering(talk.request!), .no, "nothing to try again here")
        }
        XCTAssertEqual(watch.phone.count(.answer), before)
    }

    func testTheNextRequestCanBeAnsweredAfterALostAnswer() async {
        let (watch, _, talk, _) = await lostAnswer()
        var other = event
        other.detail = "Lunch"
        watch.phone.messages = [WatchMessage(id: "m6", fromUser: false, text: "", prompt: other)]
        await talk.refresh()
        let denied = await talk.answer(talk.request!, "no")
        XCTAssertTrue(denied)
        XCTAssertEqual(watch.phone.asked.last { $0.action == .answer }?.text, "no")
    }

    func testAnAnswerOnItsWayIsKeptWhenTheChatIsClosed() async {
        let (watch, talk, request) = await asked()
        watch.phone.delays[.answer] = .milliseconds(80)
        async let first = talk.answer(request, "yes")
        _ = await soon { talk.busy }
        let chat = watch.home.open
        watch.home.open = nil
        watch.home.open = chat
        XCTAssertTrue(watch.home.talk === talk)
        let other = await watch.home.talk!.answer(request, "no")
        XCTAssertFalse(other)
        let took = await first
        XCTAssertTrue(took)
        XCTAssertEqual(watch.phone.asked.filter { $0.action == .answer }.map(\.text), ["yes"])
    }

    func testAfterALostAnswerAnotherNeedsAChatThatStillAsks() async {
        let (watch, time, talk, request) = await lostAnswer()
        await talk.refresh()
        XCTAssertEqual(talk.answering(request), .failed("yes", .answerUnconfirmed), "it still shows")
        // Leaving the request does not make it known what came of the answer.
        watch.phone.delays[.thread] = .milliseconds(50)
        talk.forgetAnswer()
        let early = await talk.answer(request, "no")
        XCTAssertFalse(early)
        await time.pass(.milliseconds(50))
        XCTAssertEqual(talk.answering(request), .no)
        watch.phone.delays[.thread] = nil
        let denied = await talk.answer(request, "no")
        XCTAssertTrue(denied)
    }

    /// Whoever began the read under way does the one after it too. Their being gone must not take it from the person who waits for it.
    func testLeavingALostAnswerReadsAnewAlsoWhenTheReadUnderWayIsCancelled() async {
        for cancelled in ["the first read", "the second read"] {
            let (watch, time, talk, request) = await lostAnswer()
            watch.phone.delays[.thread] = .milliseconds(80)
            let before = watch.phone.count(.thread)
            let reading = Task { await talk.refresh() }
            await time.settle()
            XCTAssertEqual(watch.phone.count(.thread), before + 1)
            // Its own refresh finds the one under way.
            talk.forgetAnswer()
            await time.settle()
            XCTAssertEqual(watch.phone.count(.thread), before + 1)
            if cancelled == "the second read" { await time.pass(.milliseconds(80)) }
            reading.cancel()
            await time.pass(.milliseconds(200))
            XCTAssertEqual(watch.phone.count(.thread), before + 2)
            XCTAssertEqual(talk.answering(request), .no, cancelled)
        }
    }

    func testAWaitOfTheOneBeforeSignsNobodyOut() async {
        let watch = Watch()
        let talk = await watch.talk()
        watch.phone.delays[.wait] = .milliseconds(80)
        watch.phone.refusals[.wait] = [.signIn]
        let following = Task { await talk.follow() }
        _ = await soon { watch.phone.count(.wait) == 1 }
        await watch.home.heard(WatchNews([WatchContext.identityRevision: "a"]), active: false)
        await watch.home.heard(WatchNews([WatchContext.identityRevision: "b"]), active: false)
        await watch.home.load()
        await following.value
        XCTAssertNil(watch.home.failure)
        XCTAssertEqual(watch.home.rows.count, 2)
    }

    func testAChatOfTheOneBeforeSignsNobodyOut() async {
        let watch = Watch()
        let talk = await watch.talk()
        watch.phone.delays[.thread] = .milliseconds(80)
        watch.phone.refusals[.thread] = [.signIn]
        async let late: Void = talk.refresh()
        try? await Task.sleep(for: .milliseconds(20))
        await watch.home.heard(WatchNews([WatchContext.identityRevision: "a"]), active: false)
        await watch.home.heard(WatchNews([WatchContext.identityRevision: "b"]), active: false)
        await watch.home.load()
        await late
        XCTAssertNil(watch.home.failure)
        XCTAssertEqual(watch.home.rows.count, 2)
    }

    // The page of a request

    func testAPageIsNeverEmptyAndClosesOnceItsRequestIsGone() {
        let first = WatchMessage(id: "m5", fromUser: false, text: "", prompt: event)
        var page = WatchRequestPage(first)
        page.follow(first)
        XCTAssertFalse(page.closes)
        page.follow(nil)
        XCTAssertTrue(page.closes)
        XCTAssertEqual(page.message, first, "it stays until the page has closed")
        // What comes while it closes opens a page of its own.
        page.follow(WatchMessage(id: "m6", fromUser: false, text: "", prompt: event))
        XCTAssertTrue(page.closes)
        XCTAssertEqual(page.message, first)
    }

    func testAPageShowsTheNextRequestInPlaceOfTheFirst() {
        var page = WatchRequestPage(WatchMessage(id: "m5", fromUser: false, text: "", prompt: event))
        let next = WatchMessage(id: "m6", fromUser: false, text: "", prompt: event)
        page.follow(next)
        XCTAssertEqual(page.message, next)
        XCTAssertFalse(page.closes)
    }

    /// Answered here or on the iPhone, dropped by the server, or signed out: the page hears of each.
    func testEveryWayARequestGoesClosesItsPage() async {
        func closes(_ go: (Watch, WatchTalk, WatchMessage) async -> Void) async -> Bool {
            let (watch, talk, request) = await asked()
            var page = WatchRequestPage(request)
            page.follow(talk.request)
            XCTAssertFalse(page.closes)
            await go(watch, talk, request)
            page.follow(talk.request)
            XCTAssertEqual(page.message, request)
            return page.closes
        }
        let here = await closes { _, talk, request in await talk.answer(request, "yes") }
        let elsewhere = await closes { watch, talk, _ in
            watch.phone.messages = []
            await talk.refresh()
        }
        let signedOut = await closes { watch, _, _ in watch.home.signedOut() }
        let another = await closes { watch, _, _ in
            await watch.home.heard(WatchNews([WatchContext.identityRevision: "a"]), active: false)
            await watch.home.heard(WatchNews([WatchContext.identityRevision: "b"]), active: false)
        }
        XCTAssertEqual([here, elsewhere, signedOut, another], [true, true, true, true])
    }

    func testAnAnswerToARequestThatIsGoneIsNotSentAlsoNotToTheNext() async {
        let (watch, talk, request) = await asked()
        for next in [[], [WatchMessage(id: "m6", fromUser: false, text: "", prompt: event)]] {
            watch.phone.messages = next
            await talk.refresh()
            XCTAssertFalse(talk.asksFor(request))
            // Tapped, or spoken and sent, while the page still closed.
            let took = await talk.answer(request, "yes")
            XCTAssertFalse(took)
        }
        XCTAssertEqual(watch.phone.count(.answer), 0)
        XCTAssertEqual(talk.answering(talk.request!), .no)
    }

    func testAChatThatClosesIsStillThereForItsScreensAndEmptyAfterASignOut() async {
        let watch = Watch()
        watch.phone.messages = [WatchMessage(id: "m5", fromUser: false, text: "", prompt: event)]
        await watch.home.load()
        watch.home.open(watch.home.rows[0])
        let talk = watch.home.talk!
        await talk.refresh()
        XCTAssertNotNil(talk.request)
        watch.home.open = nil
        XCTAssertNil(watch.home.talk)
        XCTAssertTrue(watch.home.last === talk)
        watch.home.signedOut()
        XCTAssertTrue(talk.messages.isEmpty, "nothing of the person's stays")
        XCTAssertNil(talk.request)
    }

    func testOnlyTheOpenChatOpensItsRequest() async {
        for prompt in [event, WatchPrompt(kind: .phone, title: "Allow Notes add?", options: [])] {
            let watch = Watch()
            watch.phone.messages = [WatchMessage(id: "m5", fromUser: false, text: "", prompt: prompt)]
            await watch.home.load()
            watch.home.open(watch.home.rows[0])
            let first = watch.home.talk!
            await first.refresh()
            XCTAssertEqual(watch.home.request(for: first)?.id, "m5")
            // Back to the list. Its screen still shows it while it closes.
            watch.home.open = nil
            XCTAssertTrue(watch.home.last === first)
            XCTAssertNotNil(first.request, "it still waits")
            XCTAssertNil(watch.home.request(for: first))
            watch.phone.messages = []
            watch.home.open(watch.home.rows[1])
            let second = watch.home.talk!
            await second.refresh()
            XCTAssertNil(watch.home.request(for: first), "not on top of the next chat")
            XCTAssertNil(watch.home.request(for: second))
            // The same chat again opens its request again.
            watch.phone.messages = first.messages
            watch.home.open(watch.home.rows[0])
            let again = watch.home.talk!
            await again.refresh()
            XCTAssertEqual(watch.home.request(for: again)?.id, "m5")
            XCTAssertNil(watch.home.request(for: first))
        }
    }

    func testARequestForTheIPhoneIsNeverAnswered() async {
        for prompt in [WatchPrompt(kind: .phone, title: "", options: []), WatchPrompt(kind: .phone, title: "Allow Notes add?", options: []), WatchPrompt(kind: .phone, title: "", options: [], secret: true)] {
            let watch = Watch()
            watch.phone.messages = [WatchMessage(id: "m5", fromUser: false, text: "", prompt: prompt)]
            let talk = await watch.talk()
            for answer in ["allow", "deny", "yes"] {
                let took = await talk.answer(talk.request!, answer)
                XCTAssertFalse(took)
            }
            XCTAssertEqual(watch.phone.count(.answer), 0)
        }
    }

    func testASpokenAnswerIsOnlyReadBackFirst() async throws {
        let (watch, talk, _) = await asked()
        let words = try await talk.words(of: Data([1]))
        XCTAssertEqual(words, "Hello")
        XCTAssertEqual(watch.phone.count(.answer), 0)
        XCTAssertEqual(watch.phone.count(.send), 0)
    }
}
