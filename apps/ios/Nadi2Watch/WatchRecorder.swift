import AVFoundation
import Observation

/// Records small AAC files with the Watch's microphone.
@MainActor @Observable
final class WatchRecorder: WatchEar {
    private(set) var level = 0.0
    private(set) var seconds = 0
    @ObservationIgnored private var recorder: AVAudioRecorder?
    @ObservationIgnored private var stopped = false
    /// Goes up with each recording, so that one that was closed never answers for the next.
    @ObservationIgnored private var turn = 0

    func listen() async -> WatchHeard {
        turn += 1
        let turn = turn
        stopped = false
        level = 0
        seconds = 0
        guard await AVAudioApplication.requestRecordPermission() else { return .refused }
        guard turn == self.turn, !stopped, !Task.isCancelled else { return .nothing }
        let file = FileManager.default.temporaryDirectory.appending(path: "voice-\(turn).m4a")
        defer { try? FileManager.default.removeItem(at: file) }
        let session = AVAudioSession.sharedInstance()
        let settings: [String: Any] = [AVFormatIDKey: kAudioFormatMPEG4AAC, AVSampleRateKey: 16_000, AVNumberOfChannelsKey: 1, AVEncoderBitRateKey: 24_000]
        guard (try? session.setCategory(.record, mode: .default)) != nil, (try? session.setActive(true)) != nil else { return .nothing }
        // Also after a cancel, unless the next recording has begun.
        defer { if self.recorder == nil { try? session.setActive(false, options: .notifyOthersOnDeactivation) } }
        guard let recorder = try? AVAudioRecorder(url: file, settings: settings) else { return .nothing }
        self.recorder = recorder
        recorder.isMeteringEnabled = true
        guard recorder.record(forDuration: WatchListening.longest) else { return .nothing }
        var listening = WatchListening()
        let start = ContinuousClock.now
        while recorder.isRecording, !stopped, !Task.isCancelled {
            try? await Task.sleep(for: .milliseconds(100))
            guard turn == self.turn else { break }
            recorder.updateMeters()
            let power = recorder.averagePower(forChannel: 0)
            let time = (ContinuousClock.now - start) / .seconds(1)
            level = Double(max(0, min(1, (power + 50) / 50)))
            seconds = Int(time)
            if !listening.goesOn(power: power, at: time) { break }
        }
        // A tap on Stop keeps quiet speech that the level never caught.
        let kept = (listening.heard || stopped) && self.recorder === recorder && !Task.isCancelled
        recorder.stop()
        if self.recorder === recorder { self.recorder = nil }
        guard kept, let audio = try? Data(contentsOf: file), !audio.isEmpty else { return .nothing }
        return .voice(audio, seconds: max(1, seconds))
    }

    func stop() { stopped = true }

    func cancel() {
        stopped = true
        turn += 1
        recorder?.stop()
        recorder = nil
    }
}
