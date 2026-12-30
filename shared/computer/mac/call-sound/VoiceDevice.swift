import AVFoundation
import Foundation

#if os(macOS)
  import CoreAudio
#endif

/// The part of an engine that plays: the bot's voice, which can be faster without a higher pitch, and the ringing tone.
final class SpeakerGraph {
  /// How the bot's voice is played inside the engine.
  static let voice = AVAudioFormat(standardFormatWithSampleRate: Double(PlayQueue.samplesPerSecond), channels: 1)!

  private let player = AVAudioPlayerNode()
  private let ringer = AVAudioPlayerNode()
  private let pitch = AVAudioUnitTimePitch()

  func attach(to engine: AVAudioEngine) {
    for node in [player, ringer, pitch] { engine.attach(node) }
    engine.connect(player, to: pitch, format: Self.voice)
    engine.connect(pitch, to: engine.mainMixerNode, format: Self.voice)
    engine.connect(ringer, to: engine.mainMixerNode, format: Self.voice)
  }

  /// Once the engine runs. Both play silence until they are given something.
  func begin() {
    player.play()
    ringer.play()
  }

  func play(_ pcm: Data, type: AVAudioPlayerNodeCompletionCallbackType, played: @escaping () -> Void) {
    let count = pcm.count / 2
    guard let buffer = Self.buffer(count) else { return played() }
    let samples = buffer.floatChannelData![0]
    pcm.withUnsafeBytes { bytes in
      for i in 0..<count { samples[i] = Float(Int16(littleEndian: bytes.loadUnaligned(fromByteOffset: i * 2, as: Int16.self))) / 32_768 }
    }
    player.scheduleBuffer(buffer, completionCallbackType: type) { _ in played() }
  }

  /// A moment of silence takes the place of all that waits. Stopping the player instead would need it started again,
  /// which is an error while the engine stands still.
  func silence() {
    Self.interrupt(player)
    pitch.reset()
  }

  func speed(_ speed: Float) { pitch.rate = speed }

  func ring(_ on: Bool) {
    if on { ringer.scheduleBuffer(Self.tone, at: nil, options: [.loops, .interrupts]) } else { Self.interrupt(ringer) }
  }

  private static func interrupt(_ node: AVAudioPlayerNode) {
    if let nothing = buffer(PlayQueue.samplesPerSecond / 100) { node.scheduleBuffer(nothing, at: nil, options: .interrupts) }
  }

  /// Silence of [count] samples.
  private static func buffer(_ count: Int) -> AVAudioPCMBuffer? {
    guard count > 0, let buffer = AVAudioPCMBuffer(pcmFormat: voice, frameCapacity: AVAudioFrameCount(count)) else { return nil }
    buffer.frameLength = AVAudioFrameCount(count)
    buffer.floatChannelData![0].update(repeating: 0, count: count)
    return buffer
  }

  /// Two short tones and a pause, as a telephone in Malaysia rings.
  private static let tone: AVAudioPCMBuffer = {
    let rate = Double(PlayQueue.samplesPerSecond)
    let tone = buffer(Int(3 * rate))!
    let samples = tone.floatChannelData![0]
    for start in [0.0, 0.6] {
      let length = Int(0.4 * rate)
      for i in 0..<length {
        // Soft at both ends, or each would click.
        let edge = min(1, Double(min(i, length - 1 - i)) / (0.01 * rate))
        samples[Int(start * rate) + i] = Float(0.12 * edge * sin(2 * .pi * 425 * Double(i) / rate))
      }
    }
    return tone
  }()
}

/// Turns what the microphone gives into PCM16 at 24 kHz.
final class SpeechFormat {
  private let converter: AVAudioConverter
  private let output = AVAudioFormat(commonFormat: .pcmFormatInt16, sampleRate: Double(PlayQueue.samplesPerSecond), channels: 1, interleaved: true)!

  init?(from input: AVAudioFormat) {
    guard let converter = AVAudioConverter(from: input, to: output) else { return nil }
    // Sound that goes on and on has no beginning to prepare for.
    converter.primeMethod = .none
    self.converter = converter
  }

  func pcm(_ sound: AVAudioPCMBuffer) -> Data {
    let most = Double(sound.frameLength) * output.sampleRate / converter.inputFormat.sampleRate
    guard sound.frameLength > 0, let made = AVAudioPCMBuffer(pcmFormat: output, frameCapacity: AVAudioFrameCount(most) + 64) else { return Data() }
    var given = false
    var problem: NSError?
    converter.convert(to: made, error: &problem) { _, status in
      status.pointee = given ? .noDataNow : .haveData
      defer { given = true }
      return given ? nil : sound
    }
    guard problem == nil, made.frameLength > 0 else { return Data() }
    return Data(bytes: made.int16ChannelData![0], count: Int(made.frameLength) * 2)
  }
}

