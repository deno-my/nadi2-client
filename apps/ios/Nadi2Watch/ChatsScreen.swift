import SwiftUI

/// Keeps the open chat up to date while this screen shows. Anew when the iPhone is found again.
struct Following: ViewModifier {
    let home: WatchHome
    @Environment(\.scenePhase) private var phase

    func body(content: Content) -> some View {
        content.task(id: "\(home.talk.map { "\(ObjectIdentifier($0))" } ?? "") \(phase == .active) \(home.phone.reachable)") { if phase == .active { await home.talk?.follow() } }
    }
}

/// The chats of one Space.
struct ChatsScreen: View {
    let home: WatchHome
    let ear: WatchEar
    @State private var choosing = false
    /// At the start the iPhone is often found only a moment later.
    @State private var starting = true

    var body: some View {
        NavigationStack {
            content
                .screenTitle("Chats", leaves: false)
                .navigationDestination(isPresented: Binding(get: { home.open != nil }, set: { if !$0 { home.open = nil } })) {
                    if let talk = home.talk ?? home.last { TalkScreen(home: home, talk: talk, ear: ear).id(talk.chat.id) }
                }
        }
        .sheet(isPresented: $choosing) { SpacesScreen(home: home) }
        // Here, since a chat's own screen counts as gone while a request stands on top of it. So does this one under a sheet.
        .modifier(Following(home: home))
        .task {
            try? await Task.sleep(for: .seconds(1))
            starting = false
        }
        #if DEBUG
        .onChange(of: home.rows.isEmpty) { if WatchDemo.chosen?.scene == "picker" { choosing = true } }
        #endif
        .onOpenURL { url in if let chat = WatchShelf.voiceTarget(url) { talk(to: chat) } }
        .onChange(of: WatchLaunch.shared.url, initial: true) { _, url in
            guard let url else { return }
            WatchLaunch.shared.url = nil
            if let chat = WatchShelf.voiceTarget(url) { talk(to: chat) }
        }
        .onChange(of: home.failure) { if home.failure == .signIn { choosing = false } }
    }

    private func talk(to chat: WatchChat) {
        choosing = false
        Task { await home.talk(to: chat) }
    }

    @ViewBuilder private var content: some View {
        if home.rows.isEmpty, let failure = home.failure, !(starting && failure == .unavailable) {
            FailureState(failure: failure) { Task { await home.load() } }
        } else if home.scope == nil {
            ProgressView().accessibilityLabel("Loading")
        } else {
            ScrollView {
                VStack(spacing: 4 * k) {
                    if let name = home.spaceName {
                        Button { choosing = true } label: {
                            HStack(spacing: 8 * k) {
                                Icon("LayoutGrid", 14)
                                Text(name).lineLimit(1).frame(maxWidth: .infinity, alignment: .leading)
                                Icon("ChevronsUpDown", 14).foregroundStyle(Ink.muted)
                            }
                            .words(14, .semibold)
                            .padding(.horizontal, 12 * k)
                            .frame(minHeight: 32 * k)
                            .background(Ink.space, in: RoundedRectangle(cornerRadius: 16 * k, style: .continuous))
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("Space: \(name)")
                    }
                    if home.rows.isEmpty, !home.loading {
                        PlainState(title: "No chats yet", text: "Make your first bot on your iPhone.") { NadiFace() }
                            .containerRelativeFrame(.vertical) { height, _ in height - (home.spaceName == nil ? 0 : 40 * k) }
                    }
                    ForEach(home.rows) { row in
                        Button { home.open(row) } label: { ChatRowView(home: home, row: row) }.buttonStyle(.plain)
                    }
                }
                .padding(.horizontal, 5 * k)
            }
        }
    }
}

private struct ChatRowView: View {
    let home: WatchHome
    let row: WatchChatRow

    var body: some View {
        HStack(spacing: 8 * k) {
            ChatFace(home: home, row: row, side: 34 * k, working: row.doing == .working, behind: Ink.bubble)
            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 4) {
                    Text(row.chat.name).words(14, .semibold).foregroundStyle(Ink.text).lineLimit(1).minimumScaleFactor(0.85).layoutPriority(1)
                    if row.unread == true { Circle().fill(Ink.unread).frame(width: 7, height: 7).accessibilityLabel("New") }
                    Spacer(minLength: 2)
                    if let date = WatchDate.parse(row.updatedAt) { Text(WatchDate.label(date)).words(11).foregroundStyle(Ink.muted).fixedSize() }
                }
                line
            }
        }
        .padding(.horizontal, 9 * k)
        .padding(.vertical, 6 * k)
        .frame(maxWidth: .infinity, minHeight: 51 * k, alignment: .leading)
        .background(Ink.bubble, in: RoundedRectangle(cornerRadius: 15 * k, style: .continuous))
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(.isButton)
    }

    @ViewBuilder private var line: some View {
        switch row.doing {
        case .needsYou:
            HStack(spacing: 4) {
                Icon("Hand", 12)
                Text("Needs you").words(12.5, .medium).lineLimit(1)
            }
            .foregroundStyle(Ink.bad)
        case .working: Text("Working").words(12.5).foregroundStyle(Ink.text).lineLimit(1)
        // Not the last message, which can be a permission.
        default: EmptyView()
        }
    }
}

/// Every Space, with how many of its chats have news.
private struct SpacesScreen: View {
    let home: WatchHome
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 4 * k) {
                    ForEach(home.spaces) { space in
                        Button {
                            dismiss()
                            Task { await home.choose(space) }
                        } label: {
                            HStack(spacing: 8 * k) {
                                Icon(space.personal == true ? "UserRound" : "LayoutGrid", 16)
                                Text(space.name).words(15).lineLimit(2).frame(maxWidth: .infinity, alignment: .leading)
                                if space.id == home.space {
                                    Icon("Check", 16)
                                } else if let unread = space.unread, unread > 0 {
                                    Text(unread, format: .number).words(12).foregroundStyle(.white)
                                        .padding(.horizontal, 5).padding(.vertical, 2).frame(minWidth: 18 * k).background(Ink.count, in: Capsule())
                                        .accessibilityLabel("\(unread) new")
                                }
                            }
                            .padding(.horizontal, 13 * k)
                            .frame(minHeight: 43 * k)
                            .background(Ink.bubble, in: RoundedRectangle(cornerRadius: 15 * k, style: .continuous))
                        }
                        .buttonStyle(.plain)
                        .accessibilityAddTraits(space.id == home.space ? .isSelected : [])
                    }
                }
                .padding(.horizontal, 5 * k)
            }
            .screenTitle("Spaces")
        }
    }
}
