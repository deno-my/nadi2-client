// For the tests alone, which have no microphone and must not ask for one: built only into the program of
// `buildCallSoundDemo`. The arguments say what goes wrong.
#if DEMO
  import AVFoundation
  import Foundation

  /// Hears exactly what it plays, 20 ms at a time, and silence otherwise. While it rings it hears a 7 in every sample.
  final class MadeUpDevice: SoundDevice {
    private static let step = PlayQueue.samplesPerSecond / 50
    private let queue = DispatchQueue(label: "made-up-device")
    private let arguments = Set(CommandLine.arguments)
    private var timer: DispatchSourceTimer?
    private var pieces: [(pcm: Data, played: () -> Void)] = []
    private var speed: Float = 1
    private var isMuted = false
    private var isRinging = false
    private var starts = 0
    private var beats = 0

    func start(heard: @escaping (Data) -> Void, changed: @escaping () -> Void) throws {
      try queue.sync {
        starts += 1
        if arguments.contains("no-microphone") { throw SoundProblem.noMicrophone }
        // The first two starts fail, as while a headset is still connecting.
        if arguments.contains("late") && starts < 3 { throw SoundProblem.failed }
        beats = 0
        let timer = DispatchSource.makeTimerSource(queue: queue)
        timer.schedule(deadline: .now() + 0.02, repeating: 0.02)
        timer.setEventHandler { [self] in
          beats += 1
          // Headphones are plugged in: the device stops with sound in it.
          if arguments.contains("changes") && starts == 1 && beats == 25 { changed() }
          if arguments.contains("changes") && starts == 1 && beats >= 25 { return }
          if arguments.contains("deaf") && starts == 1 { return }
          beat(heard)
        }
        timer.resume()
        self.timer = timer
      }
    }

    private func beat(_ heard: (Data) -> Void) {
      var sound = Data()
      let wanted = Int(Float(Self.step) * speed) * 2
      while sound.count < wanted, let next = pieces.first {
        let part = next.pcm.prefix(wanted - sound.count)
        sound.append(part)
        if part.count == next.pcm.count {
          pieces.removeFirst()
          next.played()
        } else {
          pieces[0].pcm = Data(next.pcm.dropFirst(part.count))
        }
      }
      if sound.isEmpty { sound = Data((0..<Self.step).flatMap { _ in [isRinging ? 7 : 0, 0] }) }
      if !isMuted { heard(sound) }
    }

    func stop() {
      queue.sync {
        timer?.cancel()
        timer = nil
        pieces = []
        speed = 1
      }
    }

    func play(_ pcm: Data, played: @escaping () -> Void) { queue.sync { pieces.append((pcm, played)) } }
    func silence() { queue.sync { pieces = [] } }
    func speed(_ speed: Float) { queue.sync { self.speed = speed } }
    func mute(_ muted: Bool) { queue.sync { isMuted = muted } }
    func ring(_ on: Bool) { queue.sync { isRinging = on } }
  }

  /// The made-up device, unless the engine itself is to be tried, which happens without any device and ends the program.
  func madeUpDevice() -> SoundDevice {
    if CommandLine.arguments.contains("graph") { tryGraph() }
    return MadeUpDevice()
  }

  /// Has the real engine play into memory, and writes how loud each part was and how long it took.
  private func tryGraph() -> Never {
    let rate = 48_000.0
    let format = AVAudioFormat(standardFormatWithSampleRate: rate, channels: 1)!
    let engine = AVAudioEngine()
    let speaker = SpeakerGraph()
    /// The loudest of each of the next hundredths of a second.
    /// Those of the first [paced] seconds take as long as they last. An engine that makes its sound faster than it is
    /// heard would otherwise make a lot of it in the few milliseconds that a stop takes.
    func hear(_ seconds: Double, paced: Double = 0) -> [Float] {
      let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: 480)!
      return (0..<Int(seconds * 100)).map { i in
        if Double(i) < paced * 100 { Thread.sleep(forTimeInterval: 0.01) }
        guard try! engine.renderOffline(480, to: buffer) == .success else { return -1 }
        return (0..<Int(buffer.frameLength)).reduce(0) { max($0, abs(buffer.floatChannelData![0][$1])) }
      }
    }
    func loud(_ seconds: Double) -> Float { hear(seconds).max()! }
    /// The first and last hundredth in which something is heard.
    func when(_ seconds: Double, paced: Double = 0) -> String {
      let heard = hear(seconds, paced: paced)
      return "\(heard.firstIndex { $0 > 0.01 } ?? -1) \(heard.lastIndex { $0 > 0.01 } ?? -1)"
    }
    func tone(_ seconds: Double) -> Data {
      (0..<Int(seconds * 24_000)).reduce(into: Data()) { data, i in
        withUnsafeBytes(of: Int16(16_000 * sin(2 * .pi * 440 * Double(i) / 24_000)).littleEndian) { data.append(contentsOf: $0) }
      }
    }
    try! engine.enableManualRenderingMode(.offline, format: format, maximumFrameCount: 4_800)
    speaker.attach(to: engine)
    engine.connect(engine.mainMixerNode, to: engine.outputNode, format: format)
    try! engine.start()
    speaker.begin()
    var said: [String] = ["quiet \(loud(0.3))"]
    speaker.play(tone(2), type: .dataConsumed) {}
    said.append("voice \(loud(0.5))")
    speaker.silence()
    said.append("stopped \(when(1, paced: 0.5))")
    speaker.play(tone(2), type: .dataConsumed) {}
    said.append("normal \(when(4))")
    speaker.speed(2)
    speaker.play(tone(2), type: .dataConsumed) {}
    said.append("double \(when(4))")
    speaker.speed(1)
    speaker.ring(true)
    said.append("ring \(loud(1)) \(loud(1.8)) \(loud(1))")
    speaker.ring(false)
    said.append("answered \(when(3, paced: 0.5))")

    // A microphone at 48 kHz, which hears for a second in parts of 40 ms.
    let speech = SpeechFormat(from: format)!
    let part = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: 1_920)!
    part.frameLength = 1_920
    var pcm = Data()
    for step in 0..<25 {
      for i in 0..<1_920 { part.floatChannelData![0][i] = Float(0.5 * sin(2 * .pi * 440 * Double(step * 1_920 + i) / rate)) }
      pcm.append(speech.pcm(part))
    }
    let samples = pcm.withUnsafeBytes { Array($0.bindMemory(to: Int16.self)) }
    let crossings = zip(samples, samples.dropFirst()).filter { $0 < 0 && $1 >= 0 }.count
    said.append("heard \(samples.count) \(samples.map { Int($0) }.max() ?? 0) \(crossings)")
    print(said.joined(separator: "\n"))
    exit(0)
  }
#endif
