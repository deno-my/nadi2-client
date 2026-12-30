import Foundation
import Nadi2UI

/// The engine that records and plays in a call, for the shared app. It is the one the Mac app's helper has.
final class CallSoundLink: CallSoundEngine {
    private var listener: CallSoundListener?
    private lazy var sound = CallSound(device: VoiceDevice()) { [weak self] news in
        guard let listener = self?.listener else { return }
        switch news {
        case .open: listener.opened()
        case .heard(let pcm): listener.heard(sound: pcm)
        case .playing(let playing): listener.playing(playing: playing)
        case .finished: listener.finished()
        case .unplayable: listener.unplayable()
        case .gap(let gap): listener.gap(silence: gap.silence, late: gap.late)
        case .ended(let problem): listener.ended(problem: problem.rawValue)
        }
    }

    func listen(listener: CallSoundListener) { self.listener = listener }
    func open() { sound.open() }
    func hold() { sound.hold() }
    func close() { sound.close() }
    func play(pcm: Data, pause: Double) { sound.play(pcm, after: pause) }
    func playClip(clip: Data) { sound.play(clip: clip) }
    func flush() { sound.flush() }
    func mute(muted: Bool) { sound.mute(muted) }
    func speed(speed: Float) { sound.speed(speed) }
    func ring(on: Bool) { sound.ring(on) }
}
