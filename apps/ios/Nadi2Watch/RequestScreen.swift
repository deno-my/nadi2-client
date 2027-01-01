import SwiftUI

/// What a bot asks: a permission, a question, or something only the iPhone can show.
struct RequestScreen: View {
    let home: WatchHome
    let talk: WatchTalk
    let ear: WatchEar

    var body: some View {
        Group {
            if let message = talk.request, let prompt = message.prompt {
                if case .failed(_, let reason) = talk.answering(message), reason.isObstacle {
                    FailureState(failure: reason) { talk.forgetAnswer() }
                } else {
                    Request(home: home, talk: talk, ear: ear, message: message, prompt: prompt)
                        // Another request is another screen: what was tapped or said for one never goes to the next.
                        .id("\(message.id) \(prompt)")
                }
            }
        }
        .screenTitle(name: talk.chat.name)
        .onDisappear { talk.forgetAnswer() }
    }
}

private struct Request: View {
    let home: WatchHome
    let talk: WatchTalk
    let ear: WatchEar
    let message: WatchMessage
    let prompt: WatchPrompt
    @State private var listening = false
    @State private var spoken: Spoken?
    /// A tap that was meant for the request before this one is not taken.
    @State private var ready = false

    private struct Spoken: Identifiable {
        let id = UUID()
        let audio: Data
    }

    var body: some View {
        Group {
            switch prompt.kind {
            case .phone: PlainState(title: "Open your iPhone", text: "Answer this request there.") { Badge(icon: "Smartphone") }
            case .approval: approval
            case .question: question
            }
        }
        .allowsHitTesting(ready)
        .task {
            try? await Task.sleep(for: .milliseconds(500))
            ready = true
        }
        #if DEBUG
        .onAppear { if WatchDemo.chosen?.scene == "check" { spoken = Spoken(audio: Data([1])) } }
        #endif
    }

    private var words: some View {
        VStack(alignment: .leading, spacing: 5 * k) {
            if !prompt.title.isEmpty { Text(prompt.title).words(16, .semibold).accessibilityAddTraits(.isHeader) }
            if let detail = prompt.detail { Text(detail).words(14).foregroundStyle(Ink.soft).lineSpacing(3) }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, 6 * k)
    }

    private var approval: some View {
        ScrollView {
            VStack(spacing: 5 * k) {
                words
                AnswerState(answering: talk.answering(message), retry: send)
            }
            .padding(.horizontal, 5 * k)
        }
        .foot {
            HStack(spacing: 6) {
                ForEach(prompt.options.sorted { $0.id > $1.id }) { option in
                    // The server's own words, which are English. These two are the same in every request.
                    Button { send(option.id) } label: { option.id == "allow" ? Text("Allow") : Text("Deny") }
                        .buttonStyle(.wide(option.id == "allow" ? .main : .deny))
                }
            }
            .disabled(talk.busy)
        }
    }

    private var question: some View {
        ScrollView {
            VStack(spacing: 5 * k) {
                words
                ForEach(prompt.options) { option in
                    Button(option.label) { send(option.id) }.buttonStyle(.wide(.option)).disabled(talk.busy)
                }
                AnswerState(answering: talk.answering(message), retry: send)
            }
            .padding(.horizontal, 5 * k)
        }
        .foot(shown: prompt.options.isEmpty) {
            Button { listening = true } label: {
                HStack(spacing: 6) {
                    Icon("Mic", 16)
                    Text("Speak")
                }
            }
            .buttonStyle(.wide(.main)).disabled(talk.busy)
        }
        .sheet(isPresented: $listening) {
            VoiceScreen(name: talk.chat.name, ear: ear, tap: home.tap) { audio, _ in spoken = Spoken(audio: audio) }
        }
        .sheet(item: $spoken) { said in
            AnswerCheck(talk: talk, audio: said.audio) {
                spoken = nil
                // The other sheet opens once this one is gone.
                Task {
                    try? await Task.sleep(for: .milliseconds(400))
                    listening = true
                }
            } send: { text in
                spoken = nil
                send(text)
            }
        }
    }

    private func send(_ answer: String) { Task { await talk.answer(message, answer) } }
}

/// How sending an answer goes: a line when it is slow, red words when it failed.
private struct AnswerState: View {
    let answering: WatchTalk.Answering
    let retry: (String) -> Void

    var body: some View {
        switch answering {
        case .slow: SendingLine().padding(.vertical, 6)
        case .failed(_, .rejected): Text("This request has changed. Read it again.").words(13).foregroundStyle(Ink.bad).padding(.horizontal, 6 * k)
        case .failed(let answer, _):
            Button { retry(answer) } label: { Text("Not sent. Tap to retry").words(13).foregroundStyle(Ink.bad).padding(4).contentShape(Rectangle()) }.buttonStyle(.plain)
        default: EmptyView()
        }
    }
}

/// A spoken answer as words, to look at before it goes.
private struct AnswerCheck: View {
    let talk: WatchTalk
    let audio: Data
    let redo: () -> Void
    let send: (String) -> Void
    @State private var text: String?
    @State private var failure: WatchFailure?
    @State private var attempt = 0

    var body: some View {
        NavigationStack {
            Group {
                if let failure, failure.isObstacle {
                    FailureState(failure: failure, again: redo)
                } else {
                    ScrollView {
                        if let text {
                            Text(text).words(16).foregroundStyle(talk.row?.ink ?? Ink.text)
                                .padding(.horizontal, 11 * k).padding(.vertical, 9 * k)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .background(talk.row?.ground ?? Ink.bubble, in: RoundedRectangle(cornerRadius: 14 * k, style: .continuous))
                                .padding(.horizontal, 5 * k)
                        } else if failure != nil {
                            Button { attempt += 1 } label: { Text("Not heard. Tap to retry").words(13).foregroundStyle(Ink.bad).padding(4).contentShape(Rectangle()) }.buttonStyle(.plain)
                        } else {
                            SendingLine().padding(.top, 24 * k)
                        }
                    }
                    .foot {
                        HStack(spacing: 6) {
                            Button("Redo", action: redo).buttonStyle(.wide())
                            Button("Send") { if let text { send(text) } }.buttonStyle(.wide(.main)).disabled(text == nil)
                        }
                    }
                }
            }
            .screenTitle("Your answer")
        }
        .task(id: attempt) {
            failure = nil
            do {
                let heard = try await talk.words(of: audio)
                if heard.isEmpty { failure = .nothingHeard } else { text = heard }
            } catch {
                if !Task.isCancelled { failure = error as? WatchFailure ?? .voiceFailed }
            }
        }
    }
}
