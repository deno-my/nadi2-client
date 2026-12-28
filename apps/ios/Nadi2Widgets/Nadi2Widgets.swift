import ActivityKit
import AppIntents
import SwiftUI
import WidgetKit

/// The app's widgets and Live Activities. The widget for a pinned page comes with the pages it shows.
@main
struct Nadi2Widgets: WidgetBundle {
    var body: some Widget {
        HomeBots()
        VoiceMessageLiveActivity()
        MeetingLiveActivity()
        WorkLiveActivity()
    }
}

// MARK: Bots on the Home Screen and the Lock Screen

/// The kind, the intent and its choices are the ones of the app before this one, so a widget someone placed keeps its bots.
struct HomeBots: Widget {
    var body: some WidgetConfiguration {
        AppIntentConfiguration(kind: "HomeBots", intent: HomeBotsIntent.self, provider: HomeBotsProvider()) { entry in
            HomeBotsView(entry: entry).containerBackground(Paint.widget, for: .widget)
        }
        .configurationDisplayName(Text("Bots", bundle: ContainingApp.bundle))
        .description(Text("See what your bots are doing, and open a chat.", bundle: ContainingApp.bundle))
        .supportedFamilies([.systemSmall, .systemMedium, .systemLarge, .accessoryRectangular])
    }
}

struct HomeBotsIntent: WidgetConfigurationIntent {
    static let title: LocalizedStringResource = "Bots"

    @Parameter(title: "Bots", size: [
        .accessoryRectangular: .init(min: 0, max: 1),
        .systemSmall: .init(min: 0, max: 1),
        .systemMedium: .init(min: 0, max: 3),
        .systemLarge: .init(min: 0, max: 6),
    ])
    var bots: [HomeBotChoice]?
}

struct HomeBotChoice: AppEntity {
    static let typeDisplayRepresentation: TypeDisplayRepresentation = "Bot"
    static let defaultQuery = HomeBotQuery()

    let id: String
    let name: String
    let spaceName: String?

    var displayRepresentation: DisplayRepresentation {
        DisplayRepresentation(title: "\(name)", subtitle: spaceName.map { "\($0)" })
    }

    init(_ bot: HomeShelf.Bot) {
        id = bot.id
        name = bot.name
        spaceName = bot.spaceName
    }

    init(gone id: String, language: String?) {
        self.id = id
        name = Words(language)("Unavailable bot")
        spaceName = nil
    }
}

struct HomeBotQuery: EntityQuery {
    func entities(for identifiers: [String]) async throws -> [HomeBotChoice] {
        let shelf = HomeShelf.load()
        return identifiers.map { id in shelf?.bot(id).map(HomeBotChoice.init) ?? HomeBotChoice(gone: id, language: shelf?.language) }
    }

    func suggestedEntities() async throws -> [HomeBotChoice] {
        (HomeShelf.load()?.bots ?? []).map(HomeBotChoice.init)
    }
}

struct HomeBotsEntry: TimelineEntry {
    let date: Date
    let words: Words
    /// Null stands for a bot chosen for the widget that is gone. The others keep their places.
    let bots: [HomeShelf.Bot?]
    /// The bots were chosen in the widget's settings, not taken in the app's order.
    var chosen = false
    /// How many bots wait for the person, also those the widget has no room for.
    var needing = 0

    var gone: Bool { chosen && bots.allSatisfy { $0 == nil } }
}

struct HomeBotsProvider: AppIntentTimelineProvider {
    func placeholder(in context: Context) -> HomeBotsEntry { example(context.family) }

    func snapshot(for configuration: HomeBotsIntent, in context: Context) async -> HomeBotsEntry {
        let now = entries(configuration, context.family)[0]
        return context.isPreview && now.bots.isEmpty ? example(context.family) : now
    }

    func timeline(for configuration: HomeBotsIntent, in context: Context) async -> Timeline<HomeBotsEntry> {
        // The app asks for a new timeline whenever its bots change.
        Timeline(entries: entries(configuration, context.family), policy: .never)
    }

