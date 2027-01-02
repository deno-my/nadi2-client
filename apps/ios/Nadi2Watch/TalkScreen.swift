import SwiftUI

/// One chat. Speaking is the only way to write here.
struct TalkScreen: View {
    let home: WatchHome
    @Bindable var talk: WatchTalk
    let ear: WatchEar
    @State private var listening = false
    @State private var asking = false
    /// The request that `asking` opens.
    @State private var asked: WatchMessage?
    /// The page of a request shows, or is still on its way out. Another one that opened then would be lost.
    @State private var stands = false
    /// The request that opened by itself. Gone back from, it opens again only when tapped.
    @State private var opened: String?

    var body: some View {
        content
            .screenTitle(name: talk.chat.name)
            .navigationDestination(isPresented: $asking) {
                if let asked { RequestScreen(home: home, talk: talk, ear: ear, message: asked, asking: $asking, stands: $stands, opened: $opened) }
            }
            .sheet(isPresented: $listening) {
                VoiceScreen(name: talk.chat.name, ear: ear, tap: home.tap) { audio, seconds in talk.send(audio, seconds: seconds) }
            }
            .sheet(item: Binding(get: { listening || asking ? nil : talk.obstacle }, set: { if $0 == nil, !listening, !asking { talk.obstacle = nil } })) { failure in
                NavigationStack {
                    FailureState(failure: failure) {
                        talk.obstacle = nil
                        if failure == .nothingHeard { listening = true }
                    }
                    .screenTitle(name: talk.chat.name)
                }
            }
            // While a request stands on top of this, no change comes here. So the request closes itself.
            .onChange(of: Waiting(request: home.request(for: talk)?.id, free: !asking && !stands), initial: true) { _, waiting in
                if waiting.free, let request = home.request(for: talk), request.id != opened, home.listensIn == nil, !listening { show(request) }
            }
            .onChange(of: home.listensIn, initial: true) {
                guard home.listensIn == talk.chat.id else { return }
                home.listensIn = nil
                asking = false
                listening = true
            }
    }

    private struct Waiting: Equatable {
        let request: String?
        let free: Bool
    }

    private func show(_ request: WatchMessage) {
        asked = request
        opened = request.id
        asking = true
    }

    @ViewBuilder private var content: some View {
        if !talk.loaded, let failure = talk.failure {
            FailureState(failure: failure) { Task { await talk.refresh() } }
        } else {
            ScrollViewReader { place in
                ScrollView {
                    VStack(spacing: 6 * k) {
                        if !talk.loaded, talk.outgoing.isEmpty { ProgressView().accessibilityLabel("Loading").padding(.top, 30 * k) }
                        ForEach(talk.messages) { message in
                            if !message.text.isEmpty { MessageBubble(message: message, row: talk.row) }
                            if let prompt = message.prompt, message.id == talk.request?.id { RequestLink(prompt: prompt) { show(message) } }
                        }
                        ForEach(talk.outgoing) { message in OutgoingBubble(message: message, row: talk.row) { talk.retry(message.id) } }
                        if talk.botWorking, let row = talk.row {
                            HStack(spacing: 10 * k) {
                                ChatFace(home: home, row: row, side: 30 * k, working: true)
                                Text("Working").words(15, .medium)
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(.horizontal, 4 * k).padding(.vertical, 3 * k)
                            .accessibilityElement(children: .combine)
                        }
                        if talk.loaded, talk.failure != nil {
                            Text("Can’t reach your iPhone").words(12).foregroundStyle(Ink.muted)
                        }
                    }
                    .padding(.bottom, 4 * k)
                    .padding(.horizontal, 5 * k)
                    .id(Self.end)
                }
                .modifier(EndFirst())
                // The anchor counts for what is there first, which would be the wait for the chat.
                .id(talk.loaded)
                .task(id: talk.loaded) {
                    // The anchor misses when the button below finds its place only after the words did.
                    try? await Task.sleep(for: .milliseconds(50))
                    place.scrollTo(Self.end, anchor: .bottom)
                }
                .onChange(of: newest) { withAnimation { place.scrollTo(Self.end, anchor: .bottom) } }
                .foot {
                    Button { listening = true } label: {
                        HStack(spacing: 6) {
                            Icon("Mic", 16)
                            Text("Speak")
                        }
                    }
                    .buttonStyle(.wide(.main))
                }
            }
        }
    }

    private static let end = "end"

    /// Changes with what stands last in the chat.
    private var newest: [String] { [talk.messages.last?.id, talk.outgoing.last.map { "\($0.id) \($0.state) \($0.text != nil)" }, talk.botWorking ? "working" : nil].map { $0 ?? "" } }
}

extension WatchFailure: Identifiable {
    var id: String { rawValue }
}

/// A long chat shows its end, and a short one starts at the top. Before watchOS 11 a short one stands at the bottom.
private struct EndFirst: ViewModifier {
    func body(content: Content) -> some View {
        if #available(watchOS 11, *) {
            content.defaultScrollAnchor(.bottom).defaultScrollAnchor(.top, for: .alignment)
        } else {
            content.defaultScrollAnchor(.bottom)
        }
    }
}

