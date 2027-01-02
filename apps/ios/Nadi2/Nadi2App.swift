import ActivityKit
import Nadi2UI
import SwiftUI
import UIKit
import WidgetKit

@main
struct Nadi2App: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var delegate

    var body: some Scene {
        WindowGroup {
            ContentView()
        }
    }
}

/// Hands the shared app what iOS gives only to the app delegate: the push token, and the tap on a notification that started the app.
final class AppDelegate: NSObject, UIApplicationDelegate {
    func application(_ application: UIApplication, willFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil) -> Bool {
        IosWebCache.shared.clear()
        IosPush.shared.start()
        // Also when iOS started the app in the background, for a live card the server put on the Lock Screen.
        IosPhone.shared.start(bridge: PhoneLink())
        WatchLink.shared.start()
        WorkCards.shared.observe()
        MeetingCard.shared.end()
        StopMeetingIntent.stop = {
            await withCheckedContinuation { done in IosPhone.shared.stopMeeting { done.resume() } }
        }
        return true
    }

    func application(_ application: UIApplication, didRegisterForRemoteNotificationsWithDeviceToken deviceToken: Data) {
        IosPush.shared.received(token: deviceToken.map { String(format: "%02x", $0) }.joined())
    }
}

/// Does for the shared app what only Swift can: widgets and Live Activities.
private final class PhoneLink: PhoneBridge {
    func reloadWidgets() { WidgetCenter.shared.reloadAllTimelines() }

    func startWork(card: String) {
        guard let state = try? JSONDecoder().decode(WorkActivityAttributes.ContentState.self, from: Data(card.utf8)) else { return }
        Task { @MainActor in WorkCards.shared.start(state) }
    }

    func refreshWork() { Task { @MainActor in WorkCards.shared.refresh() } }

    func endWork() { Task { @MainActor in WorkCards.shared.end() } }

    func endUnfollowedWork(request: Int32) { Task { @MainActor in WorkCards.shared.endUnfollowed(request) } }

    func endVoice() {
        Task {
            for shown in Activity<VoiceMessageAttributes>.activities { await shown.end(nil, dismissalPolicy: .immediate) }
        }
    }

    func cardsAllowed() -> Bool { ActivityAuthorizationInfo().areActivitiesEnabled }

    func startMeeting(botId: String, spaceId: String, botName: String, startedAt: Double) {
        let attributes = MeetingAttributes(botId: botId, spaceId: spaceId, botName: botName)
        Task { @MainActor in MeetingCard.shared.show(attributes, since: Date(timeIntervalSince1970: startedAt)) }
    }

    func endMeeting() { Task { @MainActor in MeetingCard.shared.end() } }
}

/// The one live card of the meeting being recorded.
@MainActor
final class MeetingCard {
    static let shared = MeetingCard()

    /// The changes, one after the other, so that a card that is still ending is not taken for the next one.
    private var last: Task<Void, Never>?

    func show(_ attributes: MeetingAttributes, since: Date) {
        after { [self] in
            await endAll()
            _ = try? Activity.request(attributes: attributes, content: ActivityContent(state: .init(startedAt: since), staleDate: nil))
        }
    }

    /// Also ends what an earlier run of the app left when iOS closed it.
    func end() { after { [self] in await endAll() } }

    private func after(_ change: @escaping @MainActor () async -> Void) {
        last = Task { [last] in
            await last?.value
            await change()
        }
    }

    private func endAll() async {
        for shown in Activity<MeetingAttributes>.activities { await shown.end(nil, dismissalPolicy: .immediate) }
    }
}

/// The one live card of the bots at work. The app starts it as a bot gets to work, or the server
/// does by push when that happens on another device. The server updates and ends it, for which it
/// gets the card's token from here.
@MainActor
final class WorkCards {
    static let shared = WorkCards()

    /// Tokens are watched once for each card, as long as this run of the app lasts.
    private var watched = Set<String>()
    /// Cards on their way out: work that begins meanwhile gets a card of its own.
    private var ending = Set<String>()
    private var observing = false
    /// Numbers the questions whether the server follows the card. Only the last one's answer may end
    /// it: an older answer can come after newer work.
    private var request: Int32 = 0

    func start(_ state: WorkActivityAttributes.ContentState) {
        // One card for everything: while it shows, it only makes itself known again.
        guard ActivityAuthorizationInfo().areActivitiesEnabled, !refresh() else { return }
        let content = ActivityContent(state: state, staleDate: nil)
        if let card = try? Activity.request(attributes: WorkActivityAttributes(), content: content, pushType: .token) { watch(card) }
    }

    /// Hands the showing card's token over again, and the one that lets the server start a card. False when no card shows.
    @discardableResult
    func refresh() -> Bool {
        if let token = Activity<WorkActivityAttributes>.pushToStartToken { IosPhone.shared.workStartToken(token: hex(token)) }
        // iOS lists the oldest first.
        guard let newest = Activity<WorkActivityAttributes>.activities.last(where: showing) else { return false }
        endOthers(than: newest)
        if let token = newest.pushToken { tell(token) }
        watch(newest)
        return true
    }

    /// Follows the cards the server starts, and the token that lets it.
    func observe() {
        guard !observing else { return }
        observing = true
        Activity<WorkActivityAttributes>.activities.filter(showing).forEach(watch)
        Task {
            for await token in Activity<WorkActivityAttributes>.pushToStartTokenUpdates { IosPhone.shared.workStartToken(token: hex(token)) }
        }
        Task {
            for await card in Activity<WorkActivityAttributes>.activityUpdates where showing(card) {
                // The server starts a card only on a phone where it follows none, so one already here is out of its reach and would stay.
                endOthers(than: card)
                watch(card)
            }
        }
    }

    func end() { Activity<WorkActivityAttributes>.activities.forEach(end) }

    func endUnfollowed(_ answered: Int32) {
        if answered == request { end() }
    }

    private func showing(_ card: Activity<WorkActivityAttributes>) -> Bool { card.activityState == .active && !ending.contains(card.id) }

    private func endOthers(than kept: Activity<WorkActivityAttributes>) {
        Activity<WorkActivityAttributes>.activities.filter { $0.id != kept.id && showing($0) }.forEach(end)
    }

    private func end(_ card: Activity<WorkActivityAttributes>) {
        guard ending.insert(card.id).inserted else { return }
        Task {
            await card.end(nil, dismissalPolicy: .immediate)
            ending.remove(card.id)
        }
    }

    private func watch(_ card: Activity<WorkActivityAttributes>) {
        guard watched.insert(card.id).inserted else { return }
        Task {
            for await token in card.pushTokenUpdates { tell(token) }
        }
    }

    private func tell(_ token: Data) {
        request += 1
        IosPhone.shared.workToken(token: hex(token), request: request)
    }

    private func hex(_ token: Data) -> String { token.map { String(format: "%02x", $0) }.joined() }
}