    /// Now, and each time a snoozed bot comes back.
    private func entries(_ configuration: HomeBotsIntent, _ family: WidgetFamily) -> [HomeBotsEntry] {
        let shelf = HomeShelf.load()
        let words = Words(shelf?.language)
        guard let shelf else { return [HomeBotsEntry(date: .now, words: words, bots: [])] }
        let room = family == .systemLarge ? 6 : family == .systemMedium ? 3 : 1
        // A widget made smaller keeps the longer choice it had.
        let ids = (configuration.bots ?? []).prefix(room).map(\.id)
        let wakes = Set(shelf.bots.compactMap(\.wakes).filter { $0 > .now }).sorted().prefix(32)
        return ([.now] + wakes).map { date in
            let awake = shelf.bots.filter { !$0.snoozed(at: date) }
            return HomeBotsEntry(
                date: date, words: words,
                bots: ids.isEmpty ? Array(awake.prefix(room)) : ids.map { shelf.bot($0) },
                chosen: !ids.isEmpty,
                needing: awake.count { $0.doing == .needsYou })
        }
    }

    /// What the widget gallery shows while there are no bots of the person's own.
    private func example(_ family: WidgetFamily) -> HomeBotsEntry {
        let words = Words(HomeShelf.load()?.language)
        func bot(_ name: String, _ line: String, _ doing: HomeShelf.Doing) -> HomeShelf.Bot {
            HomeShelf.Bot(id: name, spaceId: "", spaceName: "", name: words(name), line: words(line), doing: doing)
        }
        let bots = [
            bot("Travel planner", "Comparing three hotels", .working),
            bot("Writer", "Your thank you note is ready", .unread),
            bot("Researcher", "Three good sources on sleep", .quiet),
        ]
        return HomeBotsEntry(date: .now, words: words, bots: family == .systemLarge || family == .systemMedium ? bots : [bots[0]])
    }
}

struct HomeBotsView: View {
    @Environment(\.widgetFamily) private var family
    let entry: HomeBotsEntry

    private var words: Words { entry.words }

    var body: some View {
        if entry.bots.isEmpty || entry.gone {
            empty
        } else if family == .systemMedium {
            HStack(alignment: .top, spacing: 8) {
                ForEach(Array(entry.bots.enumerated()), id: \.offset) { _, bot in
                    opened(bot) { column(bot, side: 50, name: .system(size: 13, weight: .semibold), detail: .system(size: 12)) }
                }
            }
            .privacySensitive()
        } else if family == .systemLarge {
            list.privacySensitive()
        } else if family == .accessoryRectangular {
            lockScreen(entry.bots[0]).widgetURL(entry.bots[0]?.link).privacySensitive()
        } else {
            column(entry.bots[0], side: 54, name: .system(size: 15, weight: .semibold), detail: .system(size: 12))
                .widgetURL(entry.bots[0]?.link)
                .privacySensitive()
        }
    }

