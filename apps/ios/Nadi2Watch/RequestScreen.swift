import SwiftUI

/// What a bot asks: a question, or something only the iPhone can show. It closes itself once the request is gone,
/// because watchOS tells the chat under it of a change only when that shows again.
struct RequestScreen: View {
    let home: WatchHome
    let talk: WatchTalk
    let ear: WatchEar
    /// Whether the chat has this page open.
    @Binding var asking: Bool
    /// Whether this page shows, or is still on its way out.
    @Binding var stands: Bool
    /// The request that the chat does not open by itself any more.
    @Binding var opened: String?
    @State private var page: WatchRequestPage
    /// The request that the person speaks an answer to.
    @State private var speaking: WatchMessage?
    @State private var spoken: Spoken?
    /// A sheet is over this page, or still on its way out.
    @State private var covered = false
    @Environment(\.dismiss) private var dismiss

    private struct Spoken: Identifiable {
        let id = UUID()
        let message: WatchMessage
        let audio: Data
    }

    init(home: WatchHome, talk: WatchTalk, ear: WatchEar, message: WatchMessage, asking: Binding<Bool>, stands: Binding<Bool>, opened: Binding<String?>) {
        self.home = home
        self.talk = talk
        self.ear = ear
        _asking = asking
        _stands = stands
        _opened = opened
        _page = State(initialValue: WatchRequestPage(message))
    }

    var body: some View {
        let message = page.message
        Group {
            if case .failed(_, let reason) = talk.answering(message), reason.isObstacle {
                FailureState(failure: reason) { talk.forgetAnswer() }
            } else if let prompt = message.prompt {
                Request(talk: talk, message: message, prompt: prompt) { speaking = message }
                    // Another request is another screen: what was tapped or said for one never goes to the next.
                    .id("\(message.id) \(prompt)")
            }
        }
        .screenTitle(name: talk.chat.name)
        .onChange(of: talk.request, initial: true) { _, request in
            page.follow(request)
            // The same message can ask again later, and that opens by itself.
            opened = page.closes ? nil : page.message.id
        }
        .sheet(item: $speaking, onDismiss: uncover) { message in
            VoiceScreen(name: talk.chat.name, ear: ear, tap: home.tap) { audio, _ in spoken = Spoken(message: message, audio: audio) }
                .modifier(Until(gone: { !talk.asksFor(message) }) { speaking = nil })
                .modifier(Following(home: home))
                .onAppear { covered = true }
        }
        .sheet(item: $spoken, onDismiss: uncover) { said in
            AnswerCheck(talk: talk, audio: said.audio) {
                spoken = nil
                // The other sheet opens once this one is gone.
                Task {
                    try? await Task.sleep(for: .milliseconds(400))
                    if talk.asksFor(said.message) { speaking = said.message }
                }
            } send: { text in
                spoken = nil
                Task { await talk.answer(said.message, text) }
            }
            .modifier(Until(gone: { !talk.asksFor(said.message) }) { spoken = nil })
            .modifier(Following(home: home))
            .onAppear { covered = true }
        }
        .task(id: page.closes) {
            guard page.closes else { return }
            // watchOS keeps what is asked while a sheet closes for later. Asked twice, it would close the chat too.
            for _ in 0..<20 where covered { try? await Task.sleep(for: .milliseconds(100)) }
            guard !Task.isCancelled else { return }
            // At a sign-out the chat closes too, and this with it.
            if home.talk === talk { dismiss() }
            try? await Task.sleep(for: .seconds(1))
            if !Task.isCancelled { asking = false }
        }
        .onAppear { stands = true }
        .onDisappear {
            stands = false
            talk.forgetAnswer()
        }
        #if DEBUG
        .onAppear { if WatchDemo.chosen?.scene == "check" { spoken = Spoken(message: message, audio: Data([1])) } }
        #endif
    }

    /// One sheet can follow the other.
    private func uncover() { covered = speaking != nil || spoken != nil }
}

/// On a sheet for a request: closes it once that is `gone`. The page under the sheet would hear of it too late.
private struct Until: ViewModifier {
    let gone: () -> Bool
    let close: () -> Void

    func body(content: Content) -> some View {
        let now = gone()
        content.onChange(of: now, initial: true) { if now { close() } }
    }
}

private struct Request: View {
    let talk: WatchTalk
    let message: WatchMessage
    let prompt: WatchPrompt
    let speak: () -> Void
    /// A tap that was meant for the request before this one is not taken.
    @State private var ready = false

    var body: some View {
        Group {
            switch prompt.kind {
            case .phone:
                let named = !prompt.title.isEmpty || prompt.secret == true
                PlainState(prompt.onPhone, text: named ? "Open your iPhone to answer." : "Answer this request there.") { Badge(icon: "Smartphone") }
            case .question: question
            }
        }
        .allowsHitTesting(ready && talk.asksFor(message))
        .task {
            try? await Task.sleep(for: .milliseconds(500))
            ready = true
        }
    }

    private var words: some View {
        VStack(alignment: .leading, spacing: 5 * k) {
            if !prompt.title.isEmpty { Text(prompt.title).words(16, .semibold).accessibilityAddTraits(.isHeader) }
            if let detail = prompt.detail { Text(detail).words(14).foregroundStyle(Ink.soft).lineSpacing(3) }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, 6 * k)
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
            Button(action: speak) {
                HStack(spacing: 6) {
                    Icon("Mic", 16)
                    Text("Speak")
                }
            }
            .buttonStyle(.wide(.main)).disabled(talk.busy)
        }
    }

    private func send(_ answer: String) { Task { await talk.answer(message, answer) } }
}

extension WatchPrompt {
    /// What a request for the iPhone is called: the title of a permission, or general words.
    var onPhone: Text { secret == true ? Text("Your bot needs something private") : title.isEmpty ? Text("Open your iPhone") : Text(verbatim: title) }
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
