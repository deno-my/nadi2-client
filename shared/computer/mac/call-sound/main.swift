// The sound of a call with a bot on a Mac: records the microphone and plays the bot, with Apple's echo cancelling.
//
//   nadi2-call-sound          one call, until stdin closes
//   nadi2-call-sound ask      asks for the microphone; the exit code is 0 when it may be used
//
// Both ways go messages of one letter, the length of what follows in four bytes, and that. Numbers are
// little-endian, and sound is PCM16 with one channel at 24 kHz.
//
//   to it     S  two bytes, the milliseconds of silence before it, and sound to play
//             C  a clip to play, as the server made it, such as an MP3
//             F  stops the bot at once
//             M  one byte: 1 while the person is muted
//             V  two bytes: the speed in percent
//             R  one byte: 1 while it rings
//   from it   O  the microphone is open and sound can be played
//             H  what the microphone heard
//             P  one byte: 1 while the bot can be heard
//             D  all that was given to it was heard to the end
//             X  a clip cannot be read
//             G  twice four bytes: the milliseconds in which nothing was heard, and those for which no sound had come
//             E  why it ended: microphone_refused, no_microphone or failed. Nothing comes after it
//
// The microphone is open only as long as this program runs, and it ends when stdin closes, when the app ends in any
// other way, and when the app stops taking what is heard. What is said goes nowhere but stdout.

import AVFoundation
import Foundation

/// How much may wait for the app to take it: five seconds of sound.
let mostUntaken = PlayQueue.samplesPerSecond * 2 * 5
let longestMessage = 32 * 1024 * 1024

/// At once, and with the microphone. The usual way out waits for threads that may be stuck in the sound system.
func leave(_ code: Int32 = 0) -> Never { _exit(code) }

/// Writes to the app from a thread of its own, as an app that hangs would otherwise stop the sound with the microphone open.
final class Answers {
  private let queue = DispatchQueue(label: "call-sound-answers")
  private let lock = NSLock()
  private var untaken = 0

  func say(_ letter: Character, _ content: Data = Data(), then after: (() -> Void)? = nil) {
    lock.lock()
    untaken += content.count
    let tooMuch = untaken > mostUntaken
    lock.unlock()
    if tooMuch { leave() }
    var message = Data([letter.asciiValue!])
    withUnsafeBytes(of: UInt32(content.count).littleEndian) { message.append(contentsOf: $0) }
    message.append(content)
    queue.async { [self] in
      message.withUnsafeBytes { bytes in
        var sent = 0
        while sent < bytes.count {
          let count = write(STDOUT_FILENO, bytes.baseAddress! + sent, bytes.count - sent)
          if count < 0 && errno == EINTR { continue }
          if count <= 0 { leave() }
          sent += count
        }
      }
      lock.lock()
      untaken -= content.count
      lock.unlock()
      after?()
    }
  }

  func end(_ problem: String) { say("E", Data(problem.utf8)) { leave() } }
}

func bytes(_ numbers: UInt32...) -> Data {
  numbers.reduce(into: Data()) { data, number in withUnsafeBytes(of: number.littleEndian) { data.append(contentsOf: $0) } }
}

/// Exactly [count] bytes from the app; without them all there is no app any more.
func read(_ count: Int) -> Data {
  var data = Data(count: count)
  var got = 0
  data.withUnsafeMutableBytes { bytes in
    while got < count {
      let read = Foundation.read(STDIN_FILENO, bytes.baseAddress! + got, count - got)
      if read < 0 && errno == EINTR { continue }
      if read <= 0 { leave() }
      got += read
    }
  }
  return data
}

func number(_ data: Data) -> Int { data.reversed().reduce(0) { $0 << 8 | Int($1) } }

func obey(_ sound: CallSound) -> Never {
  while true {
    let head = read(5)
    let length = number(head.dropFirst())
    guard length <= longestMessage else { leave(1) }
    let content = read(length)
    switch Character(UnicodeScalar(head[0])) {
    case "S" where length >= 2: sound.play(content.dropFirst(2), after: Double(number(content.prefix(2))) / 1000)
    case "C": sound.play(clip: content)
    case "F": sound.flush()
    case "M" where length == 1: sound.mute(content[0] == 1)
    case "V" where length == 2: sound.speed(Float(number(content)) / 100)
    case "R" where length == 1: sound.ring(content[0] == 1)
    default: leave(1)
    }
  }
}

signal(SIGPIPE, SIG_IGN)
// Another program of the app's could keep the pipe open after the app is gone.
let app = getppid()
let appEnds = DispatchSource.makeProcessSource(identifier: app, eventMask: .exit, queue: .global())
appEnds.setEventHandler { leave() }
appEnds.resume()
if getppid() != app { leave() }

let answers = Answers()
#if DEMO
  let device = madeUpDevice()
  func ask(_ answer: @escaping (Bool) -> Void) { answer(!CommandLine.arguments.contains("refused")) }
#else
  let device = VoiceDevice()
  func ask(_ answer: @escaping (Bool) -> Void) { AVCaptureDevice.requestAccess(for: .audio, completionHandler: answer) }
#endif
let sound = CallSound(device: device) { news in
  switch news {
  case .open: answers.say("O")
  case .heard(let pcm): answers.say("H", pcm)
  case .playing(let playing): answers.say("P", Data([playing ? 1 : 0]))
  case .finished: answers.say("D")
  case .unplayable: answers.say("X")
  case .gap(let gap): answers.say("G", bytes(UInt32(gap.silence * 1000), UInt32(gap.late * 1000)))
  case .ended(let problem): answers.end(problem.rawValue)
  }
}
if CommandLine.arguments.contains("ask") {
  // Also ends when the app closes stdin, as when the person hangs up before they answered.
  Thread.detachNewThread { _ = read(1) }
  ask { leave($0 ? 0 : 1) }
} else {
  Thread.detachNewThread { obey(sound) }
  ask { allowed in if allowed { sound.open() } else { answers.end("microphone_refused") } }
}
dispatchMain()
