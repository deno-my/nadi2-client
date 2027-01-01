import Foundation
import Observation

/// What came of listening.
enum WatchHeard: Equatable {
    case voice(Data, seconds: Int)
    /// Nobody spoke, or it was closed.
    case nothing
    /// The microphone is not allowed.
    case refused
}

/// The microphone. Tests put a made-up one in its place.
@MainActor
protocol WatchEar: AnyObject {
    /// How loud it is now, from 0 to 1.
    var level: Double { get }
    var seconds: Int { get }
    func listen() async -> WatchHeard
    /// Ends the recording and keeps what it heard.
    func stop()
    /// Ends the recording and drops it.
    func cancel()
}

/// Decides when a recording is over: after a pause in speech, when nobody speaks, or after a minute.
struct WatchListening {
    /// In decibels below full.
    static let speech: Float = -35
    static let pause: TimeInterval = 1.5
    static let patience: TimeInterval = 8
    static let longest: TimeInterval = 60

    private(set) var heard = false
    private var last: TimeInterval = 0

    /// True while it goes on. `time` counts from the start.
    mutating func goesOn(power: Float, at time: TimeInterval) -> Bool {
        if power > Self.speech {
            heard = true
            last = time
        }
        if time >= Self.longest { return false }
        return heard ? time - last <= Self.pause : time <= Self.patience
    }
}