/// This device's own microphone and speaker, with Apple's voice processing, which takes what the speaker plays out
/// of what the microphone hears. Each start makes a new engine: one that stopped keeps the formats of devices that
/// may be gone.
final class VoiceDevice: SoundDevice {
  private var engine: AVAudioEngine?
  private var speaker = SpeakerGraph()
  private var observer: NSObjectProtocol?

  func start(heard: @escaping (Data) -> Void, changed: @escaping () -> Void) throws {
    #if os(macOS)
      // Some Macs have none.
      guard DefaultDevices.hasMicrophone else { throw SoundProblem.noMicrophone }
    #endif
    let engine = AVAudioEngine()
    self.engine = engine
    let input = engine.inputNode
    try input.setVoiceProcessingEnabled(true)
    if #available(macOS 14.0, iOS 17.0, *) {
      // Other sound, such as music, is made as little quieter as the system lets it.
      input.voiceProcessingOtherAudioDuckingConfiguration = .init(enableAdvancedDucking: false, duckingLevel: .min)
    }
    let hardware = input.outputFormat(forBus: 0)
    // Voice processing wants the same format on both sides.
    guard hardware.sampleRate > 0, hardware.channelCount > 0,
      let format = AVAudioFormat(standardFormatWithSampleRate: hardware.sampleRate, channels: 1),
      let speech = SpeechFormat(from: format)
    else { throw SoundProblem.noMicrophone }
    speaker = SpeakerGraph()
    speaker.attach(to: engine)
    engine.connect(engine.mainMixerNode, to: engine.outputNode, format: format)
    input.installTap(onBus: 0, bufferSize: AVAudioFrameCount(format.sampleRate / 25), format: format) { sound, _ in
      let pcm = speech.pcm(sound)
      if !pcm.isEmpty { heard(pcm) }
    }
    engine.prepare()
    observer = NotificationCenter.default.addObserver(forName: .AVAudioEngineConfigurationChange, object: engine, queue: nil) { [weak engine] _ in
      // The engine stopped itself. One that runs on needs nothing.
      if engine?.isRunning != true { changed() }
    }
    #if os(macOS)
      defaults.watch(changed)
    #endif
    try engine.start()
    speaker.begin()
  }

  func stop() {
    #if os(macOS)
      defaults.stop()
    #endif
    if let observer { NotificationCenter.default.removeObserver(observer) }
    observer = nil
    engine?.inputNode.removeTap(onBus: 0)
    engine?.stop()
    engine = nil
  }

  func play(_ pcm: Data, played: @escaping () -> Void) { speaker.play(pcm, type: .dataPlayedBack, played: played) }

  func silence() { speaker.silence() }

  func speed(_ speed: Float) { speaker.speed(speed) }

  func mute(_ muted: Bool) { engine?.inputNode.isVoiceProcessingInputMuted = muted }

  func ring(_ on: Bool) { speaker.ring(on) }

  #if os(macOS)
    private let defaults = DefaultDevices()
  #endif
}

#if os(macOS)
  /// The microphone and speaker chosen in the Mac's settings. An engine with voice processing stays with those it
  /// began with, so it has to be told of others.
  private final class DefaultDevices {
    private let queue = DispatchQueue(label: "call-sound-devices")
    private var listener: AudioObjectPropertyListenerBlock?
    private static let choices = [kAudioHardwarePropertyDefaultInputDevice, kAudioHardwarePropertyDefaultOutputDevice]
    private static let system = AudioObjectID(kAudioObjectSystemObject)

    private static func address(_ choice: AudioObjectPropertySelector) -> AudioObjectPropertyAddress {
      AudioObjectPropertyAddress(mSelector: choice, mScope: kAudioObjectPropertyScopeGlobal, mElement: kAudioObjectPropertyElementMain)
    }

    private static func chosen() -> [AudioDeviceID] {
      choices.map { choice in
        var address = address(choice)
        var device = AudioDeviceID(kAudioObjectUnknown)
        var size = UInt32(MemoryLayout<AudioDeviceID>.size)
        AudioObjectGetPropertyData(system, &address, 0, nil, &size, &device)
        return device
      }
    }

    static var hasMicrophone: Bool { chosen()[0] != kAudioObjectUnknown }

    func watch(_ changed: @escaping () -> Void) {
      stop()
      let before = Self.chosen()
      let listener: AudioObjectPropertyListenerBlock = { _, _ in if Self.chosen() != before { changed() } }
      self.listener = listener
      for choice in Self.choices {
        var address = Self.address(choice)
        AudioObjectAddPropertyListenerBlock(Self.system, &address, queue, listener)
      }
    }

    func stop() {
      guard let listener else { return }
      for choice in Self.choices {
        var address = Self.address(choice)
        AudioObjectRemovePropertyListenerBlock(Self.system, &address, queue, listener)
      }
      self.listener = nil
    }
  }
#endif
