import Foundation
import Observation
import WatchConnectivity

/// The iPhone over WatchConnectivity.
@MainActor @Observable
final class WatchConnection: NSObject, WatchPhone, WCSessionDelegate {
    private(set) var reachable = false
    private(set) var news = WatchNews([:])

    override init() {
        super.init()
        WCSession.default.delegate = self
        WCSession.default.activate()
    }

    nonisolated func session(_ session: WCSession, activationDidCompleteWith state: WCSessionActivationState, error: Error?) { look() }

    nonisolated func sessionReachabilityDidChange(_ session: WCSession) { look() }

    nonisolated func session(_ session: WCSession, didReceiveApplicationContext context: [String: Any]) { look() }

    /// Sent at a sign-out, also while this app is closed, so the bots leave the watch face at once.
    nonisolated func session(_ session: WCSession, didReceiveUserInfo info: [String: Any]) { look(WatchNews(info)) }

    nonisolated private func look(_ sent: WatchNews? = nil) {
        Task { @MainActor in
            let session = WCSession.default
            guard session.activationState == .activated else { return }
            news = .latest(.latest(WatchNews(session.receivedApplicationContext), news), sent ?? news)
            reachable = session.isReachable
        }
    }

    func request(_ request: WatchRequest) async throws -> WatchReply {
        let session = WCSession.default
        let reached = session.isReachable
        // A message can wake the iPhone app, so what the person did is sent also when the iPhone does not seem to be there.
        guard session.activationState == .activated, reached || request.action.changes else { throw WatchFailure.unavailable }
        let data = try JSONEncoder().encode(request)
        let answer: Data = try await withCheckedThrowingContinuation { done in
            session.sendMessageData(data) {
                done.resume(returning: $0)
            } errorHandler: { error in
                let code = (error as NSError).code
                WatchLog.write(request.action, code: code, reachable: reached)
                // It never left when there was no iPhone from the start.
                done.resume(throwing: !reached && code == WCError.Code.notReachable.rawValue ? WatchFailure.unavailable : request.action.lost)
            }
        }
        guard let reply = try? JSONDecoder().decode(WatchReply.self, from: answer) else { throw request.action.lost }
        if let error = reply.error { throw error }
        return reply
    }
}
