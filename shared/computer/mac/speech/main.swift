// Writes down what the person says, with the Mac's own speech recognition:
//
//   nadi2-speech <language>
//
// One line of JSON at a time on stdout:
//   {"type":"level","level":0.4}   how loud it is, 0 to 1, a few times a second once the microphone is open
//   {"type":"words","text":"…"}    everything said so far
//   {"type":"error","error":"…"}   microphone_refused, speech_refused, no_microphone, no_language, unavailable
//   {"type":"end"}                 always the last one
// "stop" on stdin ends listening and still writes what was said last. Closing stdin throws it away.
// Nothing is kept, and what was said goes nowhere but stdout.

import AVFoundation
import Foundation
import Speech

/// How long the last words may take after "stop".
let lastWords: TimeInterval = 4

func say(_ line: [String: Any]) {
  guard let data = try? JSONSerialization.data(withJSONObject: line) else { return }
  FileHandle.standardOutput.write(data + Data([0x0A]))
}

func end(_ error: String? = nil) -> Never {
  if let error { say(["type": "error", "error": error]) }
  say(["type": "end"])
  exit(0)
}

/// The recognizer for `wanted`, such as "ms" or "en-GB". A language alone is taken as the Mac's own region
/// speaks it, or else as it is most often spoken.
func recognizer(for wanted: String) -> SFSpeechRecognizer? {
  func tag(_ locale: Locale) -> String { locale.identifier.replacingOccurrences(of: "_", with: "-").lowercased() }
  let known = Dictionary(SFSpeechRecognizer.supportedLocales().map { (tag($0), $0) }, uniquingKeysWith: { first, _ in first })
  let language = Locale.Language(identifier: wanted)
  guard let code = language.languageCode?.identifier.lowercased() else { return nil }
  let regions = [language.region, Locale.current.region, Locale.Language(identifier: language.maximalIdentifier).region]
  let tags = regions.compactMap { $0.map { "\(code)-\($0.identifier.lowercased())" } } + [code]
  let found = tags.lazy.compactMap { known[$0] }.first ?? known.keys.sorted().first { $0.hasPrefix("\(code)-") }.flatMap { known[$0] }
  return found.flatMap { SFSpeechRecognizer(locale: $0) }
}

/// What was said, over the pauses. macOS starts a new text after each longer one, so what was finished before
/// is kept in front of it.
struct Said {
  private(set) var text = ""
  private var finished = ""
  private var finishedAt: TimeInterval = 0

  mutating func hear(_ part: String, from start: TimeInterval, to stop: TimeInterval, isFinished: Bool) {
    // The last text of all can be one that was finished already.
    if isFinished, !finished.isEmpty, start < finishedAt { return text = finished }
    // Some systems give everything each time.
    let goesOn = finished.isEmpty || part.hasPrefix(finished)
    text = goesOn ? part : part.isEmpty ? finished : "\(finished) \(part)"
    if isFinished {
      finished = text
      finishedAt = stop
    }
  }
}

final class Listener {
  private let engine = AVAudioEngine()
  private let request = SFSpeechAudioBufferRecognitionRequest()
  private var task: SFSpeechRecognitionTask?
  private var said = Said()

  func start(_ speech: SFSpeechRecognizer) {
    request.shouldReportPartialResults = true
    request.addsPunctuation = true
    // What is said stays on this Mac where it can. Other languages are sent to Apple, as macOS tells the person.
    request.requiresOnDeviceRecognition = speech.supportsOnDeviceRecognition
    let format = engine.inputNode.outputFormat(forBus: 0)
    guard format.sampleRate > 0, format.channelCount > 0 else { end("no_microphone") }
    var sinceLevel = 0.0
    engine.inputNode.installTap(onBus: 0, bufferSize: 1024, format: format) { [request] sound, _ in
      request.append(sound)
      sinceLevel += Double(sound.frameLength) / format.sampleRate
      guard sinceLevel >= 0.1 else { return }
      sinceLevel = 0
      say(["type": "level", "level": level(of: sound)])
    }
    engine.prepare()
    do { try engine.start() } catch { end("no_microphone") }
    task = speech.recognitionTask(with: request) { result, problem in
      DispatchQueue.main.async { self.heard(result, problem) }
    }
  }

  private func heard(_ result: SFSpeechRecognitionResult?, _ problem: Error?) {
    if let result {
      let parts = result.bestTranscription.segments
      said.hear(
        result.bestTranscription.formattedString, from: parts.first?.timestamp ?? 0,
        to: parts.last.map { $0.timestamp + $0.duration } ?? 0, isFinished: result.speechRecognitionMetadata != nil)
      say(["type": "words", "text": said.text])
      if result.isFinal { end() }
    }
    guard let problem = problem as NSError? else { return }
    // It heard no words, or was stopped. Anything else is a service that cannot be used now.
    let quiet = [("kAFAssistantErrorDomain", 1110), ("kAFAssistantErrorDomain", 216), ("kAFAssistantErrorDomain", 209), ("kLSRErrorDomain", 301)]
    end(quiet.contains { $0 == (problem.domain, problem.code) } ? nil : "unavailable")
  }

  func stop() {
    engine.stop()
    engine.inputNode.removeTap(onBus: 0)
    request.endAudio()
    DispatchQueue.main.asyncAfter(deadline: .now() + lastWords) { end() }
  }
}

/// From 50 decibels below the loudest, which is 0, up to 1.
func level(of sound: AVAudioPCMBuffer) -> Double {
  guard let samples = sound.floatChannelData?[0], sound.frameLength > 0 else { return 0 }
  let power = (0..<Int(sound.frameLength)).reduce(0.0) { $0 + Double(samples[$1] * samples[$1]) } / Double(sound.frameLength)
  return power <= 0 ? 0 : min(max((10 * log10(power) + 50) / 50, 0), 1)
}

guard CommandLine.arguments.count == 2, let speech = recognizer(for: CommandLine.arguments[1]) else { end("no_language") }
let listener = Listener()
Thread.detachNewThread {
  while let line = readLine() { if line == "stop" { DispatchQueue.main.async { listener.stop() } } }
  exit(0)
}
AVCaptureDevice.requestAccess(for: .audio) { allowed in
  guard allowed else { end("microphone_refused") }
  SFSpeechRecognizer.requestAuthorization { status in
    guard status == .authorized else { end("speech_refused") }
    DispatchQueue.main.async {
      guard speech.isAvailable else { end("unavailable") }
      listener.start(speech)
    }
  }
}
dispatchMain()