    private var empty: some View {
        VStack(spacing: 8) {
            if family != .accessoryRectangular { AppMark(side: 36) }
            Text(words(entry.gone ? "Edit the widget to choose another bot" : "Open Nadi Bot to see your bots"))
                .font(.system(size: family == .accessoryRectangular ? 13 : 15))
                .multilineTextAlignment(.center)
                .foregroundStyle(Paint.muted)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    private func column(_ bot: HomeShelf.Bot?, side: CGFloat, name: Font, detail: Font) -> some View {
        VStack(spacing: 2) {
            BotPicture(bot: bot, side: side, doing: doing(bot), corner: true).padding(.bottom, 6)
            Text(bot?.name ?? words("Unavailable bot")).font(name).foregroundStyle(Paint.ink).lineLimit(1).minimumScaleFactor(0.85)
            said(bot, detail).lineLimit(1).minimumScaleFactor(0.85)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .accessibilityElement(children: .combine)
    }

    private var list: some View {
        VStack(spacing: 0) {
            HStack(spacing: 8) {
                AppMark(side: 20)
                Text(words("Bots")).font(.system(size: 17, weight: .semibold)).foregroundStyle(Paint.ink)
                Spacer(minLength: 8)
                if entry.needing > 0 {
                    NeedsYouWords(entry.needing == 1 ? words("1 needs you") : words("%@ need you", entry.needing.formatted()))
                        .font(.system(size: 14, weight: .semibold)).foregroundStyle(Paint.needsYou)
                }
            }
            ForEach(Array(entry.bots.enumerated()), id: \.offset) { _, bot in
                opened(bot) { row(bot) }.frame(maxHeight: 74)
            }
            Spacer(minLength: 0)
        }
    }

    private func row(_ bot: HomeShelf.Bot?) -> some View {
        HStack(spacing: 12) {
            BotPicture(bot: bot, side: 38, doing: doing(bot))
            VStack(alignment: .leading, spacing: 1) {
                Text(bot?.name ?? words("Unavailable bot")).font(.system(size: 15, weight: .semibold)).foregroundStyle(Paint.ink)
                if let line = bot?.line, !line.isEmpty { Text(line).font(.system(size: 14)).foregroundStyle(Paint.muted) }
            }
            .lineLimit(1)
            .frame(maxWidth: .infinity, alignment: .leading)
            switch doing(bot) {
            case .unread:
                Circle().fill(Paint.unread).frame(width: 9, height: 9).accessibilityLabel(words("Unread"))
            case .quiet where bot?.snoozed(at: entry.date) != true: EmptyView()
            default: said(bot, .system(size: 13)).fixedSize()
            }
        }
        .frame(maxHeight: .infinity)
        .accessibilityElement(children: .combine)
    }

    private func lockScreen(_ bot: HomeShelf.Bot?) -> some View {
        HStack(spacing: 10) {
            BotGlyph().stroke(style: StrokeStyle(lineWidth: 2, lineCap: .round, lineJoin: .round)).frame(width: 24, height: 24)
            VStack(alignment: .leading, spacing: 1) {
                Text(bot?.name ?? words("Unavailable bot")).font(.headline).lineLimit(1)
                Text(status(bot)).font(.subheadline).opacity(0.85).lineLimit(1)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .widgetAccentable()
        .accessibilityElement(children: .combine)
    }

    @ViewBuilder
    private func opened(_ bot: HomeShelf.Bot?, @ViewBuilder _ content: () -> some View) -> some View {
        if let link = bot?.link { Link(destination: link, label: content) } else { content() }
    }

    /// A snoozed bot was put away: it asks for nothing until it wakes.
    private func doing(_ bot: HomeShelf.Bot?) -> HomeShelf.Doing {
        guard let bot, !bot.snoozed(at: entry.date) else { return .quiet }
        return bot.doing
    }

    private func status(_ bot: HomeShelf.Bot?) -> String {
        guard let bot else { return words("Edit the widget") }
        if bot.snoozed(at: entry.date) { return words("Snoozed") }
        return switch bot.doing {
        case .needsYou: words("Needs you")
        case .working: words("Working")
        case .unread: words("Unread")
        case .quiet: words("Open chat")
        }
    }

    private func colour(_ bot: HomeShelf.Bot?) -> Color {
        switch doing(bot) {
        case .needsYou: Paint.needsYou
        case .working: Paint.success
        case .unread: Paint.link
        case .quiet: Paint.muted
        }
    }

    @ViewBuilder
    private func said(_ bot: HomeShelf.Bot?, _ font: Font) -> some View {
        if doing(bot) == .needsYou {
            NeedsYouWords(status(bot)).font(font.weight(.semibold)).foregroundStyle(colour(bot))
        } else {
            Text(status(bot)).font(font).foregroundStyle(colour(bot))
        }
    }
}

// MARK: The bots at work

private typealias Work = WorkActivityAttributes.ContentState

/// The person's bots at work, on the Lock Screen and in the Dynamic Island: one bot in full, more as
/// a row each. A tap opens that bot's chat; elsewhere on the card, the first row's.
struct WorkLiveActivity: Widget {
    var body: some WidgetConfiguration {
        ActivityConfiguration(for: WorkActivityAttributes.self) { context in
            WorkCardView(state: context.state)
                .padding(.horizontal, 16)
                .padding(.vertical, context.state.count == 1 ? 16 : 13)
                .activityBackgroundTint(Paint.liveCard)
                .activitySystemActionForegroundColor(.white)
                .widgetURL(context.state.rows.first?.link)
        } dynamicIsland: { context in
            let state = context.state
            let shelf = HomeShelf.load()
            let words = Words(shelf?.language)
            return DynamicIsland {
                DynamicIslandExpandedRegion(.leading) {
                    if state.count > 1 { WorkCount(state: state, words: words).padding(.leading, 6) }
                }
                DynamicIslandExpandedRegion(.bottom) {
                    VStack(spacing: 14) {
                        // The camera takes the room of the third row.
                        WorkCardView(state: state, counted: false, rows: 2)
                        if state.count == 1, let row = state.rows.first, row.status == .waiting, let link = row.link {
                            Link(destination: link) {
                                Text(words("Open chat")).font(.system(size: 15, weight: .semibold)).foregroundStyle(.white)
                                    .frame(maxWidth: .infinity, minHeight: 44)
                                    .background(Paint.liveFill, in: Capsule())
                            }
                        }
                    }
                    .padding(.horizontal, 6)
                }
            } compactLeading: {
                if state.count == 1 { BotPicture(bot: shelf?.bot(state.rows.first?.botId), side: 24) } else { AppMark(side: 24) }
            } compactTrailing: {
                HStack(spacing: 6) {
                    if state.count > 1 { Text(state.count.formatted()).font(.system(size: 15, weight: .semibold)).foregroundStyle(.white) }
                    signal(state, words)
                }
            } minimal: {
                signal(state, words)
            }
            .widgetURL(state.rows.first?.link)
        }
    }

    /// Updates never open the island, as that always vibrates, so a question shows in the small one too.
    @ViewBuilder
    private func signal(_ state: Work, _ words: Words) -> some View {
        if state.waiting > 0 {
            Image(systemName: "hand.raised").font(.system(size: 15, weight: .medium)).foregroundStyle(Paint.liveNeedsYou)
                .accessibilityLabel(words("Needs you"))
        } else {
            Circle().fill(Paint.dot).frame(width: 9, height: 9).accessibilityLabel(words("Working"))
        }
    }
}

private struct WorkCount: View {
    let state: Work
    let words: Words

    var body: some View {
        HStack(spacing: 8) {
            AppMark(side: 18)
            Text(words("%@ bots", state.count.formatted())).font(.system(size: 15, weight: .semibold)).foregroundStyle(.white).lineLimit(1)
        }
    }
}

private struct WorkCardView: View {
    let state: Work
    /// Whether it says how many bots there are, above the rows.
    var counted = true
    /// iOS cuts a card off at 160 points, which three rows with their words just fill.
    var rows = 3

    var body: some View {
        let shelf = HomeShelf.load()
        let words = Words(shelf?.language)
        if state.count == 1, let row = state.rows.first {
            HStack(spacing: 12) {
                picture(row, shelf, side: 44)
                VStack(alignment: .leading, spacing: 2) {
                    HStack(spacing: 8) {
                        title(row).frame(maxWidth: .infinity, alignment: .leading)
                        status(row, words)
                    }
                    if !row.line.isEmpty { line(row, size: 15).lineLimit(2) }
                }
            }
        } else {
            VStack(alignment: .leading, spacing: 6) {
                if counted { WorkCount(state: state, words: words) }
                ForEach(Array(state.rows.prefix(rows).enumerated()), id: \.offset) { _, row in
                    if let link = row.link { Link(destination: link) { small(row, shelf, words) } } else { small(row, shelf, words) }
                }
            }
        }
    }

    private func small(_ row: Work.Row, _ shelf: HomeShelf?, _ words: Words) -> some View {
        HStack(spacing: 10) {
            picture(row, shelf, side: 30)
            VStack(alignment: .leading, spacing: 0) {
                title(row)
                if !row.line.isEmpty { line(row, size: 12).lineLimit(1) }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            status(row, words)
        }
    }

    private func title(_ row: Work.Row) -> some View {
        Text(row.title).font(.system(size: 15, weight: .semibold)).foregroundStyle(.white).lineLimit(1).privacySensitive()
    }

    private func line(_ row: Work.Row, size: CGFloat) -> some View {
        Text(row.line).font(.system(size: size)).foregroundStyle(Paint.liveMuted).contentTransition(.interpolate).privacySensitive()
    }

    private func status(_ row: Work.Row, _ words: Words) -> some View {
        Group {
            if row.status == .waiting {
                NeedsYouWords(words("Needs you")).foregroundStyle(Paint.liveNeedsYou)
            } else {
                Text(words("Working")).foregroundStyle(Paint.liveSuccess)
            }
        }
        .font(.system(size: 14, weight: .semibold))
        .fixedSize()
    }

    @ViewBuilder
    private func picture(_ row: Work.Row, _ shelf: HomeShelf?, side: CGFloat) -> some View {
        if row.groupId != nil { AppMark(side: side) } else {
            BotPicture(bot: shelf?.bot(row.botId), side: side, doing: row.status == .working ? .working : .needsYou, edge: Paint.liveCard)
        }
    }
}

private extension WorkActivityAttributes.ContentState.Row {
    var link: URL? {
        if let botId { return ContainingApp.link("thread", ["botId": botId, "spaceId": spaceId]) }
        return groupId.flatMap { ContainingApp.link("group-thread", ["groupId": $0, "spaceId": spaceId]) }
    }
}

// MARK: A message spoken to Siri

private typealias Voice = VoiceMessageAttributes.ContentState

struct VoiceMessageLiveActivity: Widget {
    var body: some WidgetConfiguration {
        ActivityConfiguration(for: VoiceMessageAttributes.self) { context in
            VoiceCardView(attributes: context.attributes, state: context.state, activity: context.activityID)
                .padding(16)
                .activityBackgroundTint(Paint.liveCard)
                .activitySystemActionForegroundColor(.white)
                .widgetURL(link(context.attributes))
        } dynamicIsland: { context in
            let shelf = HomeShelf.load()
            return DynamicIsland {
                DynamicIslandExpandedRegion(.bottom) {
                    VoiceCardView(attributes: context.attributes, state: context.state, activity: context.activityID).padding(.horizontal, 6)
                }
            } compactLeading: {
                BotPicture(bot: shelf?.bot(context.attributes.botId), side: 24)
            } compactTrailing: {
                signal(context.state, Words(shelf?.language))
            } minimal: {
                signal(context.state, Words(shelf?.language))
            }
            .widgetURL(link(context.attributes))
        }
    }

    private func link(_ attributes: VoiceMessageAttributes) -> URL? {
        HomeShelf.load()?.bot(attributes.botId)?.link ?? ContainingApp.link("thread", ["botId": attributes.botId])
    }

    @ViewBuilder
    private func signal(_ state: Voice, _ words: Words) -> some View {
        switch state.status {
        case .listening: VoiceBars(bars: 7, turn: state.text.count).fill(Paint.liveSuccess).frame(width: 34, height: 12).accessibilityLabel(words("Listening"))
        case .sending: Image(systemName: "arrow.up").font(.system(size: 14, weight: .semibold)).foregroundStyle(Paint.liveMuted).accessibilityLabel(words("Sending"))
        case .working: Circle().fill(Paint.dot).frame(width: 9, height: 9).accessibilityLabel(words("Working"))
        case .failed: Image(systemName: "exclamationmark.circle").font(.system(size: 15, weight: .medium)).foregroundStyle(Paint.liveRed).accessibilityLabel(words("Not sent"))
        }
    }
}

private struct VoiceCardView: View {
    let attributes: VoiceMessageAttributes
    let state: Voice
    let activity: String

    var body: some View {
        let shelf = HomeShelf.load()
        let words = Words(shelf?.language)
        HStack(spacing: 12) {
            BotPicture(bot: shelf?.bot(attributes.botId), side: 44, doing: state.status == .working ? .working : .quiet, edge: Paint.liveCard)
            VStack(alignment: .leading, spacing: 3) {
                HStack(spacing: 6) {
                    // The two buttons leave little room for a long name.
                    Text(attributes.botName).font(.system(size: 15, weight: .semibold)).foregroundStyle(.white).lineLimit(1).minimumScaleFactor(0.75)
                    Text(heading(words)).font(.system(size: 14, weight: .semibold)).foregroundStyle(tint).fixedSize()
                }
                if state.status == .listening {
                    VoiceBars(bars: 20, turn: state.text.count).fill(Paint.liveSuccess).frame(width: 112, height: 20).accessibilityHidden(true)
                } else {
                    if !state.text.isEmpty { Text(state.text).font(.system(size: 15)).foregroundStyle(Paint.liveMuted).lineLimit(2).privacySensitive() }
                    if !state.reason.isEmpty { Text(state.reason).font(.system(size: 12)).foregroundStyle(Paint.liveMuted).lineLimit(2) }
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            if state.status == .listening || state.status == .failed {
                Button(intent: CancelVoiceMessageIntent(activity: activity)) {
                    round("xmark", ink: .white, fill: Paint.liveFill)
                }
                .accessibilityLabel(words(state.status == .failed ? "Close" : "Cancel"))
            }
            if state.status == .listening {
                Button(intent: SendVoiceMessageIntent()) { round("arrow.up", ink: .black, fill: .white) }.accessibilityLabel(words("Send"))
            }
        }
        .buttonStyle(.plain)
    }

    private func round(_ symbol: String, ink: Color, fill: Color) -> some View {
        Image(systemName: symbol).font(.system(size: 16, weight: .medium)).foregroundStyle(ink).frame(width: 44, height: 44).background(fill, in: Circle())
    }

    private func heading(_ words: Words) -> String {
        switch state.status {
        case .listening: words("Listening")
        case .sending: words("Sending")
        case .working: words("Working")
        case .failed: words("Not sent")
        }
    }

    private var tint: Color {
        switch state.status {
        case .listening, .working: Paint.liveSuccess
        case .sending: Paint.liveMuted
        case .failed: Paint.liveRed
        }
    }
}

// MARK: An in-person meeting

struct MeetingLiveActivity: Widget {
    var body: some WidgetConfiguration {
        ActivityConfiguration(for: MeetingAttributes.self) { context in
            MeetingCardView(attributes: context.attributes, state: context.state)
                .padding(16)
                .activityBackgroundTint(Paint.liveCard)
                .activitySystemActionForegroundColor(.white)
                .widgetURL(link(context.attributes))
        } dynamicIsland: { context in
            let words = Words(HomeShelf.load()?.language)
            return DynamicIsland {
                DynamicIslandExpandedRegion(.bottom) {
                    MeetingCardView(attributes: context.attributes, state: context.state).padding(.horizontal, 6)
                }
            } compactLeading: {
                RecordDot().accessibilityLabel(words("Recording meeting"))
            } compactTrailing: {
                MeetingTime(since: context.state.startedAt).font(.system(size: 14, weight: .semibold)).frame(maxWidth: 58)
            } minimal: {
                RecordDot().accessibilityLabel(words("Recording meeting"))
            }
            .widgetURL(link(context.attributes))
        }
    }

    private func link(_ attributes: MeetingAttributes) -> URL? {
        ContainingApp.link("thread", ["botId": attributes.botId, "spaceId": attributes.spaceId])
    }
}

private struct MeetingCardView: View {
    let attributes: MeetingAttributes
    let state: MeetingAttributes.ContentState

    var body: some View {
        let shelf = HomeShelf.load()
        let words = Words(shelf?.language)
        HStack(spacing: 12) {
            BotPicture(bot: shelf?.bot(attributes.botId), side: 44, edge: Paint.liveCard)
            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 6) {
                    RecordDot()
                    Text(words("Recording meeting")).font(.system(size: 15, weight: .semibold)).foregroundStyle(.white).lineLimit(1).minimumScaleFactor(0.75)
                }
                MeetingTime(since: state.startedAt).font(.system(size: 22, weight: .regular))
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            Button(intent: StopMeetingIntent()) {
                Image(systemName: "stop.fill").font(.system(size: 16, weight: .medium)).foregroundStyle(.white).frame(width: 44, height: 44).background(Paint.liveFill, in: Circle())
            }
            .accessibilityLabel(words("Stop and save"))
        }
        .buttonStyle(.plain)
    }
}

/// How long it has recorded. The system counts it on.
private struct MeetingTime: View {
    let since: Date

    var body: some View {
        Text(timerInterval: since...Date.distantFuture, countsDown: false).monospacedDigit().foregroundStyle(Paint.liveMuted).multilineTextAlignment(.leading)
    }
}

private struct RecordDot: View {
    var body: some View { Circle().fill(Paint.liveRed).frame(width: 9, height: 9) }
}

// MARK: Pieces

/// The shared app's colours, from `Nadi2Tokens.kt`.
private enum Paint {
    static let widget = pair(0xFFFFFF, 0x1E1E1E)
    static let ink = pair(0x26282C, 0xE3E5E8)
    static let muted = pair(0x555A63, 0xA4A8B0)
    static let success = pair(0x006A3C, 0x4BAD70)
    static let needsYou = pair(0xB51721, 0xFF9592)
    static let link = pair(0x0C64C1, 0x459FFE)
    static let unread = pair(0x006CEB, 0x006CEB)
    static let dot = pair(0x3FA266, 0x3FA266)

    // A Live Activity is dark in light mode too.
    static let liveCard = pair(0x1C1C1F, 0x1C1C1F)
    static let liveSuccess = pair(0x6BD08F, 0x6BD08F)
    static let liveNeedsYou = pair(0xFF9592, 0xFF9592)
    static let liveRed = pair(0xFF8A80, 0xFF8A80)
    static let liveMuted = Color.white.opacity(0.68)
    static let liveFill = Color.white.opacity(0.16)

    private static func pair(_ light: Int, _ dark: Int) -> Color {
        Color(uiColor: UIColor { traits in
            let rgb = traits.userInterfaceStyle == .dark ? dark : light
            return UIColor(red: CGFloat(rgb >> 16) / 255, green: CGFloat(rgb >> 8 & 255) / 255, blue: CGFloat(rgb & 255) / 255, alpha: 1)
        })
    }
}

/// That a bot waits for the person, with the hand it has everywhere in the app.
private struct NeedsYouWords: View {
    let words: String

    init(_ words: String) { self.words = words }

    var body: some View {
        HStack(spacing: 3) {
            Image(systemName: "hand.raised").accessibilityHidden(true)
            Text(words)
        }
    }
}

/// A bot as the chat list draws it, with the green dot while it works and, where there is no room for more, the blue one of an unread chat.
private struct BotPicture: View {
    let bot: HomeShelf.Bot?
    let side: CGFloat
    var doing: HomeShelf.Doing = .quiet
    /// Whether an unread chat shows on the picture.
    var corner = false
    var edge = Paint.widget

    var body: some View {
        Group {
            if let image = bot?.image(side) {
                Image(uiImage: image).resizable().widgetAccentedRenderingMode(.fullColor).scaledToFit()
            } else {
                Circle().fill(.gray.opacity(0.25)).overlay {
                    Text(bot?.name.prefix(1) ?? "?").font(.system(size: side * 0.42, weight: .semibold)).foregroundStyle(.gray)
                }
            }
        }
        .frame(width: side, height: side)
        .overlay(alignment: .bottomTrailing) {
            if doing == .working { dot(Paint.dot, max(7, side * 0.19)) }
        }
        .overlay(alignment: .topTrailing) {
            if doing == .unread, corner { dot(Paint.unread, max(7, side * 0.19)) }
        }
        .accessibilityHidden(true)
    }

    private func dot(_ colour: Color, _ size: CGFloat) -> some View {
        Circle().fill(colour).frame(width: size, height: size).padding(1.5).background(edge, in: Circle())
    }
}

private struct AppMark: View {
    let side: CGFloat

    var body: some View {
        Image("LaunchMark", bundle: ContainingApp.bundle).resizable().widgetAccentedRenderingMode(.fullColor).frame(width: side, height: side)
            .accessibilityHidden(true)
    }
}

/// Sound as bars. Each new word gives them another shape, as a Live Activity cannot move by itself.
private struct VoiceBars: Shape {
    let bars: Int
    let turn: Int

    func path(in rect: CGRect) -> Path {
        let loud: [CGFloat] = [0.25, 0.45, 0.8, 0.55, 1, 0.7, 0.4, 0.9, 0.6, 0.3, 0.5, 0.75]
        let width: CGFloat = 3
        let step = (rect.width - width) / CGFloat(bars - 1)
        var path = Path()
        for bar in 0..<bars {
            let height = rect.height * loud[(bar * 5 + turn) % loud.count]
            path.addRoundedRect(in: CGRect(x: CGFloat(bar) * step, y: (rect.height - height) / 2, width: width, height: height), cornerSize: CGSize(width: 1.5, height: 1.5))
        }
        return path
    }
}

/// The app's own bot icon, which the Lock Screen shows in one colour.
private struct BotGlyph: Shape {
    func path(in rect: CGRect) -> Path {
        var path = Path()
        path.move(to: CGPoint(x: 12, y: 8))
        path.addLine(to: CGPoint(x: 12, y: 4))
        path.addLine(to: CGPoint(x: 8, y: 4))
        path.addRoundedRect(in: CGRect(x: 4, y: 8, width: 16, height: 12), cornerSize: CGSize(width: 2, height: 2))
        for (x, y, dx, dy) in [(2, 14, 2, 0), (20, 14, 2, 0), (15, 13, 0, 2), (9, 13, 0, 2)] {
            path.move(to: CGPoint(x: x, y: y))
            path.addLine(to: CGPoint(x: x + dx, y: y + dy))
        }
        return path.applying(CGAffineTransform(scaleX: rect.width / 24, y: rect.height / 24))
    }
}