/// A bubble, at the side of whoever said it.
struct Bubble<Content: View>: View {
    var mine = false
    var ground = Ink.bubble
    var ink = Ink.text
    @ViewBuilder let content: Content

    var body: some View {
        content.words(14)
            .foregroundStyle(ink)
            .padding(.horizontal, 10 * k).padding(.vertical, 6 * k)
            .background(ground, in: RoundedRectangle(cornerRadius: 14 * k, style: .continuous))
            .frame(maxWidth: .infinity, alignment: mine ? .trailing : .leading)
            .padding(mine ? .leading : .trailing, 16 * k)
    }
}

extension WatchChatRow {
    /// The person's own bubbles here, as on the iPhone.
    var ground: Color { bubble.flatMap(Color.init(hex:)) ?? Color(hex: "#5C5C5C")! }
    var ink: Color { bubbleText.flatMap(Color.init(hex:)) ?? .white }
}

private struct MessageBubble: View {
    let message: WatchMessage
    let row: WatchChatRow?

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            if let who = message.author ?? message.bot { Text(who).words(11).foregroundStyle(Ink.muted).padding(.leading, 10 * k) }
            if message.fromUser {
                Bubble(mine: true, ground: row?.ground ?? Ink.bubble, ink: row?.ink ?? Ink.text) { Text(message.text) }
            } else {
                // People's words show as they typed them.
                Bubble { Text(message.author == nil ? WatchMarkdown.render(message.text) : AttributedString(message.text)) }
            }
        }
        .accessibilityElement(children: .combine)
    }
}

/// A message on its way. Until its words are known it shows how long the person spoke.
private struct OutgoingBubble: View {
    let message: WatchTalk.Outgoing
    let row: WatchChatRow?
    let retry: () -> Void

    var body: some View {
        VStack(alignment: .trailing, spacing: 0) {
            Bubble(mine: true, ground: row?.ground ?? Ink.bubble, ink: row?.ink ?? Ink.text) {
                if let text = message.text {
                    Text(text)
                } else {
                    HStack(spacing: 6) {
                        Icon("AudioLines", 15)
                        Text(clock(message.seconds)).monospacedDigit()
                    }
                    .accessibilityElement(children: .ignore)
                    .accessibilityLabel("Voice note")
                }
            }
            if case .failed(let reason) = message.state {
                Button(action: retry) {
                    Text(reason == .voiceBusy ? "Voice is busy. Tap to retry" : "Not sent. Tap to retry")
                        .words(13).foregroundStyle(Ink.bad).multilineTextAlignment(.trailing)
                        .padding(.top, 6).padding(.horizontal, 4).padding(.bottom, 4).contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            } else if message.state == .slow {
                SendingLine().padding(.top, 6).padding(.trailing, 4).transition(.opacity)
            }
        }
        .animation(.easeOut(duration: 0.25), value: message.state)
    }
}

func clock(_ seconds: Int) -> String { String(format: "%d:%02d", seconds / 60, seconds % 60) }

/// A request the person went back from.
private struct RequestLink: View {
    let prompt: WatchPrompt
    let open: () -> Void

    var body: some View {
        Button(action: open) {
            HStack(spacing: 6) {
                Icon("Hand", 14).foregroundStyle(Ink.bad)
                if prompt.kind == .phone { prompt.onPhone } else { Text(prompt.title.isEmpty ? prompt.detail ?? "" : prompt.title).lineLimit(3) }
            }
        }
        .buttonStyle(.wide(.option))
    }
}
