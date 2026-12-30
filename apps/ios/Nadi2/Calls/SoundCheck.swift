// Tries the sound of a call on this iPhone, with no call, server or account. Only a Debug build has it: a Release
// build leaves out all of this file, and `DevToolsTest` checks that nothing else knows of it.
#if DEBUG
import AVFoundation
import Nadi2UI
import SwiftUI

/// Opened with the link `nadi2dev://sound-check`.
struct SoundCheckView: View {
    static func opens(_ url: URL) -> Bool { url.host() == "sound-check" }

    @StateObject private var check = SoundCheck()
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List {
                Section {
                    Text(check.state)
                    Text(check.turn)
                    ProgressView(value: min(max((check.decibels + 60) / 60, 0), 1))
                    Button(check.isOn ? "Stop" : "Start") { if check.isOn { check.stop() } else { check.start() } }
                } footer: {
                    Text("Only for development. What the microphone hears stays in memory and is gone when you stop.")
                }
                Section {
                    Button("Play the test voice") { check.speak() }.disabled(!check.isOpen)
                    Button("Stop the voice") { check.quiet() }.disabled(!check.speaks)
                    Button("Hear the microphone") { check.playBack() }.disabled(!check.isOpen)
                }
                Section {
                    Toggle("Mute", isOn: $check.muted)
                    Toggle("Ring", isOn: $check.ringing)
                    Picker("Speed", selection: $check.speed) {
                        ForEach([1, 1.25, 1.5, 2] as [Float], id: \.self) { Text("\($0.formatted())x") }
                    }
                }
            }
            .navigationTitle("Sound check")
            .toolbar { Button("Done") { dismiss() } }
        }
        .onDisappear { check.stop() }
    }
}

@MainActor
private final class SoundCheck: ObservableObject {
    @Published private(set) var isOn = false
    @Published private(set) var isOpen = false
    @Published private(set) var speaks = false
    @Published private(set) var decibels: Float = -90
    @Published private var gaps = 0
    @Published private var held = false
    @Published private var problem: String?
    @Published var muted = false { didSet { audio?.mute(muted: muted) } }
    @Published var ringing = false { didSet { audio?.ring(on: ringing) } }
    @Published var speed: Float = 1 { didSet { audio?.speed(speed: speed) } }

    /// What a call that goes turn by turn makes of what is heard.
    @Published private(set) var turn = SoundCheck.waits
    private static let waits = "Turn by turn: waiting for you to speak."
    private var ends = PhoneCallAudioKt.endOfSpeech()

    private var audio: DataCallAudio?
    private var heard: [KotlinByteArray] = []
    /// What the microphone hears while its own recording is played is left out of it.
    private var playsBack = false
    private var voice: TestVoice?

    /// Forty seconds, as the test voice takes about twenty.
    private static let kept = 40 * 48_000

    var state: String {
        if let problem { return problem }
        if held { return "Something else has the sound. The microphone is closed." }
        if !isOn { return "Off. The microphone is closed." }
        if !isOpen { return "Opening the microphone." }
        return "\(muted ? "Muted" : "Listening")\(speaks ? ", the voice speaks" : ""). Microphone \(Int(decibels)) dB, gaps \(gaps)."
    }

    func start() {
        guard audio == nil else { return }
        let audio = PhoneCallAudioKt.phoneCallAudio(engine: CallSoundLink())
        self.audio = audio
        audio.mute(muted: muted)
        audio.speed(speed: speed)
        audio.ring(on: ringing)
        isOn = true
        gaps = 0
        problem = nil
        turn = Self.waits
        ends = PhoneCallAudioKt.endOfSpeech()
        Task {
            let end = try? await audio.run(listener: Ear(check: self))
            problem = switch end {
            case .closed: nil
            case .microphoneRefused: "The microphone is not allowed. Allow Nadi Bot in Settings, Apps, Nadi Bot."
            case .noMicrophone: "No microphone works."
            case .interrupted: "The call ended because its sound was interrupted."
            default: "The sound stopped."
            }
            self.audio = nil
            heard = []
            isOn = false
            isOpen = false
            speaks = false
            held = false
            playsBack = false
            decibels = -90
            turn = Self.waits
        }
    }

