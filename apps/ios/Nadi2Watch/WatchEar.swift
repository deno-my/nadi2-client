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

/// The files of recordings. Each goes as soon as it was heard, unless watchOS ended the app before that.
enum WatchRecordings {
    static let folder = FileManager.default.temporaryDirectory
    static func name(_ number: Int) -> String { "voice-\(number).m4a" }

    /// Call at the start, when nothing records yet.
    static func clear(in folder: URL = folder) {
        for name in (try? FileManager.default.contentsOfDirectory(atPath: folder.path())) ?? [] where name.hasPrefix("voice-") && name.hasSuffix(".m4a") {
            try? FileManager.default.removeItem(at: folder.appending(path: name))
        }
    }
}

/// What the recording screen does with what was heard.
@MainActor @Observable
final class WatchVoice {
    private(set) var failure: WatchFailure?
    @ObservationIgnored private let ear: WatchEar
    @ObservationIgnored private let tap: (WatchTap) -> Void
    @ObservationIgnored private var closed = false

    init(ear: WatchEar, tap: @escaping (WatchTap) -> Void) {
        self.ear = ear
        self.tap = tap
    }

    /// What was said, or nothing when it failed or was closed.
    func listen() async -> (audio: Data, seconds: Int)? {
        failure = nil
        tap(.started)
        let heard = await ear.listen()
        guard !Task.isCancelled, !closed else { return nil }
        switch heard {
        case .voice(let audio, let seconds):
            tap(.stopped)
            return (audio, seconds)
        case .nothing:
            tap(.stopped)
            failure = .nothingHeard
        case .refused:
            failure = .microphone
        }
        return nil
    }

    /// Closing the screen sends nothing, also not later.
    func close() {
        closed = true
        ear.cancel()
    }
}