    func stop() { audio?.close() }

    func speak() {
        heard = []
        voice = TestVoice { [weak self] pcm in self?.play(pcm) }
    }

    func quiet() { audio?.flush() }

    func playBack() {
        guard !heard.isEmpty else { return }
        audio?.flush()
        playsBack = true
        for pcm in heard { play(pcm) }
        heard = []
    }

    private func play(_ pcm: KotlinByteArray) { audio?.play(sound: DataLineEventSound(pcm: pcm, pause: 0)) }

    fileprivate func hear(_ pcm: KotlinByteArray) {
        var sum = 0.0
        let count = pcm.size / 2
        for i in 0..<count {
            let sample = Int16(truncatingIfNeeded: Int(UInt8(bitPattern: pcm.get(index: i * 2))) | Int(pcm.get(index: i * 2 + 1)) << 8)
            sum += Double(sample) * Double(sample)
        }
        decibels = sum == 0 ? -90 : Float(max(10 * log10(sum / Double(count)) - 90.3, -90))
        guard !playsBack else { return }
        // Such a call hears nothing while the bot speaks.
        if !speaks { follow(pcm) }
        heard.append(pcm)
        while heard.reduce(0, { $0 + Int($1.size) }) > Self.kept { heard.removeFirst() }
    }

    private func follow(_ pcm: KotlinByteArray) {
        for moment in ends.hear(pcm: pcm) {
            switch moment {
            case .began: turn = "Turn by turn: you are speaking."
            case .finished:
                let samples = ends.turn.map { $0.last - $0.first } ?? 0
                turn = "Turn by turn: you finished. A call would send \((Double(samples) / 24_000).formatted(.number.precision(.fractionLength(1)))) seconds."
            default: turn = "Turn by turn: you said nothing for a while."
            }
            if moment != .began { ends.startAnew() }
        }
    }

    /// The framework has no Swift types for the kinds of news, as only Kotlin uses them, but each has its name.
    fileprivate func told(_ news: String) {
        switch news.prefix(while: { $0 != "(" }) {
        case "Open":
            isOpen = true
            held = false
        case "Held":
            isOpen = false
            held = true
        case "Playing":
            speaks = news.contains("true")
            if speaks {
                ends.startAnew()
                turn = Self.waits
            } else {
                playsBack = false
            }
        case "Gap": gaps += 1
        default: break
        }
    }
}

private final class Ear: DataAudioListener {
    private weak var check: SoundCheck?

    init(check: SoundCheck) { self.check = check }

    func heard(pcm: KotlinByteArray) { DispatchQueue.main.async { [weak check] in check?.hear(pcm) } }
    func told(news: DataAudioNews) {
        let name = "\(news)"
        DispatchQueue.main.async { [weak check] in check?.told(name) }
    }
}

/// Words spoken by the phone itself, made into sound in memory.
private final class TestVoice {
    private static let words = "Hello, this is the test voice. While I speak, please talk over me. Say your name, and count from one to ten. "
        + "Afterwards, press Hear the microphone. You should hear yourself, and you should not hear me. "
        + "One, two, three, four, five, six, seven, eight, nine, ten. That is all. Thank you."

    private let synthesizer = AVSpeechSynthesizer()
    private var format: SpeechFormat?

    init(_ made: @escaping (KotlinByteArray) -> Void) {
        let words = AVSpeechUtterance(string: Self.words)
        words.voice = AVSpeechSynthesisVoice(language: "en-US")
        synthesizer.write(words) { [weak self] buffer in
            guard let self, let sound = buffer as? AVAudioPCMBuffer, sound.frameLength > 0 else { return }
            if format == nil { format = SpeechFormat(from: sound.format) }
            guard let pcm = format?.pcm(sound), !pcm.isEmpty else { return }
            let bytes = KotlinByteArray(size: Int32(pcm.count))
            for (i, byte) in pcm.enumerated() { bytes.set(index: Int32(i), value: Int8(bitPattern: byte)) }
            DispatchQueue.main.async { made(bytes) }
        }
    }
}
#endif
